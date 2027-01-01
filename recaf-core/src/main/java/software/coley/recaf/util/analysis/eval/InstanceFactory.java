package software.coley.recaf.util.analysis.eval;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import software.coley.recaf.util.Types;
import software.coley.recaf.util.analysis.ReFrame;
import software.coley.recaf.util.analysis.ReInterpreter;
import software.coley.recaf.util.analysis.gen.InstanceMapperGenerator;
import software.coley.recaf.util.analysis.gen.InstanceMethodInvokeHandlerGenerator;
import software.coley.recaf.util.analysis.gen.InstanceStaticMapperGenerator;
import software.coley.recaf.util.analysis.lookup.BasicInvokeStaticLookup;
import software.coley.recaf.util.analysis.lookup.BasicLookupUtils;
import software.coley.recaf.util.analysis.value.ArrayValue;
import software.coley.recaf.util.analysis.value.DoubleValue;
import software.coley.recaf.util.analysis.value.FloatValue;
import software.coley.recaf.util.analysis.value.IntValue;
import software.coley.recaf.util.analysis.value.LongValue;
import software.coley.recaf.util.analysis.value.ObjectValue;
import software.coley.recaf.util.analysis.value.ReValue;
import software.coley.recaf.util.analysis.value.StringValue;
import software.coley.recaf.util.analysis.value.impl.ArrayValueImpl;
import software.coley.recaf.util.analysis.value.impl.ObjectValueBoxImpl;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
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
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Array;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.spec.AlgorithmParameterSpec;
import java.security.spec.KeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.zip.Inflater;

/**
 * Factory for creating real instances of supported types and handling method calls on them.
 *
 * @author Matt Coley
 */
public class InstanceFactory extends BasicLookupUtils {
	private final Map<String, InstanceMapper> mappers = new HashMap<>();
	private final Map<String, MethodInvokeHandler<?>> methodHandlers = new HashMap<>();
	private final Map<String, MethodInvokeStaticHandler> staticMethodHandlers = new HashMap<>();
	private final Map<String, Supplier<ReValue>> staticFieldValues = new HashMap<>();
	private final Set<String> supportedTypes = new HashSet<>();

	/**
	 * Register supported types and method handlers.
	 */
	public InstanceFactory() {
		registerCtorMappers();
		registerCollectionCtorMappers();

		registerStaticMappers();
		registerCollectionStaticMappers();
		registerStaticFieldValues();
		registerStaticMethodHandlers();

		registerMethodHandlers();
		registerCollectionMethodHandlers();
		registerStreamMethodHandlers();
	}

