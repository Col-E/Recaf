package software.coley.recaf.services.deobfuscation;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import me.darknet.assembler.backend.jvm.printer.JvmPrinterUtil;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InnerClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.RecordComponentNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import software.coley.recaf.info.JvmClassInfo;
import software.coley.recaf.services.inheritance.InheritanceGraph;
import software.coley.recaf.services.transform.JvmTransformerContext;
import software.coley.recaf.test.TestClassUtils;
import software.coley.recaf.util.ClassMethodPair;
import software.coley.recaf.util.analysis.Nullness;
import software.coley.recaf.util.analysis.ReFrame;
import software.coley.recaf.util.analysis.ReInterpreter;
import software.coley.recaf.util.analysis.eval.EvaluationFailureResult;
import software.coley.recaf.util.analysis.eval.EvaluationListener;
import software.coley.recaf.util.analysis.eval.EvaluationResult;
import software.coley.recaf.util.analysis.eval.EvaluationThrowsResult;
import software.coley.recaf.util.analysis.eval.EvaluationYieldResult;
import software.coley.recaf.util.analysis.eval.Evaluator;
import software.coley.recaf.util.analysis.eval.FieldCache;
import software.coley.recaf.util.analysis.eval.FieldCacheManager;
import software.coley.recaf.util.analysis.eval.InstancedObjectValue;
import software.coley.recaf.util.analysis.lookup.InvokeVirtualLookup;
import software.coley.recaf.util.analysis.value.ArrayValue;
import software.coley.recaf.util.analysis.value.DoubleValue;
import software.coley.recaf.util.analysis.value.FloatValue;
import software.coley.recaf.util.analysis.value.IntValue;
import software.coley.recaf.util.analysis.value.LongValue;
import software.coley.recaf.util.analysis.value.ObjectValue;
import software.coley.recaf.util.analysis.value.ReValue;
import software.coley.recaf.util.analysis.value.StringValue;
import software.coley.recaf.util.analysis.value.ThrowableValue;
import software.coley.recaf.util.analysis.value.UninitializedValue;
import software.coley.recaf.util.analysis.value.Values;
import software.coley.recaf.util.analysis.value.impl.ArrayValueImpl;
import software.coley.recaf.util.analysis.value.impl.ClassLiteralValueImpl;
import software.coley.recaf.workspace.model.Workspace;
import software.coley.recaf.workspace.model.bundle.BasicJvmClassBundle;
import software.coley.recaf.workspace.model.resource.RuntimeWorkspaceResource;
import software.coley.recaf.workspace.model.resource.WorkspaceResource;
import software.coley.recaf.workspace.model.resource.WorkspaceResourceBuilder;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for {@link Evaluator}.
 */
public class EvaluatorTest extends TransformerTestBase {
	private static final String LOADER_RUNNER = "a/b/LoaderRunner";

	@Test
	void testSimpleCharArrayToString() {
		String src = """
				.method static decrypt (I)Ljava/lang/String; {
				    parameters: { length },
				    code: {
				    A:
				        iload length
				        newarray char
				        astore chars
				    B:
				        iconst_0
				        istore i
				    C:
				        iload i
				        iload length
				        if_icmpge F
				    D:
				        line 7
				        aload chars
				        iload i
				        bipush 97 // 'a'
				        iload i
				        iadd
				        i2c
				        castore
				    E:
				        iinc i 1
				        goto C
				    F:
				        aload chars
				        invokestatic java/lang/String.valueOf ([C)Ljava/lang/String;
				        areturn
				    G:
				    }
				}
				""";
		ReValue retVal = evaluate(src, "decrypt", "(I)Ljava/lang/String;", null,
				List.of(IntValue.of(26)));
		assertStringValue("abcdefghijklmnopqrstuvwxyz", retVal);
	}

	@Test
	void testStringNumberParsing() {
		String compiled = compile("""
				static byte parseByte(String value) { return Byte.parseByte(value); }
				static short parseShort(String value) { return Short.parseShort(value); }
				static int parseInt(String value) { return Integer.parseInt(value); }
				static long parseLong(String value) { return Long.parseLong(value); }
				static float parseFloat(String value) { return Float.parseFloat(value); }
				static double parseDouble(String value) { return Double.parseDouble(value); }
				""");
		Workspace evaluationWorkspace = TestClassUtils.fromBundle(TestClassUtils.fromClasses(get(CLASS_NAME)));
		InheritanceGraph graph = new InheritanceGraph(evaluationWorkspace);

		// All the number types should be able to parse input string representations of their content.
		assertIntValue(-12, evaluate(compiled, "parseByte", "(Ljava/lang/String;)B", null, List.of(ObjectValue.string("-12"))));
		assertIntValue(123, evaluate(compiled, "parseShort", "(Ljava/lang/String;)S", null, List.of(ObjectValue.string("123"))));
		assertIntValue(1234, evaluate(compiled, "parseInt", "(Ljava/lang/String;)I", null, List.of(ObjectValue.string("1234"))));
		assertLongValue(123456789012L, evaluate(compiled, "parseLong", "(Ljava/lang/String;)J", null, List.of(ObjectValue.string("123456789012"))));
		assertFloatValue(1.25f, evaluate(compiled, "parseFloat", "(Ljava/lang/String;)F", null, List.of(ObjectValue.string("1.25"))));
		assertDoubleValue(12.5, evaluate(compiled, "parseDouble", "(Ljava/lang/String;)D", null, List.of(ObjectValue.string("12.5"))));
	}

