package software.coley.recaf.util.analysis.eval.model;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.MethodInsnNode;
import software.coley.recaf.info.FileInfo;
import software.coley.recaf.util.analysis.Nullness;
import software.coley.recaf.util.analysis.eval.EvaluationContext;
import software.coley.recaf.util.analysis.eval.Evaluator;
import software.coley.recaf.util.analysis.eval.InstancedObjectValue;
import software.coley.recaf.util.analysis.value.IllegalValueException;
import software.coley.recaf.util.analysis.value.ObjectValue;
import software.coley.recaf.util.analysis.value.ReValue;
import software.coley.recaf.util.analysis.value.StringValue;
import software.coley.recaf.util.analysis.value.UninitializedValue;
import software.coley.recaf.workspace.model.resource.RuntimeWorkspaceResource;
import software.coley.recaf.workspace.model.resource.WorkspaceResource;

import java.io.ByteArrayInputStream;
import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.lang.module.ModuleReference;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Models {@link ClassLoader} operations.
 *
 * @author Matt Coley
 */
public final class ClassLoaderModel implements EvaluatorModel {
	/** Application class loader, which defines all workspace classes. */
	static final ObjectValue APP_LOADER = new AppClassLoaderValue();

	private static final String CLASS_LOADER = "java/lang/ClassLoader";
	private static final String RESOURCE_STREAM = "getResourceAsStream";
	private static final String SYSTEM_RESOURCE_STREAM = "getSystemResourceAsStream";
	private static final String SYSTEM_CLASS_LOADER = "getSystemClassLoader";
	private static final String RESOURCE_STREAM_DESC = "(Ljava/lang/String;)Ljava/io/InputStream;";
	private static final String SYSTEM_CLASS_LOADER_DESC = "()Ljava/lang/ClassLoader;";
	private static final Type INPUT_STREAM_TYPE = Type.getObjectType("java/io/InputStream");
	private static final int MAX_RESOURCE_BYTES = 16 * 1024 * 1024;

	private final Evaluator evaluator;

	ClassLoaderModel(@Nonnull Evaluator evaluator) {
		this.evaluator = evaluator;
	}

	@Override
	public boolean supportsAllocation(@Nonnull String type) {
		return false;
	}

	@Override
	public boolean supportsConstructor(@Nonnull MethodInsnNode instruction) {
		return false;
	}

	@Override
	public boolean supportsStatic(@Nonnull MethodInsnNode instruction) {
		if (!instruction.owner.equals(CLASS_LOADER))
			return false;
		return switch (instruction.name) {
			case SYSTEM_CLASS_LOADER -> instruction.desc.equals(SYSTEM_CLASS_LOADER_DESC);
			case SYSTEM_RESOURCE_STREAM -> instruction.desc.equals(RESOURCE_STREAM_DESC);
			default -> false;
		};
	}

	@Override
	public boolean supportsInstance(@Nonnull MethodInsnNode instruction, @Nonnull ReValue receiver) {
		return instruction.owner.equals(CLASS_LOADER)
				&& instruction.name.equals(RESOURCE_STREAM)
				&& instruction.desc.equals(RESOURCE_STREAM_DESC);
	}

	@Override
	public ObjectValue allocate(@Nonnull String type, @Nonnull EvaluationContext context) {
		return null;
	}

	@Nonnull
	@Override
	public ModelResult invokeConstructor(@Nonnull MethodInsnNode instruction,
	                                     @Nonnull ReValue receiver,
	                                     @Nonnull List<ReValue> arguments,
	                                     @Nonnull EvaluationContext context) {
		return ModelResult.NOT_HANDLED;
	}

	@Nonnull
	@Override
	public ModelResult invokeStatic(@Nonnull MethodInsnNode instruction,
	                                @Nonnull List<ReValue> arguments,
	                                @Nonnull EvaluationContext context) {
		return switch (instruction.name) {
			case SYSTEM_CLASS_LOADER -> ModelResult.yielded(APP_LOADER);
			case SYSTEM_RESOURCE_STREAM -> resourceAsStream(arguments);
			default -> ModelResult.NOT_HANDLED;
		};
	}

	@Nonnull
	@Override
	public ModelResult invokeInstance(@Nonnull MethodInsnNode instruction,
	                                  @Nonnull ReValue receiver,
	                                  @Nonnull List<ReValue> arguments,
	                                  @Nonnull EvaluationContext context) {
		// Other loaders, such as workspace defined subclasses, use ordinary dispatch.
		if (receiver != APP_LOADER)
			return ModelResult.NOT_HANDLED;
		return resourceAsStream(arguments);
	}

	@Nonnull
	private ModelResult resourceAsStream(@Nonnull List<ReValue> arguments) {
		if (arguments.getFirst() instanceof StringValue nameValue && nameValue.getText().isPresent())
			return resourceAsStream(nameValue.getText().get());
		return ModelResult.failed("Cannot evaluate getResourceAsStream: the resource name is not a known string constant");
	}

