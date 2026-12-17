package software.coley.recaf.util;

import jakarta.annotation.Nonnull;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Trio of a name, type, and owner.
 *
 * @param owner
 * 		Element owner.
 * @param name
 * 		Element name.
 * @param desc
 * 		Element type.
 *
 * @author Matt Coley
 * @see NameTypePair
 */
public record NameDescOwner(@Nonnull String owner, @Nonnull String name, @Nonnull String desc) {
	/**
	 * @param min
	 * 		Method instruction to create a trio for.
	 *
	 * @return Trio of the method's owner, name, and descriptor.
	 */
	@Nonnull
	public static NameDescOwner of(@Nonnull MethodInsnNode min) {
		return new NameDescOwner(min.owner, min.name, min.desc);
	}

	/**
	 * @param fin
	 * 		Field instruction to create a trio for.
	 *
	 * @return Trio of the field's owner, name, and descriptor.
	 */
	@Nonnull
	public static NameDescOwner of(@Nonnull FieldInsnNode fin) {
		return new NameDescOwner(fin.owner, fin.name, fin.desc);
	}

	/**
	 * @param owner
	 * 		Class owner to use for the trio.
	 * @param field
	 * 		Field to create a trio for.
	 *
	 * @return Trio of the field's owner, name, and descriptor.
	 */
	@Nonnull
	public static NameDescOwner of(@Nonnull String owner, @Nonnull FieldNode field) {
		return new NameDescOwner(owner, field.name, field.desc);
	}

	/**
	 * @param owner
	 * 		Class owner to use for the trio.
	 * @param method
	 * 		Method to create a trio for.
	 *
	 * @return Trio of the method's owner, name, and descriptor.
	 */
	@Nonnull
	public static NameDescOwner of(@Nonnull String owner, @Nonnull MethodNode method) {
		return new NameDescOwner(owner, method.name, method.desc);
	}
}