	@Test
	void testObjectsRequireNonNull() {
		String compiled = compile("""
				static String require(String value) { return java.util.Objects.requireNonNull(value); }
				static String requireWithMessage(String value) { return java.util.Objects.requireNonNull(value, "value"); }
				static String requireElse(String value, String fallback) { return java.util.Objects.requireNonNullElse(value, fallback); }
				static String requireElseGet(String value, java.util.function.Supplier<String> supplier) {
				    return java.util.Objects.requireNonNullElseGet(value, supplier);
				}
				""");
		Workspace evaluationWorkspace = TestClassUtils.fromBundle(TestClassUtils.fromClasses(get(CLASS_NAME)));
		InheritanceGraph graph = new InheritanceGraph(evaluationWorkspace);

		// Passing in a non-null value should return the same value.
		assertStringValue("value", evaluate(compiled, "require", "(Ljava/lang/String;)Ljava/lang/String;", null, List.of(ObjectValue.string("value"))));
		assertStringValue("value", evaluate(compiled, "requireWithMessage", "(Ljava/lang/String;)Ljava/lang/String;", null, List.of(ObjectValue.string("value"))));

		// Passing in a null value should throw a NullPointerException.
		EvaluationResult nullResult = evaluateResult(compiled, "require", "(Ljava/lang/String;)Ljava/lang/String;", null, List.of(ObjectValue.VAL_OBJECT_NULL));
		ThrowableValue nullException = assertInstanceOf(ThrowableValue.class, assertInstanceOf(EvaluationThrowsResult.class, nullResult).exception());
		assertEquals("java/lang/NullPointerException", nullException.type().getInternalName());

		// Passing in a null value with a message should throw a NullPointerException with the message.
		EvaluationResult nullMessageResult = evaluateResult(compiled, "requireWithMessage", "(Ljava/lang/String;)Ljava/lang/String;", null, List.of(ObjectValue.VAL_OBJECT_NULL));
		ThrowableValue nullMessageException = assertInstanceOf(ThrowableValue.class, assertInstanceOf(EvaluationThrowsResult.class, nullMessageResult).exception());
		assertEquals("java/lang/NullPointerException", nullMessageException.type().getInternalName());
		assertEquals("value", nullMessageException.getBackingException().getMessage());

		// Non-null values win over the fallback for both overloads.
		Supplier<String> supplier = () -> "fallback";
		InstancedObjectValue<Supplier<String>> supplierValue = new InstancedObjectValue<>(supplier);
		assertStringValue("value", evaluate(compiled, "requireElse", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", null, List.of(ObjectValue.string("value"), ObjectValue.string("fallback"))));
		assertStringValue("value", evaluate(compiled, "requireElseGet", "(Ljava/lang/String;Ljava/util/function/Supplier;)Ljava/lang/String;", null, List.of(ObjectValue.string("value"), supplierValue)));

		// Null values use the fallback or invoke the supplied fallback factory.
		assertStringValue("fallback", evaluate(compiled, "requireElse", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", null, List.of(ObjectValue.VAL_OBJECT_NULL, ObjectValue.string("fallback"))));
		assertStringValue("fallback", evaluate(compiled, "requireElseGet", "(Ljava/lang/String;Ljava/util/function/Supplier;)Ljava/lang/String;", null, List.of(ObjectValue.VAL_OBJECT_NULL, supplierValue)));

		// A null fallback fails with the same null-pointer semantics as requireNonNull.
		EvaluationResult nullFallbackResult = evaluateResult(compiled, "requireElse", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", null, List.of(ObjectValue.VAL_OBJECT_NULL, ObjectValue.VAL_OBJECT_NULL));
		ThrowableValue nullFallbackException = assertInstanceOf(ThrowableValue.class, assertInstanceOf(EvaluationThrowsResult.class, nullFallbackResult).exception());
		assertEquals("java/lang/NullPointerException", nullFallbackException.type().getInternalName());
	}

	@Test
	void testBoxedNumberToPrimitive() {
		String compiled = compile("""
				static int numberValue(Number value) { return value.intValue(); }
				static String numberMappings(Number value) {
				    return value.byteValue() + ":" + value.shortValue() + ":" + value.intValue()
				            + ":" + value.longValue() + ":" + value.floatValue() + ":" + value.doubleValue();
				}
				static String boxedByte(Byte value) {
				    return value.byteValue() + ":" + value.shortValue() + ":" + value.intValue()
				            + ":" + value.longValue() + ":" + value.floatValue() + ":" + value.doubleValue();
				}
				static String boxedShort(Short value) {
				    return value.byteValue() + ":" + value.shortValue() + ":" + value.intValue()
				            + ":" + value.longValue() + ":" + value.floatValue() + ":" + value.doubleValue();
				}
				static String boxedInteger(Integer value) {
				    return value.byteValue() + ":" + value.shortValue() + ":" + value.intValue()
				            + ":" + value.longValue() + ":" + value.floatValue() + ":" + value.doubleValue();
				}
				static String boxedLong(Long value) {
				    return value.byteValue() + ":" + value.shortValue() + ":" + value.intValue()
				            + ":" + value.longValue() + ":" + value.floatValue() + ":" + value.doubleValue();
				}
				static String boxedFloat(Float value) {
				    return value.byteValue() + ":" + value.shortValue() + ":" + value.intValue()
				            + ":" + value.longValue() + ":" + value.floatValue() + ":" + value.doubleValue();
				}
				static String boxedDouble(Double value) {
				    return value.byteValue() + ":" + value.shortValue() + ":" + value.intValue()
				            + ":" + value.longValue() + ":" + value.floatValue() + ":" + value.doubleValue();
				}
				""");

		// All of the boxed number types should be able to be converted to their primitive values.
		String expected = "7:7:7:7:7.0:7.0";
		assertStringValue(expected, evaluate(compiled, "numberMappings", "(Ljava/lang/Number;)Ljava/lang/String;", null, List.of(new InstancedObjectValue<>(Integer.valueOf(7)))));
		assertStringValue(expected, evaluate(compiled, "boxedByte", "(Ljava/lang/Byte;)Ljava/lang/String;", null, List.of(new InstancedObjectValue<>(Byte.valueOf((byte) 7)))));
		assertStringValue(expected, evaluate(compiled, "boxedShort", "(Ljava/lang/Short;)Ljava/lang/String;", null, List.of(new InstancedObjectValue<>(Short.valueOf((short) 7)))));
		assertStringValue(expected, evaluate(compiled, "boxedInteger", "(Ljava/lang/Integer;)Ljava/lang/String;", null, List.of(new InstancedObjectValue<>(Integer.valueOf(7)))));
		assertStringValue(expected, evaluate(compiled, "boxedLong", "(Ljava/lang/Long;)Ljava/lang/String;", null, List.of(new InstancedObjectValue<>(Long.valueOf(7)))));
		assertStringValue(expected, evaluate(compiled, "boxedFloat", "(Ljava/lang/Float;)Ljava/lang/String;", null, List.of(new InstancedObjectValue<>(Float.valueOf(7)))));
		assertStringValue(expected, evaluate(compiled, "boxedDouble", "(Ljava/lang/Double;)Ljava/lang/String;", null, List.of(new InstancedObjectValue<>(Double.valueOf(7)))));
	}

	@Test
	void testHostBackedArrayOperations() {
		String compiled = compile("""
				static int parameterLength(int[] values) { return values.length; }
				static int hostLength(int[] values) { return values.length; }
				static int hostIntLoad(int[] values) { return values[1]; }
				static int hostBooleanLoad(boolean[] values) { return values[0] ? 1 : 0; }
				static int hostIntStore(int[] values) {
				    values[1] = 7;
				    return values[1];
				}
				static String hostObjectLoad(String[] values) { return values[1]; }
				static String hostObjectStore(String[] values) {
				    values[0] = "changed";
				    return values[0];
				}
				static int hostArrayInstanceOf(String[] values) {
				    Object value = values;
				    return value instanceof Object[] ? 1 : 0;
				}
				static int hostPrimitiveArrayInstanceOf(int[] values) {
				    Object value = values;
				    return value instanceof Object[] ? 1 : 0;
				}
				static int hostGoodArrayCast(String[] values) {
				    Object value = values;
				    Object[] cast = (Object[]) value;
				    return cast.length;
				}
				static int hostBadArrayCast(int[] values) {
				    try {
				        Object value = values;
				        Object[] cast = (Object[]) value;
				        return cast.length;
				    } catch (ClassCastException ex) {
				        return 10;
				    }
				}
				static int hostCaughtLoad(int[] values) {
				    try { return values[values.length]; }
				    catch (ArrayIndexOutOfBoundsException ex) { return 7; }
				}
				static int hostCaughtStore(int[] values) {
				    try { values[values.length] = 7; }
				    catch (ArrayIndexOutOfBoundsException ex) { return 8; }
				    return 0;
				}
				static int hostCaughtReferenceStore(String[] values) {
				    try {
				        Object[] widened = values;
				        widened[0] = Integer.valueOf(1);
				    } catch (ArrayStoreException ex) {
				        return 9;
				    }
				    return 0;
				}
				static String hostBuilder(char[] values) {
				    return new StringBuilder().append(values).toString();
				}
				static int hostArraycopy(int[] source, int[] destination) {
				    System.arraycopy(source, 0, destination, 0, 2);
				    return destination[1];
				}
				""");

		// There are a number of cases in our evaluator where we can get an instanced array value, rather than use the ArrayValue type.
		// This is a shotgun test covering a number of those cases to ensure the evaluator can properly handle the arrays even if
		// represented as an instanced object value.
		ReValue unmappedBooleanArray = new InstancedObjectValue<>(new boolean[]{true}).unmap();
		ReValue unknownLength = evaluate(compiled, "parameterLength", "([I)I", null, List.of(new InstancedObjectValue<>(Type.getType("[I"))));
		assertTrue(assertInstanceOf(IntValue.class, unknownLength).value().isEmpty());
		assertTrue(unmappedBooleanArray.hasKnownValue());
		assertIntValue(2, evaluate(compiled, "hostLength", "([I)I", null, List.of(new InstancedObjectValue<>(new int[]{10, 20}))));
		assertIntValue(20, evaluate(compiled, "hostIntLoad", "([I)I", null, List.of(new InstancedObjectValue<>(new int[]{10, 20}))));
		assertIntValue(1, evaluate(compiled, "hostBooleanLoad", "([Z)I", null, List.of(new InstancedObjectValue<>(new boolean[]{true}))));
		assertIntValue(1, ((ArrayValue) unmappedBooleanArray).getValue(0));
		assertIntValue(7, evaluate(compiled, "hostIntStore", "([I)I", null, List.of(new InstancedObjectValue<>(new int[]{10, 20}))));
		assertStringValue("right", evaluate(compiled, "hostObjectLoad", "([Ljava/lang/String;)Ljava/lang/String;", null, List.of(new InstancedObjectValue<>(new String[]{"left", "right"}))));
		assertStringValue("changed", evaluate(compiled, "hostObjectStore", "([Ljava/lang/String;)Ljava/lang/String;", null, List.of(new InstancedObjectValue<>(new String[]{"left", "right"}))));
		assertIntValue(1, evaluate(compiled, "hostArrayInstanceOf", "([Ljava/lang/String;)I", null, List.of(new InstancedObjectValue<>(new String[]{"left", "right"}))));
		assertIntValue(0, evaluate(compiled, "hostPrimitiveArrayInstanceOf", "([I)I", null, List.of(new InstancedObjectValue<>(new int[]{10, 20}))));
		assertIntValue(2, evaluate(compiled, "hostGoodArrayCast", "([Ljava/lang/String;)I", null, List.of(new InstancedObjectValue<>(new String[]{"left", "right"}))));
		assertIntValue(10, evaluate(compiled, "hostBadArrayCast", "([I)I", null, List.of(new InstancedObjectValue<>(new int[]{10, 20}))));
		assertIntValue(7, evaluate(compiled, "hostCaughtLoad", "([I)I", null, List.of(new InstancedObjectValue<>(new int[]{10, 20}))));
		assertIntValue(8, evaluate(compiled, "hostCaughtStore", "([I)I", null, List.of(new InstancedObjectValue<>(new int[]{10, 20}))));
		assertIntValue(9, evaluate(compiled, "hostCaughtReferenceStore", "([Ljava/lang/String;)I", null, List.of(new InstancedObjectValue<>(new String[]{"left", "right"}))));
		assertStringValue("ab", evaluate(compiled, "hostBuilder", "([C)Ljava/lang/String;", null, List.of(new InstancedObjectValue<>(new char[]{'a', 'b'}))));
		assertIntValue(20, evaluate(compiled, "hostArraycopy", "([I[I)I", null, List.of(new InstancedObjectValue<>(new int[]{10, 20}), new InstancedObjectValue<>(new int[]{0, 0}))));
	}

	@Test
	void testTrackedArrayContainmentHints() {
		// Array of Object[] with String values, no nested arrays.
		Type objectArrayType = Type.getType("[Ljava/lang/Object;");
		ArrayValue objectArrayValue = new ArrayValueImpl(objectArrayType, Nullness.NOT_NULL, 2, index -> ObjectValue.string("value-" + index));
		assertFalse(objectArrayValue.containsTrackedSubArray());

		// Array of Object[] with nested int[] arrays, should be tracked.
		ArrayValue nestedObjects = new ArrayValueImpl(objectArrayType, Nullness.NOT_NULL, 1, index -> ArrayValue.of(Type.getType("[I"), Nullness.NOT_NULL, 1));
		assertTrue(nestedObjects.containsTrackedSubArray());

		// Array of Object[] with unknown values, should not be tracked. Values aren't tracked.
		ArrayValue unknownObjects = ArrayValue.of(objectArrayType, Nullness.UNKNOWN);
		assertFalse(unknownObjects.containsTrackedSubArray());

		// Array of String[] with unknown values, should not be tracked. Values aren't tracked.
		ArrayValue strings = ArrayValue.of(Type.getType("[Ljava/lang/String;"), Nullness.UNKNOWN);
		assertFalse(strings.containsTrackedSubArray());

		// Array of Object[] with a nested int[] array. Both the object + int arrays have value tracking, so the outer array should indicate it contains a tracked sub-array.
		ArrayValue nestedArray = ArrayValue.of(Type.getType("[I"), Nullness.NOT_NULL, 1);
		ArrayValue nestedReplacement = nestedArray.setValue(0, IntValue.VAL_1);
		ArrayValue outer = new ArrayValueImpl(objectArrayType, Nullness.NOT_NULL, 1, index -> nestedArray);
		ArrayValue updatedOuter = outer.updatedCopyIfContained(nestedArray, nestedReplacement);
		assertNotSame(outer, updatedOuter);
		assertTrue(outer.containsTrackedSubArray());
		assertSame(nestedReplacement, updatedOuter.getValue(0));
		assertSame(objectArrayValue, objectArrayValue.updatedCopyIfContained(nestedArray, nestedReplacement));
	}

	@Test
	void testXorString() {
		String src = """
				.method static decrypt (Ljava/lang/String;I)Ljava/lang/String; {
				    parameters: { input, xor },
				    code: {
				    A:
				        aload input
				        invokevirtual java/lang/String.length ()I
				        istore length
				    B:
				        iload length
				        newarray char
				        astore chars
				    C:
				        iconst_0
				        istore i
				    D:
				        iload i
				        iload length
				        if_icmpge G
				    E:
				        aload chars
				        iload i
				        aload input
				        iload i
				        invokevirtual java/lang/String.charAt (I)C
				        iload xor
				        ixor
				        i2c
				        castore
				    F:
				        iinc i 1
				        goto D
				    G:
				        aload chars
				        invokestatic java/lang/String.valueOf ([C)Ljava/lang/String;
				        areturn
				    H:
				    }
				}
				""";
		ReValue retVal = evaluate(src, "decrypt", "(Ljava/lang/String;I)Ljava/lang/String;", null,
				List.of(ObjectValue.string("㘯㘂㘋㘋㘈㙇㘐㘈㘕㘋㘃"), IntValue.of(0b11011001100111)));
		assertStringValue("Hello world", retVal);
	}

	@Test
	void testUtf8String() {
		String src = """
				.method static decode ()Ljava/lang/String; {
				    code: {
				    A:
				        new java/lang/String
				        dup
				        iconst_2
				        newarray byte
				        dup
				        iconst_0
				        bipush 72
				        bastore
				        dup
				        iconst_1
				        bipush 105
				        bastore
				        getstatic java/nio/charset/StandardCharsets.UTF_8 Ljava/nio/charset/Charset;
				        invokespecial java/lang/String.<init> ([BLjava/nio/charset/Charset;)V
				        areturn
				    B:
				    }
				}
				""";
		assertStringValue("Hi", evaluate(src, "decode", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testSystemArraycopy() {
		String compiled = compile("""
				static String copy() {
				    int[] source = {1, 2, 3, 4};
				    int[] destination = {9, 9, 9, 9};
				    System.arraycopy(source, 1, destination, 0, 3);
				    return destination[0] + ":" + destination[1] + ":" + destination[2] + ":" + destination[3];
				}
				static String overlap() {
				    int[] values = {1, 2, 3, 4, 5};
				    System.arraycopy(values, 0, values, 1, 4);
				    return values[0] + ":" + values[1] + ":" + values[2] + ":" + values[3] + ":" + values[4];
				}
				static int nullSource() {
				    int[] source = null;
				    int[] destination = new int[1];
				    System.arraycopy(source, 0, destination, 0, 1);
				    return 0;
				}
				static int outOfBounds() {
				    int[] source = {1};
				    int[] destination = new int[1];
				    System.arraycopy(source, 1, destination, 0, 1);
				    return 0;
				}
				static int primitiveMismatch() {
				    int[] source = {1};
				    long[] destination = {0};
				    System.arraycopy(source, 0, destination, 0, 1);
				    return 0;
				}
				static int referenceMismatch() {
				    Object[] source = {Integer.valueOf(1)};
				    String[] destination = new String[1];
				    System.arraycopy(source, 0, destination, 0, 1);
				    return 0;
				}
				static int caught() {
				    try {
				        int[] source = {1};
				        int[] destination = new int[1];
				        System.arraycopy(source, 1, destination, 0, 1);
				    } catch (ArrayIndexOutOfBoundsException ex) {
				        return 7;
				    }
				    return 0;
				}
				""");

		// Validate ordinary and overlapping copies through the evaluator only.
		assertStringValue("2:3:4:9", evaluate(compiled, "copy", "()Ljava/lang/String;", null, List.of()));
		assertStringValue("1:1:2:3:4", evaluate(compiled, "overlap", "()Ljava/lang/String;", null, List.of()));

		// Validate deterministic JVM faults are routed through the evaluator's exception model.
		assertEvaluationThrows(compiled, "nullSource", "()I", "java/lang/NullPointerException");
		assertEvaluationThrows(compiled, "outOfBounds", "()I", "java/lang/ArrayIndexOutOfBoundsException");
		assertEvaluationThrows(compiled, "primitiveMismatch", "()I", "java/lang/ArrayStoreException");
		assertEvaluationThrows(compiled, "referenceMismatch", "()I", "java/lang/ArrayStoreException");
		assertIntValue(7, evaluate(compiled, "caught", "()I", null, List.of()));
	}

	@Test
	void testStringBuilder() {
		String compiled = compile("""
				static String make() { return new StringBuilder().append('T').append("est").toString(); }
				static String makeTwo() { return make().repeat(2); }
				""");
		ReValue retVal = evaluate(compiled, "makeTwo", "()Ljava/lang/String;", null, List.of());
		assertStringValue("TestTest", retVal);
	}

	@Test
	void testStringMakeConcatWithConstants() {
		// Basic concat uses 'makeConcatWithConstants'
		String compiled = compile("""
				static String concat(String left, String right) { return left + " " + right; }
				""");
		assertStringValue("Hello World", evaluate(compiled, "concat",
				"(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", null,
				List.of(ObjectValue.string("Hello"), ObjectValue.string("World"))));
	}

	@Test
	void testStringConcatWithoutConstants() {
		// Cannot figure out a java source form for 'makeConcat' so we have to assemble it manually.
		String assembly = """
				.super java/lang/Object
				.class public super Example {
					.method static concat (Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String; {
					    parameters: { left, right },
					    code: {
					    A:
					        aload left
					        aload right
					        invokedynamic makeConcat (Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String; { invokestatic, java/lang/invoke/StringConcatFactory.makeConcat, (Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;[Ljava/lang/Object;)Ljava/lang/invoke/CallSite; } {}
					        areturn
					    B:
					    }
					}
				}
				""";
		assertStringValue("HelloWorld", evaluate(assembly, "concat",
				"(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", null,
				List.of(ObjectValue.string("Hello"), ObjectValue.string("World"))));
	}

	@Test
	void testEvaluationCallback() {
		// Compile a simple method that calls a helper method and multiplies the result.
		compile("""
				static int helper(int value) { return value * 3; }
				static int run() { return helper(2) * 4; }
				""");
		Evaluator evaluator = createEvaluator();

		// Sets for tracking which methods and classes were observed during evaluation (ordered, de-duplicating)
		Set<String> observedMethods = new LinkedHashSet<>();
		Set<String> observedClasses = new LinkedHashSet<>();
		Map<String, Integer> postImulValues = new HashMap<>();

		// Add a listener to the evaluator that tracks which methods and classes are observed, and captures the result of the IMUL instruction.
		EvaluationListener listener = (classNode, methodNode, instruction, frame) -> {
			// Class/method should be non-null given we are evaluating a method, not a block.
			assertNotNull(classNode);
			assertNotNull(methodNode);
			observedClasses.add(classNode.name);
			observedMethods.add(methodNode.name);

			// Capture the result of the IMUL instruction for later validation.
			if (instruction.getOpcode() == Opcodes.IMUL) {
				IntValue value = assertInstanceOf(IntValue.class, frame.getStackTop().orElseThrow());
				postImulValues.put(methodNode.name, value.value().orElseThrow());
			}
		};
		evaluator.addListener(listener);

		// Eval the method and validate the result, observed classes/methods, and the post-IMUL values.
		EvaluationResult result = evaluator.evaluate(CLASS_NAME, "run", "()I", null, List.of());
		EvaluationYieldResult yielded = assertInstanceOf(EvaluationYieldResult.class, result);
		assertIntValue(24, yielded.value());
		assertEquals(Set.of(CLASS_NAME), observedClasses);
		assertEquals(Set.of("helper", "run"), observedMethods);
		assertEquals(6, postImulValues.get("helper"));
		assertEquals(24, postImulValues.get("run"));
	}

	@Test
	void testRecursiveEvalLimitsCallDepth() {
		compile("""
				static int recurse() { return recurse(); }
				static int deep(int value) { return deep(value + 1); }
				""");

		// Make an evaluator that only allows a single instruction to be executed.
		int[] executedInstructions = {0};
		Evaluator stepLimitedEvaluator = createEvaluator(1);
		stepLimitedEvaluator.addListener((classNode, methodNode, instruction, frame) -> executedInstructions[0]++);

		// Evaluate the 'recurse' method which is an infinite recursion.
		// The evaluator should fail due to the instruction limit.
		EvaluationResult stepLimited = stepLimitedEvaluator.evaluate(CLASS_NAME, "recurse", "()I", null, List.of());
		assertInstanceOf(EvaluationFailureResult.class, stepLimited);
		assertTrue(executedInstructions[0] <= 1, "Nested recursion must not exceed the shared one-instruction budget");

		// A more generous evaluator that allows a large number of instructions should be able to evaluate
		// the 'deep' method which is also an infinite recursion to a configured depth limit.
		Evaluator depthLimitedEvaluator = createEvaluator(10_000);
		List<Integer> observedDepths = new ArrayList<>();
		depthLimitedEvaluator.addListener(new EvaluationListener() {
			@Override
			public void onInstruction(@Nullable ClassNode classNode,
			                          @Nullable MethodNode methodNode,
			                          @Nonnull AbstractInsnNode instruction,
			                          @Nonnull ReFrame frame) {
				// Method-entry depth is observed below.
			}

			@Override
			public void onMethodEnter(@Nonnull ClassNode classNode, @Nonnull MethodNode methodNode,
			                          @Nonnull ReFrame frame, @Nonnull List<ClassMethodPair> stack) {
				observedDepths.add(stack.size());
			}
		});
		depthLimitedEvaluator.evaluate(CLASS_NAME, "deep", "(I)I", null, List.of(IntValue.of(0)));
		assertEquals(64, observedDepths.size());
		assertEquals(64, observedDepths.getLast());
	}

	@Test
	void testEvaluationCallbackEnterExit() {
		// Compile a method that re-enters the same method until the base case returns.
		compile("""
				static int countdown(int value) {
				    if (value == 0) return 1;
				    return countdown(value - 1) + 1;
				}
				""");
		Evaluator evaluator = createEvaluator();
		List<List<String>> entries = new ArrayList<>();
		List<List<String>> returns = new ArrayList<>();
		EvaluationListener listener = new EvaluationListener() {
			@Override
			public void onInstruction(@Nullable ClassNode classNode,
			                          @Nullable MethodNode methodNode,
			                          @Nonnull AbstractInsnNode instruction,
			                          @Nonnull ReFrame frame) {
				// no-op
			}

			@Override
			public void onMethodEnter(@Nonnull ClassNode classNode, @Nonnull MethodNode methodNode,
			                          @Nonnull ReFrame frame, @Nonnull List<ClassMethodPair> stack) {
				entries.add(stackMethodNames(stack));
			}

			@Override
			public void onMethodReturn(@Nonnull ClassNode classNode, @Nonnull MethodNode methodNode,
			                           @Nonnull ReFrame frame, @Nonnull ReValue value,
			                           @Nonnull List<ClassMethodPair> stack) {
				returns.add(stackMethodNames(stack));
			}
		};
		evaluator.addListener(listener);

		// Evaluate enough recursive calls to prove repeated method invocations can be observed through the listener.
		EvaluationResult result = evaluator.evaluate(CLASS_NAME, "countdown", "(I)I", null, List.of(IntValue.of(3)));
		EvaluationYieldResult yielded = assertInstanceOf(EvaluationYieldResult.class, result);
		assertIntValue(4, yielded.value());
		assertEquals(List.of(
				List.of("countdown"),
				List.of("countdown", "countdown"),
				List.of("countdown", "countdown", "countdown"),
				List.of("countdown", "countdown", "countdown", "countdown")), entries);
		assertEquals(List.of(
				List.of("countdown", "countdown", "countdown", "countdown"),
				List.of("countdown", "countdown", "countdown"),
				List.of("countdown", "countdown"),
				List.of("countdown")), returns);
	}

	@Test
	void testEvaluationCallbackThrowing() {
		// Compile a method that re-enters the same method until the base case throws an exception.
		compile("""
				static int countdown(int value) {
				    if (value == 0) throw new RuntimeException("The end");
				    return countdown(value - 1) + 1;
				}
				""");
		Evaluator evaluator = createEvaluator();
		List<String> thrown = new ArrayList<>();
		EvaluationListener listener = new EvaluationListener() {
			private final Map<ReFrame, AbstractInsnNode> lastInstruction = new IdentityHashMap<>();

			@Override
			public void onInstruction(@Nullable ClassNode classNode,
			                          @Nullable MethodNode methodNode,
			                          @Nonnull AbstractInsnNode instruction,
			                          @Nonnull ReFrame frame) {
				lastInstruction.put(frame, instruction);
			}

			@Override
			public void onMethodThrow(@Nonnull ClassNode classNode,
			                          @Nonnull MethodNode methodNode,
			                          @Nonnull ReFrame frame,
			                          @Nonnull ReValue exception,
			                          @Nonnull List<ClassMethodPair> stack) {
				AbstractInsnNode throwingInsn = lastInstruction.get(frame).getNext();
				thrown.add(String.join(":", stackMethodNames(stack)) + ":" + JvmPrinterUtil.toString(throwingInsn) + ":" + exception);
			}
		};
		evaluator.addListener(listener);

		// Evaluate the method, and validate we observe throwing through the listener.
		// - The exception propagates up the call stack, so we should see the throw event for each method invocation.
		EvaluationResult result = evaluator.evaluate(CLASS_NAME, "countdown", "(I)I", null, List.of(IntValue.of(3)));
		if (result instanceof EvaluationThrowsResult(ReValue exception)) {
			assertEquals("java/lang/RuntimeException", exception.type().getInternalName());
			assertEquals(List.of(
					"countdown:countdown:countdown:countdown:athrow:java/lang/RuntimeException",
					"countdown:countdown:countdown:invokestatic Example.countdown (I)I:java/lang/RuntimeException",
					"countdown:countdown:invokestatic Example.countdown (I)I:java/lang/RuntimeException",
					"countdown:invokestatic Example.countdown (I)I:java/lang/RuntimeException"
			), thrown);
		} else {
			fail("Expected evaluation to throw RuntimeException, got: " + result);
		}
	}

	@Test
	void testFrameInitializationForLocalThis() {
		String compiled = compile("""
				String instanceStr() { return "instance"; }
				Example receiver() { return this; }
				String run() { return receiver().instanceStr(); }
				""");
		ObjectValue instance = ObjectValue.VAL_OBJECT;
		List<ReValue> arguments = List.of(IntValue.of(4), LongValue.of(5), IntValue.of(6));

		// Validate a method that returns 'this' is the same instance we pass to the evaluator as the class instance.
		ReValue receiver = evaluate(compiled, "receiver", "()L" + CLASS_NAME + ";", instance, List.of());
		assertSame(instance, receiver);

		// Validate that calling an instance method without a class instance fails.
		EvaluationResult failure = evaluateResult(compiled, "receiver", "()L" + CLASS_NAME + ";", null, List.of());
		if (failure instanceof EvaluationFailureResult result)
			assertEquals("Instance method requires a class instance", result.reason());
		else
			fail("Expected instance evaluation failure, got: " + failure);

		// Validate that the instance method can be called and returns the expected value.
		ReValue runResult = evaluate(compiled, "run", "()Ljava/lang/String;", instance, List.of());
		assertStringValue("instance", runResult);
	}

	@Test
	void testFrameInitializationForWideParams() {
		String compiled = compile("""
				static int staticWide(int first, long wide, int last) { return first + last; }
				int instanceWide(int first, long wide, int last) { return first + last; }
				""");
		ObjectValue instance = ObjectValue.VAL_OBJECT;
		List<ReValue> arguments = List.of(IntValue.of(4), LongValue.of(5), IntValue.of(6));

		// Validate that the wide arguments are properly handled and the correct result is returned.
		assertIntValue(10, evaluate(compiled, "staticWide", "(IJI)I", null, arguments));
		assertIntValue(10, evaluate(compiled, "instanceWide", "(IJI)I", instance, arguments));
	}

	@Test
	void testRandom() {
		String compiled = compile("""
				static int notSoRandom() { return new Random(1234).nextInt(1000); }
				""", Random.class);
		ReValue retVal = evaluate(compiled, "notSoRandom", "()I", null, List.of());
		assertIntValue(new Random(1234).nextInt(1000), retVal);
	}

	@Test
	void testSupplierLambda() {
		String compiled = compile("""
				static String supply() { return ((Supplier<String>) () -> "Hello").get(); }
				""", Supplier.class);
		ReValue retVal = evaluate(compiled, "supply", "()Ljava/lang/String;", null, List.of());
		assertStringValue("Hello", retVal);
	}

	@Test
	void testFunctionLambda() {
		String compiled = compile("""
				static String apply() { return ((Function<String, String>) (s -> s + " World")).apply("Hello"); }
				""", Function.class);
		ReValue retVal = evaluate(compiled, "apply", "()Ljava/lang/String;", null, List.of());
		assertStringValue("Hello World", retVal);
	}

	@Test
	void testPredicateLambda() {
		String compiled = compile("""
				static boolean test() { return ((Predicate<String>) (s -> s.length() > 5)).test("Hello World"); }
				""", Predicate.class);
		ReValue retVal = evaluate(compiled, "test", "()Z", null, List.of());
		assertIntValue(1, retVal);
	}

	@Test
	void testSimulatedEnumConstruction() {
		String compiled = compileFull(CLASS_NAME, """
				enum Example {
				    ALPHA(4), BETA(9);
				
				    final int value;
				
				    Example(int value) { this.value = value; }
				
				    static String run() {
				        return ALPHA.name() + ":" + ALPHA.ordinal() + ":" + ALPHA.value + ";"
				            + BETA.name() + ":" + BETA.ordinal() + ":" + BETA.value;
				    }
				}
				""");
		EvaluationYieldResult result = assertInstanceOf(EvaluationYieldResult.class, evaluateResult(compiled, "run", "()Ljava/lang/String;", null, List.of(), true));
		assertStringValue("ALPHA:0:4;BETA:1:9", result.value());
	}

	@Test
	void testSimulatedThreadJoinWithoutStart() {
		String compiled = compile("""
				static int childState() throws Exception {
				    int[] state = {0};
				    Thread child = new Thread(() -> state[0] = 1);
				    child.join(); // Join without start should not run the thread.
				    return state[0];
				}
				""");
		assertIntValue(0, evaluate(compiled, "childState", "()I", null, List.of()));
	}

	@Test
	void testSimulatedThreadSleep() {
		String compiled = compile("""
				static long sleptMillis() throws Exception {
				    long before = System.currentTimeMillis();
				    Thread.sleep(100);
				    return System.currentTimeMillis() - before;
				}
				""");
		assertLongValue(100, evaluate(compiled, "sleptMillis", "()J", null, List.of()));
	}

	@Test
	void testSimulatedThreadRefEquality() {
		String compiled = compile("""
				static int sameThread() { return Thread.currentThread() == Thread.currentThread() ? 1 : 0; }
				""");
		assertIntValue(1, evaluate(compiled, "sameThread", "()I", null, List.of()));
	}

	@Test
	void testSimulatedThreadIdentityAndMetadata() {
		String compiled = compile("""
				static int identity() {
				    Thread parent = Thread.currentThread();
				    int[] state = {0};
				    Thread child = new Thread(() -> {
				        state[0] = Thread.currentThread() != parent ? 1 : 0;
				        state[0] += Thread.currentThread().isAlive() ? 10 : 0;
				        state[0] += Thread.currentThread().getId() == 2 ? 100 : 0;
				        state[0] += Thread.currentThread().getName().equals("worker") ? 1000 : 0;
				    });
				    child.setName("worker");
				    child.start();
				    return state[0];
				}
				""");
		assertIntValue(1111, evaluate(compiled, "identity", "()I", null, List.of()));
	}

	@Test
	void testSimulatedThreadLifecycleOperations() {
		String compiled = compile("""
				static int lifecycle() {
				    Thread child = new Thread(() -> {});
				    int before = child.isAlive() ? 1 : 0;
				    child.interrupt();
				    int interrupted = child.isInterrupted() ? 1 : 0;
				    child.start();
				    int after = child.isAlive() ? 1 : 0;
				    return before + interrupted * 10 + after * 100;
				}
				""");
		assertIntValue(10, evaluate(compiled, "lifecycle", "()I", null, List.of()));
	}

	@Test
	void testSimulatedThreadDirectRun() {
		String compiled = compile("""
				static int directRun() {
				    int[] state = {0};
				    Thread child = new Thread(() -> state[0] = 1);
				    child.run();
				    return state[0] + (child.isAlive() ? 10 : 0);
				}
				""");
		assertIntValue(1, evaluate(compiled, "directRun", "()I", null, List.of()));
	}

	@Test
	void testSimulatedThreadSubclassRun() {
		compileFull("ChildThread", """
				class ChildThread extends Thread {
				    static int STATE;
				    @Override public void run() { STATE = 3; }
				}
				""");
		String compiled = compile("""
				static int run() {
				    ChildThread child = new ChildThread();
				    child.run();
				    return ChildThread.STATE;
				}
				""");
		assertIntValue(3, evaluate(compiled, "run", "()I", null, List.of(), get("ChildThread")));
	}

	@Test
	void testSimulatedNestedExecutionNotifiesListeners() {
		compile("""
				static int run() {
				    int[] state = {0};
				    new Thread(() -> state[0] = 1).start();
				    return state[0];
				}
				""");
		Evaluator evaluator = createEvaluator();
		Set<String> entered = new HashSet<>();
		evaluator.addListener(new EvaluationListener() {
			@Override
			public void onInstruction(@Nullable ClassNode classNode, @Nullable MethodNode methodNode,
			                          @Nonnull AbstractInsnNode instruction, @Nonnull ReFrame frame) {
				// Method-entry observations below are sufficient for this nested execution contract.
			}

			@Override
			public void onMethodEnter(@Nonnull ClassNode classNode, @Nonnull MethodNode methodNode,
			                          @Nonnull ReFrame frame, @Nonnull List<ClassMethodPair> stack) {
				entered.add(methodNode.name);
			}
		});
		EvaluationResult result = evaluator.evaluate(CLASS_NAME, "run", "()I", null, List.of());
		assertIntValue(1, assertInstanceOf(EvaluationYieldResult.class, result).value());
		assertTrue(entered.contains("run"));
		assertTrue(entered.stream().anyMatch(name -> name.startsWith("lambda$")));
	}

	@Test
	void testSimulatedThreadLifecycleAndCatchableRestart() {
		String compiled = compile("""
				static int lifecycle() {
				    Thread child = new Thread(() -> {});
				    child.start();
				    try {
				        child.start();
				        return 0;
				    } catch (IllegalThreadStateException ex) {
				        return 1;
				    }
				}
				""");
		assertIntValue(1, evaluate(compiled, "lifecycle", "()I", null, List.of()));
	}

	@Test
	void testSimulatedCompletableFutureCallbacks() {
		String compiled = compile("""
				static int apply() {
				    return CompletableFuture.completedFuture(1).thenApply(x -> x + 1).join();
				}
				static int asyncRun() {
				    int[] state = {0};
				    CompletableFuture.runAsync(() -> state[0] = 7).join();
				    return state[0];
				}
				static int acceptAndRun() {
				    int[] state = {0};
				    CompletableFuture.completedFuture(1).thenAccept(x -> state[0] = x).thenRun(() -> state[0]++);
				    return state[0];
				}
				static int exceptional() {
				    return CompletableFuture.<Integer>failedFuture(new IllegalStateException())
				            .exceptionally(ex -> 7).join();
				}
				static int handled() {
				    return CompletableFuture.<Integer>failedFuture(new IllegalStateException())
				            .handle((value, error) -> error == null ? 0 : 1).join();
				}
				static int deferred() {
				    CompletableFuture<Integer> source = new CompletableFuture<>();
				    CompletableFuture<Integer> next = source.thenApply(x -> x + 1);
				    source.complete(1);
				    return next.join();
				}
				static int composed() {
				    return CompletableFuture.<Integer>completedFuture(1)
				            .thenCompose((Integer x) -> CompletableFuture.<Integer>completedFuture(x + 1)).join();
				}
				""", CompletableFuture.class, Consumer.class, BiFunction.class, Function.class);
		assertIntValue(2, evaluate(compiled, "apply", "()I", null, List.of()));
		assertIntValue(7, evaluate(compiled, "asyncRun", "()I", null, List.of()));
		assertIntValue(2, evaluate(compiled, "acceptAndRun", "()I", null, List.of()));
		assertIntValue(7, evaluate(compiled, "exceptional", "()I", null, List.of()));
		assertIntValue(1, evaluate(compiled, "handled", "()I", null, List.of()));
		assertIntValue(2, evaluate(compiled, "deferred", "()I", null, List.of()));
		assertIntValue(2, evaluate(compiled, "composed", "()I", null, List.of()));
	}

	@Test
	void testSimulatedCompletableFutureCompletionAndIncompleteJoin() {
		String compiled = compile("""
				static int complete() {
				    CompletableFuture<Integer> future = new CompletableFuture<>();
				    return future.complete(4) ? future.join() : 0;
				}
				static int firstCompletion() {
				    CompletableFuture<Integer> future = new CompletableFuture<>();
				    return (future.complete(1) ? 1 : 0) + (future.complete(2) ? 10 : 0) + future.join();
				}
				static int exceptionalCompletion() {
				    CompletableFuture<Integer> future = new CompletableFuture<>();
				    return future.completeExceptionally(new IllegalArgumentException())
				            && future.isCompletedExceptionally() ? 1 : 0;
				}
				static int incomplete() { return new CompletableFuture<Integer>().join(); }
				""", CompletableFuture.class);
		assertIntValue(4, evaluate(compiled, "complete", "()I", null, List.of()));
		assertIntValue(2, evaluate(compiled, "firstCompletion", "()I", null, List.of()));
		assertIntValue(1, evaluate(compiled, "exceptionalCompletion", "()I", null, List.of()));
		EvaluationResult result = evaluateResult(compiled, "incomplete", "()I", null, List.of());
		EvaluationFailureResult failure = assertInstanceOf(EvaluationFailureResult.class, result);
		assertEquals("Simulated future cannot complete", failure.reason());
	}

	@Test
	void testBase64AndMime() {
		String compiled = compile("""
				static String basic() {
				    byte[] input = "Hello".getBytes();
				    String encoded = Base64.getEncoder().encodeToString(input);
				    return new String(Base64.getDecoder().decode(encoded));
				}
				static String url() {
				    String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(">>>>".getBytes());
				    return encoded + ":" + new String(Base64.getUrlDecoder().decode(encoded));
				}
				static String mimeDefault() {
				    return Base64.getMimeEncoder().encodeToString("HelloWorld".getBytes());
				}
				static String mimeCustom() {
				    return Base64.getMimeEncoder(4, "!".getBytes()).encodeToString("HelloWorld".getBytes());
				}
				static String mimeDecode() {
				    String encoded = Base64.getMimeEncoder(4, "!".getBytes()).encodeToString("HelloWorld".getBytes());
				    return new String(Base64.getMimeDecoder().decode(encoded));
				}
				""", Base64.class);

		// Verify we can round-trip 'Hello'
		assertStringValue("Hello", evaluate(compiled, "basic", "()Ljava/lang/String;", null, List.of()));

		// Verify URL-safe encoding and decoding of '>>>>' with no padding.
		assertStringValue("Pj4-Pg:>>>>", evaluate(compiled, "url", "()Ljava/lang/String;", null, List.of()));

		// Verify default MIME output, custom separators, and MIME decoding.
		assertStringValue("SGVsbG9Xb3JsZA==", evaluate(compiled, "mimeDefault", "()Ljava/lang/String;", null, List.of()));
		assertStringValue("SGVs!bG9X!b3Js!ZA==", evaluate(compiled, "mimeCustom", "()Ljava/lang/String;", null, List.of()));
		assertStringValue("HelloWorld", evaluate(compiled, "mimeDecode", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testAesCtrStringEncryption() {
		// Compile a deterministic AES/CTR round-trip with a fixed key and IV.
		// It's a simple setup that some obfuscators will have variations of.
		// Most of the underlying API's should be supported given this baseline works.
		String compiled = compile("""
				static String run() throws Exception {
				    byte[] key = "0123456789abcdef".getBytes();
				    byte[] nonce = "123456789012".getBytes();
				    byte[] iv = new byte[16];
				    System.arraycopy(nonce, 0, iv, 0, nonce.length);
				
				    SecretKeySpec keySpec = new SecretKeySpec(key, "AES");
				    IvParameterSpec ivSpec = new IvParameterSpec(iv);
				
				    Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");
				    cipher.init(1, keySpec, ivSpec);
				
				    byte[] ciphertext = cipher.doFinal("Hello World CTR".getBytes());
				    cipher.init(2, keySpec, ivSpec);
				
				    byte[] plaintext = cipher.doFinal(ciphertext);
				    return Base64.getEncoder().encodeToString(ciphertext) + ":" + new String(plaintext);
				}
				""", Cipher.class, IvParameterSpec.class, SecretKeySpec.class, Base64.class);

		// Check the exact ciphertext as well as the decrypted plaintext.
		assertStringValue("WXYAnhr5X0Gp7HA3HBz3:Hello World CTR", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testThrowablePrintStackTrace() {
		// Previously the evaluator would fail to evaluate a method that caught an exception and called printStackTrace() on it.
		// Our exception handling model should support any typed impl of printStackTrace without failing to evaluate the method.
		String compiled = compile("""
				static String run() {
				    try {
				        throw new IllegalStateException();
				    } catch (IllegalStateException ex) {
				        ex.printStackTrace();
				        return "caught";
				    }
				}
				""");
		assertStringValue("caught", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testAesGcmParameterSpecs() {
		String compiled = compile("""
				static String direct() throws Exception {
				    byte[] key = new byte[16];
				    byte[] iv = new byte[12];
				    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
				    cipher.init(1, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
				    return Base64.getEncoder().encodeToString(cipher.doFinal(new byte[0]));
				}
				static String ranged() throws Exception {
				    byte[] key = new byte[16];
				    byte[] paddedIv = new byte[14];
				    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
				    cipher.init(1, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, paddedIv, 1, 12));
				    return Base64.getEncoder().encodeToString(cipher.doFinal(new byte[0]));
				}
				""", Base64.class, Cipher.class, GCMParameterSpec.class, SecretKeySpec.class);

		// Both constructor forms must represent the same twelve-byte all-zero IV.
		assertStringValue("WOL8zvp+MGE2fx1XpOdFWg==", evaluate(compiled, "direct", "()Ljava/lang/String;", null, List.of()));
		assertStringValue("WOL8zvp+MGE2fx1XpOdFWg==", evaluate(compiled, "ranged", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testAesGcmAuthenticationFailure() {
		String compiled = compile("""
				static int run() throws Exception {
				    byte[] encrypted = Base64.getDecoder().decode("WOL8zvp+MGE2fx1XpOdFWg==");
				    encrypted[0] ^= 1;
				    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
				    cipher.init(2, new SecretKeySpec(new byte[16], "AES"), new GCMParameterSpec(128, new byte[12]));
				    try {
				        cipher.doFinal(encrypted);
				        return 0;
				    } catch (AEADBadTagException ex) {
				        return 1;
				    }
				}
				""", AEADBadTagException.class, Base64.class, Cipher.class, GCMParameterSpec.class, SecretKeySpec.class);

		// Authentication failures must remain catchable evaluated exceptions rather than generic failures.
		assertIntValue(1, evaluate(compiled, "run", "()I", null, List.of()));
	}

	@Test
	void testAesGcmAdditionalAuthenticatedData() {
		String compiled = compile("""
				static byte[] crypt(int mode, byte[] data, String aad) throws Exception {
				    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
				    cipher.init(mode, new SecretKeySpec(new byte[16], "AES"), new GCMParameterSpec(128, new byte[12]));
				    cipher.updateAAD(aad.getBytes("UTF-8"));
				    return cipher.doFinal(data);
				}
				static String roundTrip(String text, String aad) throws Exception {
				    byte[] encrypted = crypt(1, text.getBytes("UTF-8"), aad);
				    return new String(crypt(2, encrypted, aad), "UTF-8");
				}
				static int mismatchedAad() throws Exception {
				    byte[] encrypted = crypt(1, "payload".getBytes("UTF-8"), "header-a");
				    try {
				        crypt(2, encrypted, "header-b");
				        return 0;
				    } catch (AEADBadTagException ex) {
				        return 1;
				    }
				}
				""", AEADBadTagException.class, Cipher.class, GCMParameterSpec.class, SecretKeySpec.class);

		// Data authenticated with additional data must only decrypt when the same additional data is supplied.
		assertStringValue("payload", evaluate(compiled, "roundTrip", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", null, List.of(ObjectValue.string("payload"), ObjectValue.string("header"))));
		assertIntValue(1, evaluate(compiled, "mismatchedAad", "()I", null, List.of()));
	}

	@Test
	void testPrimitiveArrayClone() {
		String compiled = compile("""
				static int bytes(byte[] input) {
				    byte[] copy = input.clone();
				    copy[0] = 9;
				    return input[0] * 1000 + copy[0] * 100 + copy[1];
				}
				static int ints(int[] input) {
				    int[] copy = input.clone();
				    copy[0] += 10;
				    return copy[0] * 100 + input[0];
				}
				""");

		// The clone starts with the original contents, and writes to either array should not leak into the other.
		ArrayValue bytes = new ArrayValueImpl(Type.getType("[B"), Nullness.NOT_NULL, 3, index -> IntValue.of(index + 1));
		assertIntValue(1902, evaluate(compiled, "bytes", "([B)I", null, List.of(bytes)));
		ArrayValue ints = new ArrayValueImpl(Type.getType("[I"), Nullness.NOT_NULL, 2, index -> IntValue.of(index + 5));
		assertIntValue(1505, evaluate(compiled, "ints", "([I)I", null, List.of(ints)));
	}

	@Test
	void testCalleeMutationOfModeledCallResult() {
		String compiled = compile("""
				static void stamp(byte[] array) { array[0] = 42; }
				static int slice(byte[] input) {
				    byte[] part = java.util.Arrays.copyOfRange(input, 1, 3);
				    stamp(part);
				    return part[0] * 100 + part[1];
				}
				""");

		// The array returned by copyOfRange should be mutable, allowing a write in a downstream method to be visible in the caller.
		ArrayValue input = new ArrayValueImpl(Type.getType("[B"), Nullness.NOT_NULL, 5, index -> IntValue.of(index + 1));
		assertIntValue(4203, evaluate(compiled, "slice", "([B)I", null, List.of(input)));
	}

	@Test
	void testStaticCalleeThatCannotBeEvaluatedFailsEvaluation() {
		String compiled = compile("""
				static native void fill(byte[] data);
				static int run() {
				    byte[] data = new byte[1];
				    fill(data);
				    return data[0];
				}
				""");

		// A native method can never be evaluated, so we cannot know what it does to the array we pass it.
		// Skipping over the call would carry on with contents that may be wrong, so evaluation must fail instead.
		EvaluationFailureResult failure = assertInstanceOf(EvaluationFailureResult.class, evaluateResult(compiled, "run", "()I", null, List.of()));
		assertTrue(failure.reason().contains("fill"), "Failure should name the callee: " + failure.reason());
	}

	@Test
	void testStaticCalleeFailingAfterPartialExecutionFailsEvaluation() {
		String compiled = compile("""
				static void spin(byte[] data) {
				    data[0] = 1;
				    spin(data);
				}
				static int run() {
				    byte[] data = new byte[1];
				    spin(data);
				    return data[0];
				}
				""");

		// The unbounded recursion runs into the evaluator's call depth limit, long after the callee has changed the array.
		// That failure must reach the caller instead of being skipped over as if the call had no effect.
		// The real JVM would throw a StackOverflowError here, so the evaluator must not hand back a value.
		EvaluationFailureResult failure = assertInstanceOf(EvaluationFailureResult.class, evaluateResult(compiled, "run", "()I", null, List.of()));
		assertTrue(failure.reason().contains("call depth"), "Failure should be the call depth limit: " + failure.reason());
	}

	@Test
	void testStaticLibraryCallWithUnknownArgumentYieldsUnknown() {
		String compiled = compile("""
				static int run(int value) { return Math.abs(value); }
				""");

		// Failing closed only applies to code the workspace defines. Library methods that are not defined by the workspace
		// have no body for us to skip, so those keep being modeled, with unknown results when their inputs are unknown.
		EvaluationYieldResult yielded = assertInstanceOf(EvaluationYieldResult.class, evaluateResult(compiled, "run", "(I)I", null, List.of(IntValue.UNKNOWN)));
		IntValue value = assertInstanceOf(IntValue.class, yielded.value());
		assertTrue(value.value().isEmpty(), "Result should be unknown, but was: " + value);
	}

	@Test
	void testInheritedStaticMethodResolvesThroughSuperclasses() {
		compileFull("StaticParent", """
				class StaticParent {
				    static int twice(int value) { return value * 2; }
				    static int id() { return 1; }
				    static void bump(byte[] data) { data[0]++; }
				}
				class StaticChild extends StaticParent {
				    static int id() { return 2; }
				}
				class StaticGrandChild extends StaticChild {}
				""");
		String compiled = compile("""
				static int inherited() { return StaticGrandChild.twice(21); }
				static int hidden() { return StaticGrandChild.id(); }
				static int inPlace() {
				    byte[] data = new byte[1];
				    StaticGrandChild.bump(data);
				    StaticGrandChild.bump(data);
				    return data[0];
				}
				""");

		// The calls name the subclass, but the methods are declared by its ancestors. The nearest declaration is the one that runs,
		// and a callee that edits an array in place must still have its changes visible to the caller.
		JvmClassInfo[] hierarchy = {get("StaticParent"), get("StaticChild"), get("StaticGrandChild")};
		assertIntValue(42, evaluate(compiled, "inherited", "()I", null, List.of(), hierarchy));
		assertIntValue(2, evaluate(compiled, "hidden", "()I", null, List.of(), hierarchy));
		assertIntValue(2, evaluate(compiled, "inPlace", "()I", null, List.of(), hierarchy));
	}

	@Test
	void testInheritedStaticMethodInitializesOnlyTheDeclaringClass() {
		compileFull("InitParent", """
				class InitParent {
				    static int VALUE = 7;
				    static int read() { return VALUE; }
				}
				class InitChild extends InitParent {
				    static int BOOM = fail();
				    static int fail() { throw new IllegalStateException(); }
				}
				""");
		String compiled = compile("""
				static int run() { return InitChild.read(); }
				""");

		// Calling a static method through a subclass only initializes the class that declares it, so the subclass initializer never runs.
		// It fails here, so evaluating it anyway would change the result.
		EvaluationResult result = evaluateResult(compiled, "run", "()I", null, List.of(), true, get("InitParent"), get("InitChild"));
		EvaluationYieldResult yielded = assertInstanceOf(EvaluationYieldResult.class, result);
		assertIntValue(7, yielded.value());
	}

	@Test
	void testStaticMethodHidingAnInheritedOneIsNotSkipped() {
		compileFull("HiddenParent", """
				class HiddenParent {
				    static int id() { return 1; }
				}
				class HiddenChild extends HiddenParent {
				    static native int id();
				}
				""");
		String compiled = compile("""
				static int run() { return HiddenChild.id(); }
				""");

		// The call resolves to the child's own version of the method. It cannot be evaluated,
		// and we must not look past it to the parent's version, which could be.
		EvaluationFailureResult failure = assertInstanceOf(EvaluationFailureResult.class, evaluateResult(compiled, "run", "()I", null, List.of(), get("HiddenParent"), get("HiddenChild")));
		assertTrue(failure.reason().contains("HiddenChild.id"), "Failure should name the callee: " + failure.reason());
	}

	@Test
	void testInheritedStaticFieldSharesOneValueAcrossNames() {
		compileFull("StaticFieldParent", """
				class StaticFieldParent {
				    static int X;
				}
				class StaticFieldChild extends StaticFieldParent {}
				class StaticFieldGrandChild extends StaticFieldChild {}
				""");
		String compiled = compile("""
				static int overwrittenThroughChild() {
				    StaticFieldParent.X = 1;
				    StaticFieldGrandChild.X = 5;
				    return StaticFieldParent.X;
				}
				static int readThroughChild() {
				    StaticFieldParent.X = 9;
				    return StaticFieldGrandChild.X;
				}
				""");

		// The instructions name the subclass in some places and the class declaring the field in others, but it is one field.
		// A write through either name has to be seen through the other, instead of each name keeping a value of its own.
		JvmClassInfo[] hierarchy = {get("StaticFieldParent"), get("StaticFieldChild"), get("StaticFieldGrandChild")};
		assertIntValue(5, evaluate(compiled, "overwrittenThroughChild", "()I", null, List.of(), hierarchy));
		assertIntValue(9, evaluate(compiled, "readThroughChild", "()I", null, List.of(), hierarchy));
	}

	@Test
	void testInheritedStaticFieldInitializesOnlyTheDeclaringClass() {
		compileFull("FieldInitParent", """
				class FieldInitParent {
				    static int VALUE = 7;
				}
				class FieldInitChild extends FieldInitParent {
				    static int BOOM = fail();
				    static int fail() { throw new IllegalStateException(); }
				}
				""");
		String compiled = compile("""
				static int read() { return FieldInitChild.VALUE; }
				static int write() {
				    FieldInitChild.VALUE = 3;
				    return FieldInitParent.VALUE;
				}
				""");

		// Using a static field through a subclass only initializes the class that declares it, so the subclass initializer never runs.
		// It fails here, so evaluating it anyway would change the result. That goes for writes as well as reads.
		JvmClassInfo[] hierarchy = {get("FieldInitParent"), get("FieldInitChild")};

		EvaluationYieldResult read = assertInstanceOf(EvaluationYieldResult.class, evaluateResult(compiled, "read", "()I", null, List.of(), true, hierarchy));
		assertIntValue(7, read.value());

		EvaluationYieldResult write = assertInstanceOf(EvaluationYieldResult.class, evaluateResult(compiled, "write", "()I", null, List.of(), true, hierarchy));
		assertIntValue(3, write.value());
	}

	@Test
	void testInheritedStaticFieldResolvesThroughInterfaces() {
		compileFull("ConstantsBase", """
				interface ConstantsBase { int[] TABLE = {10, 20, 30}; }
				interface ConstantsMid extends ConstantsBase {}
				class ConstantsImpl implements ConstantsMid {}
				class ConstantsSubImpl extends ConstantsImpl {}
				""");
		String compiled = compile("""
				static int run() { return ConstantsSubImpl.TABLE[1]; }
				""");

		// Unlike static methods, static fields are inherited from interfaces, and from the parents of those interfaces.
		// The value comes from the interface declaring the field, which is the only type that has to be initialized to get it.
		EvaluationYieldResult yielded = assertInstanceOf(EvaluationYieldResult.class,
				evaluateResult(compiled, "run", "()I", null, List.of(), true,
						get("ConstantsBase"), get("ConstantsMid"), get("ConstantsImpl"), get("ConstantsSubImpl")));
		assertIntValue(20, yielded.value());
	}

	@Test
	void testInheritedStaticFieldStopsAtTheNearestDeclaration() {
		compileFull("HidingParent", """
				class HidingParent { static int X; }
				class HidingChild extends HidingParent { static int X; }
				class HidingGrandChild extends HidingChild {}
				""");
		String compiled = compile("""
				static int run() {
				    HidingParent.X = 1;
				    HidingChild.X = 2;
				    return HidingGrandChild.X * 10 + HidingParent.X;
				}
				""");

		// The child's field hides the parent's, so the grandchild reaches the child's version and the parent's is left alone.
		assertIntValue(21, evaluate(compiled, "run", "()I", null, List.of(),
				get("HidingParent"), get("HidingChild"), get("HidingGrandChild")));
	}

	@Test
	void testInheritedStaticFieldSearchesInterfacesBeforeTheSuperclass() {
		// Create a workspace with the common 'Example' class, and an evaluator that runs class initializers.
		compile("static int host() { return 0; }");
		Workspace evaluationWorkspace = TestClassUtils.fromBundle(TestClassUtils.fromClasses(get(CLASS_NAME)));
		JvmTransformerContext context = new JvmTransformerContext(evaluationWorkspace, evaluationWorkspace.getPrimaryResource(), Collections.emptyList());
		Evaluator evaluator = new Evaluator(evaluationWorkspace, context.newInterpreter(new InheritanceGraph(evaluationWorkspace)), new FieldCacheManager(), 1000, false, true);

		// Both the interface and the superclass declare the field, which javac rejects as ambiguous, so the classes are built by hand.
		// The JVM looks through the interfaces before the superclass, so the interface's field is the one the implementation reaches.
		ClassNode iface = syntheticClass("synthetic/OrderedIface", Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT);
		ClassNode base = syntheticClass("synthetic/OrderedBase", Opcodes.ACC_PUBLIC);
		ClassNode impl = syntheticClass("synthetic/OrderedImpl", Opcodes.ACC_PUBLIC);
		iface.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL, "X", "I", null, 11));
		base.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "X", "I", null, 22));
		impl.superName = base.name;
		impl.interfaces.add(iface.name);

		ClassNode runner = syntheticClass("synthetic/OrderedRunner", Opcodes.ACC_PUBLIC);
		MethodNode run = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "run", "()I", null, null);
		run.instructions.add(new FieldInsnNode(Opcodes.GETSTATIC, impl.name, "X", "I"));
		run.instructions.add(new InsnNode(Opcodes.IRETURN));
		run.maxStack = 1;
		run.maxLocals = 0;
		runner.methods.add(run);
		for (ClassNode node : List.of(iface, base, impl, runner))
			evaluator.registerClassNodeOverride(node);

		EvaluationYieldResult yielded = assertInstanceOf(EvaluationYieldResult.class, evaluator.evaluate(runner.name, "run", "()I", null, List.of()));
		assertIntValue(11, yielded.value());
	}

	@Test
	void testInheritedInstanceFieldSharesOneValueAcrossNames() {
		compileFull("InstanceFieldBase", """
				class InstanceFieldBase {
				    int x;
				    int readBase() { return x; }
				    void writeBase(int value) { x = value; }
				}
				class InstanceFieldChild extends InstanceFieldBase {
				    void writeChild(int value) { x = value; }
				}
				class InstanceFieldGrandChild extends InstanceFieldChild {
				    int readGrandChild() { return x; }
				}
				""");
		String compiled = compile("""
				static int overwrittenThroughChild() {
				    InstanceFieldGrandChild object = new InstanceFieldGrandChild();
				    object.writeBase(1);
				    object.writeChild(5);
				    return object.readBase();
				}
				static int readThroughGrandChild() {
				    InstanceFieldGrandChild object = new InstanceFieldGrandChild();
				    object.writeBase(9);
				    return object.readGrandChild();
				}
				""");

		// The instructions name the subclass in some places and the class declaring the field in others, but it is one field.
		// A write through either name has to be seen through the other, instead of each name keeping a value of its own.
		JvmClassInfo[] hierarchy = {get("InstanceFieldBase"), get("InstanceFieldChild"), get("InstanceFieldGrandChild")};
		assertIntValue(5, evaluate(compiled, "overwrittenThroughChild", "()I", null, List.of(), hierarchy));
		assertIntValue(9, evaluate(compiled, "readThroughGrandChild", "()I", null, List.of(), hierarchy));
	}

	@Test
	void testInheritedInstanceFieldSetByASubclassConstructorIsSeenByTheParent() {
		compileFull("KeyedBase", """
				abstract class KeyedBase {
				    protected int key;
				    int decode(int value) { return value ^ key; }
				}
				class KeyedChild extends KeyedBase {
				    KeyedChild(int key) { this.key = key; }
				}
				""");
		String compiled = compile("""
				static int run() { return new KeyedChild(0x5A).decode(0x0F); }
				""");

		// The constructor stores the key through the name of its own class, and the parent's method reads it through the parent's name.
		// Reading the field's default instead of the stored key would silently decode with the wrong key.
		assertIntValue(0x55, evaluate(compiled, "run", "()I", null, List.of(), get("KeyedBase"), get("KeyedChild")));
	}

	@Test
	void testInheritedInstanceFieldStopsAtTheNearestDeclaration() {
		compileFull("ShadowBase", """
				class ShadowBase {
				    int x = 1;
				    int baseX() { return x; }
				}
				class ShadowChild extends ShadowBase {
				    int x = 2;
				    int childX() { return x; }
				    int superX() { return super.x; }
				}
				class ShadowGrandChild extends ShadowChild {
				    int grandChildX() { return x; }
				}
				""");
		String compiled = compile("""
				static int run() {
				    ShadowGrandChild object = new ShadowGrandChild();
				    return object.baseX() * 1000 + object.childX() * 100 + object.superX() * 10 + object.grandChildX();
				}
				""");

		// The child's field hides the parent's rather than replacing it, so the object has both. Fields are not looked up virtually, so
		// each access reaches the field its own instruction resolves to, whatever the class of the object is. The grandchild names neither
		// declaration, and reaches the nearest one, which is the child's.
		assertIntValue(1212, evaluate(compiled, "run", "()I", null, List.of(), get("ShadowBase"), get("ShadowChild"), get("ShadowGrandChild")));
	}

	@Test
	void testOverrideOnlyClassSeedsItsFieldsOnAllocation() {
		// The class is only known to the evaluator through its override, so there is nothing in the workspace to seed from.
		ClassNode hidden = syntheticClass("synthetic/Hidden", Opcodes.ACC_PUBLIC);
		hidden.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, "x", "I", null, null));
		ClassNode runner = allocateAndRead(hidden.name, hidden.name, "x");
		Evaluator evaluator = evaluatorWithOverrides(List.of(), hidden, runner);

		// Allocating the class seeds its fields with their defaults, so a read before any write sees zero.
		EvaluationResult result = evaluator.evaluate(runner.name, "run", "()I", null, List.of());
		assertIntValue(0, assertInstanceOf(EvaluationYieldResult.class, result).value());
	}

	@Test
	void testOverrideSeedsTheFieldsItDeclaresInsteadOfTheWorkspaceCopy() {
		// The override adds a field that the workspace copy of the class does not have.
		ClassNode shaped = syntheticClass("synthetic/Shaped", Opcodes.ACC_PUBLIC);
		shaped.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, "a", "I", null, null));
		shaped.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, "b", "I", null, null));
		JvmClassInfo workspaceShaped = TestClassUtils.createClass(shaped.name,
				node -> node.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, "a", "I", null, null)));
		ClassNode runner = allocateAndRead(shaped.name, shaped.name, "b");
		Evaluator evaluator = evaluatorWithOverrides(List.of(workspaceShaped), shaped, runner);

		EvaluationResult result = evaluator.evaluate(runner.name, "run", "()I", null, List.of());
		assertIntValue(0, assertInstanceOf(EvaluationYieldResult.class, result).value());
	}

	@Test
	void testOverrideSeedsTheSuperclassItDeclaresInsteadOfTheWorkspaceCopy() {
		// The override makes Mid extend OvBase, where the workspace copy of Mid extends WsBase.
		ClassNode mid = syntheticClass("synthetic/Mid", Opcodes.ACC_PUBLIC);
		mid.superName = "synthetic/OvBase";
		JvmClassInfo workspaceMid = TestClassUtils.createClass("synthetic/Mid", node -> node.superName = "synthetic/WsBase");
		JvmClassInfo wsBase = TestClassUtils.createClass("synthetic/WsBase",
				node -> node.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, "w", "I", null, null)));
		JvmClassInfo ovBase = TestClassUtils.createClass("synthetic/OvBase",
				node -> node.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, "o", "I", null, null)));
		ClassNode runner = allocateAndRead(mid.name, "synthetic/OvBase", "o");
		Evaluator evaluator = evaluatorWithOverrides(List.of(workspaceMid, wsBase, ovBase), mid, runner);

		// Nothing runs on the object before it is read, so the parent's field can only be seeded through the override's chain.
		EvaluationResult result = evaluator.evaluate(runner.name, "run", "()I", null, List.of());
		assertIntValue(0, assertInstanceOf(EvaluationYieldResult.class, result).value());
	}

	@Test
	void testOverrideOnlyReceiverSeedsInstanceFieldDefaults() {
		ClassNode holder = syntheticClass("synthetic/Holder", Opcodes.ACC_PUBLIC);
		holder.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, "x", "I", null, null));
		holder.methods.add(syntheticMethod("read", "()I", Opcodes.ACC_PUBLIC,
				new VarInsnNode(Opcodes.ALOAD, 0),
				new FieldInsnNode(Opcodes.GETFIELD, holder.name, "x", "I"),
				new InsnNode(Opcodes.IRETURN)));
		Evaluator evaluator = evaluatorWithOverrides(List.of(), holder);

		// The receiver was not allocated by this evaluation, so its fields are seeded when the method is entered.
		ObjectValue receiver = new InstancedObjectValue<>(Type.getObjectType(holder.name));
		EvaluationResult result = evaluator.evaluate(holder.name, "read", "()I", receiver, List.of());
		assertIntValue(0, assertInstanceOf(EvaluationYieldResult.class, result).value());
	}

	@Test
	void testMessageDigestIsEqual() {
		String compiled = compile("""
				static int run() throws Exception {
				    byte[] a = MessageDigest.getInstance("SHA-256").digest("abc".getBytes("UTF-8"));
				    byte[] b = MessageDigest.getInstance("SHA-256").digest("abc".getBytes("UTF-8"));
				    byte[] c = MessageDigest.getInstance("SHA-256").digest("abd".getBytes("UTF-8"));
				    return (MessageDigest.isEqual(a, b) ? 1 : 0) + (MessageDigest.isEqual(a, c) ? 10 : 0);
				}
				""", MessageDigest.class);

		// Equal digests compare equal, and a digest of different input does not.
		assertIntValue(1, evaluate(compiled, "run", "()I", null, List.of()));
	}

	@Test
	void testInflaterDecompression() {
		String compiled = compile("""
				static String run(String payload, int bufferSize) throws Exception {
				    Inflater inflater = new Inflater(true);
				    inflater.setInput(Base64.getDecoder().decode(payload));
				    ByteArrayOutputStream out = new ByteArrayOutputStream(16);
				    byte[] buffer = new byte[bufferSize];
				    while (!inflater.finished()) {
				        int count = inflater.inflate(buffer);
				        if (count == 0 && (inflater.needsInput() || inflater.needsDictionary()))
				            break;
				        out.write(buffer, 0, count);
				    }
				    int remaining = inflater.getRemaining();
				    inflater.end();
				    return out.size() + ":" + remaining + ":" + new String(out.toByteArray(), "UTF-8");
				}
				""", Base64.class, ByteArrayOutputStream.class, Inflater.class);

		// Compress some text with raw deflate, which is the form obfuscators typically embed.
		String text = "Evaluate me. ".repeat(8) + "The end.";
		byte[] input = text.getBytes(StandardCharsets.UTF_8);
		Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION, true);
		deflater.setInput(input);
		deflater.finish();
		byte[] compressed = new byte[input.length + 32];
		int compressedLength = deflater.deflate(compressed);
		deflater.end();
		String payload = Base64.getEncoder().encodeToString(Arrays.copyOf(compressed, compressedLength));

		// The output is larger than the buffer, so it takes multiple calls that each write into the same array.
		// Having every chunk come out intact means the writes to the buffer are visible to the evaluated code.
		assertStringValue(input.length + ":0:" + text, evaluate(compiled, "run", "(Ljava/lang/String;I)Ljava/lang/String;", null,
				List.of(ObjectValue.string(payload), IntValue.of(16))));
	}