	/**
	 * Resolves {@code ClassLoader.getResourceAsStream(name)} on the application class loader from the workspace's resources.
	 *
	 * @param name
	 * 		Resource name, absolute and without a leading {@code /}.
	 *
	 * @return Stream of the first matching resource, or {@code null} when no resource matches.
	 * Otherwise, the lookup fails.
	 */
	@Nonnull
	ModelResult resourceAsStream(@Nonnull String name) {
		// Loader names are never prefixed, so no file can match.
		if (name.startsWith("/"))
			return ModelResult.yielded(nullStream());

		// The class loader does not normalize names.
		for (String segment : name.split("/", -1)) {
			if (segment.isEmpty() || segment.equals(".") || segment.equals("..") || segment.indexOf('\\') >= 0)
				return ModelResult.failed("Cannot evaluate getResourceAsStream: the resource name has an empty, '.', '..', or backslash segment: " + name);
		}

		// Loaders delegate to the JDK first, which provides the class files of its modules.
		byte[] jdkClass = jdkClassFile(name);
		if (jdkClass != null)
			return stream(name, jdkClass);

		for (WorkspaceResource resource : evaluator.getWorkspace().getAllResources(false)) {
			FileInfo file = resource.getFileBundle().get(name);
			if (file != null)
				return stream(name, file.getRawContent());
		}
		return ModelResult.yielded(nullStream());
	}

	/**
	 * @param name
	 * 		Resource name, absolute and without a leading {@code /}.
	 *
	 * @return Class file of the runtime JDK, or {@code null} when the name is not a class file of a JDK module.
	 */
	@Nullable
	static byte[] jdkClassFile(@Nonnull String name) {
		if (!name.endsWith(".class") || jdkModule(name) == null)
			return null;
		return RuntimeWorkspaceResource.getRuntimeClass(name.substring(0, name.length() - ".class".length()));
	}

	/**
	 * @param name
	 * 		Resource name.
	 * @param content
	 * 		Resource content.
	 *
	 * @return Stream of the content, or a failure when the content is too large for the evaluator.
	 */
	@Nonnull
	static ModelResult stream(@Nonnull String name, @Nonnull byte[] content) {
		if (content.length > MAX_RESOURCE_BYTES)
			return ModelResult.failed("Cannot copy resource " + name + ": it is larger than the evaluator's limit of " + MAX_RESOURCE_BYTES + " bytes");
		return ModelResult.yielded(new InstancedObjectValue<>(new ByteArrayInputStream(content)));
	}

	/**
	 * @param name
	 * 		Internal class name, or resource name.
	 *
	 * @return Module of the JDK that owns the package of the name, or {@code null} when no JDK module does.
	 */
	@Nullable
	static Module jdkModule(@Nonnull String name) {
		int slash = name.lastIndexOf('/');
		if (slash < 0)
			return null;
		return JdkPackages.MODULES.get(name.substring(0, slash));
	}

	@Nonnull
	private static ObjectValue nullStream() {
		return ObjectValue.object(INPUT_STREAM_TYPE, Nullness.NULL);
	}

	/**
	 * Packages of the runtime's system modules.
	 */
	private static final class JdkPackages {
		private static final Map<String, Module> MODULES = new HashMap<>();

		static {
			for (ModuleReference reference : ModuleFinder.ofSystem().findAll()) {
				ModuleDescriptor descriptor = reference.descriptor();

				// Modules not resolved in the boot layer have no loader to report.
				Module module = ModuleLayer.boot().findModule(descriptor.name()).orElse(null);
				if (module == null)
					continue;
				for (String packageName : descriptor.packages())
					MODULES.put(packageName.replace('.', '/'), module);
			}
		}
	}

	/**
	 * Value of the application class loader.
	 */
	private static final class AppClassLoaderValue implements ObjectValue {
		private static final Type TYPE = Type.getObjectType(CLASS_LOADER);

		@Override
		public boolean hasKnownValue() {
			return false;
		}

		@Nonnull
		@Override
		public Type type() {
			return TYPE;
		}

		@Nonnull
		@Override
		public Nullness nullness() {
			return Nullness.NOT_NULL;
		}

		@Nonnull
		@Override
		public ReValue mergeWith(@Nonnull ReValue other) throws IllegalValueException {
			if (other == UninitializedValue.UNINITIALIZED_VALUE || other == this)
				return other;
			if (other instanceof ObjectValue otherObject)
				return ObjectValue.object(TYPE, nullness().mergeWith(otherObject.nullness()));
			throw new IllegalValueException("Cannot merge with: " + other);
		}

		@Override
		public String toString() {
			return "AppClassLoader";
		}
	}
}