	/**
	 * @see InstanceMethodInvokeHandlerGenerator
	 */
	@SuppressWarnings("all")
	private void registerMethodHandlers() {
		// java.lang.String
		registerMethodHandler("java/lang/String", "equals", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> z(receiver.equals(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "length", "()I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.length()));
		registerMethodHandler("java/lang/String", "toString", "()Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.toString()));
		registerMethodHandler("java/lang/String", "hashCode", "()I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.hashCode()));
		registerMethodHandler("java/lang/String", "getChars", "(II[CI)V", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> {
			ReValue destinationValue = args.get(2);
			char[] destination = arrc(destinationValue);
			receiver.getChars(i((IntValue) args.get(0)), i((IntValue) args.get(1)), destination, i((IntValue) args.get(3)));
			replaceCharArrayContents(frame, destinationValue, destination, i((IntValue) args.get(3)), i((IntValue) args.get(1)) - i((IntValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/lang/String", "compareTo", "(Ljava/lang/String;)I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.compareTo(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "indexOf", "(Ljava/lang/String;II)I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.indexOf(str((ObjectValue) args.get(0)), i((IntValue) args.get(1)), i((IntValue) args.get(2)))));
		registerMethodHandler("java/lang/String", "indexOf", "(Ljava/lang/String;)I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.indexOf(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "indexOf", "(I)I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.indexOf(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "indexOf", "(II)I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.indexOf(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/String", "indexOf", "(III)I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.indexOf(i((IntValue) args.get(0)), i((IntValue) args.get(1)), i((IntValue) args.get(2)))));
		registerMethodHandler("java/lang/String", "indexOf", "(Ljava/lang/String;I)I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.indexOf(str((ObjectValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/String", "charAt", "(I)C", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> c(receiver.charAt(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "codePointAt", "(I)I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.codePointAt(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "codePointBefore", "(I)I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.codePointBefore(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "codePointCount", "(II)I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.codePointCount(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/String", "offsetByCodePoints", "(II)I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.offsetByCodePoints(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/String", "getBytes", "()[B", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> arrb(receiver.getBytes()));
		registerMethodHandler("java/lang/String", "getBytes", "(Ljava/lang/String;)[B", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> arrb(receiver.getBytes(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "getBytes", "(Ljava/nio/charset/Charset;)[B", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> arrb(receiver.getBytes(requireRealInstance(args.get(0), Charset.class))));
		registerMethodHandler("java/lang/String", "getBytes", "(II[BI)V", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> {
			ReValue destinationValue = args.get(2);
			byte[] destination = arrb(destinationValue);
			receiver.getBytes(i((IntValue) args.get(0)), i((IntValue) args.get(1)), destination, i((IntValue) args.get(3)));
			replaceByteArrayContents(frame, destinationValue, destination, i((IntValue) args.get(3)), i((IntValue) args.get(1)) - i((IntValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/lang/String", "contentEquals", "(Ljava/lang/CharSequence;)Z", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> z(receiver.contentEquals(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "regionMatches", "(ZILjava/lang/String;II)Z", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> z(receiver.regionMatches(z((IntValue) args.get(0)), i((IntValue) args.get(1)), str((ObjectValue) args.get(2)), i((IntValue) args.get(3)), i((IntValue) args.get(4)))));
		registerMethodHandler("java/lang/String", "regionMatches", "(ILjava/lang/String;II)Z", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> z(receiver.regionMatches(i((IntValue) args.get(0)), str((ObjectValue) args.get(1)), i((IntValue) args.get(2)), i((IntValue) args.get(3)))));
		registerMethodHandler("java/lang/String", "startsWith", "(Ljava/lang/String;)Z", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> z(receiver.startsWith(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "startsWith", "(Ljava/lang/String;I)Z", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> z(receiver.startsWith(str((ObjectValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/String", "lastIndexOf", "(Ljava/lang/String;)I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.lastIndexOf(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "lastIndexOf", "(II)I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.lastIndexOf(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/String", "lastIndexOf", "(Ljava/lang/String;I)I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.lastIndexOf(str((ObjectValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/String", "lastIndexOf", "(I)I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.lastIndexOf(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "substring", "(I)Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.substring(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "substring", "(II)Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.substring(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/String", "isEmpty", "()Z", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> z(receiver.isEmpty()));
		registerMethodHandler("java/lang/String", "replace", "(CC)Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.replace(c((IntValue) args.get(0)), c((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/String", "replace", "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.replace(str((ObjectValue) args.get(0)), str((ObjectValue) args.get(1)))));
		registerMethodHandler("java/lang/String", "matches", "(Ljava/lang/String;)Z", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> z(receiver.matches(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "replaceFirst", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.replaceFirst(str((ObjectValue) args.get(0)), str((ObjectValue) args.get(1)))));
		registerMethodHandler("java/lang/String", "replaceAll", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.replaceAll(str((ObjectValue) args.get(0)), str((ObjectValue) args.get(1)))));
		registerMethodHandler("java/lang/String", "split", "(Ljava/lang/String;)[Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.split(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "split", "(Ljava/lang/String;I)[Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.split(str((ObjectValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/String", "splitWithDelimiters", "(Ljava/lang/String;I)[Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.splitWithDelimiters(str((ObjectValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/String", "toLowerCase", "()Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.toLowerCase()));
		registerMethodHandler("java/lang/String", "toUpperCase", "()Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.toUpperCase()));
		registerMethodHandler("java/lang/String", "trim", "()Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.trim()));
		registerMethodHandler("java/lang/String", "strip", "()Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.strip()));
		registerMethodHandler("java/lang/String", "stripLeading", "()Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.stripLeading()));
		registerMethodHandler("java/lang/String", "stripTrailing", "()Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.stripTrailing()));
		registerMethodHandler("java/lang/String", "repeat", "(I)Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.repeat(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "isBlank", "()Z", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> z(receiver.isBlank()));
		registerMethodHandler("java/lang/String", "toCharArray", "()[C", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.toCharArray()));
		registerMethodHandler("java/lang/String", "equalsIgnoreCase", "(Ljava/lang/String;)Z", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> z(receiver.equalsIgnoreCase(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "compareToIgnoreCase", "(Ljava/lang/String;)I", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> i(receiver.compareToIgnoreCase(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "endsWith", "(Ljava/lang/String;)Z", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> z(receiver.endsWith(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "subSequence", "(II)Ljava/lang/CharSequence;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.subSequence(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/String", "concat", "(Ljava/lang/String;)Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.concat(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "contains", "(Ljava/lang/CharSequence;)Z", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> z(receiver.contains(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "indent", "(I)Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.indent(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/String", "stripIndent", "()Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.stripIndent()));
		registerMethodHandler("java/lang/String", "translateEscapes", "()Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.translateEscapes()));
		registerMethodHandler("java/lang/String", "formatted", "([Ljava/lang/Object;)Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.formatted(arrobj(args.get(0)))));
		registerMethodHandler("java/lang/String", "intern", "()Ljava/lang/String;", (ReFrame frame, ReValue host, String receiver, List<ReValue> args) -> str(receiver.intern()));

		// java.lang.StackTraceElement
		registerMethodHandler("java/lang/StackTraceElement", "equals", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, StackTraceElement receiver, List<ReValue> args) -> z(receiver.equals(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/StackTraceElement", "toString", "()Ljava/lang/String;", (ReFrame frame, ReValue host, StackTraceElement receiver, List<ReValue> args) -> str(receiver.toString()));
		registerMethodHandler("java/lang/StackTraceElement", "hashCode", "()I", (ReFrame frame, ReValue host, StackTraceElement receiver, List<ReValue> args) -> i(receiver.hashCode()));
		registerMethodHandler("java/lang/StackTraceElement", "getClassName", "()Ljava/lang/String;", (ReFrame frame, ReValue host, StackTraceElement receiver, List<ReValue> args) -> str(receiver.getClassName()));
		registerMethodHandler("java/lang/StackTraceElement", "isNativeMethod", "()Z", (ReFrame frame, ReValue host, StackTraceElement receiver, List<ReValue> args) -> z(receiver.isNativeMethod()));
		registerMethodHandler("java/lang/StackTraceElement", "getFileName", "()Ljava/lang/String;", (ReFrame frame, ReValue host, StackTraceElement receiver, List<ReValue> args) -> str(receiver.getFileName()));
		registerMethodHandler("java/lang/StackTraceElement", "getLineNumber", "()I", (ReFrame frame, ReValue host, StackTraceElement receiver, List<ReValue> args) -> i(receiver.getLineNumber()));
		registerMethodHandler("java/lang/StackTraceElement", "getModuleName", "()Ljava/lang/String;", (ReFrame frame, ReValue host, StackTraceElement receiver, List<ReValue> args) -> str(receiver.getModuleName()));
		registerMethodHandler("java/lang/StackTraceElement", "getModuleVersion", "()Ljava/lang/String;", (ReFrame frame, ReValue host, StackTraceElement receiver, List<ReValue> args) -> str(receiver.getModuleVersion()));
		registerMethodHandler("java/lang/StackTraceElement", "getClassLoaderName", "()Ljava/lang/String;", (ReFrame frame, ReValue host, StackTraceElement receiver, List<ReValue> args) -> str(receiver.getClassLoaderName()));
		registerMethodHandler("java/lang/StackTraceElement", "getMethodName", "()Ljava/lang/String;", (ReFrame frame, ReValue host, StackTraceElement receiver, List<ReValue> args) -> str(receiver.getMethodName()));

		// java.lang.StringBuilder
		registerMethodHandler("java/lang/StringBuilder", "toString", "()Ljava/lang/String;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> str(receiver.toString()));
		registerMethodHandler("java/lang/StringBuilder", "append", "(Ljava/lang/CharSequence;)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.append(str((ObjectValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "append", "(Ljava/lang/CharSequence;II)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.append(str((ObjectValue) args.get(0)), i((IntValue) args.get(1)), i((IntValue) args.get(2)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "append", "([C)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.append(arrc(args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "append", "([CII)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.append(arrc(args.get(0)), i((IntValue) args.get(1)), i((IntValue) args.get(2)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "append", "(Ljava/lang/Object;)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.append(objl((ObjectValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.append(str((ObjectValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "append", "(J)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.append(j((LongValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "append", "(F)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.append(f((FloatValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "append", "(D)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.append(d((DoubleValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "append", "(Z)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.append(z((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "append", "(C)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.append(c((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "append", "(I)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.append(i((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "reverse", "()Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.reverse();
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "compareTo", "(Ljava/lang/StringBuilder;)I", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> i(receiver.compareTo(BasicLookupUtils.<StringBuilder>obj((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/StringBuilder", "indexOf", "(Ljava/lang/String;I)I", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> i(receiver.indexOf(str((ObjectValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/StringBuilder", "indexOf", "(Ljava/lang/String;)I", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> i(receiver.indexOf(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/StringBuilder", "insert", "(ILjava/lang/CharSequence;)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), str((ObjectValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "insert", "(ILjava/lang/String;)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), str((ObjectValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "insert", "(I[C)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), arrc(args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "insert", "(II)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), i((IntValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "insert", "(ID)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), d((DoubleValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "insert", "(IF)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), f((FloatValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "insert", "(IJ)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), j((LongValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "insert", "(IC)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), c((IntValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "insert", "(IZ)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), z((IntValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "insert", "(ILjava/lang/CharSequence;II)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), str((ObjectValue) args.get(1)), i((IntValue) args.get(2)), i((IntValue) args.get(3)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "insert", "(ILjava/lang/Object;)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), objl((ObjectValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "insert", "(I[CII)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), arrc(args.get(1)), i((IntValue) args.get(2)), i((IntValue) args.get(3)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "lastIndexOf", "(Ljava/lang/String;I)I", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> i(receiver.lastIndexOf(str((ObjectValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/StringBuilder", "lastIndexOf", "(Ljava/lang/String;)I", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> i(receiver.lastIndexOf(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/StringBuilder", "replace", "(IILjava/lang/String;)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.replace(i((IntValue) args.get(0)), i((IntValue) args.get(1)), str((ObjectValue) args.get(2)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "repeat", "(Ljava/lang/CharSequence;I)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.repeat(str((ObjectValue) args.get(0)), i((IntValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "repeat", "(II)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.repeat(i((IntValue) args.get(0)), i((IntValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "delete", "(II)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.delete(i((IntValue) args.get(0)), i((IntValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "appendCodePoint", "(I)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.appendCodePoint(i((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "deleteCharAt", "(I)Ljava/lang/StringBuilder;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.deleteCharAt(i((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuilder", "length", "()I", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> i(receiver.length()));
		registerMethodHandler("java/lang/StringBuilder", "getChars", "(II[CI)V", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			ReValue destinationValue = args.get(2);
			char[] destination = arrc(destinationValue);
			receiver.getChars(i((IntValue) args.get(0)), i((IntValue) args.get(1)), destination, i((IntValue) args.get(3)));
			replaceCharArrayContents(frame, destinationValue, destination, i((IntValue) args.get(3)), i((IntValue) args.get(1)) - i((IntValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/lang/StringBuilder", "charAt", "(I)C", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> c(receiver.charAt(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/StringBuilder", "codePointAt", "(I)I", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> i(receiver.codePointAt(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/StringBuilder", "codePointBefore", "(I)I", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> i(receiver.codePointBefore(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/StringBuilder", "codePointCount", "(II)I", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> i(receiver.codePointCount(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/StringBuilder", "offsetByCodePoints", "(II)I", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> i(receiver.offsetByCodePoints(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/StringBuilder", "substring", "(II)Ljava/lang/String;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> str(receiver.substring(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/StringBuilder", "substring", "(I)Ljava/lang/String;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> str(receiver.substring(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/StringBuilder", "subSequence", "(II)Ljava/lang/CharSequence;", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> str(receiver.subSequence(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/StringBuilder", "setLength", "(I)V", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.setLength(i((IntValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/lang/StringBuilder", "capacity", "()I", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> i(receiver.capacity()));
		registerMethodHandler("java/lang/StringBuilder", "ensureCapacity", "(I)V", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.ensureCapacity(i((IntValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/lang/StringBuilder", "trimToSize", "()V", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.trimToSize();
			return null;
		});
		registerMethodHandler("java/lang/StringBuilder", "setCharAt", "(IC)V", (ReFrame frame, ReValue host, StringBuilder receiver, List<ReValue> args) -> {
			receiver.setCharAt(i((IntValue) args.get(0)), c((IntValue) args.get(1)));
			return null;
		});

		// java.lang.StringBuffer
		registerMethodHandler("java/lang/StringBuffer", "length", "()I", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> i(receiver.length()));
		registerMethodHandler("java/lang/StringBuffer", "toString", "()Ljava/lang/String;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> str(receiver.toString()));
		registerMethodHandler("java/lang/StringBuffer", "append", "(I)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.append(i((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "append", "(J)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.append(j((LongValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "append", "(F)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.append(f((FloatValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "append", "([C)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.append(arrc(args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "append", "([CII)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.append(arrc(args.get(0)), i((IntValue) args.get(1)), i((IntValue) args.get(2)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "append", "(Z)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.append(z((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "append", "(C)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.append(c((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "append", "(D)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.append(d((DoubleValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "append", "(Ljava/lang/String;)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.append(str((ObjectValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "append", "(Ljava/lang/StringBuffer;)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.append(BasicLookupUtils.<StringBuffer>obj((ObjectValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "append", "(Ljava/lang/CharSequence;)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.append(str((ObjectValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "append", "(Ljava/lang/CharSequence;II)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.append(str((ObjectValue) args.get(0)), i((IntValue) args.get(1)), i((IntValue) args.get(2)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "append", "(Ljava/lang/Object;)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.append(objl((ObjectValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "reverse", "()Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.reverse();
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "getChars", "(II[CI)V", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			ReValue destinationValue = args.get(2);
			char[] destination = arrc(destinationValue);
			receiver.getChars(i((IntValue) args.get(0)), i((IntValue) args.get(1)), destination, i((IntValue) args.get(3)));
			replaceCharArrayContents(frame, destinationValue, destination, i((IntValue) args.get(3)), i((IntValue) args.get(1)) - i((IntValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/lang/StringBuffer", "compareTo", "(Ljava/lang/StringBuffer;)I", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> i(receiver.compareTo(BasicLookupUtils.<StringBuffer>obj((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/StringBuffer", "indexOf", "(Ljava/lang/String;I)I", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> i(receiver.indexOf(str((ObjectValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/StringBuffer", "indexOf", "(Ljava/lang/String;)I", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> i(receiver.indexOf(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/StringBuffer", "insert", "(ILjava/lang/Object;)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), objl((ObjectValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "insert", "(I[CII)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), arrc(args.get(1)), i((IntValue) args.get(2)), i((IntValue) args.get(3)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "insert", "(I[C)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), arrc(args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "insert", "(IF)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), f((FloatValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "insert", "(IJ)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), j((LongValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "insert", "(ILjava/lang/String;)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), str((ObjectValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "insert", "(ILjava/lang/CharSequence;)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), str((ObjectValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "insert", "(ID)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), d((DoubleValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "insert", "(ILjava/lang/CharSequence;II)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), str((ObjectValue) args.get(1)), i((IntValue) args.get(2)), i((IntValue) args.get(3)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "insert", "(IZ)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), z((IntValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "insert", "(II)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), i((IntValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "insert", "(IC)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.insert(i((IntValue) args.get(0)), c((IntValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "charAt", "(I)C", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> c(receiver.charAt(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/StringBuffer", "codePointAt", "(I)I", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> i(receiver.codePointAt(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/StringBuffer", "codePointBefore", "(I)I", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> i(receiver.codePointBefore(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/StringBuffer", "codePointCount", "(II)I", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> i(receiver.codePointCount(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/StringBuffer", "offsetByCodePoints", "(II)I", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> i(receiver.offsetByCodePoints(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/StringBuffer", "lastIndexOf", "(Ljava/lang/String;I)I", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> i(receiver.lastIndexOf(str((ObjectValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/StringBuffer", "lastIndexOf", "(Ljava/lang/String;)I", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> i(receiver.lastIndexOf(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/StringBuffer", "substring", "(I)Ljava/lang/String;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> str(receiver.substring(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/StringBuffer", "substring", "(II)Ljava/lang/String;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> str(receiver.substring(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/StringBuffer", "replace", "(IILjava/lang/String;)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.replace(i((IntValue) args.get(0)), i((IntValue) args.get(1)), str((ObjectValue) args.get(2)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "repeat", "(Ljava/lang/CharSequence;I)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.repeat(str((ObjectValue) args.get(0)), i((IntValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "repeat", "(II)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.repeat(i((IntValue) args.get(0)), i((IntValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "subSequence", "(II)Ljava/lang/CharSequence;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> str(receiver.subSequence(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/lang/StringBuffer", "delete", "(II)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.delete(i((IntValue) args.get(0)), i((IntValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "setLength", "(I)V", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.setLength(i((IntValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/lang/StringBuffer", "capacity", "()I", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> i(receiver.capacity()));
		registerMethodHandler("java/lang/StringBuffer", "ensureCapacity", "(I)V", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.ensureCapacity(i((IntValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/lang/StringBuffer", "trimToSize", "()V", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.trimToSize();
			return null;
		});
		registerMethodHandler("java/lang/StringBuffer", "setCharAt", "(IC)V", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.setCharAt(i((IntValue) args.get(0)), c((IntValue) args.get(1)));
			return null;
		});
		registerMethodHandler("java/lang/StringBuffer", "appendCodePoint", "(I)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.appendCodePoint(i((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/lang/StringBuffer", "deleteCharAt", "(I)Ljava/lang/StringBuffer;", (ReFrame frame, ReValue host, StringBuffer receiver, List<ReValue> args) -> {
			receiver.deleteCharAt(i((IntValue) args.get(0)));
			return host;
		});

		// java.lang.Boolean
		registerMethodHandler("java/lang/Boolean", "equals", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, Boolean receiver, List<ReValue> args) -> z(receiver.equals(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/Boolean", "toString", "()Ljava/lang/String;", (ReFrame frame, ReValue host, Boolean receiver, List<ReValue> args) -> str(receiver.toString()));
		registerMethodHandler("java/lang/Boolean", "hashCode", "()I", (ReFrame frame, ReValue host, Boolean receiver, List<ReValue> args) -> i(receiver.hashCode()));
		registerMethodHandler("java/lang/Boolean", "compareTo", "(Ljava/lang/Boolean;)I", (ReFrame frame, ReValue host, Boolean receiver, List<ReValue> args) -> i(receiver.compareTo(BasicLookupUtils.<Boolean>obj((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/Boolean", "booleanValue", "()Z", (ReFrame frame, ReValue host, Boolean receiver, List<ReValue> args) -> z(receiver.booleanValue()));

		// java.lang.Byte
		registerMethodHandler("java/lang/Byte", "equals", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, Byte receiver, List<ReValue> args) -> z(receiver.equals(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/Byte", "toString", "()Ljava/lang/String;", (ReFrame frame, ReValue host, Byte receiver, List<ReValue> args) -> str(receiver.toString()));
		registerMethodHandler("java/lang/Byte", "hashCode", "()I", (ReFrame frame, ReValue host, Byte receiver, List<ReValue> args) -> i(receiver.hashCode()));
		registerMethodHandler("java/lang/Byte", "compareTo", "(Ljava/lang/Byte;)I", (ReFrame frame, ReValue host, Byte receiver, List<ReValue> args) -> i(receiver.compareTo(BasicLookupUtils.<Byte>obj((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/Byte", "byteValue", "()B", (ReFrame frame, ReValue host, Byte receiver, List<ReValue> args) -> b(receiver.byteValue()));
		registerMethodHandler("java/lang/Byte", "shortValue", "()S", (ReFrame frame, ReValue host, Byte receiver, List<ReValue> args) -> s(receiver.shortValue()));
		registerMethodHandler("java/lang/Byte", "intValue", "()I", (ReFrame frame, ReValue host, Byte receiver, List<ReValue> args) -> i(receiver.intValue()));
		registerMethodHandler("java/lang/Byte", "longValue", "()J", (ReFrame frame, ReValue host, Byte receiver, List<ReValue> args) -> j(receiver.longValue()));
		registerMethodHandler("java/lang/Byte", "floatValue", "()F", (ReFrame frame, ReValue host, Byte receiver, List<ReValue> args) -> f(receiver.floatValue()));
		registerMethodHandler("java/lang/Byte", "doubleValue", "()D", (ReFrame frame, ReValue host, Byte receiver, List<ReValue> args) -> d(receiver.doubleValue()));

		// java.lang.Character
		registerMethodHandler("java/lang/Character", "equals", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, Character receiver, List<ReValue> args) -> z(receiver.equals(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/Character", "toString", "()Ljava/lang/String;", (ReFrame frame, ReValue host, Character receiver, List<ReValue> args) -> str(receiver.toString()));
		registerMethodHandler("java/lang/Character", "hashCode", "()I", (ReFrame frame, ReValue host, Character receiver, List<ReValue> args) -> i(receiver.hashCode()));
		registerMethodHandler("java/lang/Character", "compareTo", "(Ljava/lang/Character;)I", (ReFrame frame, ReValue host, Character receiver, List<ReValue> args) -> i(receiver.compareTo(BasicLookupUtils.<Character>obj((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/Character", "charValue", "()C", (ReFrame frame, ReValue host, Character receiver, List<ReValue> args) -> c(receiver.charValue()));

		// java.lang.Short
		registerMethodHandler("java/lang/Short", "equals", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, Short receiver, List<ReValue> args) -> z(receiver.equals(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/Short", "toString", "()Ljava/lang/String;", (ReFrame frame, ReValue host, Short receiver, List<ReValue> args) -> str(receiver.toString()));
		registerMethodHandler("java/lang/Short", "hashCode", "()I", (ReFrame frame, ReValue host, Short receiver, List<ReValue> args) -> i(receiver.hashCode()));
		registerMethodHandler("java/lang/Short", "compareTo", "(Ljava/lang/Short;)I", (ReFrame frame, ReValue host, Short receiver, List<ReValue> args) -> i(receiver.compareTo(BasicLookupUtils.<Short>obj((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/Short", "byteValue", "()B", (ReFrame frame, ReValue host, Short receiver, List<ReValue> args) -> b(receiver.byteValue()));
		registerMethodHandler("java/lang/Short", "shortValue", "()S", (ReFrame frame, ReValue host, Short receiver, List<ReValue> args) -> s(receiver.shortValue()));
		registerMethodHandler("java/lang/Short", "intValue", "()I", (ReFrame frame, ReValue host, Short receiver, List<ReValue> args) -> i(receiver.intValue()));
		registerMethodHandler("java/lang/Short", "longValue", "()J", (ReFrame frame, ReValue host, Short receiver, List<ReValue> args) -> j(receiver.longValue()));
		registerMethodHandler("java/lang/Short", "floatValue", "()F", (ReFrame frame, ReValue host, Short receiver, List<ReValue> args) -> f(receiver.floatValue()));
		registerMethodHandler("java/lang/Short", "doubleValue", "()D", (ReFrame frame, ReValue host, Short receiver, List<ReValue> args) -> d(receiver.doubleValue()));

		// java.lang.Integer
		registerMethodHandler("java/lang/Integer", "equals", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, Integer receiver, List<ReValue> args) -> z(receiver.equals(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/Integer", "toString", "()Ljava/lang/String;", (ReFrame frame, ReValue host, Integer receiver, List<ReValue> args) -> str(receiver.toString()));
		registerMethodHandler("java/lang/Integer", "hashCode", "()I", (ReFrame frame, ReValue host, Integer receiver, List<ReValue> args) -> i(receiver.hashCode()));
		registerMethodHandler("java/lang/Integer", "compareTo", "(Ljava/lang/Integer;)I", (ReFrame frame, ReValue host, Integer receiver, List<ReValue> args) -> i(receiver.compareTo(BasicLookupUtils.<Integer>obj((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/Integer", "byteValue", "()B", (ReFrame frame, ReValue host, Integer receiver, List<ReValue> args) -> b(receiver.byteValue()));
		registerMethodHandler("java/lang/Integer", "shortValue", "()S", (ReFrame frame, ReValue host, Integer receiver, List<ReValue> args) -> s(receiver.shortValue()));
		registerMethodHandler("java/lang/Integer", "intValue", "()I", (ReFrame frame, ReValue host, Integer receiver, List<ReValue> args) -> i(receiver.intValue()));
		registerMethodHandler("java/lang/Integer", "longValue", "()J", (ReFrame frame, ReValue host, Integer receiver, List<ReValue> args) -> j(receiver.longValue()));
		registerMethodHandler("java/lang/Integer", "floatValue", "()F", (ReFrame frame, ReValue host, Integer receiver, List<ReValue> args) -> f(receiver.floatValue()));
		registerMethodHandler("java/lang/Integer", "doubleValue", "()D", (ReFrame frame, ReValue host, Integer receiver, List<ReValue> args) -> d(receiver.doubleValue()));

		// java.lang.Long
		registerMethodHandler("java/lang/Long", "equals", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, Long receiver, List<ReValue> args) -> z(receiver.equals(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/Long", "toString", "()Ljava/lang/String;", (ReFrame frame, ReValue host, Long receiver, List<ReValue> args) -> str(receiver.toString()));
		registerMethodHandler("java/lang/Long", "hashCode", "()I", (ReFrame frame, ReValue host, Long receiver, List<ReValue> args) -> i(receiver.hashCode()));
		registerMethodHandler("java/lang/Long", "compareTo", "(Ljava/lang/Long;)I", (ReFrame frame, ReValue host, Long receiver, List<ReValue> args) -> i(receiver.compareTo(BasicLookupUtils.<Long>obj((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/Long", "byteValue", "()B", (ReFrame frame, ReValue host, Long receiver, List<ReValue> args) -> b(receiver.byteValue()));
		registerMethodHandler("java/lang/Long", "shortValue", "()S", (ReFrame frame, ReValue host, Long receiver, List<ReValue> args) -> s(receiver.shortValue()));
		registerMethodHandler("java/lang/Long", "intValue", "()I", (ReFrame frame, ReValue host, Long receiver, List<ReValue> args) -> i(receiver.intValue()));
		registerMethodHandler("java/lang/Long", "longValue", "()J", (ReFrame frame, ReValue host, Long receiver, List<ReValue> args) -> j(receiver.longValue()));
		registerMethodHandler("java/lang/Long", "floatValue", "()F", (ReFrame frame, ReValue host, Long receiver, List<ReValue> args) -> f(receiver.floatValue()));
		registerMethodHandler("java/lang/Long", "doubleValue", "()D", (ReFrame frame, ReValue host, Long receiver, List<ReValue> args) -> d(receiver.doubleValue()));

		// java.lang.Float
		registerMethodHandler("java/lang/Float", "equals", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, Float receiver, List<ReValue> args) -> z(receiver.equals(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/Float", "toString", "()Ljava/lang/String;", (ReFrame frame, ReValue host, Float receiver, List<ReValue> args) -> str(receiver.toString()));
		registerMethodHandler("java/lang/Float", "hashCode", "()I", (ReFrame frame, ReValue host, Float receiver, List<ReValue> args) -> i(receiver.hashCode()));
		registerMethodHandler("java/lang/Float", "isInfinite", "()Z", (ReFrame frame, ReValue host, Float receiver, List<ReValue> args) -> z(receiver.isInfinite()));
		registerMethodHandler("java/lang/Float", "compareTo", "(Ljava/lang/Float;)I", (ReFrame frame, ReValue host, Float receiver, List<ReValue> args) -> i(receiver.compareTo(BasicLookupUtils.<Float>obj((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/Float", "byteValue", "()B", (ReFrame frame, ReValue host, Float receiver, List<ReValue> args) -> b(receiver.byteValue()));
		registerMethodHandler("java/lang/Float", "shortValue", "()S", (ReFrame frame, ReValue host, Float receiver, List<ReValue> args) -> s(receiver.shortValue()));
		registerMethodHandler("java/lang/Float", "intValue", "()I", (ReFrame frame, ReValue host, Float receiver, List<ReValue> args) -> i(receiver.intValue()));
		registerMethodHandler("java/lang/Float", "longValue", "()J", (ReFrame frame, ReValue host, Float receiver, List<ReValue> args) -> j(receiver.longValue()));
		registerMethodHandler("java/lang/Float", "floatValue", "()F", (ReFrame frame, ReValue host, Float receiver, List<ReValue> args) -> f(receiver.floatValue()));
		registerMethodHandler("java/lang/Float", "doubleValue", "()D", (ReFrame frame, ReValue host, Float receiver, List<ReValue> args) -> d(receiver.doubleValue()));
		registerMethodHandler("java/lang/Float", "isNaN", "()Z", (ReFrame frame, ReValue host, Float receiver, List<ReValue> args) -> z(receiver.isNaN()));

		// java.lang.Double
		registerMethodHandler("java/lang/Double", "equals", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, Double receiver, List<ReValue> args) -> z(receiver.equals(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/Double", "toString", "()Ljava/lang/String;", (ReFrame frame, ReValue host, Double receiver, List<ReValue> args) -> str(receiver.toString()));
		registerMethodHandler("java/lang/Double", "hashCode", "()I", (ReFrame frame, ReValue host, Double receiver, List<ReValue> args) -> i(receiver.hashCode()));
		registerMethodHandler("java/lang/Double", "isInfinite", "()Z", (ReFrame frame, ReValue host, Double receiver, List<ReValue> args) -> z(receiver.isInfinite()));
		registerMethodHandler("java/lang/Double", "compareTo", "(Ljava/lang/Double;)I", (ReFrame frame, ReValue host, Double receiver, List<ReValue> args) -> i(receiver.compareTo(BasicLookupUtils.<Double>obj((ObjectValue) args.get(0)))));
		registerMethodHandler("java/lang/Double", "byteValue", "()B", (ReFrame frame, ReValue host, Double receiver, List<ReValue> args) -> b(receiver.byteValue()));
		registerMethodHandler("java/lang/Double", "shortValue", "()S", (ReFrame frame, ReValue host, Double receiver, List<ReValue> args) -> s(receiver.shortValue()));
		registerMethodHandler("java/lang/Double", "intValue", "()I", (ReFrame frame, ReValue host, Double receiver, List<ReValue> args) -> i(receiver.intValue()));
		registerMethodHandler("java/lang/Double", "longValue", "()J", (ReFrame frame, ReValue host, Double receiver, List<ReValue> args) -> j(receiver.longValue()));
		registerMethodHandler("java/lang/Double", "floatValue", "()F", (ReFrame frame, ReValue host, Double receiver, List<ReValue> args) -> f(receiver.floatValue()));
		registerMethodHandler("java/lang/Double", "doubleValue", "()D", (ReFrame frame, ReValue host, Double receiver, List<ReValue> args) -> d(receiver.doubleValue()));
		registerMethodHandler("java/lang/Double", "isNaN", "()Z", (ReFrame frame, ReValue host, Double receiver, List<ReValue> args) -> z(receiver.isNaN()));

		// java.util.Random
		registerMethodHandler("java/util/Random", "nextDouble", "()D", (ReFrame frame, ReValue host, Random receiver, List<ReValue> args) -> d(receiver.nextDouble()));
		registerMethodHandler("java/util/Random", "nextInt", "()I", (ReFrame frame, ReValue host, Random receiver, List<ReValue> args) -> i(receiver.nextInt()));
		registerMethodHandler("java/util/Random", "nextInt", "(I)I", (ReFrame frame, ReValue host, Random receiver, List<ReValue> args) -> i(receiver.nextInt(i((IntValue) args.get(0)))));
		registerMethodHandler("java/util/Random", "nextBytes", "([B)V", (ReFrame frame, ReValue host, Random receiver, List<ReValue> args) -> {
			ReValue destinationValue = args.get(0);
			byte[] destination = arrb(destinationValue);
			receiver.nextBytes(destination);
			replaceByteArrayContents(frame, destinationValue, destination, 0, destination.length);
			return null;
		});
		registerMethodHandler("java/util/Random", "setSeed", "(J)V", (ReFrame frame, ReValue host, Random receiver, List<ReValue> args) -> {
			receiver.setSeed(j((LongValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/util/Random", "nextLong", "()J", (ReFrame frame, ReValue host, Random receiver, List<ReValue> args) -> j(receiver.nextLong()));
		registerMethodHandler("java/util/Random", "nextBoolean", "()Z", (ReFrame frame, ReValue host, Random receiver, List<ReValue> args) -> z(receiver.nextBoolean()));
		registerMethodHandler("java/util/Random", "nextFloat", "()F", (ReFrame frame, ReValue host, Random receiver, List<ReValue> args) -> f(receiver.nextFloat()));
		registerMethodHandler("java/util/Random", "nextGaussian", "()D", (ReFrame frame, ReValue host, Random receiver, List<ReValue> args) -> d(receiver.nextGaussian()));

		// java.security.SecureRandom
		registerMapper(SecureRandom.class, "()V", (host, parameters) -> new SecureRandom());
		registerMapper(SecureRandom.class, "([B)V", (host, parameters) -> new SecureRandom(arrb(parameters.get(0))));

		// java.util.List
		registerMethodHandler("java/util/List", "remove", "(I)Ljava/lang/Object;", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.remove(i((IntValue) args.get(0)))));
		registerMethodHandler("java/util/List", "remove", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> z(receiver.remove(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/util/List", "size", "()I", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> i(receiver.size()));
		registerMethodHandler("java/util/List", "get", "(I)Ljava/lang/Object;", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.get(i((IntValue) args.get(0)))));
		registerMethodHandler("java/util/List", "equals", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> z(receiver.equals(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/util/List", "hashCode", "()I", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> i(receiver.hashCode()));
		registerMethodHandler("java/util/List", "indexOf", "(Ljava/lang/Object;)I", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> i(receiver.indexOf(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/util/List", "clear", "()V", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> {
			receiver.clear();
			return null;
		});
		registerMethodHandler("java/util/List", "lastIndexOf", "(Ljava/lang/Object;)I", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> i(receiver.lastIndexOf(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/util/List", "isEmpty", "()Z", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> z(receiver.isEmpty()));
		registerMethodHandler("java/util/List", "add", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> z(receiver.add(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/util/List", "add", "(ILjava/lang/Object;)V", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> {
			receiver.add(i((IntValue) args.get(0)), objl((ObjectValue) args.get(1)));
			return null;
		});
		registerMethodHandler("java/util/List", "subList", "(II)Ljava/util/List;", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.subList(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/util/List", "toArray", "()[Ljava/lang/Object;", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.toArray()));
		registerMethodHandler("java/util/List", "toArray", "([Ljava/lang/Object;)[Ljava/lang/Object;", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> toArrayInto(frame, receiver, args.get(0)));
		registerMethodHandler("java/util/List", "contains", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> z(receiver.contains(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/util/List", "set", "(ILjava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.set(i((IntValue) args.get(0)), objl((ObjectValue) args.get(1)))));
		registerMethodHandler("java/util/List", "getFirst", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.getFirst()));
		registerMethodHandler("java/util/List", "getLast", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.getLast()));
		registerMethodHandler("java/util/List", "addFirst", "(Ljava/lang/Object;)V", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> {
			receiver.addFirst(objl((ObjectValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/util/List", "addLast", "(Ljava/lang/Object;)V", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> {
			receiver.addLast(objl((ObjectValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/util/List", "removeFirst", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.removeFirst()));
		registerMethodHandler("java/util/List", "removeLast", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.removeLast()));
		registerMethodHandler("java/util/List", "reversed", "()Ljava/util/List;", (ReFrame frame, ReValue host, List receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.reversed()));

		// java.lang.CharSequence
		registerMethodHandler("java/lang/CharSequence", "length", "()I", (ReFrame frame, ReValue host, CharSequence receiver, List<ReValue> args) -> i(receiver.length()));
		registerMethodHandler("java/lang/CharSequence", "toString", "()Ljava/lang/String;", (ReFrame frame, ReValue host, CharSequence receiver, List<ReValue> args) -> str(receiver.toString()));
		registerMethodHandler("java/lang/CharSequence", "charAt", "(I)C", (ReFrame frame, ReValue host, CharSequence receiver, List<ReValue> args) -> c(receiver.charAt(i((IntValue) args.get(0)))));
		registerMethodHandler("java/lang/CharSequence", "isEmpty", "()Z", (ReFrame frame, ReValue host, CharSequence receiver, List<ReValue> args) -> z(receiver.isEmpty()));
		registerMethodHandler("java/lang/CharSequence", "subSequence", "(II)Ljava/lang/CharSequence;", (ReFrame frame, ReValue host, CharSequence receiver, List<ReValue> args) -> str(receiver.subSequence(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));

		// java.util.ArrayList
		registerMethodHandler("java/util/ArrayList", "remove", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> z(receiver.remove(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/util/ArrayList", "remove", "(I)Ljava/lang/Object;", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.remove(i((IntValue) args.get(0)))));
		registerMethodHandler("java/util/ArrayList", "size", "()I", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> i(receiver.size()));
		registerMethodHandler("java/util/ArrayList", "get", "(I)Ljava/lang/Object;", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.get(i((IntValue) args.get(0)))));
		registerMethodHandler("java/util/ArrayList", "equals", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> z(receiver.equals(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/util/ArrayList", "hashCode", "()I", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> i(receiver.hashCode()));
		registerMethodHandler("java/util/ArrayList", "clone", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.clone()));
		registerMethodHandler("java/util/ArrayList", "indexOf", "(Ljava/lang/Object;)I", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> i(receiver.indexOf(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/util/ArrayList", "clear", "()V", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> {
			receiver.clear();
			return null;
		});
		registerMethodHandler("java/util/ArrayList", "lastIndexOf", "(Ljava/lang/Object;)I", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> i(receiver.lastIndexOf(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/util/ArrayList", "isEmpty", "()Z", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> z(receiver.isEmpty()));
		registerMethodHandler("java/util/ArrayList", "add", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> z(receiver.add(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/util/ArrayList", "add", "(ILjava/lang/Object;)V", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> {
			receiver.add(i((IntValue) args.get(0)), objl((ObjectValue) args.get(1)));
			return null;
		});
		registerMethodHandler("java/util/ArrayList", "subList", "(II)Ljava/util/List;", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.subList(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/util/ArrayList", "toArray", "()[Ljava/lang/Object;", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.toArray()));
		registerMethodHandler("java/util/ArrayList", "toArray", "([Ljava/lang/Object;)[Ljava/lang/Object;", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> toArrayInto(frame, receiver, args.get(0)));
		registerMethodHandler("java/util/ArrayList", "contains", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> z(receiver.contains(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/util/ArrayList", "set", "(ILjava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.set(i((IntValue) args.get(0)), objl((ObjectValue) args.get(1)))));
		registerMethodHandler("java/util/ArrayList", "ensureCapacity", "(I)V", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> {
			receiver.ensureCapacity(i((IntValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/util/ArrayList", "trimToSize", "()V", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> {
			receiver.trimToSize();
			return null;
		});
		registerMethodHandler("java/util/ArrayList", "getFirst", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.getFirst()));
		registerMethodHandler("java/util/ArrayList", "getLast", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.getLast()));
		registerMethodHandler("java/util/ArrayList", "addFirst", "(Ljava/lang/Object;)V", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> {
			receiver.addFirst(objl((ObjectValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/util/ArrayList", "addLast", "(Ljava/lang/Object;)V", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> {
			receiver.addLast(objl((ObjectValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/util/ArrayList", "removeFirst", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.removeFirst()));
		registerMethodHandler("java/util/ArrayList", "removeLast", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, ArrayList receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.removeLast()));

		// java.util.Base64$Encoder
		registerMethodHandler("java/util/Base64$Encoder", "encode", "([B)[B", (ReFrame frame, ReValue host, Base64.Encoder receiver, List<ReValue> args) -> arrb(receiver.encode(arrb(args.get(0)))));
		registerMethodHandler("java/util/Base64$Encoder", "encode", "([B[B)I", (ReFrame frame, ReValue host, Base64.Encoder receiver, List<ReValue> args) -> {
			// Original generation:
			//  - i(receiver.encode(arrb(args.get(0)), arrb(args.get(1))))
			ReValue destinationValue = args.get(1);
			byte[] destination = arrb(destinationValue);
			try {
				int written = receiver.encode(arrb(args.get(0)), destination);
				replaceByteArrayContents(frame, destinationValue, destination, 0, written);
				return i(written);
			} catch (Throwable t) {
				// The JDK may have written a prefix before reporting a destination error.
				if (destination != null)
					replaceByteArrayContents(frame, destinationValue, destination, 0, destination.length);
				throw t;
			}
		});
		registerMethodHandler("java/util/Base64$Encoder", "encode", "(Ljava/nio/ByteBuffer;)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, Base64.Encoder receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.encode(requireRealInstance(args.get(0), ByteBuffer.class))));
		registerMethodHandler("java/util/Base64$Encoder", "encodeToString", "([B)Ljava/lang/String;", (ReFrame frame, ReValue host, Base64.Encoder receiver, List<ReValue> args) -> str(receiver.encodeToString(arrb(args.get(0)))));
		registerMethodHandler("java/util/Base64$Encoder", "withoutPadding", "()Ljava/util/Base64$Encoder;", (ReFrame frame, ReValue host, Base64.Encoder receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.withoutPadding()));
		registerMethodHandler("java/util/Base64$Encoder", "wrap", "(Ljava/io/OutputStream;)Ljava/io/OutputStream;", (ReFrame frame, ReValue host, Base64.Encoder receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.wrap(requireRealInstance(args.get(0), OutputStream.class))));

		// java.util.Base64$Decoder
		registerMethodHandler("java/util/Base64$Decoder", "decode", "([B)[B", (ReFrame frame, ReValue host, Base64.Decoder receiver, List<ReValue> args) -> arrb(receiver.decode(arrb(args.get(0)))));
		registerMethodHandler("java/util/Base64$Decoder", "decode", "([B[B)I", (ReFrame frame, ReValue host, Base64.Decoder receiver, List<ReValue> args) -> {
			// Original generation:
			//  - i(receiver.decode(arrb(args.get(0)), arrb(args.get(1))))
			ReValue destinationValue = args.get(1);
			byte[] destination = arrb(destinationValue);
			try {
				int written = receiver.decode(arrb(args.get(0)), destination);
				replaceByteArrayContents(frame, destinationValue, destination, 0, written);
				return i(written);
			} catch (Throwable t) {
				// Preserve bytes produced before malformed input is reported.
				if (destination != null)
					replaceByteArrayContents(frame, destinationValue, destination, 0, destination.length);
				throw t;
			}
		});
		registerMethodHandler("java/util/Base64$Decoder", "decode", "(Ljava/lang/String;)[B", (ReFrame frame, ReValue host, Base64.Decoder receiver, List<ReValue> args) -> arrb(receiver.decode(str((ObjectValue) args.get(0)))));
		registerMethodHandler("java/util/Base64$Decoder", "decode", "(Ljava/nio/ByteBuffer;)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, Base64.Decoder receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.decode(requireRealInstance(args.get(0), ByteBuffer.class))));
		registerMethodHandler("java/util/Base64$Decoder", "wrap", "(Ljava/io/InputStream;)Ljava/io/InputStream;", (ReFrame frame, ReValue host, Base64.Decoder receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.wrap(requireRealInstance(args.get(0), InputStream.class))));

		// java.nio.Buffer
		registerMethodHandler("java/nio/Buffer", "reset", "()Ljava/nio/Buffer;", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> {
			receiver.reset();
			return host;
		});
		registerMethodHandler("java/nio/Buffer", "clear", "()Ljava/nio/Buffer;", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> {
			receiver.clear();
			return host;
		});
		registerMethodHandler("java/nio/Buffer", "position", "(I)Ljava/nio/Buffer;", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> {
			receiver.position(i((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/nio/Buffer", "position", "()I", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> i(receiver.position()));
		registerMethodHandler("java/nio/Buffer", "limit", "()I", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> i(receiver.limit()));
		registerMethodHandler("java/nio/Buffer", "limit", "(I)Ljava/nio/Buffer;", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> {
			receiver.limit(i((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/nio/Buffer", "remaining", "()I", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> i(receiver.remaining()));
		registerMethodHandler("java/nio/Buffer", "isDirect", "()Z", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> z(receiver.isDirect()));
		registerMethodHandler("java/nio/Buffer", "hasArray", "()Z", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> z(receiver.hasArray()));
		registerMethodHandler("java/nio/Buffer", "array", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.array()));
		registerMethodHandler("java/nio/Buffer", "arrayOffset", "()I", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> i(receiver.arrayOffset()));
		registerMethodHandler("java/nio/Buffer", "capacity", "()I", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> i(receiver.capacity()));
		registerMethodHandler("java/nio/Buffer", "mark", "()Ljava/nio/Buffer;", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> {
			receiver.mark();
			return host;
		});
		registerMethodHandler("java/nio/Buffer", "flip", "()Ljava/nio/Buffer;", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> {
			receiver.flip();
			return host;
		});
		registerMethodHandler("java/nio/Buffer", "rewind", "()Ljava/nio/Buffer;", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> {
			receiver.rewind();
			return host;
		});
		registerMethodHandler("java/nio/Buffer", "hasRemaining", "()Z", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> z(receiver.hasRemaining()));
		registerMethodHandler("java/nio/Buffer", "isReadOnly", "()Z", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> z(receiver.isReadOnly()));
		registerMethodHandler("java/nio/Buffer", "slice", "()Ljava/nio/Buffer;", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.slice()));
		registerMethodHandler("java/nio/Buffer", "slice", "(II)Ljava/nio/Buffer;", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.slice(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/nio/Buffer", "duplicate", "()Ljava/nio/Buffer;", (ReFrame frame, ReValue host, Buffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.duplicate()));

		// java.nio.ByteBuffer
		//  - The bulk-read handlers are manually implemented because they synchronize evaluator arrays and are not fully generated.
		registerMethodHandler("java/nio/ByteBuffer", "reset", "()Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.reset();
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "get", "([B)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			ReValue destinationValue = args.get(0);
			byte[] destination = arrb(args.get(0));
			try {receiver.get(destination);} catch (Throwable t) {
				if (destination != null)
					replaceByteArrayContents(frame, destinationValue, destination, 0, destination.length);
				throw t;
			}
			replaceByteArrayContents(frame, destinationValue, destination, 0, destination.length);
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "get", "(I)B", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> b(receiver.get(i((IntValue) args.get(0)))));
		registerMethodHandler("java/nio/ByteBuffer", "get", "()B", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> b(receiver.get()));
		registerMethodHandler("java/nio/ByteBuffer", "get", "([BII)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			ReValue destinationValue = args.get(0);
			byte[] destination = arrb(args.get(0));
			try {receiver.get(destination, i((IntValue) args.get(1)), i((IntValue) args.get(2)));} catch (Throwable t) {
				if (destination != null)
					replaceByteArrayContents(frame, destinationValue, destination, i((IntValue) args.get(1)), i((IntValue) args.get(2)));
				throw t;
			}
			replaceByteArrayContents(frame, destinationValue, destination, i((IntValue) args.get(1)), i((IntValue) args.get(2)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "get", "(I[B)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			ReValue destinationValue = args.get(1);
			byte[] destination = arrb(args.get(1));
			try {receiver.get(i((IntValue) args.get(0)), destination);} catch (Throwable t) {
				if (destination != null)
					replaceByteArrayContents(frame, destinationValue, destination, 0, destination.length);
				throw t;
			}
			replaceByteArrayContents(frame, destinationValue, destination, 0, destination.length);
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "get", "(I[BII)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			ReValue destinationValue = args.get(1);
			byte[] destination = arrb(args.get(1));
			try {
				receiver.get(i((IntValue) args.get(0)), destination, i((IntValue) args.get(2)), i((IntValue) args.get(3)));
			} catch (Throwable t) {
				if (destination != null)
					replaceByteArrayContents(frame, destinationValue, destination, i((IntValue) args.get(2)), i((IntValue) args.get(3)));
				throw t;
			}
			replaceByteArrayContents(frame, destinationValue, destination, i((IntValue) args.get(2)), i((IntValue) args.get(3)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "put", "(IB)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.put(i((IntValue) args.get(0)), b((IntValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "put", "(Ljava/nio/ByteBuffer;)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.put(requireRealInstance(args.get(0), ByteBuffer.class));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "put", "(ILjava/nio/ByteBuffer;II)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.put(i((IntValue) args.get(0)), requireRealInstance(args.get(1), ByteBuffer.class), i((IntValue) args.get(2)), i((IntValue) args.get(3)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "put", "([B)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.put(arrb(args.get(0)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "put", "(I[B)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.put(i((IntValue) args.get(0)), arrb(args.get(1)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "put", "(I[BII)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.put(i((IntValue) args.get(0)), arrb(args.get(1)), i((IntValue) args.get(2)), i((IntValue) args.get(3)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "put", "([BII)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.put(arrb(args.get(0)), i((IntValue) args.get(1)), i((IntValue) args.get(2)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "put", "(B)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.put(b((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "equals", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> z(receiver.equals(objl((ObjectValue) args.get(0)))));
		registerMethodHandler("java/nio/ByteBuffer", "toString", "()Ljava/lang/String;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> str(receiver.toString()));
		registerMethodHandler("java/nio/CharBuffer", "toString", "()Ljava/lang/String;", (ReFrame frame, ReValue host, CharBuffer receiver, List<ReValue> args) -> str(receiver.toString()));
		registerMethodHandler("java/nio/ByteBuffer", "hashCode", "()I", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> i(receiver.hashCode()));
		registerMethodHandler("java/nio/ByteBuffer", "compareTo", "(Ljava/nio/ByteBuffer;)I", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> i(receiver.compareTo(requireRealInstance(args.get(0), ByteBuffer.class))));
		registerMethodHandler("java/nio/ByteBuffer", "getShort", "()S", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> s(receiver.getShort()));
		registerMethodHandler("java/nio/ByteBuffer", "getShort", "(I)S", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> s(receiver.getShort(i((IntValue) args.get(0)))));
		registerMethodHandler("java/nio/ByteBuffer", "putShort", "(IS)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.putShort(i((IntValue) args.get(0)), s((IntValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "putShort", "(S)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.putShort(s((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "getChar", "(I)C", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> c(receiver.getChar(i((IntValue) args.get(0)))));
		registerMethodHandler("java/nio/ByteBuffer", "getChar", "()C", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> c(receiver.getChar()));
		registerMethodHandler("java/nio/ByteBuffer", "putChar", "(IC)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.putChar(i((IntValue) args.get(0)), c((IntValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "putChar", "(C)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.putChar(c((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "getInt", "(I)I", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> i(receiver.getInt(i((IntValue) args.get(0)))));
		registerMethodHandler("java/nio/ByteBuffer", "getInt", "()I", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> i(receiver.getInt()));
		registerMethodHandler("java/nio/ByteBuffer", "putInt", "(II)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.putInt(i((IntValue) args.get(0)), i((IntValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "putInt", "(I)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.putInt(i((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "getLong", "(I)J", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> j(receiver.getLong(i((IntValue) args.get(0)))));
		registerMethodHandler("java/nio/ByteBuffer", "getLong", "()J", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> j(receiver.getLong()));
		registerMethodHandler("java/nio/ByteBuffer", "putLong", "(J)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.putLong(j((LongValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "putLong", "(IJ)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.putLong(i((IntValue) args.get(0)), j((LongValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "getFloat", "()F", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> f(receiver.getFloat()));
		registerMethodHandler("java/nio/ByteBuffer", "getFloat", "(I)F", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> f(receiver.getFloat(i((IntValue) args.get(0)))));
		registerMethodHandler("java/nio/ByteBuffer", "putFloat", "(F)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.putFloat(f((FloatValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "putFloat", "(IF)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.putFloat(i((IntValue) args.get(0)), f((FloatValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "getDouble", "(I)D", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> d(receiver.getDouble(i((IntValue) args.get(0)))));
		registerMethodHandler("java/nio/ByteBuffer", "getDouble", "()D", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> d(receiver.getDouble()));
		registerMethodHandler("java/nio/ByteBuffer", "putDouble", "(ID)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.putDouble(i((IntValue) args.get(0)), d((DoubleValue) args.get(1)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "putDouble", "(D)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.putDouble(d((DoubleValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "clear", "()Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.clear();
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "position", "(I)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.position(i((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "mismatch", "(Ljava/nio/ByteBuffer;)I", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> i(receiver.mismatch(requireRealInstance(args.get(0), ByteBuffer.class))));
		registerMethodHandler("java/nio/ByteBuffer", "limit", "(I)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.limit(i((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "isDirect", "()Z", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> z(receiver.isDirect()));
		registerMethodHandler("java/nio/ByteBuffer", "hasArray", "()Z", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> z(receiver.hasArray()));
		registerMethodHandler("java/nio/ByteBuffer", "array", "()[B", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> arrb(receiver.array()));
		registerMethodHandler("java/nio/ByteBuffer", "arrayOffset", "()I", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> i(receiver.arrayOffset()));
		registerMethodHandler("java/nio/ByteBuffer", "mark", "()Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.mark();
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "flip", "()Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.flip();
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "rewind", "()Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.rewind();
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "slice", "(II)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.slice(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/nio/ByteBuffer", "slice", "()Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.slice()));
		registerMethodHandler("java/nio/ByteBuffer", "duplicate", "()Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.duplicate()));
		registerMethodHandler("java/nio/ByteBuffer", "alignmentOffset", "(II)I", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> i(receiver.alignmentOffset(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/nio/ByteBuffer", "asReadOnlyBuffer", "()Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.asReadOnlyBuffer()));
		registerMethodHandler("java/nio/ByteBuffer", "compact", "()Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.compact();
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "order", "(Ljava/nio/ByteOrder;)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.order(requireRealInstance(args.get(0), ByteOrder.class));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "order", "()Ljava/nio/ByteOrder;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.order()));
		registerMethodHandler("java/nio/ByteBuffer", "alignedSlice", "(I)Ljava/nio/ByteBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.alignedSlice(i((IntValue) args.get(0)))));
		registerMethodHandler("java/nio/ByteBuffer", "asCharBuffer", "()Ljava/nio/CharBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.asCharBuffer()));
		registerMethodHandler("java/nio/ByteBuffer", "asShortBuffer", "()Ljava/nio/ShortBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.asShortBuffer()));
		registerMethodHandler("java/nio/ByteBuffer", "asIntBuffer", "()Ljava/nio/IntBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.asIntBuffer()));
		registerMethodHandler("java/nio/ByteBuffer", "asLongBuffer", "()Ljava/nio/LongBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.asLongBuffer()));
		registerMethodHandler("java/nio/ByteBuffer", "asFloatBuffer", "()Ljava/nio/FloatBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.asFloatBuffer()));
		registerMethodHandler("java/nio/ByteBuffer", "asDoubleBuffer", "()Ljava/nio/DoubleBuffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.asDoubleBuffer()));
		registerMethodHandler("java/nio/ByteBuffer", "reset", "()Ljava/nio/Buffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.reset();
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "clear", "()Ljava/nio/Buffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.clear();
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "position", "(I)Ljava/nio/Buffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.position(i((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "position", "()I", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> i(receiver.position()));
		registerMethodHandler("java/nio/ByteBuffer", "limit", "()I", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> i(receiver.limit()));
		registerMethodHandler("java/nio/ByteBuffer", "limit", "(I)Ljava/nio/Buffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.limit(i((IntValue) args.get(0)));
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "remaining", "()I", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> i(receiver.remaining()));
		registerMethodHandler("java/nio/ByteBuffer", "array", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.array()));
		registerMethodHandler("java/nio/ByteBuffer", "capacity", "()I", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> i(receiver.capacity()));
		registerMethodHandler("java/nio/ByteBuffer", "mark", "()Ljava/nio/Buffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.mark();
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "flip", "()Ljava/nio/Buffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.flip();
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "rewind", "()Ljava/nio/Buffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> {
			receiver.rewind();
			return host;
		});
		registerMethodHandler("java/nio/ByteBuffer", "hasRemaining", "()Z", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> z(receiver.hasRemaining()));
		registerMethodHandler("java/nio/ByteBuffer", "isReadOnly", "()Z", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> z(receiver.isReadOnly()));
		registerMethodHandler("java/nio/ByteBuffer", "slice", "()Ljava/nio/Buffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.slice()));
		registerMethodHandler("java/nio/ByteBuffer", "slice", "(II)Ljava/nio/Buffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.slice(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
		registerMethodHandler("java/nio/ByteBuffer", "duplicate", "()Ljava/nio/Buffer;", (ReFrame frame, ReValue host, ByteBuffer receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.duplicate()));

		// java.nio.ByteOrder
		registerMethodHandler("java/nio/ByteOrder", "toString", "()Ljava/lang/String;", (ReFrame frame, ReValue host, ByteOrder receiver, List<ReValue> args) -> str(receiver.toString()));

		// java.io.OutputStream
		//  - java.io.ByteArrayOutputStream
		registerMethodHandler("java/io/OutputStream", "write", "(I)V", (ReFrame frame, ReValue host, OutputStream receiver, List<ReValue> args) -> {
			receiver.write(i((IntValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/io/OutputStream", "write", "([B)V", (ReFrame frame, ReValue host, OutputStream receiver, List<ReValue> args) -> {
			receiver.write(arrb(args.get(0)));
			return null;
		});
		registerMethodHandler("java/io/OutputStream", "write", "([BII)V", (ReFrame frame, ReValue host, OutputStream receiver, List<ReValue> args) -> {
			receiver.write(arrb(args.get(0)), i((IntValue) args.get(1)), i((IntValue) args.get(2)));
			return null;
		});
		registerMethodHandler("java/io/OutputStream", "flush", "()V", (ReFrame frame, ReValue host, OutputStream receiver, List<ReValue> args) -> {
			receiver.flush();
			return null;
		});
		registerMethodHandler("java/io/OutputStream", "close", "()V", (ReFrame frame, ReValue host, OutputStream receiver, List<ReValue> args) -> {
			receiver.close();
			return null;
		});

		// java.io.ByteArrayOutputStream
		registerMethodHandler("java/io/ByteArrayOutputStream", "toByteArray", "()[B", (ReFrame frame, ReValue host, ByteArrayOutputStream receiver, List<ReValue> args) -> arrb(receiver.toByteArray()));
		registerMethodHandler("java/io/ByteArrayOutputStream", "size", "()I", (ReFrame frame, ReValue host, ByteArrayOutputStream receiver, List<ReValue> args) -> i(receiver.size()));
		registerMethodHandler("java/io/ByteArrayOutputStream", "write", "(I)V", (ReFrame frame, ReValue host, ByteArrayOutputStream receiver, List<ReValue> args) -> {
			receiver.write(i((IntValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/io/ByteArrayOutputStream", "write", "([B)V", (ReFrame frame, ReValue host, ByteArrayOutputStream receiver, List<ReValue> args) -> {
			receiver.write(arrb(args.get(0)));
			return null;
		});
		registerMethodHandler("java/io/ByteArrayOutputStream", "write", "([BII)V", (ReFrame frame, ReValue host, ByteArrayOutputStream receiver, List<ReValue> args) -> {
			receiver.write(arrb(args.get(0)), i((IntValue) args.get(1)), i((IntValue) args.get(2)));
			return null;
		});

		// java.security.MessageDigest
		registerMethodHandler("java/security/MessageDigest", "digest", "()[B", (ReFrame frame, ReValue host, MessageDigest receiver, List<ReValue> args) -> arrb(receiver.digest()));
		registerMethodHandler("java/security/MessageDigest", "digest", "([B)[B", (ReFrame frame, ReValue host, MessageDigest receiver, List<ReValue> args) -> arrb(receiver.digest(arrb(args.get(0)))));

		// java.util.zip.Inflater
		registerMethodHandler("java/util/zip/Inflater", "setInput", "([B)V", (ReFrame frame, ReValue host, Inflater receiver, List<ReValue> args) -> {
			receiver.setInput(arrb(args.get(0)));
			return null;
		});
		registerMethodHandler("java/util/zip/Inflater", "setInput", "([BII)V", (ReFrame frame, ReValue host, Inflater receiver, List<ReValue> args) -> {
			receiver.setInput(arrb(args.get(0)), i((IntValue) args.get(1)), i((IntValue) args.get(2)));
			return null;
		});
		registerMethodHandler("java/util/zip/Inflater", "inflate", "([B)I", (ReFrame frame, ReValue host, Inflater receiver, List<ReValue> args) -> {
			ReValue destinationValue = args.get(0);
			byte[] destination = arrb(destinationValue);
			int inflated;
			try {
				inflated = receiver.inflate(destination);
			} catch (Throwable t) {
				if (destination != null)
					replaceByteArrayContents(frame, destinationValue, destination, 0, destination.length);
				throw t;
			}
			replaceByteArrayContents(frame, destinationValue, destination, 0, inflated);
			return i(inflated);
		});
		registerMethodHandler("java/util/zip/Inflater", "inflate", "([BII)I", (ReFrame frame, ReValue host, Inflater receiver, List<ReValue> args) -> {
			ReValue destinationValue = args.get(0);
			byte[] destination = arrb(destinationValue);
			int offset = i((IntValue) args.get(1));
			int length = i((IntValue) args.get(2));
			int inflated;
			try {
				inflated = receiver.inflate(destination, offset, length);
			} catch (Throwable t) {
				if (destination != null)
					replaceByteArrayContents(frame, destinationValue, destination, offset, length);
				throw t;
			}
			replaceByteArrayContents(frame, destinationValue, destination, offset, inflated);
			return i(inflated);
		});
		registerMethodHandler("java/util/zip/Inflater", "finished", "()Z", (ReFrame frame, ReValue host, Inflater receiver, List<ReValue> args) -> z(receiver.finished()));
		registerMethodHandler("java/util/zip/Inflater", "needsInput", "()Z", (ReFrame frame, ReValue host, Inflater receiver, List<ReValue> args) -> z(receiver.needsInput()));
		registerMethodHandler("java/util/zip/Inflater", "needsDictionary", "()Z", (ReFrame frame, ReValue host, Inflater receiver, List<ReValue> args) -> z(receiver.needsDictionary()));
		registerMethodHandler("java/util/zip/Inflater", "getRemaining", "()I", (ReFrame frame, ReValue host, Inflater receiver, List<ReValue> args) -> i(receiver.getRemaining()));
		registerMethodHandler("java/util/zip/Inflater", "end", "()V", (ReFrame frame, ReValue host, Inflater receiver, List<ReValue> args) -> {
			receiver.end();
			return null;
		});

		// javax.crypto.Cipher
		registerMethodHandler("javax/crypto/Cipher", "init", "(ILjava/security/Key;Ljava/security/spec/AlgorithmParameterSpec;)V", (ReFrame frame, ReValue host, Cipher receiver, List<ReValue> args) -> {
			receiver.init(i((IntValue) args.get(0)), requireRealInstance(args.get(1), Key.class), requireRealInstance(args.get(2), AlgorithmParameterSpec.class));
			return null;
		});
		registerMethodHandler("javax/crypto/Cipher", "doFinal", "([B)[B", (ReFrame frame, ReValue host, Cipher receiver, List<ReValue> args) -> arrb(receiver.doFinal(arrb(args.get(0)))));
		registerMethodHandler("javax/crypto/Cipher", "doFinal", "([BII)[B", (ReFrame frame, ReValue host, Cipher receiver, List<ReValue> args) -> arrb(receiver.doFinal(arrb(args.get(0)), i((IntValue) args.get(1)), i((IntValue) args.get(2)))));
		registerMethodHandler("javax/crypto/Cipher", "init", "(ILjava/security/Key;)V", (ReFrame frame, ReValue host, Cipher receiver, List<ReValue> args) -> {
			receiver.init(i((IntValue) args.get(0)), requireRealInstance(args.get(1), Key.class));
			return null;
		});
		registerMethodHandler("javax/crypto/Cipher", "update", "([B)[B", (ReFrame frame, ReValue host, Cipher receiver, List<ReValue> args) ->
				arrb(receiver.update(arrb(args.get(0)))));
		registerMethodHandler("javax/crypto/Cipher", "update", "([BII)[B", (ReFrame frame, ReValue host, Cipher receiver, List<ReValue> args) ->
				arrb(receiver.update(arrb(args.get(0)), i((IntValue) args.get(1)), i((IntValue) args.get(2)))));
		registerMethodHandler("javax/crypto/Cipher", "doFinal", "()[B", (ReFrame frame, ReValue host, Cipher receiver, List<ReValue> args) ->
				arrb(receiver.doFinal()));
		registerMethodHandler("javax/crypto/Cipher", "updateAAD", "([B)V", (ReFrame frame, ReValue host, Cipher receiver, List<ReValue> args) -> {
			receiver.updateAAD(arrb(args.get(0)));
			return null;
		});

		// javax.crypto.Mac
		registerMethodHandler("javax/crypto/Mac", "init", "(Ljava/security/Key;)V", (ReFrame frame, ReValue host, Mac receiver, List<ReValue> args) -> {
			receiver.init(requireRealInstance(args.get(0), Key.class));
			return null;
		});
		registerMethodHandler("javax/crypto/Mac", "update", "(B)V", (ReFrame frame, ReValue host, Mac receiver, List<ReValue> args) -> {
			receiver.update(b((IntValue) args.get(0)));
			return null;
		});
		registerMethodHandler("javax/crypto/Mac", "update", "([B)V", (ReFrame frame, ReValue host, Mac receiver, List<ReValue> args) -> {
			receiver.update(arrb(args.get(0)));
			return null;
		});
		registerMethodHandler("javax/crypto/Mac", "update", "([BII)V", (ReFrame frame, ReValue host, Mac receiver, List<ReValue> args) -> {
			receiver.update(arrb(args.get(0)), i((IntValue) args.get(1)), i((IntValue) args.get(2)));
			return null;
		});
		registerMethodHandler("javax/crypto/Mac", "doFinal", "()[B", (ReFrame frame, ReValue host, Mac receiver, List<ReValue> args) -> arrb(receiver.doFinal()));
		registerMethodHandler("javax/crypto/Mac", "doFinal", "([B)[B", (ReFrame frame, ReValue host, Mac receiver, List<ReValue> args) -> arrb(receiver.doFinal(arrb(args.get(0)))));

		// java.security.SecureRandom
		registerMethodHandler("java/security/SecureRandom", "nextBytes", "([B)V", (ReFrame frame, ReValue host, SecureRandom receiver, List<ReValue> args) -> {
			ReValue destinationValue = args.get(0);
			byte[] destination = arrb(destinationValue);
			receiver.nextBytes(destination);
			replaceByteArrayContents(frame, destinationValue, destination, 0, destination.length);
			return null;
		});
		registerMethodHandler("java/security/SecureRandom", "setSeed", "([B)V", (ReFrame frame, ReValue host, SecureRandom receiver, List<ReValue> args) -> {
			receiver.setSeed(arrb(args.get(0)));
			return null;
		});
		registerMethodHandler("java/security/SecureRandom", "setSeed", "(J)V", (ReFrame frame, ReValue host, SecureRandom receiver, List<ReValue> args) -> {
			receiver.setSeed(j((LongValue) args.get(0)));
			return null;
		});
		registerMethodHandler("java/security/SecureRandom", "nextDouble", "()D", (ReFrame frame, ReValue host, SecureRandom receiver, List<ReValue> args) -> d(receiver.nextDouble()));
		registerMethodHandler("java/security/SecureRandom", "nextInt", "()I", (ReFrame frame, ReValue host, SecureRandom receiver, List<ReValue> args) -> i(receiver.nextInt()));
		registerMethodHandler("java/security/SecureRandom", "nextInt", "(I)I", (ReFrame frame, ReValue host, SecureRandom receiver, List<ReValue> args) -> i(receiver.nextInt(i((IntValue) args.get(0)))));
		registerMethodHandler("java/security/SecureRandom", "nextLong", "()J", (ReFrame frame, ReValue host, SecureRandom receiver, List<ReValue> args) -> j(receiver.nextLong()));
		registerMethodHandler("java/security/SecureRandom", "nextBoolean", "()Z", (ReFrame frame, ReValue host, SecureRandom receiver, List<ReValue> args) -> z(receiver.nextBoolean()));
		registerMethodHandler("java/security/SecureRandom", "nextFloat", "()F", (ReFrame frame, ReValue host, SecureRandom receiver, List<ReValue> args) -> f(receiver.nextFloat()));
		registerMethodHandler("java/security/SecureRandom", "nextGaussian", "()D", (ReFrame frame, ReValue host, SecureRandom receiver, List<ReValue> args) -> d(receiver.nextGaussian()));
		registerMethodHandler("java/security/SecureRandom", "generateSeed", "(I)[B", (ReFrame frame, ReValue host, SecureRandom receiver, List<ReValue> args) -> arrb(receiver.generateSeed(i((IntValue) args.get(0)))));

		// javax.crypto.KeyGenerator
		registerMethodHandler("javax/crypto/KeyGenerator", "init", "(I)V", (ReFrame frame, ReValue host, KeyGenerator receiver, List<ReValue> args) -> {
			receiver.init(i((IntValue) args.get(0)));
			return null;
		});
		registerMethodHandler("javax/crypto/KeyGenerator", "init", "(ILjava/security/SecureRandom;)V", (ReFrame frame, ReValue host, KeyGenerator receiver, List<ReValue> args) -> {
			receiver.init(i((IntValue) args.get(0)), requireRealInstance(args.get(1), SecureRandom.class));
			return null;
		});
		registerMethodHandler("javax/crypto/KeyGenerator", "generateKey", "()Ljavax/crypto/SecretKey;", (ReFrame frame, ReValue host, KeyGenerator receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.generateKey()));

		// javax.crypto.SecretKeyFactory
		registerMethodHandler("javax/crypto/SecretKeyFactory", "generateSecret", "(Ljava/security/spec/KeySpec;)Ljavax/crypto/SecretKey;", (ReFrame frame, ReValue host, SecretKeyFactory receiver, List<ReValue> args) -> new InstancedObjectValue<>(receiver.generateSecret(requireRealInstance(args.get(0), KeySpec.class))));

		// java.security.Key
		registerMethodHandler("java/security/Key", "getAlgorithm", "()Ljava/lang/String;", (ReFrame frame, ReValue host, Key receiver, List<ReValue> args) -> str(receiver.getAlgorithm()));
		registerMethodHandler("java/security/Key", "getFormat", "()Ljava/lang/String;", (ReFrame frame, ReValue host, Key receiver, List<ReValue> args) -> str(receiver.getFormat()));
		registerMethodHandler("java/security/Key", "getEncoded", "()[B", (ReFrame frame, ReValue host, Key receiver, List<ReValue> args) -> arrb(receiver.getEncoded()));
		registerMethodHandler("javax/crypto/SecretKey", "getAlgorithm", "()Ljava/lang/String;", (ReFrame frame, ReValue host, Key receiver, List<ReValue> args) -> str(receiver.getAlgorithm()));
		registerMethodHandler("javax/crypto/SecretKey", "getFormat", "()Ljava/lang/String;", (ReFrame frame, ReValue host, Key receiver, List<ReValue> args) -> str(receiver.getFormat()));
		registerMethodHandler("javax/crypto/SecretKey", "getEncoded", "()[B", (ReFrame frame, ReValue host, Key receiver, List<ReValue> args) -> arrb(receiver.getEncoded()));

		// javax.crypto.CipherOutputStream
		registerMethodHandler("javax/crypto/CipherOutputStream", "write", "(I)V", (ReFrame frame, ReValue host, OutputStream receiver, List<ReValue> args) -> {
			receiver.write(i((IntValue) args.get(0)));
			return null;
		});
		registerMethodHandler("javax/crypto/CipherOutputStream", "write", "([B)V", (ReFrame frame, ReValue host, OutputStream receiver, List<ReValue> args) -> {
			receiver.write(arrb(args.get(0)));
			return null;
		});
		registerMethodHandler("javax/crypto/CipherOutputStream", "write", "([BII)V", (ReFrame frame, ReValue host, OutputStream receiver, List<ReValue> args) -> {
			receiver.write(arrb(args.get(0)), i((IntValue) args.get(1)), i((IntValue) args.get(2)));
			return null;
		});
		registerMethodHandler("javax/crypto/CipherOutputStream", "flush", "()V", (ReFrame frame, ReValue host, OutputStream receiver, List<ReValue> args) -> {
			receiver.flush();
			return null;
		});
		registerMethodHandler("javax/crypto/CipherOutputStream", "close", "()V", (ReFrame frame, ReValue host, OutputStream receiver, List<ReValue> args) -> {
			receiver.close();
			return null;
		});
	}

	private void registerStreamMethodHandlers() {
		String[] inputStreamOwners = {
				"java/io/InputStream",
				"java/io/FilterInputStream",
				"java/io/BufferedInputStream",
				"java/io/ByteArrayInputStream",
				"java/io/DataInputStream",
				"javax/crypto/CipherInputStream"
		};
		for (String owner : inputStreamOwners)
			registerInputStreamMethods(owner);

		String[] dataInputOwners = {"java/io/DataInput", "java/io/DataInputStream"};
		for (String owner : dataInputOwners)
			registerDataInputMethods(owner);
	}

	@SuppressWarnings("all")
	private void registerInputStreamMethods(@Nonnull String owner) {
		registerMethodHandler(owner, "read", "()I", (ReFrame frame, ReValue host, InputStream receiver, List<ReValue> args) -> i(receiver.read()));
		registerMethodHandler(owner, "read", "([B)I", (ReFrame frame, ReValue host, InputStream receiver, List<ReValue> args) -> i(readIntoByteArray(frame, args.get(0), 0, destination -> receiver.read(destination))));
		registerMethodHandler(owner, "read", "([BII)I", (ReFrame frame, ReValue host, InputStream receiver, List<ReValue> args) -> {
			int offset = i((IntValue) args.get(1));
			int length = i((IntValue) args.get(2));
			return i(readIntoByteArray(frame, args.get(0), offset, destination -> receiver.read(destination, offset, length)));
		});
		registerMethodHandler(owner, "readAllBytes", "()[B", (ReFrame frame, ReValue host, InputStream receiver, List<ReValue> args) -> arrb(receiver.readAllBytes()));
		registerMethodHandler(owner, "readNBytes", "(I)[B", (ReFrame frame, ReValue host, InputStream receiver, List<ReValue> args) -> arrb(receiver.readNBytes(i((IntValue) args.get(0)))));
		registerMethodHandler(owner, "readNBytes", "([BII)I", (ReFrame frame, ReValue host, InputStream receiver, List<ReValue> args) -> {
			int offset = i((IntValue) args.get(1));
			int length = i((IntValue) args.get(2));
			return i(readIntoByteArray(frame, args.get(0), offset, destination -> receiver.readNBytes(destination, offset, length)));
		});
		registerMethodHandler(owner, "skip", "(J)J", (ReFrame frame, ReValue host, InputStream receiver, List<ReValue> args) -> j(receiver.skip(j((LongValue) args.get(0)))));
		registerMethodHandler(owner, "skipNBytes", "(J)V", (ReFrame frame, ReValue host, InputStream receiver, List<ReValue> args) -> {
			receiver.skipNBytes(j((LongValue) args.get(0)));
			return null;
		});
		registerMethodHandler(owner, "available", "()I", (ReFrame frame, ReValue host, InputStream receiver, List<ReValue> args) -> i(receiver.available()));
		registerMethodHandler(owner, "transferTo", "(Ljava/io/OutputStream;)J", (ReFrame frame, ReValue host, InputStream receiver, List<ReValue> args) -> j(receiver.transferTo(requireRealInstance(args.get(0), OutputStream.class))));
		registerMethodHandler(owner, "mark", "(I)V", (ReFrame frame, ReValue host, InputStream receiver, List<ReValue> args) -> {
			receiver.mark(i((IntValue) args.get(0)));
			return null;
		});
		registerMethodHandler(owner, "reset", "()V", (ReFrame frame, ReValue host, InputStream receiver, List<ReValue> args) -> {
			receiver.reset();
			return null;
		});
		registerMethodHandler(owner, "markSupported", "()Z", (ReFrame frame, ReValue host, InputStream receiver, List<ReValue> args) -> z(receiver.markSupported()));
		registerMethodHandler(owner, "close", "()V", (ReFrame frame, ReValue host, InputStream receiver, List<ReValue> args) -> {
			receiver.close();
			return null;
		});
	}

	@SuppressWarnings("all")
	private void registerDataInputMethods(@Nonnull String owner) {
		registerMethodHandler(owner, "readBoolean", "()Z", (ReFrame frame, ReValue host, DataInput receiver, List<ReValue> args) -> z(receiver.readBoolean()));
		registerMethodHandler(owner, "readByte", "()B", (ReFrame frame, ReValue host, DataInput receiver, List<ReValue> args) -> i(receiver.readByte()));
		registerMethodHandler(owner, "readUnsignedByte", "()I", (ReFrame frame, ReValue host, DataInput receiver, List<ReValue> args) -> i(receiver.readUnsignedByte()));
		registerMethodHandler(owner, "readShort", "()S", (ReFrame frame, ReValue host, DataInput receiver, List<ReValue> args) -> s(receiver.readShort()));
		registerMethodHandler(owner, "readUnsignedShort", "()I", (ReFrame frame, ReValue host, DataInput receiver, List<ReValue> args) -> i(receiver.readUnsignedShort()));
		registerMethodHandler(owner, "readChar", "()C", (ReFrame frame, ReValue host, DataInput receiver, List<ReValue> args) -> c(receiver.readChar()));
		registerMethodHandler(owner, "readInt", "()I", (ReFrame frame, ReValue host, DataInput receiver, List<ReValue> args) -> i(receiver.readInt()));
		registerMethodHandler(owner, "readLong", "()J", (ReFrame frame, ReValue host, DataInput receiver, List<ReValue> args) -> j(receiver.readLong()));
		registerMethodHandler(owner, "readFloat", "()F", (ReFrame frame, ReValue host, DataInput receiver, List<ReValue> args) -> f(receiver.readFloat()));
		registerMethodHandler(owner, "readDouble", "()D", (ReFrame frame, ReValue host, DataInput receiver, List<ReValue> args) -> d(receiver.readDouble()));
		registerMethodHandler(owner, "readLine", "()Ljava/lang/String;", (ReFrame frame, ReValue host, DataInput receiver, List<ReValue> args) -> str(receiver.readLine()));
		registerMethodHandler(owner, "readUTF", "()Ljava/lang/String;", (ReFrame frame, ReValue host, DataInput receiver, List<ReValue> args) -> str(receiver.readUTF()));
		registerMethodHandler(owner, "readFully", "([B)V", (ReFrame frame, ReValue host, DataInput receiver, List<ReValue> args) -> {
			readIntoByteArray(frame, args.get(0), 0, destination -> {
				receiver.readFully(destination);
				return destination.length;
			});
			return null;
		});
		registerMethodHandler(owner, "readFully", "([BII)V", (ReFrame frame, ReValue host, DataInput receiver, List<ReValue> args) -> {
			int offset = i((IntValue) args.get(1));
			int length = i((IntValue) args.get(2));
			readIntoByteArray(frame, args.get(0), offset, destination -> {
				receiver.readFully(destination, offset, length);
				return length;
			});
			return null;
		});
		registerMethodHandler(owner, "skipBytes", "(I)I", (ReFrame frame, ReValue host, DataInput receiver, List<ReValue> args) -> i(receiver.skipBytes(i((IntValue) args.get(0)))));
	}

	/**
	 * Unlike others which are generated via {@link InstanceMapperGenerator} most of these are
	 * manually written in such a way that allows re-use across multiple collection types.
	 */
	@SuppressWarnings("all")
	private void registerCollectionMethodHandlers() {
		String[] collectionOwners = {
				"java/util/Collection",
				"java/util/List",
				"java/util/Set",
				"java/util/SortedSet",
				"java/util/NavigableSet",
				"java/util/ArrayList",
				"java/util/LinkedList",
				"java/util/HashSet",
				"java/util/LinkedHashSet",
				"java/util/TreeSet"
		};
		for (String owner : collectionOwners)
			registerCollectionMethods(owner);

		String[] listOwners = {"java/util/List", "java/util/ArrayList", "java/util/LinkedList"};
		for (String owner : listOwners)
			registerListMethods(owner);

		String[] sortedSetOwners = {"java/util/SortedSet", "java/util/TreeSet"};
		for (String owner : sortedSetOwners) {
			registerMethodHandler(owner, "first", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, SortedSet<?> receiver, List<ReValue> args) -> fromHostObject(receiver.first()));
			registerMethodHandler(owner, "last", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, SortedSet<?> receiver, List<ReValue> args) -> fromHostObject(receiver.last()));
		}

		String[] navigableSetOwners = {"java/util/NavigableSet", "java/util/TreeSet"};
		for (String owner : navigableSetOwners) {
			registerMethodHandler(owner, "lower", "(Ljava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, NavigableSet<Object> receiver, List<ReValue> args) -> fromHostObject(receiver.lower(toHostObject(args.get(0)))));
			registerMethodHandler(owner, "floor", "(Ljava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, NavigableSet<Object> receiver, List<ReValue> args) -> fromHostObject(receiver.floor(toHostObject(args.get(0)))));
			registerMethodHandler(owner, "ceiling", "(Ljava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, NavigableSet<Object> receiver, List<ReValue> args) -> fromHostObject(receiver.ceiling(toHostObject(args.get(0)))));
			registerMethodHandler(owner, "higher", "(Ljava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, NavigableSet<Object> receiver, List<ReValue> args) -> fromHostObject(receiver.higher(toHostObject(args.get(0)))));
		}

		String[] mapOwners = {
				"java/util/Map", "java/util/SortedMap", "java/util/NavigableMap",
				"java/util/HashMap", "java/util/LinkedHashMap", "java/util/TreeMap"
		};
		for (String owner : mapOwners)
			registerMapMethods(owner);

		String[] sortedMapOwners = {"java/util/SortedMap", "java/util/TreeMap"};
		for (String owner : sortedMapOwners) {
			registerMethodHandler(owner, "firstKey", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, SortedMap<?, ?> receiver, List<ReValue> args) -> fromHostObject(receiver.firstKey()));
			registerMethodHandler(owner, "lastKey", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, SortedMap<?, ?> receiver, List<ReValue> args) -> fromHostObject(receiver.lastKey()));
		}

		String[] navigableMapOwners = {"java/util/NavigableMap", "java/util/TreeMap"};
		for (String owner : navigableMapOwners) {
			registerMethodHandler(owner, "lowerKey", "(Ljava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, NavigableMap<Object, ?> receiver, List<ReValue> args) -> fromHostObject(receiver.lowerKey(toHostObject(args.get(0)))));
			registerMethodHandler(owner, "floorKey", "(Ljava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, NavigableMap<Object, ?> receiver, List<ReValue> args) -> fromHostObject(receiver.floorKey(toHostObject(args.get(0)))));
			registerMethodHandler(owner, "ceilingKey", "(Ljava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, NavigableMap<Object, ?> receiver, List<ReValue> args) -> fromHostObject(receiver.ceilingKey(toHostObject(args.get(0)))));
			registerMethodHandler(owner, "higherKey", "(Ljava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, NavigableMap<Object, ?> receiver, List<ReValue> args) -> fromHostObject(receiver.higherKey(toHostObject(args.get(0)))));
		}

		registerIteratorMethods();
		registerEntryMethods();
	}

	@SuppressWarnings("all")
	private void registerCollectionMethods(@Nonnull String owner) {
		registerMethodHandler(owner, "size", "()I", (ReFrame frame, ReValue host, Collection<?> receiver, List<ReValue> args) -> i(receiver.size()));
		registerMethodHandler(owner, "isEmpty", "()Z", (ReFrame frame, ReValue host, Collection<?> receiver, List<ReValue> args) -> z(receiver.isEmpty()));
		registerMethodHandler(owner, "contains", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, Collection<?> receiver, List<ReValue> args) -> z(receiver.contains(toHostObject(args.get(0)))));
		registerMethodHandler(owner, "add", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, Collection<Object> receiver, List<ReValue> args) -> z(receiver.add(toHostObject(args.get(0)))));
		registerMethodHandler(owner, "remove", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, Collection<?> receiver, List<ReValue> args) -> z(receiver.remove(toHostObject(args.get(0)))));
		registerMethodHandler(owner, "containsAll", "(Ljava/util/Collection;)Z", (ReFrame frame, ReValue host, Collection<?> receiver, List<ReValue> args) -> z(receiver.containsAll((Collection<?>) toHostObject(args.get(0)))));
		registerMethodHandler(owner, "addAll", "(Ljava/util/Collection;)Z", (ReFrame frame, ReValue host, Collection<Object> receiver, List<ReValue> args) -> z(receiver.addAll((Collection<?>) toHostObject(args.get(0)))));
		registerMethodHandler(owner, "removeAll", "(Ljava/util/Collection;)Z", (ReFrame frame, ReValue host, Collection<?> receiver, List<ReValue> args) -> z(receiver.removeAll((Collection<?>) toHostObject(args.get(0)))));
		registerMethodHandler(owner, "retainAll", "(Ljava/util/Collection;)Z", (ReFrame frame, ReValue host, Collection<?> receiver, List<ReValue> args) -> z(receiver.retainAll((Collection<?>) toHostObject(args.get(0)))));
		registerMethodHandler(owner, "clear", "()V", (ReFrame frame, ReValue host, Collection<?> receiver, List<ReValue> args) -> {
			receiver.clear();
			return null;
		});
		registerMethodHandler(owner, "iterator", "()Ljava/util/Iterator;", (ReFrame frame, ReValue host, Collection<?> receiver, List<ReValue> args) -> fromHostObject(receiver.iterator()));
		registerMethodHandler(owner, "toArray", "()[Ljava/lang/Object;", (ReFrame frame, ReValue host, Collection<?> receiver, List<ReValue> args) -> fromHostObject(receiver.toArray()));
		registerMethodHandler(owner, "toArray", "([Ljava/lang/Object;)[Ljava/lang/Object;", (ReFrame frame, ReValue host, Collection<?> receiver, List<ReValue> args) -> toArrayInto(frame, receiver, args.get(0)));
	}

	@SuppressWarnings("all")
	private void registerListMethods(@Nonnull String owner) {
		registerMethodHandler(owner, "get", "(I)Ljava/lang/Object;", (ReFrame frame, ReValue host, List<?> receiver, List<ReValue> args) -> fromHostObject(receiver.get(i((IntValue) args.get(0)))));
		registerMethodHandler(owner, "set", "(ILjava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, List<Object> receiver, List<ReValue> args) -> fromHostObject(receiver.set(i((IntValue) args.get(0)), toHostObject(args.get(1)))));
		registerMethodHandler(owner, "add", "(ILjava/lang/Object;)V", (ReFrame frame, ReValue host, List<Object> receiver, List<ReValue> args) -> {
			receiver.add(i((IntValue) args.get(0)), toHostObject(args.get(1)));
			return null;
		});
		registerMethodHandler(owner, "remove", "(I)Ljava/lang/Object;", (ReFrame frame, ReValue host, List<?> receiver, List<ReValue> args) -> fromHostObject(receiver.remove(i((IntValue) args.get(0)))));
		registerMethodHandler(owner, "indexOf", "(Ljava/lang/Object;)I", (ReFrame frame, ReValue host, List<?> receiver, List<ReValue> args) -> i(receiver.indexOf(toHostObject(args.get(0)))));
		registerMethodHandler(owner, "lastIndexOf", "(Ljava/lang/Object;)I", (ReFrame frame, ReValue host, List<?> receiver, List<ReValue> args) -> i(receiver.lastIndexOf(toHostObject(args.get(0)))));
		registerMethodHandler(owner, "subList", "(II)Ljava/util/List;", (ReFrame frame, ReValue host, List<?> receiver, List<ReValue> args) -> fromHostObject(receiver.subList(i((IntValue) args.get(0)), i((IntValue) args.get(1)))));
	}

	@SuppressWarnings("all")
	private void registerMapMethods(@Nonnull String owner) {
		registerMethodHandler(owner, "size", "()I", (ReFrame frame, ReValue host, Map<?, ?> receiver, List<ReValue> args) -> i(receiver.size()));
		registerMethodHandler(owner, "isEmpty", "()Z", (ReFrame frame, ReValue host, Map<?, ?> receiver, List<ReValue> args) -> z(receiver.isEmpty()));
		registerMethodHandler(owner, "containsKey", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, Map<?, ?> receiver, List<ReValue> args) -> z(receiver.containsKey(toHostObject(args.get(0)))));
		registerMethodHandler(owner, "containsValue", "(Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, Map<?, ?> receiver, List<ReValue> args) -> z(receiver.containsValue(toHostObject(args.get(0)))));
		registerMethodHandler(owner, "get", "(Ljava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, Map<?, ?> receiver, List<ReValue> args) -> fromHostObject(receiver.get(toHostObject(args.get(0)))));
		registerMethodHandler(owner, "put", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, Map<Object, Object> receiver, List<ReValue> args) -> fromHostObject(receiver.put(toHostObject(args.get(0)), toHostObject(args.get(1)))));
		registerMethodHandler(owner, "remove", "(Ljava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, Map<?, ?> receiver, List<ReValue> args) -> fromHostObject(receiver.remove(toHostObject(args.get(0)))));
		registerMethodHandler(owner, "putAll", "(Ljava/util/Map;)V", (ReFrame frame, ReValue host, Map<Object, Object> receiver, List<ReValue> args) -> {
			receiver.putAll((Map<?, ?>) toHostObject(args.get(0)));
			return null;
		});
		registerMethodHandler(owner, "clear", "()V", (ReFrame frame, ReValue host, Map<?, ?> receiver, List<ReValue> args) -> {
			receiver.clear();
			return null;
		});
		registerMethodHandler(owner, "keySet", "()Ljava/util/Set;", (ReFrame frame, ReValue host, Map<?, ?> receiver, List<ReValue> args) -> fromHostObject(receiver.keySet()));
		registerMethodHandler(owner, "values", "()Ljava/util/Collection;", (ReFrame frame, ReValue host, Map<?, ?> receiver, List<ReValue> args) -> fromHostObject(receiver.values()));
		registerMethodHandler(owner, "entrySet", "()Ljava/util/Set;", (ReFrame frame, ReValue host, Map<?, ?> receiver, List<ReValue> args) -> fromHostObject(receiver.entrySet()));
		registerMethodHandler(owner, "getOrDefault", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, Map<Object, Object> receiver, List<ReValue> args) -> fromHostObject(receiver.getOrDefault(toHostObject(args.get(0)), toHostObject(args.get(1)))));
		registerMethodHandler(owner, "putIfAbsent", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, Map<Object, Object> receiver, List<ReValue> args) -> fromHostObject(receiver.putIfAbsent(toHostObject(args.get(0)), toHostObject(args.get(1)))));
		registerMethodHandler(owner, "remove", "(Ljava/lang/Object;Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, Map<?, ?> receiver, List<ReValue> args) -> z(receiver.remove(toHostObject(args.get(0)), toHostObject(args.get(1)))));
		registerMethodHandler(owner, "replace", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, Map<Object, Object> receiver, List<ReValue> args) -> fromHostObject(receiver.replace(toHostObject(args.get(0)), toHostObject(args.get(1)))));
		registerMethodHandler(owner, "replace", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Z", (ReFrame frame, ReValue host, Map<Object, Object> receiver, List<ReValue> args) -> z(receiver.replace(toHostObject(args.get(0)), toHostObject(args.get(1)), toHostObject(args.get(2)))));
	}

	@SuppressWarnings("all")
	private void registerIteratorMethods() {
		String owner = "java/util/Iterator";
		registerMethodHandler(owner, "hasNext", "()Z", (ReFrame frame, ReValue host, Iterator<?> receiver, List<ReValue> args) -> z(receiver.hasNext()));
		registerMethodHandler(owner, "next", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, Iterator<?> receiver, List<ReValue> args) -> fromHostObject(receiver.next()));
		registerMethodHandler(owner, "remove", "()V", (ReFrame frame, ReValue host, Iterator<?> receiver, List<ReValue> args) -> {
			receiver.remove();
			return null;
		});
	}

	@SuppressWarnings("all")
	private void registerEntryMethods() {
		String owner = "java/util/Map$Entry";
		registerMethodHandler(owner, "getKey", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, Map.Entry<?, ?> receiver, List<ReValue> args) -> fromHostObject(receiver.getKey()));
		registerMethodHandler(owner, "getValue", "()Ljava/lang/Object;", (ReFrame frame, ReValue host, Map.Entry<?, ?> receiver, List<ReValue> args) -> fromHostObject(receiver.getValue()));
		registerMethodHandler(owner, "setValue", "(Ljava/lang/Object;)Ljava/lang/Object;", (ReFrame frame, ReValue host, Map.Entry<Object, Object> receiver, List<ReValue> args) -> fromHostObject(receiver.setValue(toHostObject(args.get(0)))));
	}

	@SuppressWarnings("all")
	private void registerCollectionCtorMappers() {
		// Copy constructors retain the source collection's host-backed identity and contents.
		registerMapper(ArrayList.class, "(Ljava/util/Collection;)V", (host, parameters) -> new ArrayList<>((Collection<?>) toHostObject(parameters.get(0))));
		registerMapper(LinkedList.class, "()V", (host, parameters) -> new LinkedList<>());
		registerMapper(LinkedList.class, "(Ljava/util/Collection;)V", (host, parameters) -> new LinkedList<>((Collection<?>) toHostObject(parameters.get(0))));
		registerMapper(HashSet.class, "()V", (host, parameters) -> new HashSet<>());
		registerMapper(HashSet.class, "(I)V", (host, parameters) -> new HashSet<>(i((IntValue) parameters.get(0))));
		registerMapper(HashSet.class, "(IF)V", (host, parameters) -> new HashSet<>(i((IntValue) parameters.get(0)), f((FloatValue) parameters.get(1))));
		registerMapper(HashSet.class, "(Ljava/util/Collection;)V", (host, parameters) -> new HashSet<>((Collection<?>) toHostObject(parameters.get(0))));
		registerMapper(LinkedHashSet.class, "()V", (host, parameters) -> new LinkedHashSet<>());
		registerMapper(LinkedHashSet.class, "(I)V", (host, parameters) -> new LinkedHashSet<>(i((IntValue) parameters.get(0))));
		registerMapper(LinkedHashSet.class, "(IF)V", (host, parameters) -> new LinkedHashSet<>(i((IntValue) parameters.get(0)), f((FloatValue) parameters.get(1))));
		registerMapper(LinkedHashSet.class, "(Ljava/util/Collection;)V", (host, parameters) -> new LinkedHashSet<>((Collection<?>) toHostObject(parameters.get(0))));
		registerMapper(TreeSet.class, "()V", (host, parameters) -> new TreeSet<>());
		registerMapper(TreeSet.class, "(Ljava/util/Collection;)V", (host, parameters) -> new TreeSet<>((Collection<?>) toHostObject(parameters.get(0))));
		registerMapper(HashMap.class, "()V", (host, parameters) -> new HashMap<>());
		registerMapper(HashMap.class, "(I)V", (host, parameters) -> new HashMap<>(i((IntValue) parameters.get(0))));
		registerMapper(HashMap.class, "(IF)V", (host, parameters) -> new HashMap<>(i((IntValue) parameters.get(0)), f((FloatValue) parameters.get(1))));
		registerMapper(HashMap.class, "(Ljava/util/Map;)V", (host, parameters) -> new HashMap<>((Map<?, ?>) toHostObject(parameters.get(0))));
		registerMapper(LinkedHashMap.class, "()V", (host, parameters) -> new LinkedHashMap<>());
		registerMapper(LinkedHashMap.class, "(I)V", (host, parameters) -> new LinkedHashMap<>(i((IntValue) parameters.get(0))));
		registerMapper(LinkedHashMap.class, "(IF)V", (host, parameters) -> new LinkedHashMap<>(i((IntValue) parameters.get(0)), f((FloatValue) parameters.get(1))));
		registerMapper(LinkedHashMap.class, "(IFZ)V", (host, parameters) -> new LinkedHashMap<>(i((IntValue) parameters.get(0)), f((FloatValue) parameters.get(1)), z((IntValue) parameters.get(2))));
		registerMapper(LinkedHashMap.class, "(Ljava/util/Map;)V", (host, parameters) -> new LinkedHashMap<>((Map<?, ?>) toHostObject(parameters.get(0))));
		registerMapper(TreeMap.class, "()V", (host, parameters) -> new TreeMap<>());
		registerMapper(TreeMap.class, "(Ljava/util/Map;)V", (host, parameters) -> new TreeMap<>((Map<?, ?>) toHostObject(parameters.get(0))));
	}

	/**
	 * @see InstanceMapperGenerator
	 */
	@SuppressWarnings("all")
	private void registerCtorMappers() {
		// java.lang.String
		registerMapper(String.class, "([BLjava/lang/String;)V", (host, parameters) -> new String(arrb(parameters.get(0)), str((ObjectValue) parameters.get(1))));
		registerMapper(String.class, "([BLjava/nio/charset/Charset;)V", (host, parameters) -> new String(arrb(parameters.get(0)), requireRealInstance(parameters.get(1), Charset.class)));
		registerMapper(String.class, "([BII)V", (host, parameters) -> new String(arrb(parameters.get(0)), i((IntValue) parameters.get(1)), i((IntValue) parameters.get(2))));
		registerMapper(String.class, "([B)V", (host, parameters) -> new String(arrb(parameters.get(0))));
		registerMapper(String.class, "([CII)V", (host, parameters) -> new String(arrc(parameters.get(0)), i((IntValue) parameters.get(1)), i((IntValue) parameters.get(2))));
		registerMapper(String.class, "([C)V", (host, parameters) -> new String(arrc(parameters.get(0))));
		registerMapper(String.class, "(Ljava/lang/String;)V", (host, parameters) -> new String(str((ObjectValue) parameters.get(0))));
		registerMapper(String.class, "()V", (host, parameters) -> new String());
		registerMapper(String.class, "([BIILjava/lang/String;)V", (host, parameters) -> new String(arrb(parameters.get(0)), i((IntValue) parameters.get(1)), i((IntValue) parameters.get(2)), str((ObjectValue) parameters.get(3))));
		registerMapper(String.class, "([BI)V", (host, parameters) -> new String(arrb(parameters.get(0)), i((IntValue) parameters.get(1))));
		registerMapper(String.class, "([BIII)V", (host, parameters) -> new String(arrb(parameters.get(0)), i((IntValue) parameters.get(1)), i((IntValue) parameters.get(2)), i((IntValue) parameters.get(3))));
		registerMapper(String.class, "([III)V", (host, parameters) -> new String(arri(parameters.get(0)), i((IntValue) parameters.get(1)), i((IntValue) parameters.get(2))));

		// java.lang.StringBuilder
		registerMapper(StringBuilder.class, "(Ljava/lang/CharSequence;)V", (host, parameters) -> new StringBuilder(str((ObjectValue) parameters.get(0))));
		registerMapper(StringBuilder.class, "(Ljava/lang/String;)V", (host, parameters) -> new StringBuilder(str((ObjectValue) parameters.get(0))));
		registerMapper(StringBuilder.class, "(I)V", (host, parameters) -> new StringBuilder(i((IntValue) parameters.get(0))));
		registerMapper(StringBuilder.class, "()V", (host, parameters) -> new StringBuilder());

		// java.lang.StringBuffer
		registerMapper(StringBuffer.class, "(Ljava/lang/CharSequence;)V", (host, parameters) -> new StringBuffer(str((ObjectValue) parameters.get(0))));
		registerMapper(StringBuffer.class, "(Ljava/lang/String;)V", (host, parameters) -> new StringBuffer(str((ObjectValue) parameters.get(0))));
		registerMapper(StringBuffer.class, "(I)V", (host, parameters) -> new StringBuffer(i((IntValue) parameters.get(0))));
		registerMapper(StringBuffer.class, "()V", (host, parameters) -> new StringBuffer());

		// java.lang.Boolean
		registerMapper(Boolean.class, "(Z)V", (host, parameters) -> new Boolean(z((IntValue) parameters.get(0))));
		registerMapper(Boolean.class, "(Ljava/lang/String;)V", (host, parameters) -> new Boolean(str((ObjectValue) parameters.get(0))));

		// java.lang.Byte
		registerMapper(Byte.class, "(B)V", (host, parameters) -> new Byte(b((IntValue) parameters.get(0))));
		registerMapper(Byte.class, "(Ljava/lang/String;)V", (host, parameters) -> new Byte(str((ObjectValue) parameters.get(0))));

		// java.lang.Character
		registerMapper(Character.class, "(C)V", (host, parameters) -> new Character(c((IntValue) parameters.get(0))));

		// java.lang.Short
		registerMapper(Short.class, "(S)V", (host, parameters) -> new Short(s((IntValue) parameters.get(0))));
		registerMapper(Short.class, "(Ljava/lang/String;)V", (host, parameters) -> new Short(str((ObjectValue) parameters.get(0))));

		// java.lang.Integer
		registerMapper(Integer.class, "(I)V", (host, parameters) -> new Integer(i((IntValue) parameters.get(0))));
		registerMapper(Integer.class, "(Ljava/lang/String;)V", (host, parameters) -> new Integer(str((ObjectValue) parameters.get(0))));

		// java.lang.Long
		registerMapper(Long.class, "(Ljava/lang/String;)V", (host, parameters) -> new Long(str((ObjectValue) parameters.get(0))));
		registerMapper(Long.class, "(J)V", (host, parameters) -> new Long(j((LongValue) parameters.get(0))));

		// java.lang.Float
		registerMapper(Float.class, "(Ljava/lang/String;)V", (host, parameters) -> new Float(str((ObjectValue) parameters.get(0))));
		registerMapper(Float.class, "(D)V", (host, parameters) -> new Float(d((DoubleValue) parameters.get(0))));
		registerMapper(Float.class, "(F)V", (host, parameters) -> new Float(f((FloatValue) parameters.get(0))));

		// java.lang.Double
		registerMapper(Double.class, "(D)V", (host, parameters) -> new Double(d((DoubleValue) parameters.get(0))));
		registerMapper(Double.class, "(Ljava/lang/String;)V", (host, parameters) -> new Double(str((ObjectValue) parameters.get(0))));

		// java.util.Random
		registerMapper(Random.class, "(J)V", (host, parameters) -> new Random(j((LongValue) parameters.get(0))));
		registerMapper(Random.class, "()V", (host, parameters) -> new Random(0));

		// java.lang.StackTraceElement
		registerMapper(StackTraceElement.class, "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;I)V", (host, parameters) -> new StackTraceElement(str((ObjectValue) parameters.get(0)), str((ObjectValue) parameters.get(1)), str((ObjectValue) parameters.get(2)), str((ObjectValue) parameters.get(3)), str((ObjectValue) parameters.get(4)), str((ObjectValue) parameters.get(5)), i((IntValue) parameters.get(6))));
		registerMapper(StackTraceElement.class, "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;I)V", (host, parameters) -> new StackTraceElement(str((ObjectValue) parameters.get(0)), str((ObjectValue) parameters.get(1)), str((ObjectValue) parameters.get(2)), i((IntValue) parameters.get(3))));

		// java.io.ByteArrayInputStream
		registerMapper(ByteArrayInputStream.class, "([B)V", (host, parameters) -> new ByteArrayInputStream(arrb(parameters.get(0))));
		registerMapper(ByteArrayInputStream.class, "([BII)V", (host, parameters) -> new ByteArrayInputStream(arrb(parameters.get(0)), i((IntValue) parameters.get(1)), i((IntValue) parameters.get(2))));

		// java.io.DataInputStream
		registerMapper(DataInputStream.class, "(Ljava/io/InputStream;)V", (host, parameters) -> new DataInputStream(requireRealInstance(parameters.get(0), InputStream.class)));

		// java.io.BufferedInputStream
		registerMapper(BufferedInputStream.class, "(Ljava/io/InputStream;)V", (host, parameters) -> new BufferedInputStream(requireRealInstance(parameters.get(0), InputStream.class)));
		registerMapper(BufferedInputStream.class, "(Ljava/io/InputStream;I)V", (host, parameters) -> new BufferedInputStream(requireRealInstance(parameters.get(0), InputStream.class), i((IntValue) parameters.get(1))));

		// java.io.ByteArrayOutputStream
		registerMapper(ByteArrayOutputStream.class, "()V", (host, parameters) -> new ByteArrayOutputStream());
		registerMapper(ByteArrayOutputStream.class, "(I)V", (host, parameters) -> new ByteArrayOutputStream(i((IntValue) parameters.get(0))));

		// java.util.zip.Inflater
		registerMapper(Inflater.class, "()V", (host, parameters) -> new Inflater());
		registerMapper(Inflater.class, "(Z)V", (host, parameters) -> new Inflater(z((IntValue) parameters.get(0))));

		// java.util.ArrayList
		registerMapper(ArrayList.class, "()V", (host, parameters) -> new ArrayList());
		registerMapper(ArrayList.class, "(I)V", (host, parameters) -> new ArrayList(i((IntValue) parameters.get(0))));

		// javax.crypto.spec
		registerMapper(SecretKeySpec.class, "([BLjava/lang/String;)V", (host, parameters) -> new SecretKeySpec(arrb(parameters.get(0)), str((ObjectValue) parameters.get(1))));
		registerMapper(SecretKeySpec.class, "([BIILjava/lang/String;)V", (host, parameters) -> new SecretKeySpec(arrb(parameters.get(0)), i((IntValue) parameters.get(1)), i((IntValue) parameters.get(2)), str((ObjectValue) parameters.get(3))));
		registerMapper(GCMParameterSpec.class, "(I[B)V", (host, parameters) -> new GCMParameterSpec(i((IntValue) parameters.get(0)), arrb(parameters.get(1))));
		registerMapper(GCMParameterSpec.class, "(I[BII)V", (host, parameters) -> new GCMParameterSpec(i((IntValue) parameters.get(0)), arrb(parameters.get(1)), i((IntValue) parameters.get(2)), i((IntValue) parameters.get(3))));
		registerMapper(IvParameterSpec.class, "([B)V", (host, parameters) -> new IvParameterSpec(arrb(parameters.get(0))));

		// javax.crypto.spec.PBEKeySpec
		registerMapper(PBEKeySpec.class, "([C)V", (host, parameters) -> new PBEKeySpec(arrc(parameters.get(0))));
		registerMapper(PBEKeySpec.class, "([C[BII)V", (host, parameters) -> new PBEKeySpec(arrc(parameters.get(0)), arrb(parameters.get(1)), i((IntValue) parameters.get(2)), i((IntValue) parameters.get(3))));
		registerMapper(PBEKeySpec.class, "([C[BI)V", (host, parameters) -> new PBEKeySpec(arrc(parameters.get(0)), arrb(parameters.get(1)), i((IntValue) parameters.get(2))));

		// javax.crypto streams
		registerMapper(CipherInputStream.class, "(Ljava/io/InputStream;Ljavax/crypto/Cipher;)V", (host, parameters) -> new CipherInputStream(requireRealInstance(parameters.get(0), InputStream.class), requireRealInstance(parameters.get(1), Cipher.class)));
		registerMapper(CipherOutputStream.class, "(Ljava/io/OutputStream;Ljavax/crypto/Cipher;)V", (host, parameters) -> new CipherOutputStream(requireRealInstance(parameters.get(0), OutputStream.class), requireRealInstance(parameters.get(1), Cipher.class)));
	}

	/**
	 * Registers the static constants whose values are safe and deterministic for evaluator use.
	 */
	private void registerStaticFieldValues() {
		staticFieldValues.put("java/nio/charset/StandardCharsets.UTF_8:Ljava/nio/charset/Charset;", () -> {
			InstancedObjectValue<Charset> value = new InstancedObjectValue<>(Type.getObjectType("java/nio/charset/Charset"));
			value.setRealInstance(StandardCharsets.UTF_8);
			return value;
		});
		staticFieldValues.put("java/nio/charset/StandardCharsets.US_ASCII:Ljava/nio/charset/Charset;", () -> {
			InstancedObjectValue<Charset> value = new InstancedObjectValue<>(Type.getObjectType("java/nio/charset/Charset"));
			value.setRealInstance(StandardCharsets.US_ASCII);
			return value;
		});
		staticFieldValues.put("java/nio/charset/StandardCharsets.ISO_8859_1:Ljava/nio/charset/Charset;", () -> {
			InstancedObjectValue<Charset> value = new InstancedObjectValue<>(Type.getObjectType("java/nio/charset/Charset"));
			value.setRealInstance(StandardCharsets.ISO_8859_1);
			return value;
		});
		staticFieldValues.put("java/nio/charset/StandardCharsets.UTF_16BE:Ljava/nio/charset/Charset;", () -> {
			InstancedObjectValue<Charset> value = new InstancedObjectValue<>(Type.getObjectType("java/nio/charset/Charset"));
			value.setRealInstance(StandardCharsets.UTF_16BE);
			return value;
		});
		staticFieldValues.put("java/nio/charset/StandardCharsets.UTF_16LE:Ljava/nio/charset/Charset;", () -> {
			InstancedObjectValue<Charset> value = new InstancedObjectValue<>(Type.getObjectType("java/nio/charset/Charset"));
			value.setRealInstance(StandardCharsets.UTF_16LE);
			return value;
		});
		staticFieldValues.put("java/nio/charset/StandardCharsets.UTF_16:Ljava/nio/charset/Charset;", () -> {
			InstancedObjectValue<Charset> value = new InstancedObjectValue<>(Type.getObjectType("java/nio/charset/Charset"));
			value.setRealInstance(StandardCharsets.UTF_16);
			return value;
		});
		staticFieldValues.put("java/nio/charset/StandardCharsets.UTF_32BE:Ljava/nio/charset/Charset;", () -> {
			InstancedObjectValue<Charset> value = new InstancedObjectValue<>(Type.getObjectType("java/nio/charset/Charset"));
			value.setRealInstance(StandardCharsets.UTF_32BE);
			return value;
		});
		staticFieldValues.put("java/nio/charset/StandardCharsets.UTF_32LE:Ljava/nio/charset/Charset;", () -> {
			InstancedObjectValue<Charset> value = new InstancedObjectValue<>(Type.getObjectType("java/nio/charset/Charset"));
			value.setRealInstance(StandardCharsets.UTF_32LE);
			return value;
		});
		staticFieldValues.put("java/nio/charset/StandardCharsets.UTF_32:Ljava/nio/charset/Charset;", () -> {
			InstancedObjectValue<Charset> value = new InstancedObjectValue<>(Type.getObjectType("java/nio/charset/Charset"));
			value.setRealInstance(StandardCharsets.UTF_32);
			return value;
		});
	}

	/**
	 * @see InstanceStaticMapperGenerator
	 */
	private void registerStaticMappers() {
		// java.util.Base64
		registerStaticMapper(Base64.class, "getEncoder()Ljava/util/Base64$Encoder;", (host, parameters) -> Base64.getEncoder());
		registerStaticMapper(Base64.class, "getUrlEncoder()Ljava/util/Base64$Encoder;", (host, parameters) -> Base64.getUrlEncoder());
		registerStaticMapper(Base64.class, "getMimeEncoder()Ljava/util/Base64$Encoder;", (host, parameters) -> Base64.getMimeEncoder());
		registerStaticMapper(Base64.class, "getMimeEncoder(I[B)Ljava/util/Base64$Encoder;", (host, parameters) -> Base64.getMimeEncoder(i((IntValue) parameters.get(0)), arrb(parameters.get(1))));
		registerStaticMapper(Base64.class, "getDecoder()Ljava/util/Base64$Decoder;", (host, parameters) -> Base64.getDecoder());
		registerStaticMapper(Base64.class, "getUrlDecoder()Ljava/util/Base64$Decoder;", (host, parameters) -> Base64.getUrlDecoder());
		registerStaticMapper(Base64.class, "getMimeDecoder()Ljava/util/Base64$Decoder;", (host, parameters) -> Base64.getMimeDecoder());

		// java.nio.ByteBuffer
		registerStaticMapper(ByteBuffer.class, "wrap([B)Ljava/nio/ByteBuffer;", (host, parameters) -> ByteBuffer.wrap(arrb(parameters.get(0))));
		registerStaticMapper(ByteBuffer.class, "wrap([BII)Ljava/nio/ByteBuffer;", (host, parameters) -> ByteBuffer.wrap(arrb(parameters.get(0)), i((IntValue) parameters.get(1)), i((IntValue) parameters.get(2))));
		registerStaticMapper(ByteBuffer.class, "allocate(I)Ljava/nio/ByteBuffer;", (host, parameters) -> ByteBuffer.allocate(i((IntValue) parameters.get(0))));
		registerStaticMapper(ByteBuffer.class, "allocateDirect(I)Ljava/nio/ByteBuffer;", (host, parameters) -> ByteBuffer.allocateDirect(i((IntValue) parameters.get(0))));

		// java.security.MessageDigest
		registerStaticMapper(MessageDigest.class, "getInstance(Ljava/lang/String;)Ljava/security/MessageDigest;", (host, parameters) -> MessageDigest.getInstance(str((ObjectValue) parameters.get(0))));

		// javax.crypto.Cipher
		registerStaticMapper(Cipher.class, "getInstance(Ljava/lang/String;)Ljavax/crypto/Cipher;", (host, parameters) -> Cipher.getInstance(str((ObjectValue) parameters.get(0))));

		// javax.crypto.Mac
		registerStaticMapper(Mac.class, "getInstance(Ljava/lang/String;)Ljavax/crypto/Mac;", (host, parameters) -> Mac.getInstance(str((ObjectValue) parameters.get(0))));

		// javax.crypto.KeyGenerator
		registerStaticMapper(KeyGenerator.class, "getInstance(Ljava/lang/String;)Ljavax/crypto/KeyGenerator;", (host, parameters) -> KeyGenerator.getInstance(str((ObjectValue) parameters.get(0))));

		// javax.crypto.SecretKeyFactory
		registerStaticMapper(SecretKeyFactory.class, "getInstance(Ljava/lang/String;)Ljavax/crypto/SecretKeyFactory;", (host, parameters) -> SecretKeyFactory.getInstance(str((ObjectValue) parameters.get(0))));

		// java.security.SecureRandom
		registerStaticMapper(SecureRandom.class, "getInstance(Ljava/lang/String;)Ljava/security/SecureRandom;", (host, parameters) -> SecureRandom.getInstance(str((ObjectValue) parameters.get(0))));
		registerStaticMapper(SecureRandom.class, "getInstanceStrong()Ljava/security/SecureRandom;", (host, parameters) -> SecureRandom.getInstanceStrong());
	}

	/**
	 * Register static methods that mutate evaluator state rather than mapping a host instance.
	 */
	private void registerStaticMethodHandlers() {
		registerStaticArrays();
		registerObjects();

		// java.io.DataInputStream
		registerStaticMethodHandler("java/io/DataInputStream", "readUTF", "(Ljava/io/DataInput;)Ljava/lang/String;", (frame, interpreter, instruction, args) -> str(DataInputStream.readUTF(requireRealInstance(args.getFirst(), DataInput.class))));

		// Its just one method. How complex can it be?
		//  [aware.gif]
		registerStaticMethodHandler("java/lang/System", "arraycopy", "(Ljava/lang/Object;ILjava/lang/Object;II)V", new MethodInvokeStaticHandler() {
			@Nullable
			@Override
			public ReValue invoke(@Nonnull ReFrame frame, @Nonnull ReInterpreter interpreter,
			                      @Nonnull MethodInsnNode instruction, @Nonnull List<ReValue> args) throws Throwable {
				// Resolve references first so known nulls retain the JVM's exception precedence.
				ReValue sourceValue = args.get(0);
				ReValue destinationValue = args.get(2);
				if (sourceValue instanceof ObjectValue sourceObject
						&& sourceObject.isNull()
						|| destinationValue instanceof ObjectValue destinationObject
						&& destinationObject.isNull())
					throw new NullPointerException();

				// Host-backed arrays already carry JVM-compatible storage, so let the JDK preserve aliasing and overlap rules.
				Object sourceHost = hostArray(sourceValue);
				Object destinationHost = hostArray(destinationValue);
				if (sourceHost != null || destinationHost != null) {
					if (sourceHost == null || destinationHost == null)
						throw new AnalyzerException(instruction, "System.arraycopy cannot mix host and symbolic arrays");
					int sourcePosition = requireIndex(args.get(1), instruction, "source position");
					int destinationPosition = requireIndex(args.get(3), instruction, "destination position");
					int length = requireIndex(args.get(4), instruction, "length");
					System.arraycopy(sourceHost, sourcePosition, destinationHost, destinationPosition, length);
					return null;
				}

				ArrayValue source = requireArray(sourceValue, instruction, "source");
				ArrayValue destination = requireArray(destinationValue, instruction, "destination");

				// Resolve concrete positions and lengths before checking the copy range.
				int sourcePosition = requireIndex(args.get(1), instruction, "source position");
				int destinationPosition = requireIndex(args.get(3), instruction, "destination position");
				int length = requireIndex(args.get(4), instruction, "length");
				int sourceLength = requireLength(source, instruction, "source");
				int destinationLength = requireLength(destination, instruction, "destination");

				// Primitive arrays require exact component types while reference elements are checked individually.
				// The JVM rejects mismatched array types before it considers the copy range.
				Type sourceComponentType = Types.undimension(source.type());
				Type destinationComponentType = Types.undimension(destination.type());
				boolean sourceReferenceArray = sourceComponentType.getSort() == Type.OBJECT || sourceComponentType.getSort() == Type.ARRAY;
				boolean destinationReferenceArray = destinationComponentType.getSort() == Type.OBJECT || destinationComponentType.getSort() == Type.ARRAY;
				if (sourceReferenceArray != destinationReferenceArray || !sourceReferenceArray && !sourceComponentType.equals(destinationComponentType))
					throw new ArrayStoreException();

				// Check for out-of-bounds copy ranges. The JVM checks for negative values first, then overflows.
				if (sourcePosition < 0
						|| destinationPosition < 0
						|| length < 0
						|| (long) sourcePosition + length > sourceLength
						|| (long) destinationPosition + length > destinationLength)
					throw new ArrayIndexOutOfBoundsException();

				// Snapshot the source before constructing the destination so overlaps have std::memmove semantics.
				List<ReValue> copiedValues = new ArrayList<>(length);
				for (int i = 0; i < length; i++) {
					ReValue value = source.getValue(sourcePosition + i);
					if (value == null)
						throw new AnalyzerException(instruction, "Unknown source value in System.arraycopy");
					if (destinationReferenceArray)
						validateReference(destinationComponentType, value, interpreter, instruction);
					copiedValues.add(value);
				}

				// Preserve every destination slot outside the copied range in one replacement value.
				List<ReValue> destinationValues = new ArrayList<>(destinationLength);
				for (int i = 0; i < destinationLength; i++) {
					ReValue value = i >= destinationPosition
							&& i < (long) destinationPosition + length
							? copiedValues.get(i - destinationPosition)
							: destination.getValue(i);
					if (value == null)
						throw new AnalyzerException(instruction, "Unknown destination value in System.arraycopy");
					destinationValues.add(value);
				}

				// Create a replacement array value with the new contents and replace the destination value in the frame.
				ArrayValue replacement = new ArrayValueImpl(destination.type(), destination.nullness(), destinationLength, destinationValues::get);
				frame.replaceValue(destination, replacement);
				return null;
			}

			@Nullable
			private static Object hostArray(@Nonnull ReValue value) {
				if (!(value instanceof InstancedObjectValue<?> instanced)
						|| instanced.type().getSort() != Type.ARRAY)
					return null;
				Object realInstance = instanced.getRealInstance();
				return realInstance != null && realInstance.getClass().isArray() ? realInstance : null;
			}

			@Nonnull
			private static ArrayValue requireArray(@Nonnull ReValue value, @Nonnull MethodInsnNode instruction,
			                                       @Nonnull String role) throws AnalyzerException {
				if (!(value instanceof ArrayValue array)) {
					if (value instanceof ObjectValue object && object.isNotNull())
						throw new ArrayStoreException();
					throw new AnalyzerException(instruction, "System.arraycopy " + role + " is not a known array");
				}
				if (!array.isNotNull())
					throw new AnalyzerException(instruction, "System.arraycopy " + role + " may be null");
				return array;
			}

			private static int requireLength(@Nonnull ArrayValue array, @Nonnull MethodInsnNode instruction,
			                                 @Nonnull String role) throws AnalyzerException {
				if (array.getFirstDimensionLength().isPresent())
					return array.getFirstDimensionLength().getAsInt();
				throw new AnalyzerException(instruction, "System.arraycopy " + role + " length is unknown");
			}

		});
	}

	/**
	 * Methods for {@link Arrays} that mutate the contents, and return {@code void}.
	 *
	 * @see BasicInvokeStaticLookup #arrays() for static methods that yield values.
	 */
	private void registerStaticArrays() {
		// fill(array, value) and fill(array, from, to, value) for every element type.
		for (String element : List.of("Z", "C", "B", "S", "I", "J", "F", "D", "Ljava/lang/Object;")) {
			String array = "[" + element;
			registerStaticMethodHandler("java/util/Arrays", "fill", "(" + array + element + ")V", (frame, interpreter, instruction, args) -> {
				fillArray(frame, interpreter, instruction, args.getFirst(), null, null, args.get(1));
				return null;
			});
			registerStaticMethodHandler("java/util/Arrays", "fill", "(" + array + "II" + element + ")V", (frame, interpreter, instruction, args) -> {
				fillArray(frame, interpreter, instruction, args.getFirst(), args.get(1), args.get(2), args.get(3));
				return null;
			});
		}

		// The parallel variants produce the same results as the sequential sorts, so they share the same handlers.
		for (String method : List.of("sort", "parallelSort")) {
			// The generic parallel sort erases its element type to 'Comparable', unlike the sequential one.
			String referenceElement = method.equals("sort") ? "Ljava/lang/Object;" : "Ljava/lang/Comparable;";
			for (String element : List.of("B", "C", "S", "I", "J", "F", "D", referenceElement)) {
				String array = "[" + element;
				registerStaticMethodHandler("java/util/Arrays", method, "(" + array + ")V", (frame, interpreter, instruction, args) -> {
					sortArray(frame, instruction, args.getFirst(), null, null, null);
					return null;
				});
				registerStaticMethodHandler("java/util/Arrays", method, "(" + array + "II)V", (frame, interpreter, instruction, args) -> {
					sortArray(frame, instruction, args.getFirst(), args.get(1), args.get(2), null);
					return null;
				});
			}
			registerStaticMethodHandler("java/util/Arrays", method, "([Ljava/lang/Object;Ljava/util/Comparator;)V", (frame, interpreter, instruction, args) -> {
				sortArray(frame, instruction, args.getFirst(), null, null, args.get(1));
				return null;
			});
			registerStaticMethodHandler("java/util/Arrays", method, "([Ljava/lang/Object;IILjava/util/Comparator;)V", (frame, interpreter, instruction, args) -> {
				sortArray(frame, instruction, args.getFirst(), args.get(1), args.get(2), args.get(3));
				return null;
			});
		}

		// TODO: Lambda-taking overloads are not supported yet.
	}

	/**
	 * Methods for {@link Objects}.
	 */
	private void registerObjects() {
		// We already have static method handling in BasicInvokeStaticLookup#objects() but some methods need special
		// handling like the requireNonNull family. The gist is for throwing behavior we cannot fully model that with
		// the lookups, so these handlers are registered to ensure the evaluator can throw exceptions when appropriate.
		registerStaticMethodHandler("java/util/Objects", "requireNonNull", "(Ljava/lang/Object;)Ljava/lang/Object;", (frame, interpreter, instruction, args) -> requireNonNull(instruction, args.getFirst(), null));
		registerStaticMethodHandler("java/util/Objects", "requireNonNull", "(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;",
				(frame, interpreter, instruction, args) -> {
					ReValue messageValue = args.get(1);
					String message = messageValue instanceof ObjectValue object ? str(object) : null;
					return requireNonNull(instruction, args.getFirst(), message);
				});

		registerStaticMethodHandler("java/util/Objects", "requireNonNullElse", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;",
				(frame, interpreter, instruction, args) -> {
					ReValue value = args.getFirst();
					ReValue fallback = args.get(1);
					if (!(value instanceof ObjectValue object) || !(fallback instanceof ObjectValue))
						throw new AnalyzerException(instruction, "Objects.requireNonNullElse received a non-object value");
					if (object.isNotNull())
						return value;
					if (object.isNull())
						return requireNonNull(instruction, fallback, null);
					throw new AnalyzerException(instruction, "Objects.requireNonNullElse received a possibly null value");
				});
		registerStaticMethodHandler("java/util/Objects", "requireNonNullElseGet", "(Ljava/lang/Object;Ljava/util/function/Supplier;)Ljava/lang/Object;",
				(frame, interpreter, instruction, args) -> {
					ReValue value = args.getFirst();
					if (!(value instanceof ObjectValue object))
						throw new AnalyzerException(instruction, "Objects.requireNonNullElseGet received a non-object value");
					if (object.isNotNull())
						return value;
					if (!object.isNull())
						throw new AnalyzerException(instruction, "Objects.requireNonNullElseGet received a possibly null value");
					if (!(args.get(1) instanceof InstancedObjectValue<?> supplierValue)
							|| !(supplierValue.getRealInstance() instanceof Supplier<?> supplier))
						throw new AnalyzerException(instruction, "Objects.requireNonNullElseGet requires a host-backed Supplier");
					return requireNonNull(instruction, fromHostObject(supplier.get()), null);
				});
	}

	/**
	 * Similar to {@link #registerCollectionMethodHandlers()} this is a collection of static mappers
	 * that are manually written to allow re-use across multiple collection types.
	 */
	@SuppressWarnings("all")
	private void registerCollectionStaticMappers() {
		// java.util.List
		registerStaticMapper(List.class, "of()Ljava/util/List;", (host, parameters) -> List.of());
		for (int count = 1; count <= 10; count++)
			registerStaticMapper(List.class, "of(" + "Ljava/lang/Object;".repeat(count) + ")Ljava/util/List;", (host, parameters) -> listOf(parameters));
		registerStaticMapper(List.class, "of([Ljava/lang/Object;)Ljava/util/List;", (host, parameters) -> List.of(toHostObjectArray(parameters.get(0))));
		registerStaticMapper(List.class, "copyOf(Ljava/util/Collection;)Ljava/util/List;", (host, parameters) -> List.copyOf((Collection<?>) toHostObject(parameters.get(0))));

		// java.util.Set
		registerStaticMapper(Set.class, "of()Ljava/util/Set;", (host, parameters) -> Set.of());
		for (int count = 1; count <= 10; count++)
			registerStaticMapper(Set.class, "of(" + "Ljava/lang/Object;".repeat(count) + ")Ljava/util/Set;", (host, parameters) -> setOf(parameters));
		registerStaticMapper(Set.class, "of([Ljava/lang/Object;)Ljava/util/Set;", (host, parameters) -> Set.of(toHostObjectArray(parameters.get(0))));
		registerStaticMapper(Set.class, "copyOf(Ljava/util/Collection;)Ljava/util/Set;", (host, parameters) -> Set.copyOf((Collection<?>) toHostObject(parameters.get(0))));

		// java.util.Map
		registerStaticMapper(Map.class, "of()Ljava/util/Map;", (host, parameters) -> Map.of());
		for (int count = 1; count <= 10; count++)
			registerStaticMapper(Map.class, "of(" + "Ljava/lang/Object;Ljava/lang/Object;".repeat(count) + ")Ljava/util/Map;", (host, parameters) -> mapOf(parameters));
		registerStaticMapper(Map.class, "entry(Ljava/lang/Object;Ljava/lang/Object;)Ljava/util/Map$Entry;", (host, parameters) -> Map.entry(toHostObject(parameters.get(0)), toHostObject(parameters.get(1))));
		registerStaticMapper(Map.class, "ofEntries([Ljava/util/Map$Entry;)Ljava/util/Map;", (host, parameters) -> mapOfEntries(toHostObjectArray(parameters.get(0))));
		registerStaticMapper(Map.class, "copyOf(Ljava/util/Map;)Ljava/util/Map;", (host, parameters) -> Map.copyOf((Map<?, ?>) toHostObject(parameters.get(0))));

		// java.util.Collections
		registerStaticMapper(Collections.class, "emptyList()Ljava/util/List;", (host, parameters) -> Collections.emptyList());
		registerStaticMapper(Collections.class, "emptySet()Ljava/util/Set;", (host, parameters) -> Collections.emptySet());
		registerStaticMapper(Collections.class, "emptyMap()Ljava/util/Map;", (host, parameters) -> Collections.emptyMap());
		registerStaticMapper(Collections.class, "emptySortedSet()Ljava/util/SortedSet;", (host, parameters) -> Collections.emptySortedSet());
		registerStaticMapper(Collections.class, "emptyNavigableSet()Ljava/util/NavigableSet;", (host, parameters) -> Collections.emptyNavigableSet());
		registerStaticMapper(Collections.class, "emptySortedMap()Ljava/util/SortedMap;", (host, parameters) -> Collections.emptySortedMap());
		registerStaticMapper(Collections.class, "emptyNavigableMap()Ljava/util/NavigableMap;", (host, parameters) -> Collections.emptyNavigableMap());
		registerStaticMapper(Collections.class, "singleton(Ljava/lang/Object;)Ljava/util/Set;", (host, parameters) -> Collections.singleton(toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "singletonList(Ljava/lang/Object;)Ljava/util/List;", (host, parameters) -> Collections.singletonList(toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "singletonMap(Ljava/lang/Object;Ljava/lang/Object;)Ljava/util/Map;", (host, parameters) -> Collections.singletonMap(toHostObject(parameters.get(0)), toHostObject(parameters.get(1))));
		registerStaticMapper(Collections.class, "nCopies(ILjava/lang/Object;)Ljava/util/List;", (host, parameters) -> Collections.nCopies(i((IntValue) parameters.get(0)), toHostObject(parameters.get(1))));
		registerStaticMapper(Collections.class, "unmodifiableCollection(Ljava/util/Collection;)Ljava/util/Collection;", (host, parameters) -> Collections.unmodifiableCollection((Collection<?>) toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "unmodifiableList(Ljava/util/List;)Ljava/util/List;", (host, parameters) -> Collections.unmodifiableList((List<?>) toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "unmodifiableSet(Ljava/util/Set;)Ljava/util/Set;", (host, parameters) -> Collections.unmodifiableSet((Set<?>) toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "unmodifiableSortedSet(Ljava/util/SortedSet;)Ljava/util/SortedSet;", (host, parameters) -> Collections.unmodifiableSortedSet((SortedSet<?>) toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "unmodifiableNavigableSet(Ljava/util/NavigableSet;)Ljava/util/NavigableSet;", (host, parameters) -> Collections.unmodifiableNavigableSet((NavigableSet<?>) toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "unmodifiableMap(Ljava/util/Map;)Ljava/util/Map;", (host, parameters) -> Collections.unmodifiableMap((Map<?, ?>) toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "unmodifiableSortedMap(Ljava/util/SortedMap;)Ljava/util/SortedMap;", (host, parameters) -> Collections.unmodifiableSortedMap((SortedMap<?, ?>) toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "unmodifiableNavigableMap(Ljava/util/NavigableMap;)Ljava/util/NavigableMap;", (host, parameters) -> Collections.unmodifiableNavigableMap((NavigableMap<?, ?>) toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "synchronizedCollection(Ljava/util/Collection;)Ljava/util/Collection;", (host, parameters) -> Collections.synchronizedCollection((Collection<?>) toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "synchronizedList(Ljava/util/List;)Ljava/util/List;", (host, parameters) -> Collections.synchronizedList((List<?>) toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "synchronizedSet(Ljava/util/Set;)Ljava/util/Set;", (host, parameters) -> Collections.synchronizedSet((Set<?>) toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "synchronizedSortedSet(Ljava/util/SortedSet;)Ljava/util/SortedSet;", (host, parameters) -> Collections.synchronizedSortedSet((SortedSet<?>) toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "synchronizedNavigableSet(Ljava/util/NavigableSet;)Ljava/util/NavigableSet;", (host, parameters) -> Collections.synchronizedNavigableSet((NavigableSet<?>) toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "synchronizedMap(Ljava/util/Map;)Ljava/util/Map;", (host, parameters) -> Collections.synchronizedMap((Map<?, ?>) toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "synchronizedSortedMap(Ljava/util/SortedMap;)Ljava/util/SortedMap;", (host, parameters) -> Collections.synchronizedSortedMap((SortedMap<?, ?>) toHostObject(parameters.get(0))));
		registerStaticMapper(Collections.class, "synchronizedNavigableMap(Ljava/util/NavigableMap;)Ljava/util/NavigableMap;", (host, parameters) -> Collections.synchronizedNavigableMap((NavigableMap<?, ?>) toHostObject(parameters.get(0))));
	}

	@SuppressWarnings("all")
	private static List<?> listOf(@Nonnull List<ReValue> parameters) {
		return switch (parameters.size()) {
			case 1 -> List.of((Object) toHostObject(parameters.get(0)));
			case 2 -> List.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)));
			case 3 ->
					List.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)));
			case 4 ->
					List.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)));
			case 5 ->
					List.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)));
			case 6 ->
					List.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)));
			case 7 ->
					List.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)), toHostObject(parameters.get(6)));
			case 8 ->
					List.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)), toHostObject(parameters.get(6)), toHostObject(parameters.get(7)));
			case 9 ->
					List.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)), toHostObject(parameters.get(6)), toHostObject(parameters.get(7)), toHostObject(parameters.get(8)));
			case 10 ->
					List.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)), toHostObject(parameters.get(6)), toHostObject(parameters.get(7)), toHostObject(parameters.get(8)), toHostObject(parameters.get(9)));
			default -> throw new IllegalArgumentException("Unsupported List.of arity: " + parameters.size());
		};
	}

	@SuppressWarnings("all")
	private static Set<?> setOf(@Nonnull List<ReValue> parameters) {
		return switch (parameters.size()) {
			case 1 -> Set.of((Object) toHostObject(parameters.get(0)));
			case 2 -> Set.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)));
			case 3 ->
					Set.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)));
			case 4 ->
					Set.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)));
			case 5 ->
					Set.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)));
			case 6 ->
					Set.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)));
			case 7 ->
					Set.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)), toHostObject(parameters.get(6)));
			case 8 ->
					Set.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)), toHostObject(parameters.get(6)), toHostObject(parameters.get(7)));
			case 9 ->
					Set.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)), toHostObject(parameters.get(6)), toHostObject(parameters.get(7)), toHostObject(parameters.get(8)));
			case 10 ->
					Set.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)), toHostObject(parameters.get(6)), toHostObject(parameters.get(7)), toHostObject(parameters.get(8)), toHostObject(parameters.get(9)));
			default -> throw new IllegalArgumentException("Unsupported Set.of arity: " + parameters.size());
		};
	}

	@SuppressWarnings("all")
	private static Map<?, ?> mapOf(@Nonnull List<ReValue> parameters) {
		return switch (parameters.size()) {
			case 2 -> Map.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)));
			case 4 ->
					Map.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)));
			case 6 ->
					Map.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)));
			case 8 ->
					Map.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)), toHostObject(parameters.get(6)), toHostObject(parameters.get(7)));
			case 10 ->
					Map.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)), toHostObject(parameters.get(6)), toHostObject(parameters.get(7)), toHostObject(parameters.get(8)), toHostObject(parameters.get(9)));
			case 12 ->
					Map.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)), toHostObject(parameters.get(6)), toHostObject(parameters.get(7)), toHostObject(parameters.get(8)), toHostObject(parameters.get(9)), toHostObject(parameters.get(10)), toHostObject(parameters.get(11)));
			case 14 ->
					Map.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)), toHostObject(parameters.get(6)), toHostObject(parameters.get(7)), toHostObject(parameters.get(8)), toHostObject(parameters.get(9)), toHostObject(parameters.get(10)), toHostObject(parameters.get(11)), toHostObject(parameters.get(12)), toHostObject(parameters.get(13)));
			case 16 ->
					Map.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)), toHostObject(parameters.get(6)), toHostObject(parameters.get(7)), toHostObject(parameters.get(8)), toHostObject(parameters.get(9)), toHostObject(parameters.get(10)), toHostObject(parameters.get(11)), toHostObject(parameters.get(12)), toHostObject(parameters.get(13)), toHostObject(parameters.get(14)), toHostObject(parameters.get(15)));
			case 18 ->
					Map.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)), toHostObject(parameters.get(6)), toHostObject(parameters.get(7)), toHostObject(parameters.get(8)), toHostObject(parameters.get(9)), toHostObject(parameters.get(10)), toHostObject(parameters.get(11)), toHostObject(parameters.get(12)), toHostObject(parameters.get(13)), toHostObject(parameters.get(14)), toHostObject(parameters.get(15)), toHostObject(parameters.get(16)), toHostObject(parameters.get(17)));
			case 20 ->
					Map.of(toHostObject(parameters.get(0)), toHostObject(parameters.get(1)), toHostObject(parameters.get(2)), toHostObject(parameters.get(3)), toHostObject(parameters.get(4)), toHostObject(parameters.get(5)), toHostObject(parameters.get(6)), toHostObject(parameters.get(7)), toHostObject(parameters.get(8)), toHostObject(parameters.get(9)), toHostObject(parameters.get(10)), toHostObject(parameters.get(11)), toHostObject(parameters.get(12)), toHostObject(parameters.get(13)), toHostObject(parameters.get(14)), toHostObject(parameters.get(15)), toHostObject(parameters.get(16)), toHostObject(parameters.get(17)), toHostObject(parameters.get(18)), toHostObject(parameters.get(19)));
			default -> throw new IllegalArgumentException("Unsupported Map.of arity: " + parameters.size());
		};
	}

	@SuppressWarnings("all")
	private static Map<?, ?> mapOfEntries(@Nonnull Object[] entries) {
		Map.Entry<?, ?>[] mapEntries = new Map.Entry<?, ?>[entries.length];
		for (int i = 0; i < entries.length; i++)
			mapEntries[i] = (Map.Entry<?, ?>) entries[i];
		return Map.ofEntries(mapEntries);
	}

	/**
	 * Fills a range of an array.
	 * @see #registerStaticArrays()
	 */
	private static void fillArray(@Nonnull ReFrame frame,
	                              @Nonnull ReInterpreter interpreter,
	                              @Nonnull MethodInsnNode instruction,
	                              @Nonnull ReValue arrayValue,
	                              @Nullable ReValue fromValue,
	                              @Nullable ReValue toValue,
	                              @Nonnull ReValue value) throws AnalyzerException {
		if (isReferenceArrayCall(instruction))
			fillReferenceArray(frame, interpreter, instruction, arrayValue, fromValue, toValue, value);
		else
			fillPrimitiveArray(frame, instruction, arrayValue, fromValue, toValue, value);
	}

	/**
	 * Fills a range of a primitive array.
	 */
	private static void fillPrimitiveArray(@Nonnull ReFrame frame,
	                                       @Nonnull MethodInsnNode instruction,
	                                       @Nonnull ReValue arrayValue,
	                                       @Nullable ReValue fromValue,
	                                       @Nullable ReValue toValue,
	                                       @Nonnull ReValue value) throws AnalyzerException {
		Object host = requireHostPrimitiveArray(instruction, arrayValue);
		int length = Array.getLength(host);
		int from = fromValue == null ? 0 : requireIndex(fromValue, instruction, "Arrays.fill from index");
		int to = toValue == null ? length : requireIndex(toValue, instruction, "Arrays.fill to index");
		if (!value.hasKnownValue())
			throw new AnalyzerException(instruction, "Arrays.fill value is unknown");
		fillHostArray(host, from, to, value);
		replaceHostArray(frame, arrayValue, host);
	}

	/**
	 * Fills a range of a reference array.
	 */
	private static void fillReferenceArray(@Nonnull ReFrame frame,
	                                       @Nonnull ReInterpreter interpreter,
	                                       @Nonnull MethodInsnNode instruction,
	                                       @Nonnull ReValue arrayValue,
	                                       @Nullable ReValue fromValue,
	                                       @Nullable ReValue toValue,
	                                       @Nonnull ReValue value) throws AnalyzerException {
		// Host-backed arrays are updated in place, and the JDK performs the store check.
		if (hostReferenceArray(arrayValue) instanceof Object[] hostObjects) {
			int from = fromValue == null ? 0 : requireIndex(fromValue, instruction, "Arrays.fill from index");
			int to = toValue == null ? hostObjects.length : requireIndex(toValue, instruction, "Arrays.fill to index");
			checkRange(hostObjects.length, from, to);
			if (from < to) {
				if (!(value instanceof ObjectValue object) || !object.isNull() && !object.hasKnownValue())
					throw new AnalyzerException(instruction, "Array store of an unknown reference value");
				Arrays.fill(hostObjects, from, to, toHostObject(value));
			}
			return;
		}

		ArrayValue array = requireKnownArray(instruction, arrayValue);
		int length = array.getFirstDimensionLength().getAsInt();
		int from = fromValue == null ? 0 : requireIndex(fromValue, instruction, "Arrays.fill from index");
		int to = toValue == null ? length : requireIndex(toValue, instruction, "Arrays.fill to index");
		checkRange(length, from, to);

		// Only a non-empty range performs stores, and only a store can fail the array store check.
		if (from < to) {
			validateReference(Types.undimension(array.type()), value, interpreter, instruction);
			replaceElements(frame, array, from, to, index -> value);
		}
	}

	/**
	 * Sorts a range of an array. Null bounds select the whole array.
	 */
	private static void sortArray(@Nonnull ReFrame frame,
	                              @Nonnull MethodInsnNode instruction,
	                              @Nonnull ReValue arrayValue,
	                              @Nullable ReValue fromValue,
	                              @Nullable ReValue toValue,
	                              @Nullable ReValue comparator) throws AnalyzerException {
		if (isReferenceArrayCall(instruction))
			sortReferenceArray(frame, instruction, arrayValue, fromValue, toValue, comparator);
		else
			sortPrimitiveArray(frame, instruction, arrayValue, fromValue, toValue);
	}

	/**
	 * Sorts a range of a primitive array with the JDK method, run on a host array that is then written back.
	 */
	private static void sortPrimitiveArray(@Nonnull ReFrame frame,
	                                       @Nonnull MethodInsnNode instruction,
	                                       @Nonnull ReValue arrayValue,
	                                       @Nullable ReValue fromValue,
	                                       @Nullable ReValue toValue) throws AnalyzerException {
		Object host = requireHostPrimitiveArray(instruction, arrayValue);
		int length = Array.getLength(host);
		int from = fromValue == null ? 0 : requireIndex(fromValue, instruction, "Arrays.sort from index");
		int to = toValue == null ? length : requireIndex(toValue, instruction, "Arrays.sort to index");
		sortHostArray(host, from, to);
		replaceHostArray(frame, arrayValue, host);
	}

	/**
	 * Sorts a range of a reference array by natural ordering, which is also what a null comparator selects.
	 */
	private static void sortReferenceArray(@Nonnull ReFrame frame,
	                                       @Nonnull MethodInsnNode instruction,
	                                       @Nonnull ReValue arrayValue,
	                                       @Nullable ReValue fromValue,
	                                       @Nullable ReValue toValue,
	                                       @Nullable ReValue comparator) throws AnalyzerException {
		// A null comparator selects natural ordering.
		if (comparator != null && !(comparator instanceof ObjectValue object && object.isNull()))
			throw new AnalyzerException(instruction, "Arrays.sort with a non-null Comparator is not modeled");

		// Host-backed arrays are sorted in place.
		if (hostReferenceArray(arrayValue) instanceof Object[] hostObjects) {
			int from = fromValue == null ? 0 : requireIndex(fromValue, instruction, "Arrays.sort from index");
			int to = toValue == null ? hostObjects.length : requireIndex(toValue, instruction, "Arrays.sort to index");
			checkRange(hostObjects.length, from, to);
			Arrays.sort(hostObjects, from, to);
			return;
		}

		ArrayValue array = requireKnownArray(instruction, arrayValue);
		int length = array.getFirstDimensionLength().getAsInt();
		int from = fromValue == null ? 0 : requireIndex(fromValue, instruction, "Arrays.sort from index");
		int to = toValue == null ? length : requireIndex(toValue, instruction, "Arrays.sort to index");
		checkRange(length, from, to);

		// Sorting fewer than two elements makes no comparisons, so the JDK never reads their contents.
		int count = to - from;
		if (count < 2)
			return;

		ReValue[] values = new ReValue[count];
		Object[] keys = new Object[count];
		for (int k = 0; k < count; k++) {
			values[k] = array.getValue(from + k);
			keys[k] = requireComparableKey(instruction, values[k]);
		}

		// Sort the original positions, so the array receives the original references in their new order.
		Integer[] order = new Integer[count];
		for (int k = 0; k < count; k++)
			order[k] = k;
		try {
			Arrays.sort(order, (left, right) -> compareKeys(keys[left], keys[right]));
		} finally {
			// The JDK sorts in place, so a comparison that throws leaves the range partly reordered. Keep that state.
			replaceElements(frame, array, from, to, index -> values[order[index - from]]);
		}
	}

	/**
	 * @return The host array backing the value, or {@code null} when it is not host-backed.
	 */
	@Nullable
	private static Object hostReferenceArray(@Nonnull ReValue value) {
		if (value instanceof InstancedObjectValue<?> instanced && instanced.getRealInstance() instanceof Object[] array)
			return array;
		return null;
	}

	/**
	 * @return {@code true} when the invoked {@link Arrays} overload takes a reference array.
	 */
	private static boolean isReferenceArrayCall(@Nonnull MethodInsnNode instruction) {
		return Type.getArgumentTypes(instruction.desc)[0].getElementType().getSort() == Type.OBJECT;
	}

	/**
	 * @return The array, which is known to be non-null and to have a known length.
	 *
	 * @throws NullPointerException
	 * 		When the array is known to be {@code null}.
	 * @throws AnalyzerException
	 * 		When the array is not known well enough to model.
	 */
	@Nonnull
	private static ArrayValue requireKnownArray(@Nonnull MethodInsnNode instruction, @Nonnull ReValue value) throws AnalyzerException {
		// The JDK reads the array length first, so a known null array throws before any other operand is considered.
		if (value instanceof ObjectValue object && object.isNull())
			throw new NullPointerException();
		if (value instanceof ArrayValue array && array.isNotNull() && array.getFirstDimensionLength().isPresent())
			return array;
		throw new AnalyzerException(instruction, "Arrays operand is not a known array");
	}

	/**
	 * @return The host primitive array. Known evaluator arrays are copied, and host-backed arrays are used in place.
	 *
	 * @throws NullPointerException
	 * 		When the array is known to be {@code null}.
	 * @throws AnalyzerException
	 * 		When the array is not known well enough to model.
	 */
	@Nonnull
	private static Object requireHostPrimitiveArray(@Nonnull MethodInsnNode instruction, @Nonnull ReValue value) throws AnalyzerException {
		if (value instanceof ObjectValue object && object.isNull())
			throw new NullPointerException();

		boolean knownArray = value instanceof ArrayValue array && array.hasKnownValue();
		boolean hostArray = value instanceof InstancedObjectValue<?> instanced && instanced.getRealInstance() != null;
		if (!knownArray && !hostArray)
			throw new AnalyzerException(instruction, "Arrays operand is not a known primitive array");

		return switch (Type.getArgumentTypes(instruction.desc)[0].getElementType().getSort()) {
			case Type.BOOLEAN -> arrz(value);
			case Type.BYTE -> arrb(value);
			case Type.CHAR -> arrc(value);
			case Type.SHORT -> arrs(value);
			case Type.INT -> arri(value);
			case Type.LONG -> arrj(value);
			case Type.FLOAT -> arrf(value);
			case Type.DOUBLE -> arrd(value);
			default -> throw new AnalyzerException(instruction, "Expected a primitive array invocation");
		};
	}

	private static int requireIndex(@Nonnull ReValue value, @Nonnull MethodInsnNode instruction, @Nonnull String role) throws AnalyzerException {
		if (value instanceof IntValue intValue && intValue.value().isPresent())
			return intValue.value().getAsInt();
		throw new AnalyzerException(instruction, role + " is unknown");
	}

	private static void checkRange(int length, int from, int to) {
		if (from > to)
			throw new IllegalArgumentException("fromIndex(" + from + ") > toIndex(" + to + ")");
		if (from < 0)
			throw new ArrayIndexOutOfBoundsException(from);
		if (to > length)
			throw new ArrayIndexOutOfBoundsException(to);
	}

	/**
	 * Replaces the slots in {@code [from, to)} of an evaluator array, keeping every other slot.
	 *
	 * @param element
	 * 		Maps an index inside the range to its new value.
	 */
	private static void replaceElements(@Nonnull ReFrame frame, @Nonnull ArrayValue array, int from, int to,
	                                    @Nonnull IntFunction<ReValue> element) {
		int length = array.getFirstDimensionLength().getAsInt();
		frame.replaceValue(array, new ArrayValueImpl(array.type(), array.nullness(), length,
				index -> index >= from && index < to ? element.apply(index) : array.getValue(index)));
	}

	/**
	 * Writes a host primitive array back into the frame.
	 */
	private static void replaceHostArray(@Nonnull ReFrame frame, @Nonnull ReValue original, @Nonnull Object host) {
		if (original instanceof ArrayValue)
			frame.replaceValue(original, primitiveArrayValue(host));
	}

	@Nonnull
	private static ArrayValue primitiveArrayValue(@Nonnull Object host) {
		return switch (host) {
			case boolean[] array -> arrz(array);
			case byte[] array -> arrb(array);
			case char[] array -> arrc(array);
			case short[] array -> arrs(array);
			case int[] array -> arri(array);
			case long[] array -> arrj(array);
			case float[] array -> arrf(array);
			case double[] array -> arrd(array);
			default -> throw new IllegalStateException("Not a primitive array: " + host.getClass());
		};
	}

	private static void fillHostArray(@Nonnull Object host, int from, int to, @Nonnull ReValue value) {
		switch (host) {
			case boolean[] array -> Arrays.fill(array, from, to, z((IntValue) value));
			case byte[] array -> Arrays.fill(array, from, to, b((IntValue) value));
			case char[] array -> Arrays.fill(array, from, to, c((IntValue) value));
			case short[] array -> Arrays.fill(array, from, to, s((IntValue) value));
			case int[] array -> Arrays.fill(array, from, to, i((IntValue) value));
			case long[] array -> Arrays.fill(array, from, to, j((LongValue) value));
			case float[] array -> Arrays.fill(array, from, to, f((FloatValue) value));
			case double[] array -> Arrays.fill(array, from, to, d((DoubleValue) value));
			default -> throw new IllegalStateException("Not a primitive array: " + host.getClass());
		}
	}

	private static void sortHostArray(@Nonnull Object host, int from, int to) {
		switch (host) {
			case byte[] array -> Arrays.sort(array, from, to);
			case char[] array -> Arrays.sort(array, from, to);
			case short[] array -> Arrays.sort(array, from, to);
			case int[] array -> Arrays.sort(array, from, to);
			case long[] array -> Arrays.sort(array, from, to);
			case float[] array -> Arrays.sort(array, from, to);
			case double[] array -> Arrays.sort(array, from, to);
			default -> throw new IllegalStateException("Not a sortable primitive array: " + host.getClass());
		}
	}

	/**
	 * @return Host object used for natural ordering, or {@code null} for a known null element.
	 *
	 * @throws AnalyzerException
	 * 		When the element has no known host value to compare.
	 */
	@Nullable
	private static Object requireComparableKey(@Nonnull MethodInsnNode instruction, @Nonnull ReValue value) throws AnalyzerException {
		if (value instanceof ObjectValue object) {
			if (object.isNull())
				return null;
			if (object.hasKnownValue() && (object instanceof StringValue || object instanceof ObjectValueBoxImpl<?> || object instanceof InstancedObjectValue<?>))
				return obj(object);
		}
		throw new AnalyzerException(instruction, "Arrays.sort element has no known host value to compare");
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static int compareKeys(@Nullable Object left, @Nullable Object right) {
		return ((Comparable) left).compareTo(right);
	}

	/**
	 * Checks that a reference may be stored in an array with the given component type, as the JVM does for array stores.
	 *
	 * @throws AnalyzerException
	 * 		When the reference is not known well enough to decide.
	 * @throws ArrayStoreException
	 * 		When the reference is not assignable to the component type.
	 */
	private static void validateReference(@Nonnull Type componentType, @Nonnull ReValue value,
	                                      @Nonnull ReInterpreter interpreter, @Nonnull MethodInsnNode instruction) throws AnalyzerException {
		if (!(value instanceof ObjectValue object))
			throw new AnalyzerException(instruction, "Array store of an unknown reference value");
		if (object.isNull())
			return;
		if (!object.isNotNull())
			throw new AnalyzerException(instruction, "Array store of a possibly null reference value");
		if (!interpreter.isAssignableFrom(componentType, object.type()))
			throw new ArrayStoreException();
	}

	/**
	 * Finds a deterministic model for a static field access.
	 *
	 * @param field
	 * 		Field instruction to find a value for.
	 *
	 * @return Fresh modeled value, or {@code null} when the field is unsupported.
	 */
	@Nullable
	public ReValue getStaticFieldValue(@Nonnull FieldInsnNode field) {
		Supplier<ReValue> supplier = staticFieldValues.get(field.owner + '.' + field.name + ':' + field.desc);
		return supplier == null ? null : supplier.get();
	}

	/**
	 * @param min
	 * 		Method instruction to find a handler for.
	 *
	 * @return Handler for the method instruction, if supported.
	 */
	@Nullable
	public MethodInvokeHandler<?> getMethodHandler(@Nonnull MethodInsnNode min) {
		return methodHandlers.get(min.owner + '.' + min.name + min.desc);
	}

	/**
	 * Finds a frame-aware handler for a static method invocation.
	 *
	 * @param method
	 * 		Method instruction to find a handler for.
	 *
	 * @return Handler for the method instruction, or {@code null} if no handler is registered.
	 */
	@Nullable
	public MethodInvokeStaticHandler getStaticMethodHandler(@Nonnull MethodInsnNode method) {
		return staticMethodHandlers.get(method.owner + '.' + method.name + method.desc);
	}

	/**
	 * @param min
	 * 		Method instruction to find a mapper for.
	 *
	 * @return Mapper for the method instruction, if supported.
	 */
	@Nullable
	public InstanceMapper getMapper(@Nonnull MethodInsnNode min) {
		InstanceMapper mapper = mappers.get(min.owner + '.' + min.name + min.desc);
		return mapper != null ? mapper : mappers.get(min.owner + '.' + min.desc);
	}

	/**
	 * @param type
	 * 		Type to check for support.
	 *
	 * @return {@code true} if the type is supported, {@code false} otherwise.
	 */
	public boolean isSupportedType(@Nonnull String type) {
		return supportedTypes.contains(type);
	}

	/**
	 * Register a static mapper without making the owner allocatable through {@code NEW}.
	 *
	 * @param owner
	 * 		Owner of the static factory method.
	 * @param desc
	 * 		Factory method name and descriptor.
	 * @param mapper
	 * 		Mapper for the static factory method.
	 */
	private void registerStaticMapper(@Nonnull Class<?> owner, @Nonnull String desc, @Nonnull InstanceMapper mapper) {
		String internalName = owner.getName().replace('.', '/');
		mappers.put(internalName + '.' + desc, mapper);
	}

	/**
	 * @param owner
	 * 		Internal name of the method owner.
	 * @param name
	 * 		Method name.
	 * @param desc
	 * 		Method descriptor.
	 * @param handler
	 * 		Handler to register.
	 */
	private void registerStaticMethodHandler(@Nonnull String owner, @Nonnull String name, @Nonnull String desc,
	                                         @Nonnull MethodInvokeStaticHandler handler) {
		staticMethodHandlers.put(owner + '.' + name + desc, handler);
	}

	/**
	 * @param owner
	 * 		Owner of the method.
	 * @param name
	 * 		Method name.
	 * @param desc
	 * 		Method descriptor.
	 * @param handler
	 * 		Handler to register.
	 */
	private void registerMethodHandler(@Nonnull String owner, @Nonnull String name, @Nonnull String desc, @Nonnull MethodInvokeHandler<?> handler) {
		methodHandlers.put(owner + '.' + name + desc, handler);
	}

	/**
	 * @param type
	 * 		Class to register as allocatable.
	 * @param desc
	 * 		Constructor descriptor to register.
	 * @param mapper
	 * 		Mapper to register for the constructor.
	 */
	private void registerMapper(@Nonnull Class<?> type, @Nonnull String desc, @Nonnull InstanceMapper mapper) {
		String internalName = type.getName().replace('.', '/');
		supportedTypes.add(internalName);
		mappers.put(internalName + '.' + desc, mapper);
	}

	/**
	 * Convert an evaluator object into the host object expected by a collection API.
	 *
	 * @param value
	 * 		Evaluator object to unwrap.
	 *
	 * @return Host-backed object, primitive, or {@code null}.
	 *
	 * @throws IllegalArgumentException
	 * 		When the value is unknown or evaluator-only.
	 */
	private static Object toHostObject(@Nonnull ReValue value) {
		if (value instanceof InstancedObjectValue<?> instanced) {
			Object realInstance = instanced.getRealInstance();
			if (realInstance != null)
				return realInstance;
		}
		if (value instanceof ObjectValue objectValue)
			return obj(objectValue);
		throw new IllegalArgumentException("Unsupported evaluator object: " + value);
	}

	/**
	 * Convert an evaluator object array into host objects.
	 *
	 * @param value
	 * 		Evaluator array to unwrap.
	 *
	 * @return Host array containing the converted elements.
	 *
	 * @throws IllegalArgumentException
	 * 		When the value is not a known object array.
	 */
	@Nullable
	private static Object[] toHostObjectArray(@Nonnull ReValue value) {
		// Host arrays are already in the representation required by collection APIs.
		if (value instanceof InstancedObjectValue<?> instanced && instanced.getRealInstance() instanceof Object[] objects)
			return objects;
		if (!(value instanceof ArrayValue array))
			throw new IllegalArgumentException("Expected evaluator object array: " + value);
		if (array.isNull())
			return null;
		if (array.getFirstDimensionLength().isEmpty() || !array.hasKnownValue())
			throw new IllegalArgumentException("Unknown evaluator object array: " + value);
		int length = array.getFirstDimensionLength().getAsInt();
		Object[] objects = new Object[length];
		for (int i = 0; i < length; i++)
			objects[i] = toHostObject(array.getValue(i));
		return objects;
	}

	/**
	 * Convert a host result back into the evaluator representation while retaining host identity.
	 *
	 * @param value
	 * 		Host result, possibly {@code null}.
	 *
	 * @return Evaluator representation, using the evaluator null value for a {@code null} host result.
	 */
	@Nonnull
	private static ReValue fromHostObject(@Nullable Object value) {
		if (value == null)
			return ObjectValue.VAL_OBJECT_NULL;
		if (value.getClass().isArray())
			return new InstancedObjectValue<>(value).unmap();
		if (value instanceof CharSequence || value instanceof Number || value instanceof Character)
			return obj(value);
		if (value instanceof Boolean bool)
			return new software.coley.recaf.util.analysis.value.impl.BoxedBooleanValueImpl(bool);
		return new InstancedObjectValue<>(value);
	}

	/**
	 * Require a host-backed evaluator value of the requested type.
	 * <p>
	 * A known {@code null} is returned as {@code null}, so the host call reproduces the JDK's own null handling.
	 *
	 * @param value
	 * 		Evaluator value to unwrap.
	 * @param type
	 * 		Required host type.
	 * @param <T>
	 * 		Required host type.
	 *
	 * @return The host instance, or {@code null} for a known {@code null} value.
	 *
	 * @throws AnalyzerException
	 * 		When the value is evaluator-only, unknown, or backed by another type, so the host call cannot be modeled.
	 */
	@Nullable
	private static <T> T requireRealInstance(@Nonnull ReValue value, @Nonnull Class<T> type) throws AnalyzerException {
		if (value instanceof ObjectValue object && object.isNull())
			return null;
		if (value instanceof InstancedObjectValue<?> instanced) {
			Object realInstance = instanced.getRealInstance();
			if (type.isInstance(realInstance))
				return type.cast(realInstance);
		}
		throw new AnalyzerException(null, "Expected host-backed " + type.getName());
	}

	/**
	 * Require a non-null evaluator value.
	 *
	 * @param instruction
	 * 		Method instruction that is performing the null check.
	 * @param value
	 * 		Evaluator value to check.
	 * @param message
	 * 		Optional message for the {@link NullPointerException} if thrown.
	 *
	 * @return The non-null evaluator value.
	 *
	 * @throws AnalyzerException
	 * 		If the value is not an object, or is possibly null.
	 * @throws NullPointerException
	 * 		If the value is known to be null.
	 */
	@Nonnull
	private static ReValue requireNonNull(@Nonnull MethodInsnNode instruction, @Nonnull ReValue value,
	                                      @Nullable String message) throws AnalyzerException {
		if (!(value instanceof ObjectValue object))
			throw new AnalyzerException(instruction, "Objects.requireNonNull received a non-object value");

		// Actual cases to test.
		if (object.isNull())
			throw new NullPointerException(message);
		if (object.isNotNull())
			return value;

		// If it's neither Null or NotNull then its unknown, and we don't know what to do.
		throw new AnalyzerException(instruction, "Objects.requireNonNull received a unknown nullability value");
	}

	/**
	 * Replace the known portion of an evaluator byte array with host-written bytes.
	 *
	 * @param frame
	 * 		Active evaluator frame.
	 * @param original
	 * 		Original evaluator array.
	 * @param hostContents
	 * 		Host array containing the updated bytes.
	 * @param offset
	 * 		First destination index to copy.
	 * @param length
	 * 		Maximum number of bytes to copy.
	 */
	private static void replaceByteArrayContents(@Nonnull ReFrame frame, @Nonnull ReValue original,
	                                             @Nonnull byte[] hostContents, int offset, int length) {
		replaceArrayContents(frame, original, hostContents.length, offset, length, index -> i(hostContents[index]));
	}

	/**
	 * Replace the known portion of an evaluator char array with host-written chars.
	 *
	 * @param frame
	 * 		Active evaluator frame.
	 * @param original
	 * 		Original evaluator array.
	 * @param hostContents
	 * 		Host array containing the updated chars.
	 * @param offset
	 * 		First destination index to copy.
	 * @param length
	 * 		Maximum number of chars to copy.
	 */
	private static void replaceCharArrayContents(@Nonnull ReFrame frame, @Nonnull ReValue original,
	                                             @Nonnull char[] hostContents, int offset, int length) {
		replaceArrayContents(frame, original, hostContents.length, offset, length, index -> c(hostContents[index]));
	}

	/**
	 * Copies a collection into an evaluator array, updating the array when it is large enough to hold the contents.
	 *
	 * @param frame
	 * 		Active evaluator frame.
	 * @param receiver
	 * 		Collection to copy.
	 * @param destinationValue
	 * 		Evaluator array to copy into.
	 *
	 * @return The destination array if the contents fit, otherwise a new array holding them.
	 */
	@Nonnull
	private static ReValue toArrayInto(@Nonnull ReFrame frame, @Nonnull Collection<?> receiver, @Nonnull ReValue destinationValue) {
		Object[] destination = toHostObjectArray(destinationValue);
		Object[] result = receiver.toArray(destination);
		if (result == destination)
			replaceArrayContents(frame, destinationValue, destination.length, 0, destination.length, index -> fromHostObject(destination[index]));
		return fromHostObject(result);
	}

	private static void replaceArrayContents(@Nonnull ReFrame frame, @Nonnull ReValue original, int hostLength,
	                                         int offset, int length, @Nonnull IntFunction<ReValue> hostElement) {
		// Host-backed arrays already contain the values written by the host call.
		if (!(original instanceof ArrayValue array))
			return;

		// Skip if there is nothing to copy, or if the original array is malformed.
		if (length <= 0)
			return;
		int originalLength = array.getFirstDimensionLength().orElse(-1);
		if (originalLength < 0)
			return;

		// Clamp the copied range so malformed host results cannot escape the modeled array.
		int start = Math.max(0, offset);
		int end = (int) Math.min(Math.min((long) originalLength, hostLength), (long) start + length);
		if (start >= end)
			return;

		ArrayValue replacement = new ArrayValueImpl(array.type(), array.nullness(), originalLength,
				index -> index >= start && index < end ? hostElement.apply(index) : array.getValue(index));
		frame.replaceValue(original, replacement);
	}

	/**
	 * Runs a read into an evaluator byte array, then copies the bytes the read filled back into that array.
	 * The copy also runs when the read throws, because the host has already written those bytes.
	 *
	 * @param frame
	 * 		Active evaluator frame.
	 * @param destinationValue
	 * 		Evaluator array the read fills.
	 * @param offset
	 * 		First index of the array that the read fills.
	 * @param read
	 * 		Host read into the array. Returns the number of bytes it filled.
	 *
	 * @return Number of bytes the host read filled.
	 *
	 * @throws Throwable
	 * 		When the host read throws.
	 */
	private static int readIntoByteArray(@Nonnull ReFrame frame, @Nonnull ReValue destinationValue, int offset,
	                                     @Nonnull ByteArrayRead read) throws Throwable {
		byte[] destination = arrb(destinationValue);
		int count;
		try {
			count = read.read(destination);
		} catch (Throwable t) {
			if (destination != null)
				replaceByteArrayContents(frame, destinationValue, destination, 0, destination.length);
			throw t;
		}
		replaceByteArrayContents(frame, destinationValue, destination, offset, count);
		return count;
	}

	/**
	 * Host read into a byte array.
	 */
	@FunctionalInterface
	private interface ByteArrayRead {
		int read(@Nonnull byte[] destination) throws Throwable;
	}
}