	@Test
	void testInflaterCorruptData() {
		String compiled = compile("""
				static int run() throws Exception {
				    Inflater inflater = new Inflater(true);
				    inflater.setInput(new byte[]{(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF});
				    try {
				        inflater.inflate(new byte[8]);
				        return 0;
				    } catch (DataFormatException ex) {
				        return 1;
				    }
				}
				""", DataFormatException.class, Inflater.class);

		// Data that is not a deflate stream must be a catchable exception, same as when run for real.
		assertIntValue(1, evaluate(compiled, "run", "()I", null, List.of()));
	}

	@Test
	void testHmacSha256() {
		String compiled = compile("""
				static Mac mac() throws Exception {
				    Mac mac = Mac.getInstance("HmacSHA256");
				    mac.init(new SecretKeySpec("key".getBytes("UTF-8"), "HmacSHA256"));
				    return mac;
				}
				static String whole() throws Exception {
				    Mac mac = mac();
				    mac.update("The quick brown ".getBytes("UTF-8"));
				    mac.update("fox jumps over the lazy dog".getBytes("UTF-8"));
				    return Base64.getEncoder().encodeToString(mac.doFinal());
				}
				static String ranged() throws Exception {
				    Mac mac = mac();
				    byte[] message = "The quick brown fox jumps over the lazy dog".getBytes("UTF-8");
				    mac.update(message, 0, 20);
				    mac.update(message, 20, message.length - 20);
				    return Base64.getEncoder().encodeToString(mac.doFinal());
				}
				static String finalInput() throws Exception {
				    Mac mac = mac();
				    mac.update("The quick brown fox ".getBytes("UTF-8"));
				    return Base64.getEncoder().encodeToString(mac.doFinal("jumps over the lazy dog".getBytes("UTF-8")));
				}
				""", Base64.class, Mac.class, SecretKeySpec.class);

		// Whole, ranged, and final-input updates must all preserve the standard HMAC result.
		String expected = "97yD9DBThCSxMpjmqm+xQ+9NWaFJRhdZl0edvC0aPNg=";
		assertStringValue(expected, evaluate(compiled, "whole", "()Ljava/lang/String;", null, List.of()));
		assertStringValue(expected, evaluate(compiled, "ranged", "()Ljava/lang/String;", null, List.of()));
		assertStringValue(expected, evaluate(compiled, "finalInput", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testKeyGeneratorAndSecureRandom() {
		// Compile key generation with a host-backed SecureRandom supplying the provider randomness.
		String compiled = compile("""
				static String run() throws Exception {
				    SecureRandom random = new SecureRandom();
				    byte[] randomBytes = new byte[16];
				    random.nextBytes(randomBytes);
				    KeyGenerator generator = KeyGenerator.getInstance("AES");
				    generator.init(128, random);
				    SecretKey key = generator.generateKey();
				    Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
				    cipher.init(1, key);
				    byte[] ciphertext = cipher.doFinal("Hello Generated Key".getBytes());
				    cipher.init(2, key);
				    return randomBytes.length + ":" + new String(cipher.doFinal(ciphertext));
				}
				""", Cipher.class, KeyGenerator.class, SecureRandom.class, SecretKey.class);

		// The random bytes only need to be produced, while the generated key must complete a real cipher round-trip.
		assertStringValue("16:Hello Generated Key", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testSecureRandomStaticSupplier() {
		String compiled = compile("""
				static boolean run() throws Exception {
				    return SecureRandom.getInstanceStrong() != null;
				}
				""", SecureRandom.class);

		// The evaluator should materialize the JCA-provided strong random source instead of yielding an unknown value.
		assertIntValue(1, evaluate(compiled, "run", "()Z", null, List.of()));
	}

	@Test
	void testSecretKeyFactoryAndPbeKeySpec() {
		// Compile password-derived AES key creation using the JCA PBKDF2 path.
		String compiled = compile("""
						static String run() throws Exception {
						    PBEKeySpec spec = new PBEKeySpec("password".toCharArray(), "12345678".getBytes(), 1024, 128);
						    SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
						    SecretKey derived = factory.generateSecret(spec);
						    SecretKey key = new SecretKeySpec(derived.getEncoded(), "AES");
						    Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
						    cipher.init(1, key);
						    byte[] ciphertext = cipher.doFinal("Hello PBE".getBytes());
						    cipher.init(2, key);
						    return Base64.getEncoder().encodeToString(ciphertext) + ":" + new String(cipher.doFinal(ciphertext));
						}
						""", Cipher.class, SecretKey.class, SecretKeyFactory.class, PBEKeySpec.class,
				SecretKeySpec.class, Base64.class);

		// The fixed password, salt, iteration count, and key length make the derived-key ciphertext deterministic.
		assertStringValue("2ip1taoP+HiqUPpFJAWViw==:Hello PBE",
				evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testCipherUpdate() {
		// Compile both byte-array update overloads and finish each stream with the no-argument doFinal method.
		String compiled = compile("""
						static String ranged() throws Exception {
						    byte[] key = "0123456789abcdef".getBytes();
						    byte[] iv = new byte[16];
						    System.arraycopy("123456789012".getBytes(), 0, iv, 0, 12);
						    SecretKeySpec keySpec = new SecretKeySpec(key, "AES");
						    IvParameterSpec ivSpec = new IvParameterSpec(iv);
						    byte[] input = "Hello Cipher Update".getBytes();
						    Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");
						    cipher.init(1, keySpec, ivSpec);
						    ByteArrayOutputStream output = new ByteArrayOutputStream();
						    output.write(cipher.update(input, 0, 5));
						    output.write(cipher.update(input, 5, input.length - 5));
						    output.write(cipher.doFinal());
						    byte[] ciphertext = output.toByteArray();
						    cipher.init(2, keySpec, ivSpec);
						    return Base64.getEncoder().encodeToString(ciphertext) + ":" + new String(cipher.doFinal(ciphertext));
						}
						static String rangedFinal() throws Exception {
						    byte[] key = "0123456789abcdef".getBytes();
						    byte[] iv = new byte[16];
						    System.arraycopy("123456789012".getBytes(), 0, iv, 0, 12);
						    SecretKeySpec keySpec = new SecretKeySpec(key, "AES");
						    IvParameterSpec ivSpec = new IvParameterSpec(iv);
						    byte[] input = "Hello Cipher Update".getBytes();
						    Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");
						    cipher.init(1, keySpec, ivSpec);
						    byte[] ciphertext = cipher.doFinal(input, 0, input.length);
						    cipher.init(2, keySpec, ivSpec);
						    return Base64.getEncoder().encodeToString(ciphertext) + ":" +
						            new String(cipher.doFinal(ciphertext, 0, ciphertext.length));
						}
						static String whole() throws Exception {
						    byte[] key = "0123456789abcdef".getBytes();
						    byte[] iv = new byte[16];
						    System.arraycopy("123456789012".getBytes(), 0, iv, 0, 12);
						    SecretKeySpec keySpec = new SecretKeySpec(key, "AES");
						    IvParameterSpec ivSpec = new IvParameterSpec(iv);
						    byte[] input = "Hello Cipher Update".getBytes();
						    Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");
						    cipher.init(1, keySpec, ivSpec);
						    ByteArrayOutputStream output = new ByteArrayOutputStream();
						    output.write(cipher.update(input));
						    output.write(cipher.doFinal());
						    byte[] ciphertext = output.toByteArray();
						    cipher.init(2, keySpec, ivSpec);
						    return Base64.getEncoder().encodeToString(ciphertext) + ":" + new String(cipher.doFinal(ciphertext));
						}
						""", ByteArrayOutputStream.class, Cipher.class, IvParameterSpec.class,
				SecretKeySpec.class, Base64.class);

		// All three update signatures must produce the same deterministic ciphertext and plaintext.
		assertStringValue("WXYAnhr5S0er6HFlfx3V2IINiQ==:Hello Cipher Update",
				evaluate(compiled, "ranged", "()Ljava/lang/String;", null, List.of()));
		assertStringValue("WXYAnhr5S0er6HFlfx3V2IINiQ==:Hello Cipher Update",
				evaluate(compiled, "rangedFinal", "()Ljava/lang/String;", null, List.of()));
		assertStringValue("WXYAnhr5S0er6HFlfx3V2IINiQ==:Hello Cipher Update",
				evaluate(compiled, "whole", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testCipherByteStreams() {
		// Compile byte-array stream encryption and decryption without touching the filesystem.
		String compiled = compile("""
						static String run() throws Exception {
						    byte[] key = "0123456789abcdef".getBytes();
						    byte[] iv = "1234567890123456".getBytes();
						    SecretKeySpec keySpec = new SecretKeySpec(key, "AES");
						    IvParameterSpec ivSpec = new IvParameterSpec(iv);
						    Cipher encrypt = Cipher.getInstance("AES/CBC/PKCS5Padding");
						    encrypt.init(1, keySpec, ivSpec);
						    ByteArrayOutputStream encrypted = new ByteArrayOutputStream();
						    CipherOutputStream output = new CipherOutputStream(encrypted, encrypt);
						    byte[] first = "Hello ".getBytes();
						    byte[] second = "Cipher Streams".getBytes();
						    output.write(first);
						    output.write(second, 0, second.length);
						    output.flush();
						    output.close();
						    Cipher decrypt = Cipher.getInstance("AES/CBC/PKCS5Padding");
						    decrypt.init(2, keySpec, ivSpec);
						    ByteArrayInputStream source = new ByteArrayInputStream(encrypted.toByteArray());
						    CipherInputStream input = new CipherInputStream(source, decrypt);
						    byte[] plaintext = input.readAllBytes();
						    input.close();
						    return Base64.getEncoder().encodeToString(encrypted.toByteArray()) + ":" + new String(plaintext);
						}
						""", ByteArrayInputStream.class, ByteArrayOutputStream.class, Cipher.class,
				CipherInputStream.class, CipherOutputStream.class, IvParameterSpec.class,
				SecretKeySpec.class, Base64.class);

		// The stream wrappers must preserve the exact ciphertext and recover the original text.
		assertStringValue("i0KcjvhYv1+icl4ESawRfLgrZLOzWp0ShXKD0KHmBww=:Hello Cipher Streams",
				evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testBase64DestinationArrays() {
		// A number of Base64 methods have overloads that write to a destination array and return the number of bytes written.
		String compiled = compile("""
				static String destination() {
				    byte[] source = "Hello".getBytes();
				    byte[] encoded = new byte[8];
				    int encodedCount = Base64.getEncoder().encode(source, encoded);
				    byte[] decoded = new byte[5];
				    int decodedCount = Base64.getDecoder().decode(encoded, decoded);
				    return encodedCount + ":" + decodedCount + ":" + new String(decoded);
				}
				""", Base64.class);

		// Confirm both destination arrays are visible after host-side writes.
		assertStringValue("8:5:Hello", evaluate(compiled, "destination", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testArrayFillUnknownArrayStaysUnknown() {
		// An array with unknown length or contents is cannot be filled.
		String compiled = compile("""
				static int fill(byte[] data) {
				    Arrays.fill(data, (byte) 1);
				    return 0;
				}
				""", Arrays.class);
		EvaluationResult result = evaluateResult(compiled, "fill", "([B)I", null, List.of(ArrayValue.VAL_BYTES_MAYBE_NULL));
		EvaluationFailureResult failure = assertInstanceOf(EvaluationFailureResult.class, result);
		assertTrue(failure.cause().getCause().getMessage().contains("not a known primitive array"), failure.reason());
	}

	@Test
	void testArrayFillKnownNullThrowsNullPointerException() {
		String compiled = compile("""
				static int fill() {
				    byte[] data = null;
				    Arrays.fill(data, (byte) 1);
				    return 0;
				}
				""", Arrays.class);
		assertEvaluationThrows(compiled, "fill", "()I", "java/lang/NullPointerException");
	}

	@Test
	void testArrayFillRangeErrors() {
		String compiled = compile("""
				static int reversed() {
				    Arrays.fill(new int[2], 2, 1, 0);
				    return 0;
				}
				static int outOfBounds() {
				    Arrays.fill(new int[2], 0, 3, 0);
				    return 0;
				}
				""", Arrays.class);
		assertEvaluationThrows(compiled, "reversed", "()I", "java/lang/IllegalArgumentException");
		assertEvaluationThrows(compiled, "outOfBounds", "()I", "java/lang/ArrayIndexOutOfBoundsException");
	}

	@Test
	void testObjectArrayFillStoreCheck() {
		String compiled = compile("""
				static int fill() {
				    Object[] data = new String[2];
				    Arrays.fill(data, new int[1]);
				    return 0;
				}
				""", Arrays.class);
		assertEvaluationThrows(compiled, "fill", "()I", "java/lang/ArrayStoreException");
	}

	@Test
	void testReferenceArraySortOrdersByNaturalOrder() {
		String compiled = compile("""
				static String run() {
				    String[] strings = {"pear", "apple", "fig"};
				    Arrays.sort(strings);
				    return Arrays.toString(strings);
				}
				""", Arrays.class);
		assertStringValue("[apple, fig, pear]", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testArrayFillHostBackedArrayInPlace() {
		String compiled = compile("""
				static byte[] wipe(byte[] data) {
				    Arrays.fill(data, (byte) 0);
				    return data;
				}
				""", Arrays.class);
		byte[] host = {1, 2, 3};
		ReValue result = evaluate(compiled, "wipe", "([B)[B", null, List.of(new InstancedObjectValue<>(host)));
		assertArrayEquals(new byte[]{0, 0, 0}, host);
		assertArrayEquals(new byte[]{0, 0, 0}, Values.asByteArray(result));
	}

	@Test
	void testArraysSortMixedTypesThrowsClassCast() {
		String compiled = compile("""
				static int mixed() {
				    Object[] values = {"a", Integer.valueOf(1)};
				    Arrays.sort(values);
				    return 0;
				}
				""", Arrays.class);
		assertEvaluationThrows(compiled, "mixed", "()I", "java/lang/ClassCastException");
	}

	@Test
	void testBase64ByteBuffers() {
		String compiled = compile("""
				static String bufferEncode(ByteBuffer input) {
				    ByteBuffer encoded = Base64.getEncoder().encode(input);
				    return new String(encoded.array(), encoded.position(), encoded.remaining());
				}
				static String bufferDecode(ByteBuffer input) {
				    ByteBuffer decoded = Base64.getDecoder().decode(input);
				    return new String(decoded.array(), decoded.position(), decoded.remaining());
				}
				""", Base64.class, ByteBuffer.class);

		// Construct byte-buffers with known content and verify the Base64 encoder/decoder round-trip through the evaluator.
		InstancedObjectValue<ByteBuffer> input = new InstancedObjectValue<>(ByteBuffer.wrap("Hello".getBytes()));
		assertStringValue("SGVsbG8=", evaluate(compiled, "bufferEncode",
				"(Ljava/nio/ByteBuffer;)Ljava/lang/String;", null, List.of(input)));
		input = new InstancedObjectValue<>(ByteBuffer.wrap("SGVsbG8=".getBytes()));
		assertStringValue("Hello", evaluate(compiled, "bufferDecode",
				"(Ljava/nio/ByteBuffer;)Ljava/lang/String;", null, List.of(input)));
	}

	@Test
	void testBase64Streams() {
		// Encoding with byte-array streams
		String compiled = compile("""
				static String streamEncode(ByteArrayOutputStream output) throws Exception {
				    var encoded = Base64.getEncoder().wrap(output);
				    encoded.write('H');
				    encoded.write("el".getBytes(), 0, 2);
				    encoded.write("lo".getBytes());
				    encoded.flush();
				    encoded.close();
				    return new String(output.toByteArray());
				}
				static String streamEncodeCreated() throws Exception {
				    ByteArrayOutputStream output = new ByteArrayOutputStream(8);
				    var encoded = Base64.getEncoder().wrap(output);
				    encoded.write("Hello".getBytes());
				    encoded.close();
				    return new String(output.toByteArray());
				}
				static String streamDecode(ByteArrayInputStream input) throws Exception {
				    return new String(Base64.getDecoder().wrap(input).readAllBytes());
				}
				static String streamDecodeRead(ByteArrayInputStream input) throws Exception {
				    var decoded = Base64.getDecoder().wrap(input);
				    byte[] output = new byte[5];
				    int first = decoded.read(output, 0, 2);
				    int second = decoded.read(output, 2, 3);
				    return first + ":" + second + ":" + new String(output);
				}
				static String streamDecodeCreated() throws Exception {
				    ByteArrayInputStream input = new ByteArrayInputStream("SGVsbG8=".getBytes());
				    return new String(Base64.getDecoder().wrap(input).readAllBytes());
				}
				""", Base64.class, ByteArrayInputStream.class, ByteArrayOutputStream.class);

		// Verify writes through an externally supplied output stream and a stream created in the evaluator.
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		assertStringValue("SGVsbG8=", evaluate(compiled, "streamEncode",
				"(Ljava/io/ByteArrayOutputStream;)Ljava/lang/String;", null,
				List.of(new InstancedObjectValue<>(output))));
		assertStringValue("SGVsbG8=", evaluate(compiled, "streamEncodeCreated",
				"()Ljava/lang/String;", null, List.of()));

		// Verify complete reads and split reads through a wrapped input stream.
		ByteArrayInputStream input = new ByteArrayInputStream("SGVsbG8=".getBytes());
		assertStringValue("Hello", evaluate(compiled, "streamDecode",
				"(Ljava/io/ByteArrayInputStream;)Ljava/lang/String;", null,
				List.of(new InstancedObjectValue<>(input))));
		assertStringValue("2:3:Hello", evaluate(compiled, "streamDecodeRead",
				"(Ljava/io/ByteArrayInputStream;)Ljava/lang/String;", null,
				List.of(new InstancedObjectValue<>(new ByteArrayInputStream("SGVsbG8=".getBytes())))));
		assertStringValue("Hello", evaluate(compiled, "streamDecodeCreated",
				"()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void readNBytesReturnsAtMostTheRequestedCount() {
		// A short read at the end returns the bytes that are left, and a zero count reads nothing.
		String compiled = compile("""
				static byte[] take(InputStream in, int count) throws Exception {
				    return in.readNBytes(count);
				}
				""", InputStream.class);
		String desc = "(Ljava/io/InputStream;I)[B";
		ByteArrayInputStream input = new ByteArrayInputStream(new byte[]{1, 2, 3});
		assertArrayEquals(new byte[]{1, 2}, Values.asByteArray(evaluate(compiled, "take", desc, null, List.of(new InstancedObjectValue<>(input), IntValue.of(2)))));
		assertArrayEquals(new byte[]{3}, Values.asByteArray(evaluate(compiled, "take", desc, null, List.of(new InstancedObjectValue<>(input), IntValue.of(5)))));
		assertArrayEquals(new byte[0], Values.asByteArray(evaluate(compiled, "take", desc, null, List.of(new InstancedObjectValue<>(input), IntValue.of(0)))));
	}

	@Test
	void readNBytesWithNegativeCountThrows() {
		String compiled = compile("""
				static byte[] take(InputStream in, int count) throws Exception {
				    return in.readNBytes(count);
				}
				""", InputStream.class);
		assertByteBufferException(compiled, "take", "(Ljava/io/InputStream;I)[B", "java/lang/IllegalArgumentException",
				new InstancedObjectValue<>(new ByteArrayInputStream(new byte[]{1})), IntValue.of(-1));
	}

	@Test
	void dataInputStreamReadsIntegersBigEndian() {
		String compiled = compile("""
				static int first(InputStream in) throws Exception {
				    return new DataInputStream(in).readInt();
				}
				""", InputStream.class, DataInputStream.class);
		assertIntValue(0x01020304, evaluate(compiled, "first", "(Ljava/io/InputStream;)I", null,
				List.of(new InstancedObjectValue<>(new ByteArrayInputStream(new byte[]{1, 2, 3, 4})))));
	}

	@Test
	void dataInputStreamReadsThroughTheWrappedStream() {
		// The wrapper reads the same stream, so the wrapped stream's position moves on after readInt.
		String compiled = compile("""
				static int headerThenByte(InputStream in) throws Exception {
				    DataInputStream data = new DataInputStream(in);
				    data.readInt();
				    return in.read();
				}
				""", InputStream.class, DataInputStream.class);
		assertIntValue(9, evaluate(compiled, "headerThenByte", "(Ljava/io/InputStream;)I", null,
				List.of(new InstancedObjectValue<>(new ByteArrayInputStream(new byte[]{0, 0, 1, 2, 9})))));
	}

	@Test
	void dataInputStreamReadReturnsUnsignedBytesThenMinusOne() {
		String compiled = compile("""
				static int twice(InputStream in) throws Exception {
				    DataInputStream data = new DataInputStream(in);
				    return data.read() * 1000 + data.read();
				}
				""", InputStream.class, DataInputStream.class);

		// The first byte is 200, read unsigned, and the second read is past the end of the stream.
		assertIntValue(199_999, evaluate(compiled, "twice", "(Ljava/io/InputStream;)I", null,
				List.of(new InstancedObjectValue<>(new ByteArrayInputStream(new byte[]{(byte) 200})))));
	}

	@Test
	void dataInputStreamReadFullyFillsTheArray() {
		String compiled = compile("""
				static byte[] fill(InputStream in) throws Exception {
				    byte[] buffer = new byte[3];
				    new DataInputStream(in).readFully(buffer);
				    return buffer;
				}
				""", InputStream.class, DataInputStream.class);
		assertArrayEquals(new byte[]{7, 8, 9}, Values.asByteArray(evaluate(compiled, "fill", "(Ljava/io/InputStream;)[B", null,
				List.of(new InstancedObjectValue<>(new ByteArrayInputStream(new byte[]{7, 8, 9, 10}))))));
	}

	@Test
	void dataInputStreamReadFullyAtEndThrowsEofException() {
		String compiled = compile("""
				static byte[] fill(InputStream in) throws Exception {
				    byte[] buffer = new byte[3];
				    new DataInputStream(in).readFully(buffer);
				    return buffer;
				}
				""", InputStream.class, DataInputStream.class);
		assertByteBufferException(compiled, "fill", "(Ljava/io/InputStream;)[B", "java/io/EOFException",
				new InstancedObjectValue<>(new ByteArrayInputStream(new byte[]{7, 8})));
	}

	@Test
	void dataInputStreamReadFullyKeepsThePartialBytesWhenItThrows() {
		// The JVM fills the array up to the end of the stream before it throws, so the caught array holds those bytes.
		String compiled = compile("""
				static byte[] partial(InputStream in) throws Exception {
				    byte[] buffer = new byte[3];
				    try {
				        new DataInputStream(in).readFully(buffer);
				    } catch (EOFException ex) {
				        return buffer;
				    }
				    return null;
				}
				""", InputStream.class, DataInputStream.class, EOFException.class);
		assertArrayEquals(new byte[]{7, 8, 0}, Values.asByteArray(evaluate(compiled, "partial", "(Ljava/io/InputStream;)[B", null,
				List.of(new InstancedObjectValue<>(new ByteArrayInputStream(new byte[]{7, 8}))))));
	}

	@Test
	void inputStreamSkipAndAvailableFollowTheHost() {
		String compiled = compile("""
				static int skipThenAvailable(InputStream in) throws Exception {
				    long skipped = in.skip(2);
				    return (int) skipped * 10 + in.available();
				}
				""", InputStream.class);

		// Two bytes are skipped and three are left.
		assertIntValue(23, evaluate(compiled, "skipThenAvailable", "(Ljava/io/InputStream;)I", null,
				List.of(new InstancedObjectValue<>(new ByteArrayInputStream(new byte[]{1, 2, 3, 4, 5})))));
	}

	@Test
	void inputStreamSkipNBytesAtEndThrowsEofException() {
		String compiled = compile("""
				static int skipPastTheEnd(InputStream in) throws Exception {
				    in.skipNBytes(10);
				    return 0;
				}
				""", InputStream.class);

		// Cannot read 10 bytes from a stream that only has 3, so the skipNBytes call throws an EOFException.
		assertByteBufferException(compiled, "skipPastTheEnd", "(Ljava/io/InputStream;)I", "java/io/EOFException",
				new InstancedObjectValue<>(new ByteArrayInputStream(new byte[]{1, 2, 3})));
	}

	@Test
	void inputStreamReadNBytesIntoARangeFillsOnlyThatRange() {
		String compiled = compile("""
				static int count(InputStream in) throws Exception {
				    byte[] buffer = {9, 9, 9, 9, 9};
				    return in.readNBytes(buffer, 1, 3);
				}
				static byte[] contents(InputStream in) throws Exception {
				    byte[] buffer = {9, 9, 9, 9, 9};
				    in.readNBytes(buffer, 1, 3);
				    return buffer;
				}
				""", InputStream.class);

		// Only two bytes are left, so the count is short and the slots after them keep their values.
		assertIntValue(2, evaluate(compiled, "count", "(Ljava/io/InputStream;)I", null,
				List.of(new InstancedObjectValue<>(new ByteArrayInputStream(new byte[]{1, 2})))));
		assertArrayEquals(new byte[]{9, 1, 2, 9, 9}, Values.asByteArray(evaluate(compiled, "contents", "(Ljava/io/InputStream;)[B", null,
				List.of(new InstancedObjectValue<>(new ByteArrayInputStream(new byte[]{1, 2}))))));
	}

	@Test
	void inputStreamReadIntoAnArrayFillsOnlyWhatWasRead() {
		String compiled = compile("""
				static byte[] whole(InputStream in) throws Exception {
				    byte[] buffer = {9, 9, 9, 9};
				    in.read(buffer);
				    return buffer;
				}
				static byte[] range(InputStream in) throws Exception {
				    byte[] buffer = {9, 9, 9, 9};
				    in.read(buffer, 1, 3);
				    return buffer;
				}
				""", InputStream.class);

		// The stream has two bytes, so each read fills two slots and leaves the rest of the array alone.
		assertArrayEquals(new byte[]{1, 2, 9, 9}, Values.asByteArray(evaluate(compiled, "whole", "(Ljava/io/InputStream;)[B", null,
				List.of(new InstancedObjectValue<>(new ByteArrayInputStream(new byte[]{1, 2}))))));
		assertArrayEquals(new byte[]{9, 1, 2, 9}, Values.asByteArray(evaluate(compiled, "range", "(Ljava/io/InputStream;)[B", null,
				List.of(new InstancedObjectValue<>(new ByteArrayInputStream(new byte[]{1, 2}))))));
	}

	@Test
	void inputStreamTransferToCopiesIntoTheOutputStream() {
		String compiled = compile("""
				static long copy(InputStream in, OutputStream out) throws Exception {
				    return in.transferTo(out);
				}
				""", InputStream.class, OutputStream.class);

		// The transferTo call copies all four bytes from the input stream into the output stream.
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		assertLongValue(4, evaluate(compiled, "copy", "(Ljava/io/InputStream;Ljava/io/OutputStream;)J", null,
				List.of(new InstancedObjectValue<>(new ByteArrayInputStream(new byte[]{1, 2, 3, 4})),
						new InstancedObjectValue<>(output))));
		assertArrayEquals(new byte[]{1, 2, 3, 4}, output.toByteArray());
	}

	@Test
	void inputStreamMarkAndResetRewindTheStream() {
		String compiled = compile("""
				static int markedRead(InputStream in) throws Exception {
				    int supported = in.markSupported() ? 1000 : 0;
				    in.mark(10);
				    in.read();
				    in.read();
				    in.reset();
				    return supported + in.read();
				}
				""", InputStream.class);

		// ByteArrayInputStream supports marks, so the reset returns to the first byte.
		assertIntValue(1007, evaluate(compiled, "markedRead", "(Ljava/io/InputStream;)I", null,
				List.of(new InstancedObjectValue<>(new ByteArrayInputStream(new byte[]{7, 8, 9})))));
	}

	@Test
	void knownNullConstructorArgumentReachesTheHost() {
		// The wrapper accepts null, so the JDK's own null handling fails on the first read.
		String compiled = compile("""
				static int run() throws Exception {
				    return new DataInputStream(null).readInt();
				}
				""", DataInputStream.class);
		assertByteBufferException(compiled, "run", "()I", "java/lang/NullPointerException");
	}

	@Test
	void knownNullStaticArgumentReachesTheHost() {
		String compiled = compile("""
				static String run() throws Exception {
				    return DataInputStream.readUTF(null);
				}
				""", DataInputStream.class);
		assertByteBufferException(compiled, "run", "()Ljava/lang/String;", "java/lang/NullPointerException");
	}

	@Test
	void knownNullInstanceArgumentReachesTheHost() {
		String compiled = compile("""
				static long run() throws Exception {
				    return new ByteArrayInputStream(new byte[]{1}).transferTo(null);
				}
				""", ByteArrayInputStream.class);
		assertByteBufferException(compiled, "run", "()J", "java/lang/NullPointerException");
	}

	@Test
	void evaluatorOnlyStreamArgumentAbortsEvaluation() {
		// The argument has no host stream to wrap, so the call cannot be modeled and evaluation must stop.
		String compiled = compile("""
				static int first(InputStream in) throws Exception {
				    return new DataInputStream(in).readInt();
				}
				""", InputStream.class, DataInputStream.class);
		EvaluationResult result = evaluateResult(compiled, "first", "(Ljava/io/InputStream;)I", null,
				List.of(new InstancedObjectValue<>(Type.getObjectType("java/io/InputStream"))));
		assertInstanceOf(EvaluationFailureResult.class, result);
	}

	@Test
	void unknownStreamArgumentAbortsEvaluation() {
		String compiled = compile("""
				static int first(InputStream in) throws Exception {
				    return new DataInputStream(in).readInt();
				}
				""", InputStream.class, DataInputStream.class);
		EvaluationResult result = evaluateResult(compiled, "first", "(Ljava/io/InputStream;)I", null,
				List.of(ObjectValue.object(Type.getObjectType("java/io/InputStream"), Nullness.NOT_NULL)));
		assertInstanceOf(EvaluationFailureResult.class, result);
	}

	@Test
	void unknownArgumentAbortsAnInstanceHandler() {
		String compiled = compile("""
				static long copy(OutputStream out) throws Exception {
				    return new ByteArrayInputStream(new byte[]{1}).transferTo(out);
				}
				""", ByteArrayInputStream.class, OutputStream.class);
		EvaluationResult result = evaluateResult(compiled, "copy", "(Ljava/io/OutputStream;)J", null,
				List.of(ObjectValue.object(Type.getObjectType("java/io/OutputStream"), Nullness.NOT_NULL)));
		assertInstanceOf(EvaluationFailureResult.class, result);
	}

	@Test
	void unknownArgumentAbortsAStaticHandler() {
		String compiled = compile("""
				static String read(DataInput in) throws Exception {
				    return DataInputStream.readUTF(in);
				}
				""", DataInput.class, DataInputStream.class);
		EvaluationResult result = evaluateResult(compiled, "read", "(Ljava/io/DataInput;)Ljava/lang/String;", null,
				List.of(ObjectValue.object(Type.getObjectType("java/io/DataInput"), Nullness.NOT_NULL)));
		assertInstanceOf(EvaluationFailureResult.class, result);
	}

	@Test
	void everyStreamOwnerReachesTheSameHandlers() {
		String compiled = compile("""
						static int viaByteArray(ByteArrayInputStream in) throws Exception {
						    return in.available() * 100 + in.read();
						}
						static int viaFilter(FilterInputStream in) throws Exception {
						    return in.available() * 100 + in.read();
						}
						static int viaBuffered(BufferedInputStream in) throws Exception {
						    return in.available() * 100 + in.read();
						}
						static int viaData(DataInputStream in) throws Exception {
						    return in.available() * 100 + in.read();
						}
						static int viaInput(InputStream in) throws Exception {
						    return in.available() * 100 + in.read();
						}
						""",
				ByteArrayInputStream.class,
				FilterInputStream.class,
				BufferedInputStream.class,
				DataInputStream.class,
				InputStream.class);

		byte[] data = {5, 6, 7};
		assertIntValue(305, evaluate(compiled, "viaByteArray", "(Ljava/io/ByteArrayInputStream;)I", null, List.of(new InstancedObjectValue<>(new ByteArrayInputStream(data)))));
		assertIntValue(305, evaluate(compiled, "viaFilter", "(Ljava/io/FilterInputStream;)I", null, List.of(new InstancedObjectValue<>(new BufferedInputStream(new ByteArrayInputStream(data))))));
		assertIntValue(305, evaluate(compiled, "viaBuffered", "(Ljava/io/BufferedInputStream;)I", null, List.of(new InstancedObjectValue<>(new BufferedInputStream(new ByteArrayInputStream(data))))));
		assertIntValue(305, evaluate(compiled, "viaData", "(Ljava/io/DataInputStream;)I", null, List.of(new InstancedObjectValue<>(new DataInputStream(new ByteArrayInputStream(data))))));
		assertIntValue(305, evaluate(compiled, "viaInput", "(Ljava/io/InputStream;)I", null, List.of(new InstancedObjectValue<>(new ByteArrayInputStream(data)))));
	}

	@Test
	void dataInputPrimitivesReadBackWhatWasWritten() throws IOException {
		String compiled = compile("""
				static boolean readBoolean(DataInput in) throws Exception { return in.readBoolean(); }
				static byte readByte(DataInput in) throws Exception { return in.readByte(); }
				static int readUnsignedByte(DataInput in) throws Exception { return in.readUnsignedByte(); }
				static short readShort(DataInput in) throws Exception { return in.readShort(); }
				static int readUnsignedShort(DataInput in) throws Exception { return in.readUnsignedShort(); }
				static char readChar(DataInput in) throws Exception { return in.readChar(); }
				static int readInt(DataInput in) throws Exception { return in.readInt(); }
				static long readLong(DataInput in) throws Exception { return in.readLong(); }
				static float readFloat(DataInput in) throws Exception { return in.readFloat(); }
				static double readDouble(DataInput in) throws Exception { return in.readDouble(); }
				static String readUTF(DataInput in) throws Exception { return in.readUTF(); }
				""", DataInput.class);

		assertIntValue(1, evaluate(compiled, "readBoolean", "(Ljava/io/DataInput;)Z", null, List.of(dataInput(out -> out.writeBoolean(true)))));
		assertIntValue(-5, evaluate(compiled, "readByte", "(Ljava/io/DataInput;)B", null, List.of(dataInput(out -> out.writeByte(-5)))));
		assertIntValue(251, evaluate(compiled, "readUnsignedByte", "(Ljava/io/DataInput;)I", null, List.of(dataInput(out -> out.writeByte(-5)))));
		assertIntValue(-300, evaluate(compiled, "readShort", "(Ljava/io/DataInput;)S", null, List.of(dataInput(out -> out.writeShort(-300)))));
		assertIntValue(65236, evaluate(compiled, "readUnsignedShort", "(Ljava/io/DataInput;)I", null, List.of(dataInput(out -> out.writeShort(-300)))));
		assertIntValue('Z', evaluate(compiled, "readChar", "(Ljava/io/DataInput;)C", null, List.of(dataInput(out -> out.writeChar('Z')))));
		assertIntValue(0x7F00FF01, evaluate(compiled, "readInt", "(Ljava/io/DataInput;)I", null, List.of(dataInput(out -> out.writeInt(0x7F00FF01)))));
		assertLongValue(-1234567890123L, evaluate(compiled, "readLong", "(Ljava/io/DataInput;)J", null, List.of(dataInput(out -> out.writeLong(-1234567890123L)))));
		assertFloatValue(1.5f, evaluate(compiled, "readFloat", "(Ljava/io/DataInput;)F", null, List.of(dataInput(out -> out.writeFloat(1.5f)))));
		assertDoubleValue(-2.25, evaluate(compiled, "readDouble", "(Ljava/io/DataInput;)D", null, List.of(dataInput(out -> out.writeDouble(-2.25)))));
		assertStringValue("héllo", evaluate(compiled, "readUTF", "(Ljava/io/DataInput;)Ljava/lang/String;", null, List.of(dataInput(out -> out.writeUTF("héllo")))));
	}

	@Test
	void dataInputReadLineStopsAtNewlineAndReturnsNullAtEnd() throws IOException {
		String compiled = compile("""
				static String line(DataInput in) throws Exception {
				    return in.readLine();
				}
				""", DataInput.class);
		assertStringValue("ab", evaluate(compiled, "line", "(Ljava/io/DataInput;)Ljava/lang/String;", null, List.of(dataInput(out -> out.writeBytes("ab\ncd")))));

		ObjectValue atEnd = assertInstanceOf(ObjectValue.class, evaluate(compiled, "line", "(Ljava/io/DataInput;)Ljava/lang/String;", null, List.of(dataInput(out -> {}))));
		assertTrue(atEnd.isNull());
	}

	@Test
	void dataInputSkipBytesAndReadFullyRange() throws IOException {
		String compiled = compile("""
				static int skipPastTheEnd(DataInput in) throws Exception {
				    return in.skipBytes(10);
				}
				static byte[] range(DataInput in) throws Exception {
				    byte[] buffer = {9, 9, 9, 9};
				    in.readFully(buffer, 1, 2);
				    return buffer;
				}
				static byte[] partialRange(DataInput in) throws Exception {
				    byte[] buffer = {9, 9, 9, 9};
				    try {
				        in.readFully(buffer, 1, 2);
				    } catch (EOFException ex) {
				        return buffer;
				    }
				    return null;
				}
				""", DataInput.class, EOFException.class);

		// The skipBytes call returns the number of bytes actually skipped, which is the length of the stream.
		assertIntValue(3, evaluate(compiled, "skipPastTheEnd", "(Ljava/io/DataInput;)I", null, List.of(dataInput(out -> out.write(new byte[]{1, 2, 3})))));
		assertArrayEquals(new byte[]{9, 1, 2, 9}, Values.asByteArray(evaluate(compiled, "range", "(Ljava/io/DataInput;)[B", null, List.of(dataInput(out -> out.write(new byte[]{1, 2, 3}))))));

		// The byte read before the end of the stream stays in the array, and the slot after it keeps its value.
		assertArrayEquals(new byte[]{9, 1, 9, 9}, Values.asByteArray(evaluate(compiled, "partialRange", "(Ljava/io/DataInput;)[B", null, List.of(dataInput(out -> out.writeByte(1))))));
	}

	@Test
	void dataInputStaticReadUtfReadsFromTheGivenInput() throws IOException {
		String compiled = compile("""
				static String read(DataInput in) throws Exception {
				    return DataInputStream.readUTF(in);
				}
				""", DataInput.class, DataInputStream.class);

		assertStringValue("héllo", evaluate(compiled, "read", "(Ljava/io/DataInput;)Ljava/lang/String;", null,
				List.of(dataInput(out -> out.writeUTF("héllo")))));
	}

	@Nonnull
	private static ReValue dataInput(@Nonnull DataWriter writer) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(bytes)) {
			writer.write(out);
		}
		return new InstancedObjectValue<>(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
	}

	@FunctionalInterface
	private interface DataWriter {
		void write(@Nonnull DataOutputStream out) throws IOException;
	}

	@Test
	void testBase64InvalidInput() {
		// Bad base64 usage
		String compiled = compile("""
				static String invalid() {
				    return new String(Base64.getDecoder().decode("%%%"));
				}
				""", Base64.class);

		// We should get the expected illegal argument exception from the decoder, not a generic evaluation failure.
		EvaluationResult invalid = evaluateResult(compiled, "invalid", "()Ljava/lang/String;", null, List.of());
		EvaluationThrowsResult thrown = assertInstanceOf(EvaluationThrowsResult.class, invalid);
		ThrowableValue exception = assertInstanceOf(ThrowableValue.class, thrown.exception());
		assertEquals("java/lang/IllegalArgumentException", exception.type().getInternalName());
	}

	@Test
	void testByteBufferFactories() {
		// Compile each factory independently so capacity, range, and directness assertions stay local.
		String compiled = compile("""
				static ByteBuffer wrapped() { return ByteBuffer.wrap(new byte[] { 1, 2, 3, 4 }); }
				static ByteBuffer ranged() { return ByteBuffer.wrap(new byte[] { 1, 2, 3, 4 }, 1, 2); }
				static ByteBuffer allocated() { return ByteBuffer.allocate(4); }
				static ByteBuffer direct() { return ByteBuffer.allocateDirect(4); }
				""", ByteBuffer.class);

		// A plain wrap starts at zero and exposes the whole backing array.
		InstancedObjectValue<ByteBuffer> wrapped = assertInstanceOf(InstancedObjectValue.class,
				evaluate(compiled, "wrapped", "()Ljava/nio/ByteBuffer;", null, List.of()));
		assertEquals(4, wrapped.getRealInstance().capacity());
		assertEquals(0, wrapped.getRealInstance().position());
		assertEquals(4, wrapped.getRealInstance().limit());

		// A ranged wrap preserves the requested position and limit over the same capacity.
		InstancedObjectValue<ByteBuffer> ranged = assertInstanceOf(InstancedObjectValue.class,
				evaluate(compiled, "ranged", "()Ljava/nio/ByteBuffer;", null, List.of()));
		assertEquals(4, ranged.getRealInstance().capacity());
		assertEquals(1, ranged.getRealInstance().position());
		assertEquals(3, ranged.getRealInstance().limit());

		// Heap allocation and direct allocation must remain distinguishable host-backed results.
		InstancedObjectValue<ByteBuffer> allocated = assertInstanceOf(InstancedObjectValue.class,
				evaluate(compiled, "allocated", "()Ljava/nio/ByteBuffer;", null, List.of()));
		assertEquals(4, allocated.getRealInstance().capacity());
		assertFalse(allocated.getRealInstance().isDirect());
		InstancedObjectValue<ByteBuffer> direct = assertInstanceOf(InstancedObjectValue.class,
				evaluate(compiled, "direct", "()Ljava/nio/ByteBuffer;", null, List.of()));
		assertEquals(4, direct.getRealInstance().capacity());
		assertTrue(direct.getRealInstance().isDirect());
	}

	@Test
	void testByteBufferStateAndBacking() {
		// Compile state transitions and backing-array queries together because both inspect the same receiver contract.
		// TLDR: "Random bullshit, go!"
		String compiled = compile("""
				static String state(ByteBuffer buffer) {
				    buffer.position(2);
				    buffer.limit(6);
				    buffer.mark();
				    buffer.position(4);
				    buffer.reset();
				    int marked = buffer.position();
				    buffer.clear();
				    int cleared = buffer.position() + buffer.limit();
				    buffer.position(3);
				    buffer.flip();
				    int flippedPosition = buffer.position();
				    int flippedLimit = buffer.limit();
				    buffer.rewind();
				    int rewoundPosition = buffer.position();
				    buffer.position(1);
				    buffer.compact();
				    return buffer.capacity() + ":" + marked + ":" + cleared + ":" + flippedPosition + ":" +
				            flippedLimit + ":" + rewoundPosition + ":" + buffer.position() + ":" + buffer.limit() + ":" +
				            buffer.remaining() + ":" + buffer.hasRemaining();
				}
				static String backing(ByteBuffer buffer) {
				    return buffer.isDirect() + ":" + buffer.isReadOnly() + ":" + buffer.hasArray() + ":" +
				            buffer.arrayOffset() + ":" + buffer.array().length;
				}
				""", ByteBuffer.class);

		// Mark/reset, clear, flip, rewind, and compact must all update the host receiver in order.
		assertStringValue("8:2:8:0:3:0:2:8:6:true", evaluate(compiled, "state",
				"(Ljava/nio/ByteBuffer;)Ljava/lang/String;", null,
				List.of(new InstancedObjectValue<>(ByteBuffer.allocate(8)))));

		// Heap buffers expose their backing array while remaining non-direct and writable.
		assertStringValue("false:false:true:0:4", evaluate(compiled, "backing",
				"(Ljava/nio/ByteBuffer;)Ljava/lang/String;", null,
				List.of(new InstancedObjectValue<>(ByteBuffer.wrap(new byte[4])))));
	}

	@Test
	void testByteBufferPrimitiveAccess() {
		// Compile absolute writes and relative reads with fixed-width values at non-overlapping offsets.
		String compiled = compile("""
				static String primitives(ByteBuffer buffer, ByteOrder order) {
				    buffer.order(order);
				    buffer.put(0, (byte) 1);
				    buffer.putChar(1, 'A');
				    buffer.putShort(3, (short) 4660);
				    buffer.putInt(5, 16909060);
				    buffer.putLong(9, 72623859790382856L);
				    buffer.putFloat(17, 1.5f);
				    buffer.putDouble(21, 2.5d);
				    char relativeChar;
				    short relativeShort;
				    int relativeInt;
				    long relativeLong;
				    float relativeFloat;
				    double relativeDouble;
				    buffer.position(1);
				    relativeChar = buffer.getChar();
				    relativeShort = buffer.getShort();
				    relativeInt = buffer.getInt();
				    relativeLong = buffer.getLong();
				    relativeFloat = buffer.getFloat();
				    relativeDouble = buffer.getDouble();
				    return buffer.get(0) + ":" + buffer.getChar(1) + ":" + buffer.getShort(3) + ":" +
				            buffer.getInt(5) + ":" + buffer.getLong(9) + ":" + buffer.getFloat(17) + ":" +
				            buffer.getDouble(21) + ":" + relativeChar + ":" + relativeShort + ":" + relativeInt + ":" +
				            relativeLong + ":" + relativeFloat + ":" + relativeDouble;
				}
				""", ByteBuffer.class, ByteOrder.class);

		// Exact values prove both relative and absolute primitive access use the selected byte order.
		assertStringValue("1:A:4660:16909060:72623859790382856:1.5:2.5:A:4660:16909060:72623859790382856:1.5:2.5",
				evaluate(compiled, "primitives",
						"(Ljava/nio/ByteBuffer;Ljava/nio/ByteOrder;)Ljava/lang/String;", null,
						List.of(new InstancedObjectValue<>(ByteBuffer.allocate(32)),
								new InstancedObjectValue<>(ByteOrder.BIG_ENDIAN))));
	}

	@Test
	void testByteBufferFluentMutationsAndOrder() {
		// Compile fluent writes and order changes separately from the primitive value matrix.
		String compiled = compile("""
				static String fluent(ByteBuffer buffer) {
				    boolean same = buffer.put((byte) 7) == buffer;
				    return same + ":" + buffer.position();
				}
				static String order(ByteBuffer buffer, ByteOrder order) {
				    buffer.order(order);
				    return buffer.order().toString() + ":" + (buffer.put(0, (byte) 8) == buffer);
				}
				""", ByteBuffer.class, ByteOrder.class);

		// Fluent mutations must return the original evaluator-backed receiver and advance relative position.
		assertStringValue("true:1", evaluate(compiled, "fluent",
				"(Ljava/nio/ByteBuffer;)Ljava/lang/String;", null,
				List.of(new InstancedObjectValue<>(ByteBuffer.allocate(4)))));

		// order(ByteOrder) is also fluent, while order() exposes a host-backed ByteOrder result.
		assertStringValue("LITTLE_ENDIAN:true", evaluate(compiled, "order",
				"(Ljava/nio/ByteBuffer;Ljava/nio/ByteOrder;)Ljava/lang/String;", null,
				List.of(new InstancedObjectValue<>(ByteBuffer.allocate(4)),
						new InstancedObjectValue<>(ByteOrder.LITTLE_ENDIAN))));
	}

	@Test
	void testByteBufferBulkGets() {
		// Compile all four array-writing get() variants.
		String compiled = compile("""
				static String bulkGets(ByteBuffer input) {
				    byte[] relative = new byte[3];
				    input.position(0);
				    input.get(relative);
				    int relativePosition = input.position();
				    byte[] ranged = new byte[] { 99, 99, 99, 99 };
				    input.position(0);
				    input.get(ranged, 1, 2);
				    byte[] absolute = new byte[3];
				    input.get(1, absolute);
				    byte[] absoluteRanged = new byte[] { 99, 99, 99, 99 };
				    input.get(2, absoluteRanged, 1, 2);
				    return relative[0] + "," + relative[1] + "," + relative[2] + ":" +
				            ranged[0] + "," + ranged[1] + "," + ranged[2] + "," + ranged[3] + ":" +
				            absolute[0] + "," + absolute[1] + "," + absolute[2] + ":" +
				            absoluteRanged[0] + "," + absoluteRanged[1] + "," + absoluteRanged[2] + "," +
				            absoluteRanged[3] + ":" + relativePosition;
				}
				""", ByteBuffer.class);

		// Bulk get operations use ReFrame.replaceValue()
		// So we should see the host-backed array values updated and the relative position advanced as expected.
		assertStringValue("10,11,12:99,10,11,99:11,12,13:99,12,13,99:3",
				evaluate(compiled, "bulkGets",
						"(Ljava/nio/ByteBuffer;)Ljava/lang/String;", null,
						List.of(new InstancedObjectValue<>(ByteBuffer.wrap(new byte[]{10, 11, 12, 13})))));
	}

	@Test
	void testByteBufferBulkPuts() {
		String compiled = compile("""
				static String putArrays() {
					// Relative puts advance the source and target
				    ByteBuffer relative = ByteBuffer.allocate(6);
				    relative.put(new byte[] { 1, 2 });
				    relative.put(new byte[] { 3, 4, 5 }, 1, 2);
				
				    // Absolute puts leave both positions unchanged
				    ByteBuffer absolute = ByteBuffer.allocate(5);
				    absolute.put(1, new byte[] { 6, 7 });
				    absolute.put(2, new byte[] { 8, 9, 10 }, 1, 2);
				    return relative.position() + ":" + relative.get(0) + "," + relative.get(1) + "," +
				            relative.get(2) + "," + relative.get(3) + ":" + absolute.position() + ":" +
				            absolute.get(0) + "," + absolute.get(1) + "," + absolute.get(2) + "," +
				            absolute.get(3) + "," + absolute.get(4);
				}
				static String putBuffers() {
				    ByteBuffer target = ByteBuffer.allocate(4);
				    ByteBuffer source = ByteBuffer.wrap(new byte[] { 11, 12, 13 });
				    target.put(source);
				
				    ByteBuffer absoluteTarget = ByteBuffer.allocate(4);
				    ByteBuffer absoluteSource = ByteBuffer.wrap(new byte[] { 21, 22, 23 });
				
				    absoluteTarget.put(1, absoluteSource, 1, 2);
				
				    return target.position() + ":" + source.position() + ":" + target.get(0) + "," +
				            target.get(1) + "," + target.get(2) + ":" + absoluteTarget.position() + ":" +
				            absoluteSource.position() + ":" + absoluteTarget.get(0) + "," +
				            absoluteTarget.get(1) + "," + absoluteTarget.get(2) + "," + absoluteTarget.get(3);
				}
				""", ByteBuffer.class);

		// Array puts must preserve relative positions and write only the requested absolute ranges.
		assertStringValue("4:1,2,4,5:0:0,6,9,10,0",
				evaluate(compiled, "putArrays", "()Ljava/lang/String;", null, List.of()));

		// Relative buffer puts advance the source and target.
		// Absolute buffer puts leave both positions unchanged.
		assertStringValue("3:3:11,12,13:0:0:0,22,23,0",
				evaluate(compiled, "putBuffers", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testByteBufferDistinctResults() {
		String compiled = compile("""
				static ByteBuffer duplicate(ByteBuffer buffer) { return buffer.duplicate(); }
				static ByteBuffer slice(ByteBuffer buffer) { return buffer.slice(1, 2); }
				static ByteBuffer aligned(ByteBuffer buffer) { return buffer.alignedSlice(1); }
				static ByteBuffer readOnly(ByteBuffer buffer) { return buffer.asReadOnlyBuffer(); }
				static int readPosition(ByteBuffer buffer) { return buffer.position(); }
				""", ByteBuffer.class);

		// The duplicate() creates an independent position/limit state while sharing content with the original.
		InstancedObjectValue<ByteBuffer> input = new InstancedObjectValue<>(ByteBuffer.wrap(new byte[]{1, 2, 3, 4}));
		InstancedObjectValue<ByteBuffer> duplicate = assertInstanceOf(InstancedObjectValue.class,
				evaluate(compiled, "duplicate", "(Ljava/nio/ByteBuffer;)Ljava/nio/ByteBuffer;", null, List.of(input)));
		assertNotSame(input, duplicate);
		assertEquals(4, duplicate.getRealInstance().capacity());
		assertEquals(0, duplicate.getRealInstance().position());
		duplicate.getRealInstance().put(0, (byte) 9);
		assertEquals(9, input.getRealInstance().get(0));
		assertIntValue(0, evaluate(compiled, "readPosition",
				"(Ljava/nio/ByteBuffer;)I", null, List.of(duplicate)));

		// slice() is a distinct host-backed view with the requested content window.
		InstancedObjectValue<ByteBuffer> slice = assertInstanceOf(InstancedObjectValue.class,
				evaluate(compiled, "slice", "(Ljava/nio/ByteBuffer;)Ljava/nio/ByteBuffer;", null, List.of(input)));
		assertEquals(2, slice.getRealInstance().capacity());
		assertEquals(2, slice.getRealInstance().get(0));

		// aligned() must also produce distinct host-backed results with the expected properties.
		InstancedObjectValue<ByteBuffer> aligned = assertInstanceOf(InstancedObjectValue.class,
				evaluate(compiled, "aligned", "(Ljava/nio/ByteBuffer;)Ljava/nio/ByteBuffer;", null, List.of(input)));
		assertEquals(4, aligned.getRealInstance().capacity());

		// readOnly() must also produce distinct host-backed results with the expected properties.
		InstancedObjectValue<ByteBuffer> readOnly = assertInstanceOf(InstancedObjectValue.class,
				evaluate(compiled, "readOnly", "(Ljava/nio/ByteBuffer;)Ljava/nio/ByteBuffer;", null, List.of(input)));
		assertTrue(readOnly.getRealInstance().isReadOnly());
	}

	@Test
	void testByteBufferExceptions() {
		// Bunch of example bad ByteBuffer usage that should produce exceptions.
		String compiled = compile("""
				static ByteBuffer negativeAllocation() { return ByteBuffer.allocate(-1); }
				static ByteBuffer invalidWrap() { return ByteBuffer.wrap(new byte[] { 1 }, 1, 2); }
				static byte invalidAbsolute(ByteBuffer buffer) { return buffer.get(4); }
				static byte[] directArray() { return ByteBuffer.allocateDirect(1).array(); }
				static ByteBuffer readOnlyWrite(ByteBuffer buffer) { return buffer.asReadOnlyBuffer().put(0, (byte) 1); }
				""", ByteBuffer.class);

		// Negative capacities are rejected by the allocation factory.
		assertByteBufferException(compiled, "negativeAllocation", "()Ljava/nio/ByteBuffer;",
				"java/lang/IllegalArgumentException");

		// Invalid wrap ranges and absolute indexes retain their modeled index exception.
		assertByteBufferException(compiled, "invalidWrap", "()Ljava/nio/ByteBuffer;",
				"java/lang/IndexOutOfBoundsException");
		assertByteBufferException(compiled, "invalidAbsolute", "(Ljava/nio/ByteBuffer;)B",
				"java/lang/IndexOutOfBoundsException", new InstancedObjectValue<>(ByteBuffer.allocate(4)));

		// Direct buffers have no accessible array, and read-only views reject writes.
		assertByteBufferException(compiled, "directArray", "()[B",
				"java/lang/UnsupportedOperationException");
		assertByteBufferException(compiled, "readOnlyWrite", "(Ljava/nio/ByteBuffer;)Ljava/nio/ByteBuffer;",
				"java/nio/ReadOnlyBufferException", new InstancedObjectValue<>(ByteBuffer.allocate(4)));
	}

	@Test
	void testArrayList() {
		String compiled = compile("""
				static String helloWorld() {
				    List<String> strings = new ArrayList<>();
				    strings.add("World");
				    strings.add(0, "Hello");
				    CharSequence[] arr = new CharSequence[strings.size()];
				    for (int i = 0; i < strings.size(); i++) arr[i] = strings.get(i);
				    return String.join(" ", arr);
				}
				""", List.class, ArrayList.class);
		ReValue retVal = evaluate(compiled, "helloWorld", "()Ljava/lang/String;", null, List.of());
		assertStringValue("Hello World", retVal);
	}

	@Test
	void testListOf() {
		String compiled = compile("""
				static String run() {
				    List<String> values = List.of("a", "b");
				    return values.get(1);
				}
				""", List.class);
		assertStringValue("b", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testCopyOfArrayListOfListOf() {
		// Yeah that name's a mouth-full ain't it?
		String compiled = compile("""
				static String run() {
				    String[] source = {"a", "b"};
				    List<String> values = List.copyOf(new ArrayList<>(List.of(source)));
				    return values.get(1);
				}
				""", ArrayList.class, List.class);
		assertStringValue("b", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testSetOfAndCopyOfUniqueness() {
		String compiled = compile("""
				static String run() {
				    Set<String> values = Set.of("a", "b");
				    Set<String> copy = Set.copyOf(new ArrayList<>(List.of("a", "b", "a")));
				    return values.size() + ":" + values.contains("b") + ":" + copy.size();
				}
				""", Set.class, List.class, ArrayList.class);
		assertStringValue("2:true:2", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testSetOfDuplicateFailure() {
		String compiled = compile("""
				static Set<String> run() {
				    return Set.of("a", "a");
				}
				""", Set.class);
		assertEvaluationThrows(compiled, "run", "()Ljava/util/Set;", "java/lang/IllegalArgumentException");
	}

	@Test
	void testMapFactoriesAndCopyOf() {
		String compiled = compile("""
				static String run() {
				    Map<String, String> values = Map.of("a", "one", "b", "two");
				    Map.Entry<String, String> entry = Map.entry("c", "three");
				    Map<String, String> entries = Map.ofEntries(entry);
				    Map<String, String> copy = Map.copyOf(values);
				    return values.get("b") + ":" + entries.get("c") + ":" + copy.get("a");
				}
				""", Map.class);
		assertStringValue("two:three:one", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testCollectionsBasicFactories() {
		String compiled = compile("""
				static String run() {
				    return Collections.emptyList().size() + ":"
				            + Collections.singleton("a").contains("a") + ":"
				            + Collections.singletonList("b").get(0) + ":"
				            + Collections.singletonMap("c", "d").get("c") + ":"
				            + Collections.nCopies(2, "e").get(1);
				}
				""", Collections.class);
		assertStringValue("0:true:b:d:e", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testUnmodifiableListReads() {
		String compiled = compile("""
				static String run() {
				    List<String> values = Collections.unmodifiableList(new ArrayList<>(List.of("a", "b")));
				    return values.size() + ":" + values.get(1);
				}
				""", Collections.class, ArrayList.class, List.class);
		assertStringValue("2:b", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testUnmodifiableListMutationFailure() {
		String compiled = compile("""
				static boolean run() {
				    List<String> values = Collections.unmodifiableList(new ArrayList<>(List.of("a")));
				    return values.add("b");
				}
				""", Collections.class, ArrayList.class, List.class);
		assertEvaluationThrows(compiled, "run", "()Z", "java/lang/UnsupportedOperationException");
	}

	@Test
	void testUnmodifiableSetAndMapReads() {
		String compiled = compile("""
				static String run() {
				    Set<String> set = Collections.unmodifiableSet(Set.of("a"));
				    Map<String, String> map = Collections.unmodifiableMap(Map.of("b", "c"));
				    return set.contains("a") + ":" + map.get("b");
				}
				""", Collections.class, Set.class, Map.class);
		assertStringValue("true:c", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testUnmodifiableSetAndMapMutationFailures() {
		String compiled = compile("""
				static boolean runSet() {
				    Collections.unmodifiableSet(Set.of("a")).clear();
				    return false;
				}
				static boolean runMap() {
				    Collections.unmodifiableMap(Map.of("a", "b")).clear();
				    return false;
				}
				""", Collections.class, Set.class, Map.class);
		assertEvaluationThrows(compiled, "runSet", "()Z", "java/lang/UnsupportedOperationException");
		assertEvaluationThrows(compiled, "runMap", "()Z", "java/lang/UnsupportedOperationException");
	}

	@Test
	void testSynchronizedListOperations() {
		String compiled = compile("""
				static String run() {
				    List<String> values = Collections.synchronizedList(new ArrayList<>());
				    values.add("a");
				    values.add(0, "b");
				    return values.get(1) + ":" + values.size();
				}
				""", Collections.class, ArrayList.class, List.class);
		assertStringValue("a:2", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testSynchronizedSetOperations() {
		String compiled = compile("""
				static boolean run() {
				    Set<String> values = Collections.synchronizedSet(new HashSet<>());
				    values.add("a");
				    return values.contains("a");
				}
				""", Collections.class, HashSet.class, Set.class);
		assertIntValue(1, evaluate(compiled, "run", "()Z", null, List.of()));
	}

	@Test
	void testSynchronizedMapOperations() {
		String compiled = compile("""
				static String run() {
				    Map<String, String> values = Collections.synchronizedMap(new HashMap<>());
				    values.put("a", "b");
				    return values.get("a");
				}
				""", Collections.class, HashMap.class, Map.class);
		assertStringValue("b", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testArrayListOperations() {
		String compiled = compile("""
				static String run() {
				    ArrayList<String> values = new ArrayList<>(4);
				    values.add("a");
				    values.add(0, "b");
				    values.set(1, "c");
				    values.addAll(new ArrayList<>(List.of("d")));
				    values.remove("b");
				    Object[] all = values.toArray();
				    Object[] typed = values.toArray(new Object[0]);
				    return values.get(0) + ":" + values.size() + ":" + values.containsAll(List.of("c", "d"))
				            + ":" + all.length + ":" + typed.length;
				}
				""", ArrayList.class, List.class);
		assertStringValue("c:2:true:2:2", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testLinkedListOperations() {
		String compiled = compile("""
				static String run() {
				    LinkedList<String> values = new LinkedList<>(List.of("a", "b"));
				    values.add(0, "z");
				    values.add("c");
				    values.remove(1);
				    return values.get(0) + ":" + values.get(2) + ":" + values.size();
				}
				""", LinkedList.class, List.class);
		assertStringValue("z:c:3", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testHashSetOperations() {
		String compiled = compile("""
				static String run() {
				    HashSet<String> values = new HashSet<>(4, 0.75f);
				    values.addAll(new ArrayList<>(List.of("a", "b", "a")));
				    HashSet<String> copy = new HashSet<>(values);
				    return copy.size() + ":" + copy.contains("b");
				}
				""", HashSet.class, ArrayList.class, List.class);
		assertStringValue("2:true", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testLinkedHashSetOperations() {
		String compiled = compile("""
				static String run() {
				    LinkedHashSet<String> values = new LinkedHashSet<>(4, 0.75f);
				    values.add("a");
				    values.add("b");
				    LinkedHashSet<String> copy = new LinkedHashSet<>(values);
				    return copy.iterator().next();
				}
				""", LinkedHashSet.class);
		assertStringValue("a", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testTreeSetSortedOperations() {
		String compiled = compile("""
				static String run() {
				    TreeSet<String> values = new TreeSet<>(List.of("b", "a"));
				    return values.first() + ":" + values.last() + ":" + values.ceiling("a");
				}
				""", TreeSet.class, List.class);
		assertStringValue("a:b:a", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testHashMapOperations() {
		String compiled = compile("""
				static String run() {
				    HashMap<String, String> values = new HashMap<>(4, 0.75f);
				    values.put("a", "one");
				    values.putIfAbsent("b", "two");
				    HashMap<String, String> copy = new HashMap<>(values);
				    return copy.getOrDefault("a", "missing") + ":" + copy.size();
				}
				""", HashMap.class);
		assertStringValue("one:2", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testLinkedHashMapOperations() {
		String compiled = compile("""
				static String run() {
				    LinkedHashMap<String, String> values = new LinkedHashMap<>(4, 0.75f, true);
				    values.put("a", "one");
				    values.put("b", "two");
				    values.get("a");
				    LinkedHashMap<String, String> copy = new LinkedHashMap<>(values);
				    return copy.keySet().iterator().next();
				}
				""", LinkedHashMap.class);
		assertStringValue("b", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testTreeMapSortedOperations() {
		String compiled = compile("""
				static String run() {
				    TreeMap<String, String> values = new TreeMap<>(Map.of("b", "two", "a", "one"));
				    return values.firstKey() + ":" + values.lastKey() + ":" + values.ceilingKey("a");
				}
				""", TreeMap.class, Map.class);
		assertStringValue("a:b:a", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testCollectionConstructorFailures() {
		String compiled = compile("""
				static ArrayList<String> badArrayList() { return new ArrayList<>(-1); }
				static HashSet<String> badHashSet() { return new HashSet<>(-1); }
				static HashMap<String, String> badHashMap() { return new HashMap<>(-1); }
				static TreeSet<String> badTreeSet() {
				    ArrayList<String> values = new ArrayList<>();
				    values.add(null);
				    return new TreeSet<>(values);
				}
				""", ArrayList.class, HashSet.class, HashMap.class, TreeSet.class);
		assertEvaluationThrows(compiled, "badArrayList", "()Ljava/util/ArrayList;", "java/lang/IllegalArgumentException");
		assertEvaluationThrows(compiled, "badHashSet", "()Ljava/util/HashSet;", "java/lang/IllegalArgumentException");
		assertEvaluationThrows(compiled, "badHashMap", "()Ljava/util/HashMap;", "java/lang/IllegalArgumentException");
		assertEvaluationThrows(compiled, "badTreeSet", "()Ljava/util/TreeSet;", "java/lang/NullPointerException");
	}

	@Test
	void testIteratorNext() {
		String compiled = compile("""
				static String run() {
				    Iterator<String> iterator = List.of("a").iterator();
				    return iterator.hasNext() ? iterator.next() : "missing";
				}
				""", Iterator.class, List.class);
		assertStringValue("a", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testMapEntryView() {
		String compiled = compile("""
				static String run() {
				    Map<String, String> values = new HashMap<>();
				    values.put("a", "one");
				    Map.Entry<String, String> entry = values.entrySet().iterator().next();
				    String old = entry.setValue("two");
				    return entry.getKey() + ":" + old + ":" + entry.getValue() + ":" + values.get("a");
				}
				""", HashMap.class, Map.class, Set.class, Iterator.class);
		assertStringValue("a:one:two:two", evaluate(compiled, "run", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testStackTrace() {
		String compiled = compile("""
				static String prior() {
				     StackTraceElement ste = new RuntimeException().getStackTrace()[1];
				     return ste.getClassName() + ":" + ste.getMethodName();
				}
				static String foo() {
				     return prior();
				}
				""");
		ReValue retVal = evaluate(compiled, "foo", "()Ljava/lang/String;", null, List.of());
		assertStringValue(CLASS_NAME + ":" + "foo", retVal);
	}

	@Test
	void testStackTraceWithCallerSeed() {
		compile("""
				static String prior() {
				     StackTraceElement ste = new RuntimeException().getStackTrace()[1];
				     return ste.getClassName() + ":" + ste.getMethodName();
				}
				""");

		// Read the example class from the workspace.
		ClassNode classNode = new ClassNode();
		get(CLASS_NAME).getClassReader().accept(classNode, ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);

		// Create an evaluator with a synthetic method that calls prior() to seed the stack trace.
		MethodNode foo = new MethodNode(Opcodes.ACC_STATIC, "injectedMethod", "()Ljava/lang/String;", null, null);
		Evaluator evaluator = createEvaluator(List.of(new ClassMethodPair(classNode, foo)));

		// When we evaluate prior() in the context of the synthetic method, it should report the synthetic method as the caller.
		EvaluationResult result = evaluator.evaluate(CLASS_NAME, "prior", "()Ljava/lang/String;", null, List.of());
		EvaluationYieldResult yielded = assertInstanceOf(EvaluationYieldResult.class, result);
		assertStringValue(CLASS_NAME + ":injectedMethod", yielded.value());
	}

	@Test
	void testExplicitThrowCaughtBySubtype() {
		String compiled = compile("""
				static String caught() {
				    try { throw new IllegalArgumentException("bad"); }
				    catch (RuntimeException ex) { return "caught"; }
				}
				""");
		ReValue retVal = evaluate(compiled, "caught", "()Ljava/lang/String;", null, List.of());
		assertStringValue("caught", retVal);
	}

	@Test
	void testNestedThrowPropagatesToCallerHandler() {
		String compiled = compile("""
				static void inner() { throw new IllegalStateException(); }
				static String outer() {
				    try { inner(); return "bad"; }
				    catch (Exception ex) { return "caught"; }
				}
				""");
		assertStringValue("caught", evaluate(compiled, "outer", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testUncaughtThrowProducesThrowableResult() {
		String compiled = compile("""
				static String fail() { throw new IllegalStateException(); }
				""");
		EvaluationResult result = evaluateResult(compiled, "fail", "()Ljava/lang/String;", null, List.of());
		if (result instanceof EvaluationThrowsResult(ReValue exception)
				&& exception instanceof ThrowableValue throwable) {
			assertEquals("java/lang/IllegalStateException", throwable.type().getInternalName());

			StackTraceElement ste = throwable.getStackTrace().getFirst();
			assertEquals(CLASS_NAME, ste.getClassName());
			assertEquals("fail", ste.getMethodName());
		} else
			fail("Expected thrown result, got: " + result);
	}

	@Test
	void testWorkspaceThrowableSubtypeAndArbitraryConstructor() {
		// Define a custom exception class in the workspace.
		compileFull("CustomException", """
				public class CustomException extends Exception {
				    public CustomException(int code) { super(); }
				}
				""");

		// Using it should still retain throwable handling.
		String compiled = compile("""
				static String caught() {
				    try { throw new CustomException(7); }
				    catch (Exception ex) { return "custom"; }
				}
				""");
		EvaluationResult result = evaluateResult(compiled, "caught", "()Ljava/lang/String;", null, List.of(), get("CustomException"));
		assertStringValue("custom", assertInstanceOf(EvaluationYieldResult.class, result).value());
	}

	@Test
	void testKnownImplicitFaultsAreCaught() {
		// Non-explicit exceptions caused by things like division by zero, null dereference,
		// and array access out of bounds should be caught by the evaluator.
		String compiled = compile("""
				static String arithmetic() {
				    try { int zero = 0; return String.valueOf(1 / zero); }
				    catch (ArithmeticException ex) { return "arith"; }
				}
				static String nullReceiver() {
				    try { String value = null; return value.length() + ""; }
				    catch (NullPointerException ex) { return "null"; }
				}
				static String array() {
				    try { int[] values = new int[1]; return String.valueOf(values[2]); }
				    catch (ArrayIndexOutOfBoundsException ex) { return "array"; }
				}
				static String negativeArray() {
				    try { int size = -1; int[] values = new int[size]; return "bad"; }
				    catch (NegativeArraySizeException ex) { return "negative"; }
				}
				""");
		assertStringValue("arith", evaluate(compiled, "arithmetic", "()Ljava/lang/String;", null, List.of()));
		assertStringValue("null", evaluate(compiled, "nullReceiver", "()Ljava/lang/String;", null, List.of()));
		assertStringValue("array", evaluate(compiled, "array", "()Ljava/lang/String;", null, List.of()));
		assertStringValue("negative", evaluate(compiled, "negativeArray", "()Ljava/lang/String;", null, List.of()));
	}

	@Test
	void testKnownStringInstanceOfFoldsExactly() {
		String compiled = compile("""
				static int run() {
				    Object value = "known";
				    return (value instanceof String ? 1 : 0)
				            + (value instanceof Integer ? 10 : 0);
				}
				""");
		assertIntValue(1, evaluate(compiled, "run", "()I", null, List.of()));
	}

	@Test
	void testUnknownBranchBails() {
		String compiled = compile("""
				static int unary(int input) {
				    if (input == 0) return 1;
				    return 2;
				}
				
				static int binary(int left, int right) {
				    if (left == right) return 1;
				    return 2;
				}
				
				static int nullCheck(String input) {
				    if (input == null) return 1;
				    return 2;
				}
				
				static int referenceCheck(Object left, Object right) {
				    if (left == right) return 1;
				    return 2;
				}
				
				static int switchCheck(int input) {
				    switch (input) {
				        case 1: return 1;
				        case 2: return 2;
				        default: return 3;
				    }
				}
				""");

		// We currently don't support evaluating branches with unknown values,
		// so we should get an evaluation failure for each of these.
		//
		// At some later point we may be able to split into multiple
		// branches and see if we collapse into a shared result.
		assertUnknownBranchFailure(evaluateResult(compiled, "unary", "(I)I", null, List.of(IntValue.UNKNOWN)));
		assertUnknownBranchFailure(evaluateResult(compiled, "binary", "(II)I", null,
				List.of(IntValue.UNKNOWN, IntValue.of(1))));
		assertUnknownBranchFailure(evaluateResult(compiled, "nullCheck", "(Ljava/lang/String;)I", null,
				List.of(StringValue.VAL_STRING_MAYBE_NULL)));
		assertUnknownBranchFailure(evaluateResult(compiled, "referenceCheck", "(Ljava/lang/Object;Ljava/lang/Object;)I", null,
				List.of(ObjectValue.object(Type.getObjectType("unknown/Left"), Nullness.UNKNOWN),
						ObjectValue.object(Type.getObjectType("unknown/Right"), Nullness.UNKNOWN))));
		assertUnknownBranchFailure(evaluateResult(compiled, "switchCheck", "(I)I", null, List.of(IntValue.UNKNOWN)));
	}

	@Test
	void testWorkspaceObjectState() {
		// Create a workspace class that has a field and methods to read and write it.
		compileFull("Holder", """
				public class Holder {
				    private int value;
				    public Holder() {}
				    public Holder(int value) { this.value = value; }
				    public int read() { return value; }
				    public int add(int amount) { value += amount; return value; }
				    public int addThenRead(int amount) { add(amount); return read(); }
				}
				""");

		// Validate that we can create an instance of the workspace class, call methods on it, and read the field value.
		String compiled = compile("""
				static int run() { return new Holder(7).addThenRead(5); }
				static int zero() { return new Holder().read(); }
				""");
		assertIntValue(12, evaluate(compiled, "run", "()I", null, List.of(), get("Holder")));
		assertIntValue(0, evaluate(compiled, "zero", "()I", null, List.of(), get("Holder")));
	}

	@Test
	void testWorkspaceClassInitializerOptIn() {
		// Compile class with static int field initialized to 1.
		compileStaticState();

		// Validate that the workspace class initializer runs before reading the static field value.
		// We should be able to get the '1' value from a GETSTATIC instruction.
		String compiled = compile("""
				static int run() { return StaticState.VALUE; }
				""");
		EvaluationResult result = evaluateResult(compiled, "run", "()I", null, List.of(), true, get("StaticState"));
		EvaluationYieldResult yielded = assertInstanceOf(EvaluationYieldResult.class, result);
		assertIntValue(1, yielded.value());
	}

	@Test
	void testOverrideNodeForStaticInitializerEval() {
		// Add the common state class to the workspace.
		compileStaticState();

		// Get the class as a node, then get its static initializer.
		JvmClassInfo classInfo = get("StaticState");
		ClassNode classNode = new ClassNode();
		classInfo.getClassReader().accept(classNode, ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
		MethodNode initializer = classNode.methods.stream()
				.filter(method -> "<clinit>".equals(method.name) && "()V".equals(method.desc))
				.findFirst()
				.orElseThrow();

		// Replace the constant value in the initializer with a different value to validate that the evaluator uses the supplied node.
		for (AbstractInsnNode instruction : initializer.instructions.toArray())
			if (instruction.getOpcode() == Opcodes.ICONST_1)
				initializer.instructions.set(instruction, new InsnNode(Opcodes.ICONST_2));

		Workspace evaluationWorkspace = TestClassUtils.fromBundle(TestClassUtils.fromClasses(classInfo));
		JvmTransformerContext context = new JvmTransformerContext(evaluationWorkspace, evaluationWorkspace.getPrimaryResource(), Collections.emptyList());
		FieldCacheManager fieldCacheManager = new FieldCacheManager();
		Evaluator evaluator = new Evaluator(evaluationWorkspace, context.newInterpreter(new InheritanceGraph(evaluationWorkspace)), fieldCacheManager, 1000, false, true);

		// Evaluate the class initializer using the modified node. The static field value should be 2 instead of 1.
		// The special case evaluate call for static initializers also yields UNINITIALIZED_VALUE for successful evaluation, since the initializer doesn't normally return a value.
		EvaluationYieldResult yielded = assertInstanceOf(EvaluationYieldResult.class, evaluator.evaluateClassInitializer(classNode));
		assertSame(UninitializedValue.UNINITIALIZED_VALUE, yielded.value());

		// The static field cache should now contain the updated value of 2 for the static field rather than the original 1.
		FieldCache fields = fieldCacheManager.getStaticFieldCache("StaticState");
		assertIntValue(2, fields.getField("StaticState", "VALUE", "I"));
	}

	@Test
	void testOverrideNodeAllowsEvalOfClassNotInTheWorkspace() {
		// Create a workspace with the common 'Example' class.
		compile("static int host() { return 0; }");
		JvmClassInfo classInfo = get(CLASS_NAME);
		Workspace evaluationWorkspace = TestClassUtils.fromBundle(TestClassUtils.fromClasses(classInfo));

		// Setup evaluator.
		JvmTransformerContext context = new JvmTransformerContext(evaluationWorkspace,
				evaluationWorkspace.getPrimaryResource(), Collections.emptyList());
		Evaluator evaluator = new Evaluator(evaluationWorkspace,
				context.newInterpreter(new InheritanceGraph(evaluationWorkspace)),
				new FieldCacheManager(), 1000, false, false);

		// Build a class that can only be reached through the evaluator's override map.
		String syntheticName = "synthetic/Generated";
		ClassNode synthetic = new ClassNode();
		synthetic.version = Opcodes.V17;
		synthetic.access = Opcodes.ACC_PUBLIC;
		synthetic.name = syntheticName;
		synthetic.superName = "java/lang/Object";

		MethodNode helper = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, "helper", "()I", null, null);
		helper.instructions.add(new InsnNode(Opcodes.ICONST_2));
		helper.instructions.add(new InsnNode(Opcodes.IRETURN));
		helper.maxStack = 1;
		helper.maxLocals = 0;
		synthetic.methods.add(helper);

		MethodNode run = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "run", "()I", null, null);
		run.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, syntheticName, "helper", "()I", false));
		run.instructions.add(new InsnNode(Opcodes.IRETURN));
		run.maxStack = 1;
		run.maxLocals = 0;
		synthetic.methods.add(run);

		// Register the override.
		evaluator.registerClassNodeOverride(synthetic);

		// The evaluator should be able to evaluate the synthetic class even though it is not in the workspace.
		assertTrue(evaluator.canEvaluate(syntheticName, "run", "()I"));
		EvaluationYieldResult yielded = assertInstanceOf(EvaluationYieldResult.class, evaluator.evaluate(syntheticName, "run", "()I", null, List.of()));
		assertIntValue(2, yielded.value());
	}

	@Test
	void testWorkspaceClassInitializerOptOut() {
		// Compile class with static int field initialized to 1.
		compileStaticState();

		// Same test as above, but without initialization enabled.
		// The static field value should be unknown.
		String compiled = compile("""
				static int run() { return StaticState.VALUE; }
				""");

		EvaluationResult result = evaluateResult(compiled, "run", "()I", null, List.of(), false, get("StaticState"));
		EvaluationYieldResult yielded = assertInstanceOf(EvaluationYieldResult.class, result);
		assertSame(IntValue.UNKNOWN, yielded.value());
	}

	@Test
	void testWorkspaceClassInitializerRunsOnce() {
		// Compile class with static int field initialized to 1.
		compileStaticState();

		// Validate that methods that rely on that static field initialization work and
		// JVM initialization bounds (method calls, field access, etc.) don't cause the initializer to run multiple times.
		String compiled = compile("""
				static int run() { return StaticState.read() * 10 + StaticState.VALUE; }
				""");

		EvaluationResult result = evaluateResult(compiled, "run", "()I", null, List.of(), true, get("StaticState"));
		EvaluationYieldResult yielded = assertInstanceOf(EvaluationYieldResult.class, result);
		assertIntValue(11, yielded.value());
	}

	@Test
	void testWorkspaceClassInitializerFailurePropagates() {
		// Compile class that fails during static initialization.
		// The failure should propagate to the evaluator, wrapped in an initializer error like it is in the JVM.
		compileFull("FailingState", """
				public class FailingState {
				    public static int VALUE;
				    static { VALUE = fail(); }
				    private static int fail() { throw new IllegalStateException(); }
				}
				""");

		// Validate that when we try to read the static field, the initializer runs and throws an exception.
		String compiled = compile("""
				static int run() { return FailingState.VALUE; }
				""");
		EvaluationResult result = evaluateResult(compiled, "run", "()I", null, List.of(), true, get("FailingState"));
		EvaluationThrowsResult thrown = assertInstanceOf(EvaluationThrowsResult.class, result);
		ThrowableValue throwable = assertInstanceOf(ThrowableValue.class, thrown.exception());
		assertEquals("java/lang/ExceptionInInitializerError", throwable.type().getInternalName());
	}

	@Test
	void testWorkspaceObjectAliasing() {
		// Create a workspace class that has a field and methods to read and write it.
		compileFull("Holder", """
				public class Holder {
				    private int value;
				    public Holder(int value) { this.value = value; }
				    public int read() { return value; }
				    public void add(int amount) { value += amount; }
				}
				""");

		// Validate that we can create an instance of the workspace class, alias it,
		// and see that changes to one reference are reflected in the other.
		// The unique instances of 'Holder' should not affect each other.
		String compiled = compile("""
				static int run() {
				    Holder first = new Holder(1);
				
				    Holder alias = first;
				    alias.add(4);
				
				    Holder other = new Holder(1);
				    other.add(2);
				
				    return first.read() * 10 + other.read();
				}
				""");

		assertIntValue(53, evaluate(compiled, "run", "()I", null, List.of(), get("Holder")));
	}

	@Test
	void testWorkspaceVirtualAndInterfaceDispatch() {
		// Create workspace classes in a hierarchy.
		compileFull("Base", """
				class Base {
				    public int value() { return 1; }
				}
				interface Op {
				    int value();
				}
				class Child extends Base implements Op {
				    @Override public int value() { return 2; }
				    int parentValue() { return super.value(); }
				}
				""");

		// Validate invokevirtual and invokeinterface dispatch works as expected, and that super calls work as expected.
		String compiled = compile("""
				static int run() {
				    Base base = new Child();
				    Op op = new Child();
				    return base.value() * 10 + op.value();
				}
				static int superValue() { return new Child().parentValue(); }
				""");

		assertIntValue(22, evaluate(compiled, "run", "()I", null, List.of(), get("Base"), get("Child"), get("Op")));
		assertIntValue(1, evaluate(compiled, "superValue", "()I", null, List.of(), get("Base"), get("Child"), get("Op")));
	}

	@Test
	void testWorkspaceInstanceOfKnownTypes() {
		// Compile simple Base + Child hierarchy.
		compileBaseChildHierarchy();

		// Validate that instanceof works as expected for known types,
		// and that null is not an instance of any type.
		String compiled = compile("""
				static int run() {
				    return (new Child() instanceof Base ? 1 : 0)
				            + (null instanceof Child ? 10 : 0);
				}
				""");

		assertIntValue(1, evaluate(compiled, "run", "()I", null, List.of(),
				get("Base"), get("Child")));
	}

	@Test
	void testWorkspaceSuccessfulCastPreservesIdentity() {
		// Compile simple Base + Child hierarchy.
		compileBaseChildHierarchy();

		// Validate that casting an object to a known type preserves identity.
		String compiled = compile("""
				static int run() {
				    Object object = new Child();
				    Child cast = (Child) object;
				    return object == cast ? 1 : 0;
				}
				""");

		assertIntValue(1, evaluate(compiled, "run", "()I", null, List.of(),
				get("Base"), get("Child")));
	}

	@Test
	void testWorkspaceInvalidCastIsCaught() {
		// Compile simple Base + Child hierarchy.
		compileBaseChildHierarchy();

		// Validate that casting an object to an incompatible type throws a ClassCastException.
		String compiled = compile("""
				static int run() {
				    try {
				        return ((Child) new Base()).value();
				    } catch (ClassCastException ex) {
				        return 1;
				    }
				}
				""");

		assertIntValue(1, evaluate(compiled, "run", "()I", null, List.of(),
				get("Base"), get("Child")));
	}

	@Test
	void testWorkspaceDistinctAllocationsHaveDistinctIdentity() {
		// Compile simple Base + Child hierarchy.
		compileBaseChildHierarchy();

		// Validate two distinct allocations of the same type are not equal.
		String compiled = compile("""
				static int run() { return new Child() == new Child() ? 1 : 0; }
				""");

		assertIntValue(0, evaluate(compiled, "run", "()I", null, List.of(),
				get("Base"), get("Child")));
	}

	@Test
	void testListenerFailuresDoNotAffectEvaluation() {
		compile("""
				static int helper(int value) { return value * 2; }
				static int returns(int value) { return helper(value) + 1; }
				static int throwing(int value) { return helper(value) / (value - value); }
				""");

		// A listener that fails on every event, which must be logged and otherwise ignored.
		int[] events = {0};
		Evaluator evaluator = createEvaluator();
		evaluator.addListener(new EvaluationListener() {
			@Override
			public void onInstruction(@Nullable ClassNode classNode, @Nullable MethodNode methodNode,
			                          @Nonnull AbstractInsnNode instruction, @Nonnull ReFrame frame) {
				events[0]++;
				throw new IllegalStateException("instruction");
			}

			@Override
			public void onMethodEnter(@Nonnull ClassNode classNode, @Nonnull MethodNode methodNode,
			                          @Nonnull ReFrame frame, @Nonnull List<ClassMethodPair> stack) {
				events[0]++;
				throw new IllegalStateException("enter");
			}

			@Override
			public void onMethodReturn(@Nonnull ClassNode classNode, @Nonnull MethodNode methodNode,
			                           @Nonnull ReFrame frame, @Nonnull ReValue value, @Nonnull List<ClassMethodPair> stack) {
				events[0]++;
				throw new IllegalStateException("return");
			}

			@Override
			public void onMethodThrow(@Nonnull ClassNode classNode, @Nonnull MethodNode methodNode,
			                          @Nonnull ReFrame frame, @Nonnull ReValue exception, @Nonnull List<ClassMethodPair> stack) {
				events[0]++;
				throw new IllegalStateException("throw");
			}
		});

		// Returning and throwing evaluations both have their result unchanged, and every kind of event was still delivered.
		assertIntValue(11, assertInstanceOf(EvaluationYieldResult.class,
				evaluator.evaluate(CLASS_NAME, "returns", "(I)I", null, List.of(IntValue.of(5)))).value());
		int afterReturn = events[0];
		assertTrue(afterReturn > 0);
		EvaluationResult thrown = evaluator.evaluate(CLASS_NAME, "throwing", "(I)I", null, List.of(IntValue.of(5)));
		EvaluationThrowsResult throwsResult = assertInstanceOf(EvaluationThrowsResult.class, thrown);
		assertEquals("java/lang/ArithmeticException", throwsResult.exception().type().getInternalName());
		assertTrue(events[0] > afterReturn);
	}

	@Test
	void testEvaluateBlockYieldsTopOfStackAtEnd() {
		compile("static int noop() { return 0; }");
		Evaluator evaluator = createEvaluator();

		// A block with no return is an incomplete expression, whose value is what is left on the stack.
		InsnList block = new InsnList();
		block.add(new InsnNode(Opcodes.ICONST_2));
		block.add(new InsnNode(Opcodes.ICONST_3));
		block.add(new InsnNode(Opcodes.IMUL));
		ReFrame origin = new ReFrame(null, 0, 4);
		assertTrue(evaluator.canEvaluateBlock(block, origin, Opcodes.ACC_STATIC));
		assertIntValue(6, assertInstanceOf(EvaluationYieldResult.class, evaluator.evaluateBlock(block, origin, Opcodes.ACC_STATIC)).value());

		// Locals and the stack of the origin frame are the starting state of the block.
		InsnList continued = new InsnList();
		continued.add(new VarInsnNode(Opcodes.ILOAD, 0));
		continued.add(new InsnNode(Opcodes.IADD));
		ReFrame populated = new ReFrame(null, 1, 2);
		populated.setLocal(0, IntValue.of(5));
		populated.push(IntValue.of(7));
		assertIntValue(12, assertInstanceOf(EvaluationYieldResult.class, evaluator.evaluateBlock(continued, populated, Opcodes.ACC_STATIC)).value());

		// A block that returns yields what it returned.
		InsnList returning = new InsnList();
		returning.add(new InsnNode(Opcodes.ICONST_1));
		returning.add(new InsnNode(Opcodes.IRETURN));
		returning.add(new InsnNode(Opcodes.ICONST_5));
		assertIntValue(1, assertInstanceOf(EvaluationYieldResult.class, evaluator.evaluateBlock(returning, origin, Opcodes.ACC_STATIC)).value());
	}

	@Test
	void testEvaluateBlockReportsThrownFailedAndUnbounded() {
		compile("static int noop() { return 0; }");
		ReFrame origin = new ReFrame(null, 1, 4);
		origin.setLocal(0, IntValue.UNKNOWN);

		// An exception that nothing in the block handles is the result.
		InsnList dividing = new InsnList();
		dividing.add(new InsnNode(Opcodes.ICONST_1));
		dividing.add(new InsnNode(Opcodes.ICONST_0));
		dividing.add(new InsnNode(Opcodes.IDIV));
		EvaluationThrowsResult thrown = assertInstanceOf(EvaluationThrowsResult.class, createEvaluator().evaluateBlock(dividing, origin, Opcodes.ACC_STATIC));
		assertEquals("java/lang/ArithmeticException", thrown.exception().type().getInternalName());

		// A branch on a value that is not known cannot be followed.
		LabelNode target = new LabelNode();
		InsnList branching = new InsnList();
		branching.add(new VarInsnNode(Opcodes.ILOAD, 0));
		branching.add(new JumpInsnNode(Opcodes.IFEQ, target));
		branching.add(new InsnNode(Opcodes.ICONST_1));
		branching.add(target);
		assertUnknownBranchFailure(createEvaluator().evaluateBlock(branching, origin, Opcodes.ACC_STATIC));

		// Instructions that do not evaluate, such as allocating a type that cannot be modeled, stop evaluation before it starts.
		InsnList unsupported = new InsnList();
		unsupported.add(new TypeInsnNode(Opcodes.NEW, "java/lang/ProcessBuilder"));
		assertFalse(createEvaluator().canEvaluateBlock(unsupported, origin, Opcodes.ACC_STATIC));
		assertInstanceOf(EvaluationFailureResult.class, createEvaluator().evaluateBlock(unsupported, origin, Opcodes.ACC_STATIC));

		// Throwing something that is not throwable is not a state that evaluation can continue from.
		InsnList notThrowable = new InsnList();
		notThrowable.add(new InsnNode(Opcodes.ICONST_1));
		notThrowable.add(new InsnNode(Opcodes.ATHROW));
		assertInstanceOf(EvaluationFailureResult.class, createEvaluator().evaluateBlock(notThrowable, origin, Opcodes.ACC_STATIC));

		// A block that never ends is cut off by the step limit.
		LabelNode loop = new LabelNode();
		InsnList endless = new InsnList();
		endless.add(loop);
		endless.add(new JumpInsnNode(Opcodes.GOTO, loop));
		EvaluationFailureResult unbounded = assertInstanceOf(EvaluationFailureResult.class, createEvaluator(50).evaluateBlock(endless, origin, Opcodes.ACC_STATIC));
		assertTrue(unbounded.reason().contains("50"));
	}

	@Test
	void testEvaluateBlockNotifiesListenersWithoutAMethod() {
		compile("static int noop() { return 0; }");
		Evaluator evaluator = createEvaluator();
		List<Integer> opcodes = new ArrayList<>();
		boolean[] hadMethod = {false};
		evaluator.addListener((classNode, methodNode, instruction, frame) -> {
			hadMethod[0] |= classNode != null || methodNode != null;
			opcodes.add(instruction.getOpcode());
			throw new IllegalStateException("A failing listener must not stop the block.");
		});

		InsnList block = new InsnList();
		block.add(new InsnNode(Opcodes.ICONST_4));
		block.add(new InsnNode(Opcodes.INEG));
		assertIntValue(-4, assertInstanceOf(EvaluationYieldResult.class, evaluator.evaluateBlock(block, new ReFrame(null, 0, 2), Opcodes.ACC_STATIC)).value());
		assertFalse(hadMethod[0]);
		assertEquals(List.of(Opcodes.ICONST_4, Opcodes.INEG), opcodes);
	}

	private void compileStaticState() {
		compileFull("StaticState", """
				public class StaticState {
				    public static int VALUE;
				    static { VALUE++; }
				    public static int read() { return VALUE; }
				}
				""");
	}

	private void compileBaseChildHierarchy() {
		compileFull("Base", """
				class Base {
				    int value() { return 1; }
				}
				class Child extends Base {
				    @Override int value() { return 2; }
				}
				""");
	}

	private void assertByteBufferException(@Nonnull String compiled,
	                                       @Nonnull String name,
	                                       @Nonnull String descriptor,
	                                       @Nonnull String expectedType,
	                                       ReValue... parameters) {
		EvaluationResult result = evaluateResult(compiled, name, descriptor, null, List.of(parameters));
		EvaluationThrowsResult thrown = assertInstanceOf(EvaluationThrowsResult.class, result);
		ThrowableValue exception = assertInstanceOf(ThrowableValue.class, thrown.exception());
		assertEquals(expectedType, exception.type().getInternalName());
	}

	private void assertEvaluationThrows(@Nonnull String compiled,
	                                    @Nonnull String name,
	                                    @Nonnull String descriptor,
	                                    @Nonnull String expectedType) {
		EvaluationResult result = evaluateResult(compiled, name, descriptor, null, List.of());
		if (result instanceof EvaluationFailureResult failure)
			fail("Evaluation failed: " + failure.reason(), failure.cause());
		EvaluationThrowsResult thrown = assertInstanceOf(EvaluationThrowsResult.class, result);
		ThrowableValue exception = assertInstanceOf(ThrowableValue.class, thrown.exception());
		assertEquals(expectedType, exception.type().getInternalName());
	}

	private static void assertIntValue(int value, @Nullable ReValue result) {
		if (result instanceof IntValue intVal)
			assertEquals(value, intVal.value().orElseThrow());
		else
			fail("Evaluation failure, unexpected return value: " + result);
	}

	private static void assertLongValue(long value, @Nullable ReValue result) {
		if (result instanceof LongValue longVal)
			assertEquals(value, longVal.value().orElseThrow());
		else
			fail("Evaluation failure, unexpected return value: " + result);
	}

	private static void assertFloatValue(float value, @Nullable ReValue result) {
		if (result instanceof FloatValue floatVal)
			assertEquals(value, floatVal.value().orElseThrow());
		else
			fail("Evaluation failure, unexpected return value: " + result);
	}

	private static void assertDoubleValue(double value, @Nullable ReValue result) {
		if (result instanceof DoubleValue doubleVal)
			assertEquals(value, doubleVal.value().orElseThrow());
		else
			fail("Evaluation failure, unexpected return value: " + result);
	}

	private static void assertStringValue(@Nullable String value, @Nullable ReValue result) {
		if (result instanceof StringValue strVal)
			assertEquals(value, strVal.getText().orElseThrow());
		else
			fail("Evaluation failure, unexpected return value: " + result);
	}

	private static void assertUnknownBranchFailure(@Nonnull EvaluationResult result) {
		if (result instanceof EvaluationFailureResult failure)
			assertEquals("Encountered unknown value while evaluating branch", failure.reason());
		else
			fail("Expected unknown-branch evaluation failure, got: " + result);
	}

	@Nonnull
	private static List<String> stackMethodNames(@Nonnull List<ClassMethodPair> stack) {
		List<String> names = new ArrayList<>(stack.size());
		for (ClassMethodPair pair : stack)
			names.add(pair.methodNode().name);
		return names;
	}

	@Nonnull
	private Evaluator createEvaluator() {
		return createEvaluator(List.of());
	}

	@Nonnull
	private Evaluator createEvaluator(int maxSteps) {
		return createEvaluator(List.of(), maxSteps);
	}

	@Nonnull
	private Evaluator createEvaluator(@Nonnull List<ClassMethodPair> callStackSeed) {
		return createEvaluator(callStackSeed, 1000);
	}

	@Nonnull
	private Evaluator createEvaluator(@Nonnull List<ClassMethodPair> callStackSeed, int maxSteps) {
		JvmClassInfo assembled = get(CLASS_NAME);
		Workspace workspace = TestClassUtils.fromBundle(TestClassUtils.fromClasses(assembled));
		JvmTransformerContext ctx = new JvmTransformerContext(workspace, workspace.getPrimaryResource(), Collections.emptyList());
		ReInterpreter interpreter = ctx.newInterpreter(new InheritanceGraph(workspace));
		Evaluator evaluator = new Evaluator(workspace, interpreter, new FieldCacheManager(), maxSteps, false, false);
		evaluator.setCallStackSeed(callStackSeed);
		return evaluator;
	}

	@Nonnull
	private static ClassNode syntheticClass(@Nonnull String name, int access) {
		ClassNode node = new ClassNode();
		node.version = Opcodes.V17;
		node.access = access;
		node.name = name;
		node.superName = "java/lang/Object";
		return node;
	}

	@Nonnull
	private static Evaluator evaluatorWithOverrides(@Nonnull List<JvmClassInfo> workspaceClasses, @Nonnull ClassNode... overrides) {
		return evaluatorWithOverrides(TestClassUtils.fromBundle(TestClassUtils.fromClasses(workspaceClasses.toArray(JvmClassInfo[]::new))), overrides);
	}

	@Nonnull
	private static Evaluator evaluatorWithOverrides(@Nonnull Workspace workspace, @Nonnull ClassNode... overrides) {
		JvmTransformerContext context = new JvmTransformerContext(workspace, workspace.getPrimaryResource(), Collections.emptyList());
		Evaluator evaluator = new Evaluator(workspace, context.newInterpreter(new InheritanceGraph(workspace)),
				new FieldCacheManager(), 1000, false, false);
		for (ClassNode override : overrides)
			evaluator.registerClassNodeOverride(override);
		return evaluator;
	}

	@Nonnull
	private static MethodNode syntheticMethod(@Nonnull String name, @Nonnull String desc, int access,
	                                          @Nonnull AbstractInsnNode... instructions) {
		MethodNode method = new MethodNode(access, name, desc, null, null);
		for (AbstractInsnNode instruction : instructions)
			method.instructions.add(instruction);
		method.maxStack = 2;
		method.maxLocals = 2;
		return method;
	}

	/**
	 * Builds a class whose {@code run} method allocates the given class and reads one of its {@code int} fields from the new object.
	 * No constructor runs, so the allocation alone has to provide the field's default. The bytecode is not verifiable, since the
	 * object is read before any constructor has run, but the evaluator does not verify bytecode.
	 *
	 * @param allocated
	 * 		Internal name of the class to allocate.
	 * @param owner
	 * 		Internal name of the class the field is read through.
	 * @param field
	 * 		Name of the {@code int} field to read.
	 *
	 * @return Class containing the {@code run} method.
	 */
	@Nonnull
	private static ClassNode allocateAndRead(@Nonnull String allocated, @Nonnull String owner, @Nonnull String field) {
		ClassNode runner = syntheticClass("synthetic/AllocateAndRead", Opcodes.ACC_PUBLIC);
		runner.methods.add(syntheticMethod("run", "()I", Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
				new TypeInsnNode(Opcodes.NEW, allocated),
				new FieldInsnNode(Opcodes.GETFIELD, owner, field, "I"),
				new InsnNode(Opcodes.IRETURN)));
		return runner;
	}

	@Nonnull
	private ReValue evaluate(@Nonnull String src, @Nonnull String name, @Nonnull String desc,
	                         @Nullable ObjectValue classInstance, @Nonnull List<ReValue> parameters,
	                         @Nonnull JvmClassInfo... additionalClasses) {
		EvaluationResult result = evaluateResult(src, name, desc, classInstance, parameters, additionalClasses);
		switch (result) {
			case EvaluationYieldResult(ReValue value) -> {
				return value;
			}
			case EvaluationFailureResult failure -> fail("Evaluation failed for " + name, failure.cause());
			case EvaluationThrowsResult(ReValue exception) ->
					fail("Evaluation yielded a thrown exception: " + exception);
			default -> {}
		}

		// Won't reach here due to calls to 'fail()' above, but the compiler doesn't know that.
		throw new IllegalStateException();
	}

	@Nonnull
	private EvaluationResult evaluateResult(@Nonnull String src, @Nonnull String name, @Nonnull String desc,
	                                        @Nullable ObjectValue classInstance, @Nonnull List<ReValue> parameters,
	                                        @Nonnull JvmClassInfo... additionalClasses) {
		return evaluateResult(src, name, desc, classInstance, parameters, false, additionalClasses);
	}

	@Nonnull
	private EvaluationResult evaluateResult(@Nonnull String src, @Nonnull String name, @Nonnull String desc,
	                                        @Nullable ObjectValue classInstance, @Nonnull List<ReValue> parameters,
	                                        boolean evaluateClassInitializers,
	                                        @Nonnull JvmClassInfo... additionalClasses) {
		JvmClassInfo assembled = assemble(src, src.contains(".class"));
		JvmClassInfo[] classes = new JvmClassInfo[additionalClasses.length + 1];
		classes[0] = assembled;
		System.arraycopy(additionalClasses, 0, classes, 1, additionalClasses.length);
		Workspace workspace = TestClassUtils.fromBundle(TestClassUtils.fromClasses(classes));
		JvmTransformerContext ctx = new JvmTransformerContext(workspace, workspace.getPrimaryResource(), Collections.emptyList());
		ReInterpreter interpreter = ctx.newInterpreter(new InheritanceGraph(workspace));
		return new Evaluator(workspace, interpreter, new FieldCacheManager(), 1000, false, evaluateClassInitializers)
				.evaluate(CLASS_NAME, name, desc, classInstance, parameters);
	}

	@Nonnull
	private ReValue evaluateWithVirtualLookup(@Nonnull String src, @Nonnull String name, @Nonnull String desc,
	                                          @Nonnull InvokeVirtualLookup lookup) {
		JvmClassInfo assembled = assemble(src, src.contains(".class"));
		Workspace workspace = TestClassUtils.fromBundle(TestClassUtils.fromClasses(assembled));
		JvmTransformerContext ctx = new JvmTransformerContext(workspace, workspace.getPrimaryResource(), Collections.emptyList());
		ReInterpreter interpreter = ctx.newInterpreter(new InheritanceGraph(workspace));
		interpreter.setInvokeVirtualLookup(lookup);
		EvaluationResult result = new Evaluator(workspace, interpreter, new FieldCacheManager(), 1000, false, false)
				.evaluate(CLASS_NAME, name, desc, null, List.of());
		if (result instanceof EvaluationYieldResult yielded)
			return yielded.value();
		fail("Lookup evaluation failed: " + result);
		throw new IllegalStateException();
	}

	@Test
	void classLiteralsKeepTheirNameUntilMerged() throws Exception {
		ReInterpreter interpreter = newEmptyInterpreter();
		ReValue foo = interpreter.newOperation(new LdcInsnNode(Type.getObjectType("a/Foo")));
		ReValue fooAgain = interpreter.newOperation(new LdcInsnNode(Type.getObjectType("a/Foo")));
		ReValue bar = interpreter.newOperation(new LdcInsnNode(Type.getObjectType("a/Bar")));
		ReValue array = interpreter.newOperation(new LdcInsnNode(Type.getType("[I")));

		// Validate that the class literal values have the expected types and names.
		assertEquals(Type.getObjectType("a/Foo"), ((ClassLiteralValueImpl) foo).literal());
		assertEquals(Type.getType("[I"), ((ClassLiteralValueImpl) array).literal());
		assertEquals(foo, ReValue.ofConstant(Type.getObjectType("a/Foo")));
		assertEquals(Type.getObjectType("java/lang/Class"), foo.type());
		assertEquals(Nullness.NOT_NULL, ((ObjectValue) foo).nullness());

		// Merging a literal with the same literal keeps the name.
		assertEquals(foo, interpreter.merge(foo, fooAgain));

		// Merging different literals loses the name, in either order.
		assertEquals(ObjectValue.VAL_CLASS, interpreter.merge(foo, bar));
		assertEquals(ObjectValue.VAL_CLASS, interpreter.merge(bar, foo));

		// Merging a literal with an unnamed class value loses the name, in either order.
		assertEquals(ObjectValue.VAL_CLASS, interpreter.merge(foo, ObjectValue.VAL_CLASS));
		assertEquals(ObjectValue.VAL_CLASS, interpreter.merge(ObjectValue.VAL_CLASS, foo));

		// A possibly-null class value still makes the merge possibly null, whether or not the literal is named.
		assertEquals(ObjectValue.VAL_CLASS_MAYBE_NULL, interpreter.merge(foo, ObjectValue.VAL_CLASS_NULL));
		assertEquals(ObjectValue.VAL_CLASS_MAYBE_NULL, interpreter.merge(ObjectValue.VAL_CLASS_NULL, foo));
	}

	@Test
	void classLiteralGetName() {
		// Package separators become dots, and nested classes keep their '$'.
		assertStringValue("a.b.C", evaluateClassName(Type.getObjectType("a/b/C"), "getName", List.of()));
		assertStringValue("a.b.C$D", evaluateClassName(Type.getObjectType("a/b/C$D"), "getName", List.of()));

		// Arrays have no binary name, so the descriptor is returned instead.
		assertStringValue("[I", evaluateClassName(Type.getType("[I"), "getName", List.of()));
		assertStringValue("[La.b.C;", evaluateClassName(Type.getType("[La/b/C;"), "getName", List.of()));
	}

	@Test
	void classLiteralGetSimpleName() {
		// Name after last package separator.
		JvmClassInfo topLevel = TestClassUtils.createClass("a/b/C", null);
		assertStringValue("C", evaluateClassName(Type.getObjectType("a/b/C"), "getSimpleName", List.of(topLevel)));

		// Name after last '$' for member classes.
		JvmClassInfo member = nestedClass("a/b/C$D", "a/b/C", "D");
		assertStringValue("D", evaluateClassName(Type.getObjectType("a/b/C$D"), "getSimpleName", List.of(member)));

		// Anonymous classes have an enclosing method, and their InnerClasses entry has no inner name.
		JvmClassInfo anonymous = TestClassUtils.createClass("a/b/C$1", node -> {
			node.outerClass = "a/b/C";
			node.outerMethod = "run";
			node.outerMethodDesc = "()V";
			node.innerClasses.add(new InnerClassNode("a/b/C$1", null, null, 0));
		});
		assertStringValue("", evaluateClassName(Type.getObjectType("a/b/C$1"), "getSimpleName", List.of(anonymous)));

		// Dimension size is kept for arrays.
		member = nestedClass("a/b/C$D", "a/b/C", "D");
		assertStringValue("D[][]", evaluateClassName(Type.getType("[[La/b/C$D;"), "getSimpleName", List.of(member)));
		assertStringValue("int[]", evaluateClassName(Type.getType("[I"), "getSimpleName", List.of()));

		// Runtime classes are known, so their simple name is returned.
		assertStringValue("String", evaluateClassName(Type.getObjectType("java/lang/String"), "getSimpleName", List.of()));
		assertStringValue("String[]", evaluateClassName(Type.getType("[Ljava/lang/String;"), "getSimpleName", List.of()));

		// A class in neither the workspace nor the runtime JDK is not known.
		assertInstanceOf(EvaluationFailureResult.class, evaluateClassNameResult(Type.getObjectType("missing/Nope"), "getSimpleName", List.of()));
	}

	@Test
	void unnamedClassValueAbortsForBothNames() {
		// A class value from an unknown source has no known name.
		for (String method : List.of("getName", "getSimpleName")) {
			ClassNode runner = syntheticClass("synthetic/UnnamedClassRunner", Opcodes.ACC_PUBLIC);
			runner.methods.add(syntheticMethod("run", "(Ljava/lang/Class;)Ljava/lang/String;", Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
					new VarInsnNode(Opcodes.ALOAD, 0),
					new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", method, "()Ljava/lang/String;", false),
					new InsnNode(Opcodes.ARETURN)));

			EvaluationResult result = evaluatorWithOverrides(List.of(), runner).evaluate(runner.name, "run", "(Ljava/lang/Class;)Ljava/lang/String;", null, List.of(ObjectValue.VAL_CLASS));
			assertInstanceOf(EvaluationFailureResult.class, result);
		}
	}

	@Test
	void classLiteralComponentTypes() {
		// Arrays have their element as component type, and any other class has none.
		assertClassLiteral(Type.getObjectType("a/b/C"), evaluateRun("Ljava/lang/Class;", List.of(),
				new LdcInsnNode(Type.getType("[La/b/C;")), classMethod("getComponentType", "()Ljava/lang/Class;")));
		assertClassLiteral(Type.getType("[La/b/C;"), evaluateRun("Ljava/lang/Class;", List.of(),
				new LdcInsnNode(Type.getType("[[La/b/C;")), classMethod("componentType", "()Ljava/lang/Class;")));
		assertNullValue(evaluateRun("Ljava/lang/Class;", List.of(),
				new LdcInsnNode(Type.getObjectType("a/b/C")), classMethod("getComponentType", "()Ljava/lang/Class;")));

		// Primitive components are primitive classes, which are only reachable through arrays.
		assertStringValue("int", yielded(evaluateRun("Ljava/lang/String;", List.of(),
				new LdcInsnNode(Type.getType("[I")), classMethod("getComponentType", "()Ljava/lang/Class;"),
				classMethod("getName", "()Ljava/lang/String;"))));

		// Array classes are the array of their element, including for primitives.
		assertClassLiteral(Type.getType("[La/b/C;"), evaluateRun("Ljava/lang/Class;", List.of(),
				new LdcInsnNode(Type.getObjectType("a/b/C")), classMethod("arrayType", "()Ljava/lang/Class;")));
		assertStringValue("[I", yielded(evaluateRun("Ljava/lang/String;", List.of(),
				new LdcInsnNode(Type.getType("[I")), classMethod("getComponentType", "()Ljava/lang/Class;"),
				classMethod("arrayType", "()Ljava/lang/Class;"), classMethod("getName", "()Ljava/lang/String;"))));
	}

	@Test
	void classLiteralTypeShape() {
		assertIntValue(1, yielded(evaluateRun("Z", List.of(), new LdcInsnNode(Type.getType("[I")), classMethod("isArray", "()Z"))));
		assertIntValue(0, yielded(evaluateRun("Z", List.of(), new LdcInsnNode(Type.getObjectType("a/b/C")), classMethod("isArray", "()Z"))));
		assertIntValue(0, yielded(evaluateRun("Z", List.of(), new LdcInsnNode(Type.getType("[I")), classMethod("isPrimitive", "()Z"))));
		assertIntValue(1, yielded(evaluateRun("Z", List.of(), new LdcInsnNode(Type.getType("[I")), classMethod("getComponentType", "()Ljava/lang/Class;"), classMethod("isPrimitive", "()Z"))));
	}

	@Test
	void classLiteralTypeNames() {
		assertStringValue("a.b.C[][]", yielded(evaluateRun("Ljava/lang/String;", List.of(),
				new LdcInsnNode(Type.getType("[[La/b/C;")), classMethod("getTypeName", "()Ljava/lang/String;"))));
		assertStringValue("int[]", yielded(evaluateRun("Ljava/lang/String;", List.of(),
				new LdcInsnNode(Type.getType("[I")), classMethod("getTypeName", "()Ljava/lang/String;"))));
		assertStringValue("a.b.C", yielded(evaluateRun("Ljava/lang/String;", List.of(),
				new LdcInsnNode(Type.getObjectType("a/b/C")), classMethod("getTypeName", "()Ljava/lang/String;"))));

		// Arrays use the package of their element, primitives are in java.lang, and the default package is empty.
		assertStringValue("a.b", yielded(evaluateRun("Ljava/lang/String;", List.of(),
				new LdcInsnNode(Type.getType("[La/b/C;")), classMethod("getPackageName", "()Ljava/lang/String;"))));
		assertStringValue("java.lang", yielded(evaluateRun("Ljava/lang/String;", List.of(),
				new LdcInsnNode(Type.getType("[I")), classMethod("getPackageName", "()Ljava/lang/String;"))));
		assertStringValue("", yielded(evaluateRun("Ljava/lang/String;", List.of(),
				new LdcInsnNode(Type.getObjectType("C")), classMethod("getPackageName", "()Ljava/lang/String;"))));
	}

	@Test
	void classLiteralEqualsComparesTypes() {
		assertIntValue(1, yielded(evaluateRun("Z", List.of(), new LdcInsnNode(Type.getObjectType("a/b/C")),
				new LdcInsnNode(Type.getObjectType("a/b/C")), classMethod("equals", "(Ljava/lang/Object;)Z"))));
		assertIntValue(0, yielded(evaluateRun("Z", List.of(), new LdcInsnNode(Type.getObjectType("a/b/C")),
				new LdcInsnNode(Type.getObjectType("a/b/D")), classMethod("equals", "(Ljava/lang/Object;)Z"))));
		assertIntValue(1, yielded(evaluateRun("Z", List.of(), new LdcInsnNode(Type.getType("[I")),
				new LdcInsnNode(Type.getType("[I")), classMethod("equals", "(Ljava/lang/Object;)Z"))));
		assertIntValue(0, yielded(evaluateRun("Z", List.of(), new LdcInsnNode(Type.getObjectType("a/b/C")),
				new InsnNode(Opcodes.ACONST_NULL), classMethod("equals", "(Ljava/lang/Object;)Z"))));
	}

	@Test
	void classLiteralKindFlags() {
		List<JvmClassInfo> classes = classKindsWorkspace();
		assertIntValue(1, yielded(evaluateRun("Z", classes, new LdcInsnNode(Type.getObjectType("a/I")), classMethod("isInterface", "()Z"))));
		assertIntValue(0, yielded(evaluateRun("Z", classes, new LdcInsnNode(Type.getObjectType("a/Impl")), classMethod("isInterface", "()Z"))));
		assertIntValue(1, yielded(evaluateRun("Z", classes, new LdcInsnNode(Type.getObjectType("a/E")), classMethod("isEnum", "()Z"))));
		assertIntValue(0, yielded(evaluateRun("Z", classes, new LdcInsnNode(Type.getObjectType("a/I")), classMethod("isEnum", "()Z"))));
		assertIntValue(1, yielded(evaluateRun("Z", classes, new LdcInsnNode(Type.getObjectType("a/Ann")), classMethod("isAnnotation", "()Z"))));
		assertIntValue(1, yielded(evaluateRun("Z", classes, new LdcInsnNode(Type.getObjectType("a/R")), classMethod("isRecord", "()Z"))));
		assertIntValue(0, yielded(evaluateRun("Z", classes, new LdcInsnNode(Type.getObjectType("a/Impl")), classMethod("isRecord", "()Z"))));
		assertIntValue(1, yielded(evaluateRun("Z", classes, new LdcInsnNode(Type.getObjectType("a/S")), classMethod("isSealed", "()Z"))));
		assertIntValue(0, yielded(evaluateRun("Z", classes, new LdcInsnNode(Type.getObjectType("a/Impl")), classMethod("isSealed", "()Z"))));
		assertIntValue(1, yielded(evaluateRun("Z", classes, new LdcInsnNode(Type.getObjectType("a/Syn")), classMethod("isSynthetic", "()Z"))));

		// Arrays are never interfaces, enums, or annotations.
		assertIntValue(0, yielded(evaluateRun("Z", classes, new LdcInsnNode(Type.getType("[La/I;")), classMethod("isInterface", "()Z"))));
		assertIntValue(0, yielded(evaluateRun("Z", classes, new LdcInsnNode(Type.getType("[La/E;")), classMethod("isEnum", "()Z"))));
	}

	@Test
	void classLiteralNestingAndHierarchy() {
		List<JvmClassInfo> classes = classKindsWorkspace();
		Type priv = Type.getObjectType("a/Outer$Priv");
		Type local = Type.getObjectType("a/Outer$1Local");
		Type anonymous = Type.getObjectType("a/Outer$1");
		String classDesc = "()Ljava/lang/Class;";
		String nameDesc = "()Ljava/lang/String;";

		// Member, local, and anonymous classes.
		assertIntValue(1, yielded(evaluateRun("Z", classes, new LdcInsnNode(priv), classMethod("isMemberClass", "()Z"))));
		assertIntValue(0, yielded(evaluateRun("Z", classes, new LdcInsnNode(local), classMethod("isMemberClass", "()Z"))));
		assertIntValue(1, yielded(evaluateRun("Z", classes, new LdcInsnNode(local), classMethod("isLocalClass", "()Z"))));
		assertIntValue(0, yielded(evaluateRun("Z", classes, new LdcInsnNode(anonymous), classMethod("isLocalClass", "()Z"))));
		assertIntValue(1, yielded(evaluateRun("Z", classes, new LdcInsnNode(anonymous), classMethod("isAnonymousClass", "()Z"))));
		assertIntValue(0, yielded(evaluateRun("Z", classes, new LdcInsnNode(local), classMethod("isAnonymousClass", "()Z"))));

		// Only members have a declaring class, but local and anonymous classes are still enclosed.
		assertStringValue("a.Outer", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(priv),
				classMethod("getDeclaringClass", classDesc), classMethod("getName", nameDesc))));
		assertStringValue("a.Outer", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(priv),
				classMethod("getEnclosingClass", classDesc), classMethod("getName", nameDesc))));
		assertNullValue(evaluateRun("Ljava/lang/Class;", classes, new LdcInsnNode(local), classMethod("getDeclaringClass", classDesc)));
		assertStringValue("a.Outer", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(local),
				classMethod("getEnclosingClass", classDesc), classMethod("getName", nameDesc))));
		assertStringValue("a.Outer", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(anonymous),
				classMethod("getEnclosingClass", classDesc), classMethod("getName", nameDesc))));
		assertNullValue(evaluateRun("Ljava/lang/Class;", classes, new LdcInsnNode(Type.getObjectType("a/Outer")), classMethod("getEnclosingClass", classDesc)));

		// Simple and canonical names. Local and anonymous classes have no canonical name.
		assertStringValue("Local", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(local), classMethod("getSimpleName", nameDesc))));
		assertStringValue("", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(anonymous), classMethod("getSimpleName", nameDesc))));
		assertStringValue("a.Outer.Priv", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(priv), classMethod("getCanonicalName", nameDesc))));
		assertNullValue(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(local), classMethod("getCanonicalName", nameDesc)));
		assertNullValue(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(anonymous), classMethod("getCanonicalName", nameDesc)));

		// Nest hosts. A class without a NestHost attribute is its own host.
		assertStringValue("a.Outer", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(priv),
				classMethod("getNestHost", classDesc), classMethod("getName", nameDesc))));
		assertStringValue("a.Outer", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(Type.getObjectType("a/Outer")),
				classMethod("getNestHost", classDesc), classMethod("getName", nameDesc))));

		// Hierarchy. Interfaces have no superclass, and classes list their direct interfaces.
		assertStringValue("a.Base", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(Type.getObjectType("a/Impl")),
				classMethod("getSuperclass", classDesc), classMethod("getName", nameDesc))));
		assertNullValue(evaluateRun("Ljava/lang/Class;", classes, new LdcInsnNode(Type.getObjectType("a/I")), classMethod("getSuperclass", classDesc)));
		assertIntValue(1, yielded(evaluateRun("I", classes, new LdcInsnNode(Type.getObjectType("a/Impl")),
				classMethod("getInterfaces", "()[Ljava/lang/Class;"), new InsnNode(Opcodes.ARRAYLENGTH))));
		assertStringValue("a.I", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(Type.getObjectType("a/Impl")),
				classMethod("getInterfaces", "()[Ljava/lang/Class;"), new InsnNode(Opcodes.ICONST_0), new InsnNode(Opcodes.AALOAD),
				classMethod("getName", nameDesc))));

		// Arrays implement Cloneable and then Serializable, and have Object as their superclass.
		assertStringValue("java.lang.Cloneable", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(Type.getType("[I")),
				classMethod("getInterfaces", "()[Ljava/lang/Class;"), new InsnNode(Opcodes.ICONST_0), new InsnNode(Opcodes.AALOAD),
				classMethod("getName", nameDesc))));
		assertStringValue("java.lang.Object", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(Type.getType("[I")),
				classMethod("getSuperclass", classDesc), classMethod("getName", nameDesc))));
	}

	@Test
	void classLiteralModifiersAndStrings() {
		List<JvmClassInfo> classes = classKindsWorkspace();
		String modifiersDesc = "()I";
		String stringDesc = "()Ljava/lang/String;";

		// Class access flags, without ACC_SUPER, which is not a modifier.
		assertIntValue(1537, yielded(evaluateRun("I", classes, new LdcInsnNode(Type.getObjectType("a/I")), classMethod("getModifiers", modifiersDesc))));
		assertIntValue(16401, yielded(evaluateRun("I", classes, new LdcInsnNode(Type.getObjectType("a/E")), classMethod("getModifiers", modifiersDesc))));
		assertIntValue(9729, yielded(evaluateRun("I", classes, new LdcInsnNode(Type.getObjectType("a/Ann")), classMethod("getModifiers", modifiersDesc))));
		assertIntValue(4097, yielded(evaluateRun("I", classes, new LdcInsnNode(Type.getObjectType("a/Syn")), classMethod("getModifiers", modifiersDesc))));

		// Member classes report the flags of their InnerClasses entry, so this is 'private static'.
		assertIntValue(10, yielded(evaluateRun("I", classes, new LdcInsnNode(Type.getObjectType("a/Outer$Priv")), classMethod("getModifiers", modifiersDesc))));

		// Arrays and primitives are public, abstract, and final.
		assertIntValue(1041, yielded(evaluateRun("I", classes, new LdcInsnNode(Type.getType("[La/I;")), classMethod("getModifiers", modifiersDesc))));
		assertIntValue(1041, yielded(evaluateRun("I", classes, new LdcInsnNode(Type.getType("[I")), classMethod("getComponentType", "()Ljava/lang/Class;"), classMethod("getModifiers", modifiersDesc))));

		// Strings follow Class.toString(), which names interfaces and uses the JVM name of arrays.
		assertStringValue("interface a.I", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(Type.getObjectType("a/I")), classMethod("toString", stringDesc))));
		assertStringValue("class a.Impl", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(Type.getObjectType("a/Impl")), classMethod("toString", stringDesc))));
		assertStringValue("class [I", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(Type.getType("[I")), classMethod("toString", stringDesc))));
		assertStringValue("int", yielded(evaluateRun("Ljava/lang/String;", classes, new LdcInsnNode(Type.getType("[I")), classMethod("getComponentType", "()Ljava/lang/Class;"), classMethod("toString", stringDesc))));
	}

	@Test
	void classLiteralJdkMetadata() {
		// Runtime classes are known, so their metadata should be accessible via 'cls.isX' and such.
		Type entry = Type.getObjectType("java/util/Map$Entry");
		assertIntValue(1, yielded(evaluateRun("Z", List.of(), new LdcInsnNode(entry), classMethod("isInterface", "()Z"))));
		assertIntValue(1, yielded(evaluateRun("Z", List.of(), new LdcInsnNode(entry), classMethod("isMemberClass", "()Z"))));
		assertStringValue("java.util.Map", yielded(evaluateRun("Ljava/lang/String;", List.of(), new LdcInsnNode(entry),
				classMethod("getDeclaringClass", "()Ljava/lang/Class;"), classMethod("getName", "()Ljava/lang/String;"))));
		assertStringValue("java.util.Map.Entry", yielded(evaluateRun("Ljava/lang/String;", List.of(), new LdcInsnNode(entry),
				classMethod("getCanonicalName", "()Ljava/lang/String;"))));

		assertIntValue(Modifier.PUBLIC | Modifier.STATIC | Modifier.ABSTRACT | Modifier.INTERFACE,
				yielded(evaluateRun("I", List.of(), new LdcInsnNode(entry), classMethod("getModifiers", "()I"))));

		Type state = Type.getObjectType("java/lang/Thread$State");
		assertIntValue(1, yielded(evaluateRun("Z", List.of(), new LdcInsnNode(state), classMethod("isEnum", "()Z"))));
		assertIntValue(Modifier.PUBLIC | Modifier.STATIC | Modifier.FINAL | Opcodes.ACC_ENUM, yielded(evaluateRun("I", List.of(), new LdcInsnNode(state), classMethod("getModifiers", "()I"))));

		Type string = Type.getObjectType("java/lang/String");
		assertIntValue(0, yielded(evaluateRun("Z", List.of(), new LdcInsnNode(string), classMethod("isInterface", "()Z"))));
		assertIntValue(Modifier.PUBLIC | Modifier.FINAL, yielded(evaluateRun("I", List.of(), new LdcInsnNode(string), classMethod("getModifiers", "()I"))));
		assertStringValue("java.lang.Object", yielded(evaluateRun("Ljava/lang/String;", List.of(), new LdcInsnNode(string), classMethod("getSuperclass", "()Ljava/lang/Class;"), classMethod("getName", "()Ljava/lang/String;"))));

		// A class in neither the workspace nor the runtime JDK is not known.
		assertInstanceOf(EvaluationFailureResult.class, evaluateRun("Ljava/lang/Class;", List.of(),
				new LdcInsnNode(Type.getObjectType("missing/Nope")), classMethod("getSuperclass", "()Ljava/lang/Class;")));
	}

	@Test
	void classLiteralIsAssignableFrom() {
		List<JvmClassInfo> classes = classKindsWorkspace();
		assertIntValue(1, yielded(isAssignableFromResult(classes, Type.getObjectType("a/Base"), Type.getObjectType("a/Impl"))));
		assertIntValue(0, yielded(isAssignableFromResult(classes, Type.getObjectType("a/Impl"), Type.getObjectType("a/Base"))));
		assertIntValue(1, yielded(isAssignableFromResult(classes, Type.getObjectType("a/I"), Type.getObjectType("a/Impl"))));
		assertIntValue(1, yielded(isAssignableFromResult(classes, Type.getObjectType("java/lang/Object"), Type.getObjectType("a/I"))));

		// Arrays are assignable to Object and the array supertypes, and element types follow the same rules.
		assertIntValue(1, yielded(isAssignableFromResult(classes, Type.getObjectType("java/lang/Object"), Type.getType("[I"))));
		assertIntValue(1, yielded(isAssignableFromResult(classes, Type.getObjectType("java/lang/Cloneable"), Type.getType("[I"))));
		assertIntValue(1, yielded(isAssignableFromResult(classes, Type.getObjectType("java/io/Serializable"), Type.getType("[La/Base;"))));
		assertIntValue(0, yielded(isAssignableFromResult(classes, Type.getObjectType("a/Base"), Type.getType("[La/Base;"))));
		assertIntValue(0, yielded(isAssignableFromResult(classes, Type.getType("[La/Base;"), Type.getObjectType("a/Base"))));
		assertIntValue(1, yielded(isAssignableFromResult(classes, Type.getType("[La/Base;"), Type.getType("[La/Impl;"))));
		assertIntValue(0, yielded(isAssignableFromResult(classes, Type.getType("[La/Impl;"), Type.getType("[La/Base;"))));
		assertIntValue(1, yielded(isAssignableFromResult(classes, Type.getType("[I"), Type.getType("[I"))));
		assertIntValue(0, yielded(isAssignableFromResult(classes, Type.getType("[I"), Type.getType("[J"))));
		assertIntValue(0, yielded(isAssignableFromResult(classes, Type.getType("[Ljava/lang/Object;"), Type.getType("[I"))));
		assertIntValue(1, yielded(isAssignableFromResult(classes, Type.getType("[Ljava/lang/Object;"), Type.getType("[[I"))));

		// Unknown classes and null arguments are not evaluable.
		assertInstanceOf(EvaluationFailureResult.class, isAssignableFromResult(classes, Type.getObjectType("a/Base"), Type.getObjectType("missing/Nope")));
		assertInstanceOf(EvaluationFailureResult.class, evaluateRun("Z", classes, new LdcInsnNode(Type.getObjectType("a/Base")),
				new InsnNode(Opcodes.ACONST_NULL), classMethod("isAssignableFrom", "(Ljava/lang/Class;)Z")));
	}

	@Test
	void classLiteralForName() {
		List<JvmClassInfo> classes = classKindsWorkspace();
		assertClassLiteral(Type.getObjectType("a/Impl"), forNameResult(classes, ObjectValue.string("a.Impl")));
		assertClassLiteral(Type.getType("[La/Impl;"), forNameResult(classes, ObjectValue.string("[La.Impl;")));
		assertClassLiteral(Type.getType("[I"), forNameResult(classes, ObjectValue.string("[I")));
		assertClassLiteral(Type.getObjectType("java/lang/String"), forNameResult(classes, ObjectValue.string("java.lang.String")));

		// Slashes are not binary names. Empty, malformed, and missing names are not classes.
		for (String name : List.of("a/Impl", "", "[X", "[La.Impl", "[L;", "missing.Nope", "[Lmissing.Nope;")) {
			assertInstanceOf(EvaluationFailureResult.class, forNameResult(classes, ObjectValue.string(name)), name);
		}

		// A name that is not known to the evaluator cannot be resolved.
		assertInstanceOf(EvaluationFailureResult.class, forNameResult(classes, StringValue.VAL_STRING));
	}

	@Test
	void classForNameRunsWorkspaceInitializerWhenEnabled() {
		compileFull("ForNameFailing", """
				public class ForNameFailing {
				    static int VALUE = fail();
				    static int fail() { throw new IllegalStateException("initializer"); }
				}
				""");
		String compiled = compile("""
				static int run() throws Exception {
				    Class.forName("ForNameFailing");
				    return 0;
				}
				""");

		// Nothing else touches the class, so its initializer failing shows that the lookup initialized it.
		EvaluationThrowsResult thrown = assertInstanceOf(EvaluationThrowsResult.class,
				evaluateResult(compiled, "run", "()I", null, List.of(), true, get("ForNameFailing")));
		assertEquals("java/lang/ExceptionInInitializerError",
				assertInstanceOf(ThrowableValue.class, thrown.exception()).type().getInternalName());

		// With initializers disabled, the lookup does not run the initializer.
		assertIntValue(0, yielded(evaluateResult(compiled, "run", "()I", null, List.of(), false, get("ForNameFailing"))));
	}

	@Test
	void unnamedClassValueAbortsForNewMethods() {
		// A class value from an unknown source has no known name, so none of these methods can be evaluated.
		String[][] methods = {
				{"isArray", "()Z"},
				{"isInterface", "()Z"},
				{"getComponentType", "()Ljava/lang/Class;"},
				{"getInterfaces", "()[Ljava/lang/Class;"},
				{"getModifiers", "()I"},
				{"getTypeName", "()Ljava/lang/String;"},
				{"getCanonicalName", "()Ljava/lang/String;"},
				{"toString", "()Ljava/lang/String;"}
		};
		for (String[] method : methods) {
			Type returnType = Type.getReturnType(method[1]);
			String desc = "(Ljava/lang/Class;)" + returnType.getDescriptor();
			ClassNode runner = syntheticClass("synthetic/UnnamedClassRunner", Opcodes.ACC_PUBLIC);
			runner.methods.add(syntheticMethod("run", desc, Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
					new VarInsnNode(Opcodes.ALOAD, 0),
					new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", method[0], method[1], false),
					new InsnNode(returnType.getOpcode(Opcodes.IRETURN))));

			EvaluationResult result = evaluatorWithOverrides(List.of(), runner)
					.evaluate(runner.name, "run", desc, null, List.of(ObjectValue.VAL_CLASS));
			assertInstanceOf(EvaluationFailureResult.class, result, method[0]);
		}
	}

	@Nonnull
	private static ReValue yielded(@Nonnull EvaluationResult result) {
		return assertInstanceOf(EvaluationYieldResult.class, result).value();
	}

	private static void assertClassLiteral(@Nonnull Type expected, @Nonnull EvaluationResult result) {
		ReValue value = yielded(result);
		if (value instanceof ClassLiteralValueImpl literal)
			assertEquals(expected, literal.literal());
		else
			fail("Expected class literal " + expected + ", got: " + value);
	}

	private static void assertNullValue(@Nonnull EvaluationResult result) {
		ReValue value = yielded(result);
		assertTrue(value instanceof ObjectValue object && object.isNull(), "Expected null, got: " + value);
	}

	@Nonnull
	private static MethodInsnNode classMethod(@Nonnull String name, @Nonnull String desc) {
		return new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", name, desc, false);
	}

	@Nonnull
	private static EvaluationResult evaluateRun(@Nonnull String returnDesc, @Nonnull List<JvmClassInfo> workspaceClasses,
	                                            @Nonnull AbstractInsnNode... body) {
		List<AbstractInsnNode> instructions = new ArrayList<>(List.of(body));
		instructions.add(new InsnNode(Type.getType(returnDesc).getOpcode(Opcodes.IRETURN)));
		ClassNode runner = syntheticClass("synthetic/ClassMethodRunner", Opcodes.ACC_PUBLIC);
		runner.methods.add(syntheticMethod("run", "()" + returnDesc, Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
				instructions.toArray(AbstractInsnNode[]::new)));
		return evaluatorWithOverrides(workspaceClasses, runner)
				.evaluate(runner.name, "run", "()" + returnDesc, null, List.of());
	}

	@Nonnull
	private static EvaluationResult isAssignableFromResult(@Nonnull List<JvmClassInfo> classes,
	                                                       @Nonnull Type type, @Nonnull Type from) {
		return evaluateRun("Z", classes, new LdcInsnNode(type), new LdcInsnNode(from),
				classMethod("isAssignableFrom", "(Ljava/lang/Class;)Z"));
	}

	@Nonnull
	private static EvaluationResult forNameResult(@Nonnull List<JvmClassInfo> classes, @Nonnull ReValue name) {
		ClassNode runner = syntheticClass("synthetic/ForNameRunner", Opcodes.ACC_PUBLIC);
		runner.methods.add(syntheticMethod("run", "(Ljava/lang/String;)Ljava/lang/Class;", Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
				new VarInsnNode(Opcodes.ALOAD, 0),
				new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Class", "forName", "(Ljava/lang/String;)Ljava/lang/Class;", false),
				new InsnNode(Opcodes.ARETURN)));
		return evaluatorWithOverrides(classes, runner)
				.evaluate(runner.name, "run", "(Ljava/lang/String;)Ljava/lang/Class;", null, List.of(name));
	}

	@Nonnull
	private static JvmClassInfo classOf(@Nonnull String name, int access, @Nonnull String superName,
	                                    @Nonnull Consumer<ClassNode> customizer) {
		return TestClassUtils.createClass(name, node -> {
			node.version = Opcodes.V17;
			node.access = access;
			node.superName = superName;
			customizer.accept(node);
		});
	}

	/**
	 * @return Workspace classes covering each kind of class the {@link Class} metadata methods report on.
	 */
	@Nonnull
	private static List<JvmClassInfo> classKindsWorkspace() {
		String object = "java/lang/Object";
		return List.of(
				classOf("a/I", Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT, object, node -> {}),
				classOf("a/E", Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_ENUM | Opcodes.ACC_SUPER, "java/lang/Enum", node -> {}),
				classOf("a/Ann", Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT | Opcodes.ACC_ANNOTATION, object,
						node -> node.interfaces = List.of("java/lang/annotation/Annotation")),
				classOf("a/R", Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER, "java/lang/Record",
						node -> node.recordComponents = List.of(new RecordComponentNode("x", "I", null))),
				classOf("a/S", Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_SUPER, object,
						node -> node.permittedSubclasses = List.of("a/Impl")),
				classOf("a/Syn", Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC | Opcodes.ACC_SUPER, object, node -> {}),
				classOf("a/Base", Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, object, node -> {}),
				classOf("a/Impl", Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, "a/Base",
						node -> node.interfaces = List.of("a/I")),
				classOf("a/Outer", Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, object, node -> {}),
				classOf("a/Outer$Priv", Opcodes.ACC_SUPER, object, node -> {
					node.nestHostClass = "a/Outer";
					node.innerClasses.add(new InnerClassNode("a/Outer$Priv", "a/Outer", "Priv", Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC));
				}),
				classOf("a/Outer$1Local", Opcodes.ACC_SUPER, object, node -> {
					node.outerClass = "a/Outer";
					node.outerMethod = "run";
					node.outerMethodDesc = "()V";
					node.innerClasses.add(new InnerClassNode("a/Outer$1Local", null, "Local", 0));
				}),
				classOf("a/Outer$1", Opcodes.ACC_SUPER, object, node -> {
					node.outerClass = "a/Outer";
					node.outerMethod = "run";
					node.outerMethodDesc = "()V";
					node.innerClasses.add(new InnerClassNode("a/Outer$1", null, null, 0));
				})
		);
	}

	@Nonnull
	private static ClassNode classNameRunner(@Nonnull Type literal, @Nonnull String method) {
		// class ClassNameRunner {
		//   static String run() {
		//    return <literal>.<method>();
		//   }
		// }
		//
		// Intention is to use 'getName' or 'getSimpleName' on a class literal.
		ClassNode runner = syntheticClass("synthetic/ClassNameRunner", Opcodes.ACC_PUBLIC);
		runner.methods.add(syntheticMethod("run", "()Ljava/lang/String;", Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
				new LdcInsnNode(literal),
				new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", method, "()Ljava/lang/String;", false),
				new InsnNode(Opcodes.ARETURN)));
		return runner;
	}

	@Nonnull
	private static ReValue evaluateClassName(@Nonnull Type literal, @Nonnull String method,
	                                         @Nonnull List<JvmClassInfo> workspaceClasses,
	                                         @Nonnull ClassNode... overrides) {
		return assertInstanceOf(EvaluationYieldResult.class, evaluateClassNameResult(literal, method, workspaceClasses, overrides)).value();
	}

	@Nonnull
	private static EvaluationResult evaluateClassNameResult(@Nonnull Type literal, @Nonnull String method,
	                                                        @Nonnull List<JvmClassInfo> workspaceClasses,
	                                                        @Nonnull ClassNode... overrides) {
		ClassNode runner = classNameRunner(literal, method);
		ClassNode[] allOverrides = new ClassNode[overrides.length + 1];
		allOverrides[0] = runner;
		System.arraycopy(overrides, 0, allOverrides, 1, overrides.length);
		return evaluatorWithOverrides(workspaceClasses, allOverrides)
				.evaluate(runner.name, "run", "()Ljava/lang/String;", null, List.of());
	}

	@Test
	void resourceStreamReadsAbsoluteNames() throws Exception {
		// A workspace that defines some text files should let the evaluator read them with absolute names.
		Workspace workspace = TestClassUtils.fromBundle(TestClassUtils.fromFiles(
				TestClassUtils.createFile("a/b/data.txt", "abc".getBytes(StandardCharsets.UTF_8)),
				TestClassUtils.createFile("META-INF/x.txt", "meta".getBytes(StandardCharsets.UTF_8))));
		assertEquals("abc", readResourceStream(resourceStreamResult(workspace, Type.getObjectType("x/Y"), "/a/b/data.txt")));
		assertEquals("meta", readResourceStream(resourceStreamResult(workspace, Type.getObjectType("x/Y"), "/META-INF/x.txt")));
	}

	@Test
	void resourceStreamResolvesRelativeNameFromThePackage() throws Exception {
		// Relative names to the class's package should be resolved to absolute names, and then read from the workspace.
		Workspace workspace = resourceWorkspace("a/b/data.txt", "abc");
		assertEquals("abc", readResourceStream(resourceStreamResult(workspace, Type.getObjectType("a/b/C"), "data.txt")));
	}

	@Test
	void resourceStreamInTheDefaultPackageUsesTheNameAsIs() throws Exception {
		// For a resource not in some directory, the name itself is effectively absolute, and should be read from the workspace as-is.
		Workspace workspace = resourceWorkspace("data.txt", "abc");
		assertEquals("abc", readResourceStream(resourceStreamResult(workspace, Type.getObjectType("C"), "data.txt")));
	}

	@Test
	void resourceStreamMissReturnsNull() {
		// Some path that doesn't actually exist in the workspace should return null.
		Workspace workspace = resourceWorkspace("a/b/data.txt", "abc");
		assertNullResource(resourceStreamResult(workspace, Type.getObjectType("a/b/C"), "missing.txt"));
	}

	@Test
	void resourceStreamMissOutsideTheJdkReturnsNull() {
		// Library packages are not JDK packages, so a resource that doesn't exist in the workspace should return null.
		Workspace workspace = resourceWorkspace("a/b/data.txt", "abc");
		assertNullResource(resourceStreamResult(workspace, Type.getObjectType("a/b/C"), "/org/apache/missing.txt"));
	}

	@Test
	void resourceStreamOnJdkClassDoesNotFindIt() {
		// Class.getResourceAsStream on a JDK class searches the JDK module, not the classpath.
		// So the evaluator shouldn't yield the workspace defined resource.
		Workspace workspace = resourceWorkspace("java/lang/data.txt", "abc");
		EvaluationResult result = resourceStreamResult(workspace, Type.getObjectType("java/lang/String"), "data.txt");
		assertNullResource(result);
	}

	@Test
	void resourceStreamOnArrayClass() throws Exception {
		// Array classes resolve names through their element type.
		Workspace workspace = resourceWorkspace("a/b/data.txt", "abc");
		EvaluationResult result = resourceStreamResult(workspace, Type.getType("[La/b/C;"), "data.txt");
		assertEquals("abc", readResourceStream(result));
	}

	@Test
	void resourceStreamWithDirectoryNameAborts() {
		// Directories aren't resources.
		Workspace workspace = resourceWorkspace("a/b/data.txt", "abc");
		assertInstanceOf(EvaluationFailureResult.class, resourceStreamResult(workspace, Type.getObjectType("a/b/C"), "sub/"));
		assertInstanceOf(EvaluationFailureResult.class, resourceStreamResult(workspace, Type.getObjectType("a/b/C"), ""));
	}

	@Test
	void resourceStreamWithNonCanonicalNameAborts() {
		// The class loader does not normalize these names.
		Workspace workspace = resourceWorkspace("a/b/data.txt", "abc");
		for (String name : List.of("../data.txt", "./data.txt", "x//data.txt", "/a/b/../data.txt", "/a\\b\\data.txt")) {
			EvaluationResult result = resourceStreamResult(workspace, Type.getObjectType("a/b/C"), name);
			assertInstanceOf(EvaluationFailureResult.class, result, name);
		}
	}

	@Test
	void resourceStreamWithUnknownOrNullNameAborts() {
		// For class resource operations on values that are null or unknown,
		// we can't trust the resolution has a reference to operate off of.
		Workspace workspace = resourceWorkspace("a/b/data.txt", "abc");
		Type literal = Type.getObjectType("a/b/C");
		assertInstanceOf(EvaluationFailureResult.class, resourceStreamResult(workspace, literal, StringValue.VAL_STRING));
		assertInstanceOf(EvaluationFailureResult.class, resourceStreamResult(workspace, literal, StringValue.VAL_STRING_NULL));
	}

	@Test
	void resourceStreamOnUnnamedClassValueAborts() {
		// A class reference from an unknown source has no known name,
		// so we can't resolve the resource relative to its package.
		Workspace workspace = resourceWorkspace("a/b/data.txt", "abc");
		ClassNode runner = syntheticClass("synthetic/UnnamedResourceRunner", Opcodes.ACC_PUBLIC);
		runner.methods.add(syntheticMethod("run", "(Ljava/lang/Class;)Ljava/io/InputStream;", Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
				new VarInsnNode(Opcodes.ALOAD, 0),
				new LdcInsnNode("data.txt"),
				new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getResourceAsStream", "(Ljava/lang/String;)Ljava/io/InputStream;", false),
				new InsnNode(Opcodes.ARETURN)));
		EvaluationResult result = evaluatorWithOverrides(workspace, runner).evaluate(runner.name, "run", "(Ljava/lang/Class;)Ljava/io/InputStream;", null, List.of(ObjectValue.VAL_CLASS));
		assertInstanceOf(EvaluationFailureResult.class, result);
	}

	@Test
	void resourceStreamAbortsLargeResource() {
		int large = 32 * 1024 * 1024;
		Workspace workspace = resourceWorkspace("a/b/big.bin", new byte[large]);
		assertInstanceOf(EvaluationFailureResult.class, resourceStreamResult(workspace, Type.getObjectType("a/b/C"), "big.bin"));
	}

	@Test
	void resourceStreamPrefersThePrimaryResource() throws Exception {
		Workspace workspace = resourceWorkspace("a/b/data.txt", "primary");
		workspace.addSupportingResource(supportingResource("a/b/data.txt", "supporting"));
		assertEquals("primary", readResourceStream(resourceStreamResult(workspace, Type.getObjectType("a/b/C"), "data.txt")));
	}

	@Test
	void resourceStreamSearchesSupportingResources() throws Exception {
		Workspace workspace = TestClassUtils.fromBundle(TestClassUtils.fromFiles());
		workspace.addSupportingResource(supportingResource("a/b/data.txt", "supporting"));
		assertEquals("supporting", readResourceStream(resourceStreamResult(workspace, Type.getObjectType("a/b/C"), "data.txt")));
	}

	@Test
	void resourceStreamReadsAnEmptyEntry() throws Exception {
		Workspace workspace = resourceWorkspace("a/b/empty.txt", new byte[0]);
		assertEquals(0, readResourceStreamBytes(resourceStreamResult(workspace, Type.getObjectType("a/b/C"), "empty.txt")).length);
	}

	@Test
	void classLoaderResourceStreamReadsWorkspaceResource() throws Exception {
		// Obfuscators key decryption off resource bytes read through the class's loader.
		Workspace workspace = resourceWorkspace("a/b/data.bin", "abc");
		EvaluationResult result = runLoaderCode(workspace, "()Ljava/io/InputStream;", List.of(),
				new LdcInsnNode(Type.getObjectType(LOADER_RUNNER)),
				classGetClassLoader(),
				new LdcInsnNode("a/b/data.bin"),
				loaderGetResourceAsStream());
		assertEquals("abc", readResourceStream(result));
	}

	@Test
	void classLoaderResourceStreamDoesNotResolveNamesRelativeToThePackage() {
		// Unlike Class.getResourceAsStream, loader names are always absolute.
		Workspace workspace = resourceWorkspace("a/b/data.bin", "abc");
		assertNullResource(loaderResourceStreamResult(workspace, "data.bin"));
	}

	@Test
	void classLoaderResourceStreamWithLeadingSlashReturnsNull() {
		// Loader names are never prefixed with a slash, so the JVM finds nothing.
		Workspace workspace = resourceWorkspace("a/b/data.bin", "abc");
		assertNullResource(loaderResourceStreamResult(workspace, "/a/b/data.bin"));
	}

	@Test
	void classLoaderResourceStreamReadsJdkClassFile() throws Exception {
		// The loader delegates to the JDK before the classpath, so the workspace copy is never seen.
		Workspace workspace = resourceWorkspace("java/lang/Object.class", "fake");
		byte[] expected = RuntimeWorkspaceResource.getRuntimeClass("java/lang/Object");
		assertArrayEquals(expected, readResourceStreamBytes(loaderResourceStreamResult(workspace, "java/lang/Object.class")));
	}

	@Test
	void classLoaderResourceStreamReadsWorkspaceResourceInJdkPackage() throws Exception {
		// Resources that are not class files in JDK packages are encapsulated, so the classpath is searched.
		Workspace workspace = resourceWorkspace("java/lang/data.txt", "abc");
		assertEquals("abc", readResourceStream(loaderResourceStreamResult(workspace, "java/lang/data.txt")));
	}

	@Test
	void classLoaderOfJdkClassIsTheBootstrapLoader() {
		// Classes of the bootstrap loader report it as null, including primitives and arrays of either.
		Workspace workspace = resourceWorkspace("a/b/data.bin", "abc");
		for (String descriptor : List.of("Ljava/lang/String;", "[Ljava/lang/String;", "[[I")) {
			EvaluationResult result = runLoaderCode(workspace, "()Ljava/lang/ClassLoader;", List.of(),
					new LdcInsnNode(Type.getType(descriptor)),
					classGetClassLoader());
			assertNullResource(result);
		}
		EvaluationResult primitive = runLoaderCode(workspace, "()Ljava/lang/ClassLoader;", List.of(),
				new LdcInsnNode(Type.getType("[I")),
				classGetComponentType(),
				classGetClassLoader());
		assertNullResource(primitive);
	}

	@Test
	void classLoaderOfWorkspaceArrayIsTheApplicationLoader() throws Exception {
		// Arrays are defined by their element type's loader.
		Workspace workspace = resourceWorkspace("a/b/data.bin", "abc");
		EvaluationResult result = runLoaderCode(workspace, "()Ljava/io/InputStream;", List.of(),
				new LdcInsnNode(Type.getType("[[L" + LOADER_RUNNER + ";")),
				classGetClassLoader(),
				new LdcInsnNode("a/b/data.bin"),
				loaderGetResourceAsStream());
		assertEquals("abc", readResourceStream(result));
	}

	@Test
	void classLoaderOfPlatformOrUnknownClassAborts() {
		// The platform loader is not modeled, and an unknown class has no known loader.
		// If there's ever a need to actually support operations on modules like 'java.sql' then we can revisit this.
		Workspace workspace = resourceWorkspace("a/b/data.bin", "abc");
		for (String name : List.of("java/sql/Connection", "a/b/Missing")) {
			EvaluationResult result = runLoaderCode(workspace, "()Ljava/lang/ClassLoader;", List.of(),
					new LdcInsnNode(Type.getObjectType(name)),
					classGetClassLoader());
			assertInstanceOf(EvaluationFailureResult.class, result, name);
		}
	}

	@Test
	void classLoaderResourceStreamOnOtherLoaderIsNotModeled() {
		// A loader of unknown origin may be a custom loader, so it must not read the workspace's resources.
		// Ordinary dispatch on the unknown loader may still yield an unknown stream.
		Workspace workspace = resourceWorkspace("a/b/data.bin", "abc");
		EvaluationResult result = runLoaderCode(workspace, "(Ljava/lang/ClassLoader;)Ljava/io/InputStream;",
				List.of(ObjectValue.object(Type.getObjectType("java/lang/ClassLoader"), Nullness.NOT_NULL)),
				new VarInsnNode(Opcodes.ALOAD, 0),
				new LdcInsnNode("a/b/data.bin"),
				loaderGetResourceAsStream());
		if (result instanceof EvaluationYieldResult(ReValue value))
			assertFalse(value instanceof InstancedObjectValue<?>, "Unknown loader must not yield a known stream");
	}

	@Test
	void systemClassLoaderReadsWorkspaceResource() throws Exception {
		// The system loader is the application loader, which loads the workspace.
		Workspace workspace = resourceWorkspace("a/b/data.bin", "abc");
		EvaluationResult viaLoader = runLoaderCode(workspace, "()Ljava/io/InputStream;", List.of(),
				new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/ClassLoader", "getSystemClassLoader", "()Ljava/lang/ClassLoader;", false),
				new LdcInsnNode("a/b/data.bin"),
				loaderGetResourceAsStream());
		assertEquals("abc", readResourceStream(viaLoader));
		EvaluationResult viaStatic = runLoaderCode(workspace, "()Ljava/io/InputStream;", List.of(),
				new LdcInsnNode("a/b/data.bin"),
				new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/ClassLoader", "getSystemResourceAsStream", "(Ljava/lang/String;)Ljava/io/InputStream;", false));
		assertEquals("abc", readResourceStream(viaStatic));
	}

	@Test
	void contextClassLoaderReadsWorkspaceResource() throws Exception {
		// The main thread's context loader is the application loader.
		Workspace workspace = resourceWorkspace("a/b/data.bin", "abc");
		EvaluationResult result = runLoaderCode(workspace, "()Ljava/io/InputStream;", List.of(),
				currentThread(),
				new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Thread", "getContextClassLoader", "()Ljava/lang/ClassLoader;", false),
				new LdcInsnNode("a/b/data.bin"),
				loaderGetResourceAsStream());
		assertEquals("abc", readResourceStream(result));
	}

	@Test
	void contextClassLoaderCanBeReplaced() {
		// The thread reports the loader it was last given.
		Workspace workspace = resourceWorkspace("a/b/data.bin", "abc");
		EvaluationResult result = runLoaderCode(workspace, "()Ljava/lang/ClassLoader;", List.of(),
				currentThread(),
				new InsnNode(Opcodes.ACONST_NULL),
				new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Thread", "setContextClassLoader", "(Ljava/lang/ClassLoader;)V", false),
				currentThread(),
				new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Thread", "getContextClassLoader", "()Ljava/lang/ClassLoader;", false));
		assertNullResource(result);
	}

	@Test
	void resourceStreamOnPrimitiveClassReturnsNull() {
		// Primitive classes belong to 'java.base', which encapsulates its resources.
		Workspace workspace = resourceWorkspace("data.txt", "abc");
		EvaluationResult result = runLoaderCode(workspace, "()Ljava/io/InputStream;", List.of(),
				new LdcInsnNode(Type.getType("[I")),
				classGetComponentType(),
				new LdcInsnNode("/data.txt"),
				new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getResourceAsStream", "(Ljava/lang/String;)Ljava/io/InputStream;", false));
		assertNullResource(result);
	}

	@Test
	void resourceStreamOnJdkClassReadsClassFilesOfItsModule() throws Exception {
		// JDK modules do not encapsulate class files, so relative and absolute names in the same module resolve.
		Workspace workspace = resourceWorkspace("java/lang/Object.class", "fake");
		Type string = Type.getObjectType("java/lang/String");
		assertArrayEquals(RuntimeWorkspaceResource.getRuntimeClass("java/lang/Object"),
				readResourceStreamBytes(resourceStreamResult(workspace, string, "Object.class")));
		assertArrayEquals(RuntimeWorkspaceResource.getRuntimeClass("java/util/List"),
				readResourceStreamBytes(resourceStreamResult(workspace, string, "/java/util/List.class")));

		// A JDK class only searches its own module, and 'java.sql' is not 'java.base'.
		assertNullResource(resourceStreamResult(workspace, string, "/java/sql/Connection.class"));
	}

	@Test
	void resourceStreamOnClassInRecafRuntimePackageReadsWorkspace() throws Exception {
		// Libraries bundled with Recaf are not JDK classes, so a workspace copy of them uses the workspace's resources.
		Workspace workspace = resourceWorkspace("org/objectweb/asm/data.txt", "abc");
		assertEquals("abc", readResourceStream(resourceStreamResult(workspace, Type.getObjectType("org/objectweb/asm/ClassReader"), "data.txt")));
	}

	@Nonnull
	private static EvaluationResult runLoaderCode(@Nonnull Workspace workspace, @Nonnull String desc,
	                                              @Nonnull List<ReValue> arguments, @Nonnull AbstractInsnNode... code) {
		ClassNode runner = syntheticClass(LOADER_RUNNER, Opcodes.ACC_PUBLIC);
		AbstractInsnNode[] body = Arrays.copyOf(code, code.length + 1);
		body[code.length] = new InsnNode(Opcodes.ARETURN);
		runner.methods.add(syntheticMethod("run", desc, Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, body));
		return evaluatorWithOverrides(workspace, runner).evaluate(runner.name, "run", desc, null, arguments);
	}

	@Nonnull
	private static EvaluationResult loaderResourceStreamResult(@Nonnull Workspace workspace, @Nonnull String name) {
		return runLoaderCode(workspace, "()Ljava/io/InputStream;", List.of(),
				new LdcInsnNode(Type.getObjectType(LOADER_RUNNER)),
				classGetClassLoader(),
				new LdcInsnNode(name),
				loaderGetResourceAsStream());
	}

	@Nonnull
	private static MethodInsnNode classGetClassLoader() {
		return new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getClassLoader", "()Ljava/lang/ClassLoader;", false);
	}

	@Nonnull
	private static MethodInsnNode classGetComponentType() {
		return new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getComponentType", "()Ljava/lang/Class;", false);
	}

	@Nonnull
	private static MethodInsnNode loaderGetResourceAsStream() {
		return new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/ClassLoader", "getResourceAsStream", "(Ljava/lang/String;)Ljava/io/InputStream;", false);
	}

	@Nonnull
	private static MethodInsnNode currentThread() {
		return new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Thread", "currentThread", "()Ljava/lang/Thread;", false);
	}

	@Nonnull
	private static Workspace resourceWorkspace(@Nonnull String name, @Nonnull String content) {
		return resourceWorkspace(name, content.getBytes(StandardCharsets.UTF_8));
	}

	@Nonnull
	private static Workspace resourceWorkspace(@Nonnull String name, @Nonnull byte[] content) {
		return TestClassUtils.fromBundle(TestClassUtils.fromFiles(TestClassUtils.createFile(name, content)));
	}

	@Nonnull
	private static WorkspaceResource supportingResource(@Nonnull String name, @Nonnull String content) {
		return new WorkspaceResourceBuilder()
				.withFileBundle(TestClassUtils.fromFiles(TestClassUtils.createFile(name, content.getBytes(StandardCharsets.UTF_8))))
				.build();
	}

	@Nonnull
	private static EvaluationResult resourceStreamResult(@Nonnull Workspace workspace, @Nonnull Type literal,
	                                                     @Nonnull String name) {
		return resourceStreamResult(workspace, literal, ObjectValue.string(name));
	}

	@Nonnull
	private static EvaluationResult resourceStreamResult(@Nonnull Workspace workspace, @Nonnull Type literal,
	                                                     @Nonnull ReValue name) {
		ClassNode runner = syntheticClass("synthetic/ResourceStreamRunner", Opcodes.ACC_PUBLIC);
		runner.methods.add(syntheticMethod("run", "(Ljava/lang/String;)Ljava/io/InputStream;", Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
				new LdcInsnNode(literal),
				new VarInsnNode(Opcodes.ALOAD, 0),
				new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getResourceAsStream", "(Ljava/lang/String;)Ljava/io/InputStream;", false),
				new InsnNode(Opcodes.ARETURN)));
		return evaluatorWithOverrides(workspace, runner)
				.evaluate(runner.name, "run", "(Ljava/lang/String;)Ljava/io/InputStream;", null, List.of(name));
	}

	@Nonnull
	private static byte[] readResourceStreamBytes(@Nonnull EvaluationResult result) throws Exception {
		ReValue value = assertInstanceOf(EvaluationYieldResult.class, result).value();
		InstancedObjectValue<?> stream = assertInstanceOf(InstancedObjectValue.class, value);
		return ((ByteArrayInputStream) stream.getRealInstance()).readAllBytes();
	}

	@Nonnull
	private static String readResourceStream(@Nonnull EvaluationResult result) throws Exception {
		return new String(readResourceStreamBytes(result), StandardCharsets.UTF_8);
	}

	private static void assertNullResource(@Nonnull EvaluationResult result) {
		ReValue value = assertInstanceOf(EvaluationYieldResult.class, result, result::toString).value();
		assertTrue(value instanceof ObjectValue object && object.isNull());
	}

	@Nonnull
	private static JvmClassInfo nestedClass(@Nonnull String name, @Nonnull String outer, @Nonnull String inner) {
		return TestClassUtils.createClass(name, node ->
				node.innerClasses.add(new InnerClassNode(name, outer, inner, Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC)));
	}

	@Test
	void nullMergedWithAnotherTypeIsMaybeNullInEitherOrder() throws Exception {
		// A null takes the other value's type, but the merged value has unknown nullness.
		ReInterpreter interpreter = newEmptyInterpreter();
		ReValue foo = interpreter.newOperation(new LdcInsnNode(Type.getObjectType("a/Foo")));
		ReValue text = ObjectValue.string("text");
		ReValue ints = ArrayValue.of(Type.getType("[I"), Nullness.NOT_NULL);

		// A named class literal loses its name, since the merged value may be null.
		assertEquals(ObjectValue.VAL_CLASS_MAYBE_NULL, interpreter.merge(ObjectValue.VAL_OBJECT_NULL, foo));
		assertEquals(ObjectValue.VAL_CLASS_MAYBE_NULL, interpreter.merge(foo, ObjectValue.VAL_OBJECT_NULL));

		// A typed null of another type gives the same result in either order.
		assertEquals(ObjectValue.VAL_OBJECT_MAYBE_NULL, interpreter.merge(ObjectValue.VAL_CLASS_NULL, ObjectValue.VAL_OBJECT));
		assertEquals(ObjectValue.VAL_OBJECT_MAYBE_NULL, interpreter.merge(ObjectValue.VAL_OBJECT, ObjectValue.VAL_CLASS_NULL));

		// Strings and arrays keep their type, and the merged value is maybe-null in either order.
		for (ReValue value : List.of(text, ints)) {
			ObjectValue merged = (ObjectValue) interpreter.merge(ObjectValue.VAL_OBJECT_NULL, value);
			assertEquals(value.type(), merged.type());
			assertEquals(Nullness.UNKNOWN, merged.nullness());
			assertEquals(merged, interpreter.merge(value, ObjectValue.VAL_OBJECT_NULL));
		}
	}

	@Test
	void arrayMergedWithNonArrayObjectKeepsItsNullness() {
		// The array takes the object's type. The merged nullness is the merge of both, so an unknown object stays unknown.
		ReInterpreter interpreter = newEmptyInterpreter();
		ReValue ints = ArrayValue.of(Type.getType("[I"), Nullness.NOT_NULL);
		assertEquals(ObjectValue.VAL_OBJECT_MAYBE_NULL, interpreter.merge(ints, ObjectValue.VAL_OBJECT_MAYBE_NULL));
		assertEquals(ObjectValue.VAL_OBJECT_MAYBE_NULL, interpreter.merge(ObjectValue.VAL_OBJECT_MAYBE_NULL, ints));
	}

	@Test
	void arraysOfOtherElementTypesKeepTheirNullness() {
		// The merged array is maybe-null when either side is maybe-null, in either order.
		ReInterpreter interpreter = newEmptyInterpreter();
		ReValue objectsMaybe = ArrayValue.of(Type.getType("[Ljava/lang/Object;"), Nullness.UNKNOWN);
		ReValue classesNotNull = ArrayValue.of(Type.getType("[Ljava/lang/Class;"), Nullness.NOT_NULL);
		assertEquals(Nullness.UNKNOWN, ((ObjectValue) interpreter.merge(objectsMaybe, classesNotNull)).nullness());
		assertEquals(Nullness.UNKNOWN, ((ObjectValue) interpreter.merge(classesNotNull, objectsMaybe)).nullness());
	}

	@Test
	void nullArrayMergedWithNullObjectStaysNull() {
		// Both values are null, so the merge is null in either order.
		ReInterpreter interpreter = newEmptyInterpreter();
		ReValue ints = ArrayValue.of(Type.getType("[I"), Nullness.NULL);
		assertEquals(ObjectValue.VAL_OBJECT_NULL, interpreter.merge(ints, ObjectValue.VAL_OBJECT_NULL));
		assertEquals(ObjectValue.VAL_OBJECT_NULL, interpreter.merge(ObjectValue.VAL_OBJECT_NULL, ints));
	}

	@Test
	void notNullValuesOfDifferentDimensionsStayNotNull() {
		// Two values that are never null merge to a value that is never null.
		ReInterpreter interpreter = newEmptyInterpreter();
		ReValue strings = ArrayValue.of(Type.getType("[Ljava/lang/String;"), Nullness.NOT_NULL);
		assertEquals(ObjectValue.VAL_OBJECT, interpreter.merge(strings, ObjectValue.VAL_OBJECT));
		assertEquals(ObjectValue.VAL_OBJECT, interpreter.merge(ObjectValue.VAL_OBJECT, strings));
	}

	@Nonnull
	private static ReInterpreter newEmptyInterpreter() {
		Workspace workspace = TestClassUtils.fromBundle(new BasicJvmClassBundle());
		JvmTransformerContext ctx = new JvmTransformerContext(workspace, workspace.getPrimaryResource(), Collections.emptyList());
		return ctx.newInterpreter(new InheritanceGraph(workspace));
	}
}
