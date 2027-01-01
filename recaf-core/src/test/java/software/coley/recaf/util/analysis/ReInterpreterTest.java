package software.coley.recaf.util.analysis;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import me.darknet.assembler.backend.jvm.util.JvmOpcodes;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mockito;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.ConstantDynamic;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import software.coley.recaf.services.inheritance.InheritanceGraph;
import software.coley.recaf.test.TestClassUtils;
import software.coley.recaf.util.analysis.eval.InstancedObjectValue;
import software.coley.recaf.util.analysis.lookup.GetFieldLookup;
import software.coley.recaf.util.analysis.lookup.GetStaticLookup;
import software.coley.recaf.util.analysis.lookup.InvokeStaticLookup;
import software.coley.recaf.util.analysis.lookup.InvokeVirtualLookup;
import software.coley.recaf.util.analysis.value.ArrayValue;
import software.coley.recaf.util.analysis.value.DoubleValue;
import software.coley.recaf.util.analysis.value.FloatValue;
import software.coley.recaf.util.analysis.value.IntValue;
import software.coley.recaf.util.analysis.value.LongValue;
import software.coley.recaf.util.analysis.value.ObjectValue;
import software.coley.recaf.util.analysis.value.ReValue;
import software.coley.recaf.util.analysis.value.StringValue;
import software.coley.recaf.util.analysis.value.UninitializedValue;
import software.coley.recaf.util.analysis.value.Values;
import software.coley.recaf.workspace.model.bundle.BasicJvmClassBundle;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests for {@link ReInterpreter}.
 */
class ReInterpreterTest {
	// Pools of sample values for each type, including the edges where arithmetic is most likely to differ.
	private static final List<Object> INTS = List.of(0, 1, -1, 2, 3, 7, 31, 32, 33, 63, 64, 255, 65535, Integer.MAX_VALUE, Integer.MIN_VALUE, 0x12345678);
	private static final List<Object> LONGS = List.of(0L, 1L, -1L, 2L, 31L, 32L, 63L, 64L, 0xFFFFFFFFL, Long.MAX_VALUE, Long.MIN_VALUE, 0x123456789ABCDEFL);
	private static final List<Object> FLOATS = List.of(0f, -0f, 1f, -1f, 1.5f, 2.5f, 0.1f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.MAX_VALUE, Float.MIN_VALUE, 3e9f, -3e9f, 1e20f);
	private static final List<Object> DOUBLES = List.of(0d, -0d, 1d, -1d, 1.5d, 2.5d, 0.1d, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.MAX_VALUE, Double.MIN_VALUE, 3e9d, -3e9d, 1e19d, -1e19d);

	// Generated methods running a single opcode, by opcode.
	private static final Map<Integer, MethodHandle> ORACLES = new ConcurrentHashMap<>();

	// Marker for results that were not computed.
	private static final Object UNKNOWN = new Object() {
		@Override
		public String toString() {
			return "<unknown>";
		}
	};

	// Marker for calls that threw.
	private static final Object THREW = new Object() {
		@Override
		public String toString() {
			return "<threw>";
		}
	};

	@Nested
	class Constants {
		@Test
		void fixedConstantsMatchTheirOpcodes() throws AnalyzerException {
			ReInterpreter interpreter = newInterpreter();
			assertThat(interpreter.newOperation(new InsnNode(Opcodes.ACONST_NULL))).isSameAs(ObjectValue.VAL_OBJECT_NULL);
			int[] ints = {-1, 0, 1, 2, 3, 4, 5};
			for (int i = 0; i < ints.length; i++)
				assertThat(interpreter.newOperation(new InsnNode(Opcodes.ICONST_M1 + i))).isEqualTo(IntValue.of(ints[i]));
			assertThat(interpreter.newOperation(new InsnNode(Opcodes.LCONST_0))).isEqualTo(LongValue.of(0));
			assertThat(interpreter.newOperation(new InsnNode(Opcodes.LCONST_1))).isEqualTo(LongValue.of(1));
			for (int i = 0; i < 3; i++)
				assertThat(interpreter.newOperation(new InsnNode(Opcodes.FCONST_0 + i))).isEqualTo(FloatValue.of(i));
			for (int i = 0; i < 2; i++)
				assertThat(interpreter.newOperation(new InsnNode(Opcodes.DCONST_0 + i))).isEqualTo(DoubleValue.of(i));
			assertThat(interpreter.newOperation(new IntInsnNode(Opcodes.BIPUSH, -100))).isEqualTo(IntValue.of(-100));
			assertThat(interpreter.newOperation(new IntInsnNode(Opcodes.SIPUSH, 30000))).isEqualTo(IntValue.of(30000));
		}

		@Test
		void loadedConstantsKeepTheirValue() throws AnalyzerException {
			ReInterpreter interpreter = newInterpreter();
			assertThat(interpreter.newOperation(new LdcInsnNode(123456))).isEqualTo(IntValue.of(123456));
			assertThat(interpreter.newOperation(new LdcInsnNode(1.25f))).isEqualTo(FloatValue.of(1.25f));
			assertThat(interpreter.newOperation(new LdcInsnNode(1L << 40))).isEqualTo(LongValue.of(1L << 40));
			assertThat(interpreter.newOperation(new LdcInsnNode(2.5d))).isEqualTo(DoubleValue.of(2.5d));
			assertThat(Values.asString((ObjectValue) interpreter.newOperation(new LdcInsnNode("text")))).isEqualTo("text");
		}

		@Test
		void loadedTypesAreClassLiteralsUnlessTheyCannotBeLoaded() throws AnalyzerException {
			ReInterpreter interpreter = newInterpreter();

			// Classes and arrays are class literals of the type, while method types and handles are opaque.
			assertThat(interpreter.newOperation(new LdcInsnNode(Type.getObjectType("a/Foo")))).isEqualTo(ObjectValue.classLiteral(Type.getObjectType("a/Foo")));
			assertThat(interpreter.newOperation(new LdcInsnNode(Type.getType("[I")))).isEqualTo(ObjectValue.classLiteral(Type.getType("[I")));
			assertThat(interpreter.newOperation(new LdcInsnNode(Type.getMethodType("()V")))).isSameAs(ObjectValue.VAL_METHOD_TYPE);
			assertThat(interpreter.newOperation(new LdcInsnNode(new Handle(Opcodes.H_INVOKESTATIC, "a/B", "m", "()V", false)))).isSameAs(ObjectValue.VAL_METHOD_HANDLE);

			// Primitive types have no class literal form in the constant pool.
			assertThatThrownBy(() -> interpreter.newOperation(new LdcInsnNode(Type.INT_TYPE))).isInstanceOf(AnalyzerException.class);
		}

		@Test
		void dynamicConstantsAreNotNullValuesOfTheirType() throws AnalyzerException {
			ReInterpreter interpreter = newInterpreter();
			Handle bootstrap = new Handle(Opcodes.H_INVOKESTATIC, "a/B", "bsm", "()I", false);

			ReValue value = interpreter.newOperation(new LdcInsnNode(new ConstantDynamic("n", "I", bootstrap)));
			assertThat(value).isInstanceOf(IntValue.class);
			assertThat(value.hasKnownValue()).isFalse();

			ReValue object = interpreter.newOperation(new LdcInsnNode(new ConstantDynamic("n", "Ljava/util/List;", bootstrap)));
			assertThat(object.type()).isEqualTo(Type.getType("Ljava/util/List;"));
			assertThat(((ObjectValue) object).isNotNull()).isTrue();
		}

		@Test
		void unsupportedConstantsAreRejected() {
			ReInterpreter interpreter = newInterpreter();
			assertThatThrownBy(() -> interpreter.newOperation(new LdcInsnNode(true))).isInstanceOf(AnalyzerException.class);
			assertThatThrownBy(() -> interpreter.newOperation(new LdcInsnNode(null))).isInstanceOf(AnalyzerException.class);
		}

		@Test
		void newObjectsAreNotNullAndOfTheirType() throws AnalyzerException {
			ReInterpreter interpreter = newInterpreter();
			ObjectValue value = (ObjectValue) interpreter.newOperation(new TypeInsnNode(Opcodes.NEW, "java/util/ArrayList"));
			assertThat(value.type()).isEqualTo(Type.getObjectType("java/util/ArrayList"));
			assertThat(value.isNotNull()).isTrue();
			assertThat(value.hasKnownValue()).isFalse();
			assertThat(interpreter.newOperation(new JumpInsnNode(Opcodes.JSR, new LabelNode()))).isSameAs(ObjectValue.VAL_JSR);
		}

		@Test
		void staticFieldsUseTheLookupWhenPresent() throws AnalyzerException {
			ReInterpreter interpreter = newInterpreter();
			FieldInsnNode field = new FieldInsnNode(Opcodes.GETSTATIC, "a/B", "f", "I");

			// Without a lookup the value is unknown, of the type of the field.
			ReValue unknown = interpreter.newOperation(field);
			assertThat(unknown).isInstanceOf(IntValue.class);
			assertThat(unknown.hasKnownValue()).isFalse();

			// Make it a known value.
			GetStaticLookup lookup = Mockito.mock(GetStaticLookup.class);
			Mockito.when(lookup.get(field)).thenReturn(IntValue.of(7));
			interpreter.setGetStaticLookup(lookup);

			// Now the value is known and matches what the lookup returned.
			assertThat(interpreter.getGetStaticLookup()).isSameAs(lookup);
			assertThat(interpreter.newOperation(field)).isEqualTo(IntValue.of(7));
		}

		@Test
		void lookupsCanBeAssignedAndCleared() {
			ReInterpreter interpreter = newInterpreter();
			GetFieldLookup getField = Mockito.mock(GetFieldLookup.class);
			InvokeStaticLookup invokeStatic = Mockito.mock(InvokeStaticLookup.class);
			InvokeVirtualLookup invokeVirtual = Mockito.mock(InvokeVirtualLookup.class);
			interpreter.setGetFieldLookup(getField);
			interpreter.setInvokeStaticLookup(invokeStatic);
			interpreter.setInvokeVirtualLookup(invokeVirtual);

			assertThat(interpreter.getGetFieldLookup()).isSameAs(getField);
			assertThat(interpreter.getInvokeStaticLookup()).isSameAs(invokeStatic);
			assertThat(interpreter.getInvokeVirtualLookup()).isSameAs(invokeVirtual);

			interpreter.setGetFieldLookup(null);
			interpreter.setInvokeStaticLookup(null);
			interpreter.setInvokeVirtualLookup(null);

			assertThat(interpreter.getGetFieldLookup()).isNull();
			assertThat(interpreter.getInvokeStaticLookup()).isNull();
			assertThat(interpreter.getInvokeVirtualLookup()).isNull();
		}

		@Test
		void newValuesOfTypesAreUnknownUnlessInitialized() {
			ReInterpreter interpreter = newInterpreter();
			assertThat(interpreter.newValue((Type) null)).isSameAs(UninitializedValue.UNINITIALIZED_VALUE);
			assertThat(interpreter.newValue(Type.VOID_TYPE)).isNull();
			assertThat(interpreter.newValue(Type.INT_TYPE)).isSameAs(IntValue.UNKNOWN);
			assertThat(interpreter.newValue(Type.getType("[I")).type()).isEqualTo(Type.getType("[I"));
			assertThat(((ObjectValue) interpreter.newValue(Type.getType("Ljava/util/List;"), Nullness.NULL)).isNull()).isTrue();
		}
	}

	@Nested
	class Arithmetic {
		static Stream<OpSpec> unaryOperations() {
			return Stream.of(
					unary("INEG", Opcodes.INEG, int.class, int.class), unary("LNEG", Opcodes.LNEG, long.class, long.class),
					unary("FNEG", Opcodes.FNEG, float.class, float.class), unary("DNEG", Opcodes.DNEG, double.class, double.class),
					unary("I2L", Opcodes.I2L, int.class, long.class), unary("I2F", Opcodes.I2F, int.class, float.class),
					unary("I2D", Opcodes.I2D, int.class, double.class), unary("L2I", Opcodes.L2I, long.class, int.class),
					unary("L2F", Opcodes.L2F, long.class, float.class), unary("L2D", Opcodes.L2D, long.class, double.class),
					unary("F2I", Opcodes.F2I, float.class, int.class), unary("F2L", Opcodes.F2L, float.class, long.class),
					unary("F2D", Opcodes.F2D, float.class, double.class), unary("D2I", Opcodes.D2I, double.class, int.class),
					unary("D2L", Opcodes.D2L, double.class, long.class), unary("D2F", Opcodes.D2F, double.class, float.class),
					unary("I2B", Opcodes.I2B, int.class, int.class), unary("I2C", Opcodes.I2C, int.class, int.class),
					unary("I2S", Opcodes.I2S, int.class, int.class)
			);
		}

		static Stream<OpSpec> binaryOperations() {
			List<OpSpec> specs = new ArrayList<>();
			for (String name : List.of("ADD", "SUB", "MUL", "DIV", "REM")) {
				specs.add(binary("I" + name, opcode("I" + name), int.class, int.class, int.class));
				specs.add(binary("L" + name, opcode("L" + name), long.class, long.class, long.class));
				specs.add(binary("F" + name, opcode("F" + name), float.class, float.class, float.class));
				specs.add(binary("D" + name, opcode("D" + name), double.class, double.class, double.class));
			}
			for (String name : List.of("AND", "OR", "XOR")) {
				specs.add(binary("I" + name, opcode("I" + name), int.class, int.class, int.class));
				specs.add(binary("L" + name, opcode("L" + name), long.class, long.class, long.class));
			}

			// Shifts of longs take their shift distance as an int.
			for (String name : List.of("SHL", "SHR", "USHR")) {
				specs.add(binary("I" + name, opcode("I" + name), int.class, int.class, int.class));
				specs.add(binary("L" + name, opcode("L" + name), long.class, int.class, long.class));
			}
			specs.add(binary("LCMP", Opcodes.LCMP, long.class, long.class, int.class));
			specs.add(binary("FCMPL", Opcodes.FCMPL, float.class, float.class, int.class));
			specs.add(binary("FCMPG", Opcodes.FCMPG, float.class, float.class, int.class));
			specs.add(binary("DCMPL", Opcodes.DCMPL, double.class, double.class, int.class));
			specs.add(binary("DCMPG", Opcodes.DCMPG, double.class, double.class, int.class));
			return specs.stream();
		}

		@ParameterizedTest(name = "{0}")
		@MethodSource("unaryOperations")
		void unaryOperationMatchesJvm(OpSpec spec) throws Throwable {
			ReInterpreter interpreter = newInterpreter();
			List<String> mismatches = new ArrayList<>();
			for (Object operand : pool(spec.parameters()[0])) {
				Object expected = oracle(spec, operand);
				ReValue actual = interpreter.unaryOperation(new InsnNode(spec.opcode()), Values.toValue(operand, spec.parameters()[0]));
				String mismatch = compare(expected, actual, spec.result());
				if (mismatch != null)
					mismatches.add(operand + ": " + mismatch);
			}
			assertThat(mismatches).as("Mismatches for %s", spec).isEmpty();
		}

		@ParameterizedTest(name = "{0}")
		@MethodSource("binaryOperations")
		void binaryOperationMatchesJvm(OpSpec spec) throws Throwable {
			ReInterpreter interpreter = newInterpreter();
			List<String> mismatches = new ArrayList<>();
			int successes = 0;
			for (Object left : pool(spec.parameters()[0])) {
				for (Object right : pool(spec.parameters()[1])) {
					Object expected = oracle(spec, left, right);
					if (expected != THREW)
						successes++;
					ReValue actual = interpreter.binaryOperation(new InsnNode(spec.opcode()),
							Values.toValue(left, spec.parameters()[0]), Values.toValue(right, spec.parameters()[1]));
					String mismatch = compare(expected, actual, spec.result());
					if (mismatch != null)
						mismatches.add(left + ", " + right + ": " + mismatch);
				}
			}

			// If no input works for the base, the test doesn't prove anything.
			assertThat(successes).as("Samples that did not throw for %s", spec).isPositive();

			// Otherwise, they should all match.
			assertThat(mismatches).as("Mismatches for %s", spec).isEmpty();
		}

		@ParameterizedTest(name = "{0}")
		@MethodSource("unaryOperations")
		void unaryOperationOnUnknownOrMismatchedOperandIsUnknown(OpSpec spec) throws Throwable {
			ReInterpreter interpreter = newInterpreter();
			for (ReValue operand : unknownOperands(spec.parameters()[0]))
				assertUnknownOf(spec.result(), interpreter.unaryOperation(new InsnNode(spec.opcode()), operand));
		}

		@ParameterizedTest(name = "{0}")
		@MethodSource("binaryOperations")
		void binaryOperationOnUnknownOrMismatchedOperandIsUnknown(OpSpec spec) {
			ReInterpreter interpreter = newInterpreter();

			// Operands that are not special for any operation,
			// so the other operand alone decides if the result is known.
			ReValue known0 = generic(spec.parameters()[0]);
			ReValue known1 = generic(spec.parameters()[1]);
			for (ReValue operand : unknownOperands(spec.parameters()[0]))
				assertUnknownOf(spec.result(), interpreter.binaryOperation(new InsnNode(spec.opcode()), operand, known1));

			for (ReValue operand : unknownOperands(spec.parameters()[1])) {
				// Shifts of longs accept a long distance, which the JVM would never give them.
				if (spec.result() == long.class && spec.parameters()[1] == int.class && operand instanceof LongValue)
					continue;
				assertUnknownOf(spec.result(), interpreter.binaryOperation(new InsnNode(spec.opcode()), known0, operand));
			}
		}

		@Test
		void multiplicationByZeroFoldsToZeroWithUnknownOperand() {
			ReInterpreter interpreter = newInterpreter();

			// Obfuscators hide constants as a value times zero, which is folded even for floating point values.
			// That is not exactly correct for NaN, infinities, or the sign of the zero, but it is what lets the pattern be removed.
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.FMUL), FloatValue.VAL_0, FloatValue.UNKNOWN)).isEqualTo(FloatValue.VAL_0);
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.FMUL), FloatValue.UNKNOWN, FloatValue.VAL_0)).isEqualTo(FloatValue.VAL_0);
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.DMUL), DoubleValue.VAL_0, DoubleValue.UNKNOWN)).isEqualTo(DoubleValue.VAL_0);
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.DMUL), DoubleValue.UNKNOWN, DoubleValue.VAL_0)).isEqualTo(DoubleValue.VAL_0);
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.IMUL), IntValue.VAL_0, IntValue.UNKNOWN)).isEqualTo(IntValue.VAL_0);
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.LMUL), LongValue.UNKNOWN, LongValue.VAL_0)).isEqualTo(LongValue.VAL_0);

			// Any other value gives nothing away.
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.FMUL), FloatValue.of(1.5f), FloatValue.UNKNOWN).hasKnownValue()).isFalse();
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.DMUL), DoubleValue.UNKNOWN, DoubleValue.of(1.5d)).hasKnownValue()).isFalse();
		}

		@Test
		void incrementMatchesJvm() throws Throwable {
			ReInterpreter interpreter = newInterpreter();
			List<String> mismatches = new ArrayList<>();
			for (int incr : new int[]{0, 1, -1, 127, -128, 1000}) {
				OpSpec spec = new OpSpec("IINC " + incr, Opcodes.IINC, new Class<?>[]{int.class}, int.class, incr);
				for (Object operand : INTS) {
					Object expected = oracle(spec, operand);
					ReValue actual = interpreter.unaryOperation(new IincInsnNode(0, incr), IntValue.of((Integer) operand));
					String mismatch = compare(expected, actual, int.class);
					if (mismatch != null)
						mismatches.add(operand + " += " + incr + ": " + mismatch);
				}
			}
			assertThat(mismatches).isEmpty();
			assertThat(interpreter.unaryOperation(new IincInsnNode(0, 1), IntValue.UNKNOWN)).isSameAs(IntValue.UNKNOWN);
			assertThat(interpreter.unaryOperation(new IincInsnNode(0, 1), ObjectValue.VAL_OBJECT)).isSameAs(IntValue.UNKNOWN);
		}

		@Test
		void operationsWithoutAResultYieldNothing() throws AnalyzerException {
			// These only consume values, which the interpreter frame then pops.
			ReInterpreter interpreter = newInterpreter();
			for (int opcode : new int[]{Opcodes.IFEQ, Opcodes.IFNE, Opcodes.IFLT, Opcodes.IFGE, Opcodes.IFGT, Opcodes.IFLE, Opcodes.TABLESWITCH,
					Opcodes.LOOKUPSWITCH, Opcodes.IRETURN, Opcodes.LRETURN, Opcodes.FRETURN, Opcodes.DRETURN, Opcodes.ARETURN, Opcodes.PUTSTATIC,
					Opcodes.MONITORENTER, Opcodes.MONITOREXIT, Opcodes.IFNULL, Opcodes.IFNONNULL, Opcodes.ATHROW})
				assertThat(interpreter.unaryOperation(new InsnNode(opcode), IntValue.VAL_0)).as("Opcode %d", opcode).isNull();
			for (int opcode : new int[]{Opcodes.IF_ICMPEQ, Opcodes.IF_ICMPNE, Opcodes.IF_ICMPLT, Opcodes.IF_ICMPGE, Opcodes.IF_ICMPGT, Opcodes.IF_ICMPLE,
					Opcodes.IF_ACMPEQ, Opcodes.IF_ACMPNE, Opcodes.PUTFIELD})
				assertThat(interpreter.binaryOperation(new InsnNode(opcode), IntValue.VAL_0, IntValue.VAL_0)).as("Opcode %d", opcode).isNull();
			assertThat(interpreter.copyOperation(new InsnNode(Opcodes.ILOAD), IntValue.VAL_1)).isSameAs(IntValue.VAL_1);
			interpreter.returnOperation(new InsnNode(Opcodes.IRETURN), IntValue.VAL_1, IntValue.VAL_1);
		}

		@Test
		void fieldReadsUseTheLookupOnlyForKnownObjects() throws AnalyzerException {
			ReInterpreter interpreter = newInterpreter();
			FieldInsnNode field = new FieldInsnNode(Opcodes.GETFIELD, "a/B", "f", "I");
			ReValue known = ObjectValue.string("text");

			// Without a lookup, or without a known receiver, the value is unknown.
			assertThat(interpreter.unaryOperation(field, known).hasKnownValue()).isFalse();

			// Make it a known value, but only when the receiver is known.
			GetFieldLookup lookup = Mockito.mock(GetFieldLookup.class);
			Mockito.when(lookup.get(field, known)).thenReturn(IntValue.of(9));
			interpreter.setGetFieldLookup(lookup);

			// Now the value is known and matches what the lookup returned.
			assertThat(interpreter.unaryOperation(field, known)).isEqualTo(IntValue.of(9));
			assertThat(interpreter.unaryOperation(field, StringValue.VAL_STRING).hasKnownValue()).isFalse();
		}

		@Test
		void unsupportedOperationsAreRejected() {
			ReInterpreter interpreter = newInterpreter();
			assertThatThrownBy(() -> interpreter.unaryOperation(new InsnNode(Opcodes.NOP), IntValue.VAL_0)).isInstanceOf(AnalyzerException.class);
		}
	}

	@Nested
	class ArrayOperations {
		static Stream<Arguments> hostArrays() {
			return Stream.<Object>of(new boolean[]{true, false}, new byte[]{1, -2, 3}, new char[]{'a', 'é', '\uFFFF'}, new short[]{1, -300, 7},
					new int[]{5, -1, Integer.MAX_VALUE}, new long[]{1L, -2L, Long.MAX_VALUE}, new float[]{1.5f, Float.NaN, -0f},
					new double[]{1.5d, Double.NaN, -0d}, new String[]{"a", null, "c"}, new Object[]{"a", 5, null, 2.5d},
					new int[][]{{1, 2}, null, {3}}, new Object[][]{{"x"}, null}, new String[0], new int[0]).map(array -> Arguments.of((Object) array));
		}

		static Stream<Integer> loadOpcodes() {
			return Stream.of(Opcodes.IALOAD, Opcodes.BALOAD, Opcodes.CALOAD, Opcodes.SALOAD, Opcodes.FALOAD, Opcodes.LALOAD, Opcodes.DALOAD, Opcodes.AALOAD);
		}

		@ParameterizedTest
		@MethodSource("hostArrays")
		void loadsFromHostBackedArraysMatchTheHost(Object host) {
			ReInterpreter interpreter = newInterpreter();
			int opcode = loadOpcode(host.getClass().getComponentType());
			InstancedObjectValue<Object> array = new InstancedObjectValue<>(host);
			List<String> mismatches = new ArrayList<>();
			for (int index = -1; index <= Array.getLength(host); index++) {
				ReValue actual = interpreter.binaryOperation(new InsnNode(opcode), array, IntValue.of(index));
				boolean inRange = index >= 0 && index < Array.getLength(host);

				// Out of range loads throw in the JVM, so nothing is known about the result.
				if (!inRange) {
					if (actual.hasKnownValue())
						mismatches.add("index " + index + " is out of range but gave " + actual);
					continue;
				}

				// In range loads should match the host array.
				Object element = Array.get(host, index);
				Object value = elementOf(actual, host.getClass().getComponentType());
				if (!Objects.deepEquals(normalizeElement(element), normalizeElement(value)))
					mismatches.add("index " + index + " expected " + ReInterpreterTest.toString(element) + " but was " + ReInterpreterTest.toString(value));
			}
			assertThat(mismatches).as("Mismatches for %s", ReInterpreterTest.toString(host)).isEmpty();
		}

		@ParameterizedTest
		@MethodSource("hostArrays")
		void loadsFromModeledArraysMatchTheContents(Object host) {
			// Skip arrays that are nested or of unknown component type, since we cannot model them.
			if (host.getClass().getComponentType().isArray()
					|| host instanceof Object[] objects && objects.getClass() == Object[].class)
				return;

			ReInterpreter interpreter = newInterpreter();
			ReValue array = Values.toValue(host, Object[].class); // Object[] just as a placeholder, not actually used.
			int opcode = loadOpcode(host.getClass().getComponentType());
			for (int index = 0; index < Array.getLength(host); index++) {
				Object element = Array.get(host, index);
				Object value = elementOf(interpreter.binaryOperation(new InsnNode(opcode), array, IntValue.of(index)), host.getClass().getComponentType());
				assertThat(normalizeElement(value)).as("Element %d of %s", index, ReInterpreterTest.toString(host)).isEqualTo(normalizeElement(element));
			}
		}

		@ParameterizedTest
		@MethodSource("loadOpcodes")
		void loadsWithUnknownArraysOrIndicesAreUnknown(int opcode) {
			ReInterpreter interpreter = newInterpreter();

			ReValue unknownIndex = interpreter.binaryOperation(new InsnNode(opcode), new InstancedObjectValue<>(new int[]{1, 2}), IntValue.UNKNOWN);
			assertThat(unknownIndex.hasKnownValue()).isFalse();

			ReValue unknownArray = interpreter.binaryOperation(new InsnNode(opcode), ObjectValue.VAL_OBJECT, IntValue.VAL_0);
			assertThat(unknownArray.hasKnownValue()).isFalse();

			ReValue wrongIndexKind = interpreter.binaryOperation(new InsnNode(opcode), ArrayValue.of(Type.getType("[I"), Nullness.NOT_NULL, 2), ObjectValue.VAL_OBJECT);
			assertThat(wrongIndexKind.hasKnownValue()).isFalse();

			ReValue unknownLength = interpreter.binaryOperation(new InsnNode(opcode), ArrayValue.VAL_INTS, IntValue.VAL_0);
			assertThat(unknownLength.hasKnownValue()).isFalse();
		}

		@Test
		void loadsYieldUnknownValuesOfTheLoadedKind() {
			ReInterpreter interpreter = newInterpreter();
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.IALOAD), ObjectValue.VAL_OBJECT, IntValue.UNKNOWN)).isInstanceOf(IntValue.class);
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.BALOAD), ObjectValue.VAL_OBJECT, IntValue.UNKNOWN)).isInstanceOf(IntValue.class);
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.CALOAD), ObjectValue.VAL_OBJECT, IntValue.UNKNOWN)).isInstanceOf(IntValue.class);
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.SALOAD), ObjectValue.VAL_OBJECT, IntValue.UNKNOWN)).isInstanceOf(IntValue.class);
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.FALOAD), ObjectValue.VAL_OBJECT, IntValue.UNKNOWN)).isInstanceOf(FloatValue.class);
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.LALOAD), ObjectValue.VAL_OBJECT, IntValue.UNKNOWN)).isInstanceOf(LongValue.class);
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.DALOAD), ObjectValue.VAL_OBJECT, IntValue.UNKNOWN)).isInstanceOf(DoubleValue.class);
			ReValue object = interpreter.binaryOperation(new InsnNode(Opcodes.AALOAD), ObjectValue.VAL_OBJECT, IntValue.UNKNOWN);
			assertThat(object).isSameAs(ObjectValue.VAL_OBJECT_MAYBE_NULL);
		}

		@ParameterizedTest
		@MethodSource("hostArrays")
		void storesIntoHostBackedArraysMatchTheHost(Object host) {
			Class<?> component = host.getClass().getComponentType();
			if (component.isArray() || component == Object.class)
				return;

			// Store a value of the component type at each index, then check the host array.
			ReInterpreter interpreter = newInterpreter();
			Object expected = copyOf(host);
			Object actual = copyOf(host);
			InstancedObjectValue<Object> array = new InstancedObjectValue<>(actual);
			int opcode = storeOpcode(component);
			for (int index = -1; index <= Array.getLength(host); index++) {
				Object value = storableOf(component, index);
				if (index >= 0 && index < Array.getLength(expected))
					Array.set(expected, index, value);
				ReValue result = interpreter.ternaryOperation(new InsnNode(opcode), array, IntValue.of(index), Values.toValue(value, component.isPrimitive() ? component : Object.class));
				assertThat(result).isSameAs(array);
			}
			assertThat(ReInterpreterTest.toString(actual)).isEqualTo(ReInterpreterTest.toString(expected));
		}

		@Test
		void storesIntoHostBackedNestedArraysReplaceTheRow() {
			ReInterpreter interpreter = newInterpreter();
			int[][] matrix = new int[2][];
			int[] row = {1, 2};
			interpreter.ternaryOperation(new InsnNode(Opcodes.AASTORE), new InstancedObjectValue<>(matrix), IntValue.of(1), new InstancedObjectValue<>(row));
			assertThat(matrix[0]).isNull();
			assertThat(matrix[1]).isSameAs(row);
		}

		@Test
		void storesIntoHostBackedArraysIgnoreWhatTheyCannotModel() {
			ReInterpreter interpreter = newInterpreter();
			int[] ints = {1, 2, 3};
			InstancedObjectValue<int[]> array = new InstancedObjectValue<>(ints);

			// Unknown indices and values leave the array as it was, and nulls can't be stored in primitive arrays.
			assertThat(interpreter.ternaryOperation(new InsnNode(Opcodes.IASTORE), array, IntValue.UNKNOWN, IntValue.of(9))).isSameAs(array);
			assertThat(interpreter.ternaryOperation(new InsnNode(Opcodes.IASTORE), array, IntValue.VAL_0, IntValue.UNKNOWN)).isSameAs(array);
			assertThat(interpreter.ternaryOperation(new InsnNode(Opcodes.IASTORE), array, IntValue.VAL_0, ObjectValue.VAL_OBJECT_NULL)).isSameAs(array);
			assertThat(interpreter.ternaryOperation(new InsnNode(Opcodes.IASTORE), array, IntValue.of(3), IntValue.of(9))).isSameAs(array);
			assertThat(ints).containsExactly(1, 2, 3);

			// Stores of each primitive kind without a known value leave the array alone too.
			for (Object host : List.of(new boolean[1], new char[1], new float[1], new double[1], new long[1], new String[1])) {
				InstancedObjectValue<Object> other = new InstancedObjectValue<>(host);
				Object before = copyOf(host);
				int opcode = storeOpcode(host.getClass().getComponentType());
				ReValue unknownValue = host instanceof String[] ? ObjectValue.VAL_OBJECT : unknownOf(host.getClass().getComponentType());
				assertThat(interpreter.ternaryOperation(new InsnNode(opcode), other, IntValue.VAL_0, unknownValue)).isSameAs(other);
				assertThat(ReInterpreterTest.toString(host)).isEqualTo(ReInterpreterTest.toString(before));
			}
		}

		@Test
		void storesIntoModeledArraysProduceUpdatedArrays() {
			ReInterpreter interpreter = newInterpreter();

			ReValue array = ArrayValue.of(Type.getType("[I"), Nullness.NOT_NULL, 3);
			ReValue updated = interpreter.ternaryOperation(new InsnNode(Opcodes.IASTORE), array, IntValue.VAL_1, IntValue.of(42));
			assertThat(updated).isNotSameAs(array).isInstanceOf(ArrayValue.class);
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.IALOAD), updated, IntValue.VAL_1)).isEqualTo(IntValue.of(42));

			// The original is not changed, and stores to unknown indices change nothing known.
			assertThat(interpreter.binaryOperation(new InsnNode(Opcodes.IALOAD), array, IntValue.VAL_1)).isNotEqualTo(IntValue.of(42));
			assertThat(interpreter.ternaryOperation(new InsnNode(Opcodes.IASTORE), array, IntValue.UNKNOWN, IntValue.of(42))).isSameAs(array);
			assertThat(interpreter.ternaryOperation(new InsnNode(Opcodes.IASTORE), ObjectValue.VAL_OBJECT, IntValue.VAL_0, IntValue.of(42))).isSameAs(ObjectValue.VAL_OBJECT);
		}

		@Test
		void newPrimitiveArraysHaveTheRequestedKindAndLength() throws AnalyzerException {
			ReInterpreter interpreter = newInterpreter();
			Map<Integer, String> kinds = Map.of(Opcodes.T_BOOLEAN, "[Z", Opcodes.T_CHAR, "[C", Opcodes.T_BYTE, "[B", Opcodes.T_SHORT, "[S",
					Opcodes.T_INT, "[I", Opcodes.T_FLOAT, "[F", Opcodes.T_DOUBLE, "[D", Opcodes.T_LONG, "[J");
			for (Map.Entry<Integer, String> kind : kinds.entrySet()) {
				// A known length gives an array of that length, with every element at its default.
				ArrayValue known = (ArrayValue) interpreter.unaryOperation(new IntInsnNode(Opcodes.NEWARRAY, kind.getKey()), IntValue.of(3));
				assertThat(known.type()).isEqualTo(Type.getType(kind.getValue()));
				assertThat(known.getFirstDimensionLength()).hasValue(3);
				assertThat(known.isNotNull()).isTrue();

				// Otherwise the length is unknown, but the array is still an array of the kind.
				ArrayValue unknown = (ArrayValue) interpreter.unaryOperation(new IntInsnNode(Opcodes.NEWARRAY, kind.getKey()), IntValue.UNKNOWN);
				assertThat(unknown.type()).isEqualTo(Type.getType(kind.getValue()));
				assertThat(unknown.getFirstDimensionLength()).isEmpty();
			}
			assertThatThrownBy(() -> interpreter.unaryOperation(new IntInsnNode(Opcodes.NEWARRAY, 99), IntValue.of(3))).isInstanceOf(AnalyzerException.class);
			assertThatThrownBy(() -> interpreter.unaryOperation(new IntInsnNode(Opcodes.NEWARRAY, 99), IntValue.UNKNOWN)).isInstanceOf(AnalyzerException.class);
		}

		@Test
		void newReferenceArraysHaveTheRequestedTypeAndLength() throws AnalyzerException {
			ReInterpreter interpreter = newInterpreter();
			TypeInsnNode insn = new TypeInsnNode(Opcodes.ANEWARRAY, "java/lang/String");

			ArrayValue known = (ArrayValue) interpreter.unaryOperation(insn, IntValue.of(2));
			assertThat(known.type()).isEqualTo(Type.getType("[Ljava/lang/String;"));
			assertThat(known.getFirstDimensionLength()).hasValue(2);

			ObjectValue unknown = (ObjectValue) interpreter.unaryOperation(insn, IntValue.UNKNOWN);
			assertThat(unknown.type()).isEqualTo(Type.getType("[Ljava/lang/String;"));
			assertThat(unknown.isNotNull()).isTrue();
		}

		@Test
		void arrayLengthIsKnownForModeledAndHostBackedArrays() throws AnalyzerException {
			ReInterpreter interpreter = newInterpreter();
			InsnNode insn = new InsnNode(Opcodes.ARRAYLENGTH);
			assertThat(interpreter.unaryOperation(insn, ArrayValue.of(Type.getType("[I"), Nullness.NOT_NULL, 4))).isEqualTo(IntValue.of(4));
			assertThat(interpreter.unaryOperation(insn, new InstancedObjectValue<>(new String[5]))).isEqualTo(IntValue.of(5));
			assertThat(interpreter.unaryOperation(insn, ArrayValue.VAL_INTS)).isSameAs(IntValue.UNKNOWN);
			assertThat(interpreter.unaryOperation(insn, ObjectValue.VAL_OBJECT)).isSameAs(IntValue.UNKNOWN);

			// Instanced values that are not arrays have no length.
			assertThat(interpreter.unaryOperation(insn, new InstancedObjectValue<>("text"))).isSameAs(IntValue.UNKNOWN);
		}

		@Test
		void multipleDimensionsAreKnownOnlyWhenAllAre() {
			ReInterpreter interpreter = newInterpreter();
			MultiANewArrayInsnNode insn = new MultiANewArrayInsnNode("[[I", 2);

			ArrayValue known = (ArrayValue) interpreter.naryOperation(insn, List.of(IntValue.of(2), IntValue.of(3)));
			assertThat(known.type()).isEqualTo(Type.getType("[[I"));
			assertThat(known.getFirstDimensionLength()).hasValue(2);

			ArrayValue row = (ArrayValue) known.getValue(1);
			assertThat(row.type()).isEqualTo(Type.getType("[I"));
			assertThat(row.getFirstDimensionLength()).hasValue(3);

			// Unknown or negative dimensions give a new array that is known only by type.
			List<List<ReValue>> invalid = List.of(List.of(IntValue.of(2), IntValue.UNKNOWN), List.of(IntValue.of(-1), IntValue.of(3)), List.of());
			for (List<ReValue> dimensions : invalid) {
				ObjectValue unknown = (ObjectValue) interpreter.naryOperation(insn, dimensions);
				assertThat(unknown.type()).isEqualTo(Type.getType("[[I"));
				assertThat(unknown.isNotNull()).isTrue();
				assertThat(((ArrayValue) unknown).getFirstDimensionLength()).isEmpty();
			}
		}
	}

	@Nested
	class Casts {
		@Test
		void nullsCastToNullOfTheTargetAndAreNeverInstances() throws AnalyzerException {
			ReInterpreter interpreter = newInterpreter();

			ObjectValue cast = (ObjectValue) interpreter.unaryOperation(new TypeInsnNode(Opcodes.CHECKCAST, "java/util/List"), ObjectValue.VAL_OBJECT_NULL);
			assertThat(cast.isNull()).isTrue();
			assertThat(cast.type()).isEqualTo(Type.getObjectType("java/util/List"));

			ObjectValue arrayCast = (ObjectValue) interpreter.unaryOperation(new TypeInsnNode(Opcodes.CHECKCAST, "[I"), ObjectValue.VAL_OBJECT_NULL);
			assertThat(arrayCast.type()).isEqualTo(Type.getType("[I"));
			assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.INSTANCEOF, "java/util/List"), ObjectValue.VAL_OBJECT_NULL)).isEqualTo(IntValue.VAL_0);
		}

		@Test
		void knownValuesAreInstancesOfTheirSupertypesOnly() throws AnalyzerException {
			ReInterpreter interpreter = newInterpreter();
			ReValue text = ObjectValue.string("text");
			for (String supertype : List.of("java/lang/String", "java/lang/Object", "java/lang/CharSequence", "java/lang/Comparable")) {
				assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.INSTANCEOF, supertype), text)).as(supertype).isEqualTo(IntValue.VAL_1);
				assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.CHECKCAST, supertype), text)).as(supertype).isSameAs(text);
			}
			assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.INSTANCEOF, "java/lang/Integer"), text)).isEqualTo(IntValue.VAL_0);

			// A cast that can't be proven to succeed still produces a value of the target type, but it is not known to be an instance.
			ReValue failed = interpreter.unaryOperation(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Integer"), text);
			assertThat(failed.type()).isEqualTo(Type.getObjectType("java/lang/Integer"));
			assertThat(failed.hasKnownValue()).isFalse();
		}

		@Test
		void hostBackedValuesAndArraysAreCheckedByTheirTypes() throws AnalyzerException {
			ReInterpreter interpreter = newInterpreter();

			InstancedObjectValue<StringBuilder> builder = new InstancedObjectValue<>(new StringBuilder("a"));
			assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.INSTANCEOF, "java/lang/CharSequence"), builder)).isEqualTo(IntValue.VAL_1);
			assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.INSTANCEOF, "java/lang/Number"), builder)).isEqualTo(IntValue.VAL_0);
			assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/CharSequence"), builder)).isSameAs(builder);

			ArrayValue ints = ArrayValue.of(Type.getType("[I"), Nullness.NOT_NULL, 2);
			assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.INSTANCEOF, "[I"), ints)).isEqualTo(IntValue.VAL_1);
			assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.INSTANCEOF, "java/lang/Object"), ints)).isEqualTo(IntValue.VAL_1);
			assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.INSTANCEOF, "[Ljava/lang/Object;"), ints)).isEqualTo(IntValue.VAL_0);
			assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.INSTANCEOF, "[J"), ints)).isEqualTo(IntValue.VAL_0);

			ArrayValue strings = ArrayValue.of(Type.getType("[Ljava/lang/String;"), Nullness.NOT_NULL, 1);
			assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.INSTANCEOF, "[Ljava/lang/Object;"), strings)).isEqualTo(IntValue.VAL_1);
			assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.INSTANCEOF, "[Ljava/lang/CharSequence;"), strings)).isEqualTo(IntValue.VAL_1);
			assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.INSTANCEOF, "[Ljava/lang/Integer;"), strings)).isEqualTo(IntValue.VAL_0);
			assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.CHECKCAST, "[Ljava/lang/Object;"), strings)).isSameAs(strings);

			// Unless the array is of primitives, in which case it is only an array of itself.
			assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.CHECKCAST, "[Ljava/lang/Object;"), ints).hasKnownValue()).isFalse();
		}

		@Test
		void valuesWithUnknownIdentityHaveUnknownInstanceOfResults() throws AnalyzerException {
			ReInterpreter interpreter = newInterpreter();
			for (ReValue unknown : List.of(ObjectValue.VAL_OBJECT, ObjectValue.VAL_OBJECT_MAYBE_NULL, StringValue.VAL_STRING_MAYBE_NULL, IntValue.VAL_0)) {
				ReValue result = interpreter.unaryOperation(new TypeInsnNode(Opcodes.INSTANCEOF, "java/lang/String"), unknown);
				assertThat(result.hasKnownValue()).as("Value %s", unknown).isFalse();
			}

			// Non-null array values are known to be instances even when their contents are not.
			assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.INSTANCEOF, "[I"), ArrayValue.VAL_INTS)).isEqualTo(IntValue.VAL_1);
			assertThat(interpreter.unaryOperation(new TypeInsnNode(Opcodes.INSTANCEOF, "[I"), ArrayValue.VAL_INTS_MAYBE_NULL).hasKnownValue()).isFalse();
		}

		@Test
		void assignabilityFollowsTheHierarchyOfObjectsAndArrays() {
			ReInterpreter interpreter = newInterpreter();
			Type object = Type.getType(Object.class);
			Type string = Type.getType(String.class);
			Type ints = Type.getType(int[].class);

			// Identity and the hierarchy.
			assertThat(interpreter.isAssignableFrom(string, string)).isTrue();
			assertThat(interpreter.isAssignableFrom(object, string)).isTrue();
			assertThat(interpreter.isAssignableFrom(string, object)).isFalse();
			assertThat(interpreter.isAssignableFrom("java/lang/CharSequence", "java/lang/String")).isTrue();
			assertThat(interpreter.isAssignableFrom("java/lang/String", "java/lang/CharSequence")).isFalse();

			// Primitives are not assignable to anything but themselves.
			assertThat(interpreter.isAssignableFrom(Type.INT_TYPE, Type.INT_TYPE)).isTrue();
			assertThat(interpreter.isAssignableFrom(Type.INT_TYPE, Type.LONG_TYPE)).isFalse();
			assertThat(interpreter.isAssignableFrom(object, Type.INT_TYPE)).isFalse();
			assertThat(interpreter.isAssignableFrom(Type.VOID_TYPE, string)).isFalse();

			// Arrays are objects, but objects other than the array supertypes are not arrays.
			assertThat(interpreter.isAssignableFrom(object, ints)).isTrue();
			assertThat(interpreter.isAssignableFrom(Type.getType(Cloneable.class), ints)).isTrue();
			assertThat(interpreter.isAssignableFrom(Type.getType(java.io.Serializable.class), ints)).isTrue();
			assertThat(interpreter.isAssignableFrom(string, ints)).isFalse();
			assertThat(interpreter.isAssignableFrom(ints, object)).isFalse();
			assertThat(interpreter.isAssignableFrom(ints, Type.getType(long[].class))).isFalse();
			assertThat(interpreter.isAssignableFrom(Type.getType(Object[].class), Type.getType(String[].class))).isTrue();
			assertThat(interpreter.isAssignableFrom(Type.getType(String[].class), Type.getType(Object[].class))).isFalse();
			assertThat(interpreter.isAssignableFrom(Type.getType(Object[].class), Type.getType(String[][].class))).isTrue();
			assertThat(interpreter.isAssignableFrom(Type.getType(Object[].class), ints)).isFalse();

			// Supertypes include the type itself.
			assertThat(interpreter.getAssignableSupertypes("java/lang/String")).contains("java/lang/String", "java/lang/Object", "java/lang/CharSequence");
		}
	}

	@Nested
	class Merging {
		@Test
		void valuesOfTheSameTypeMergeTheirContents() {
			ReInterpreter interpreter = newInterpreter();
			assertThat(interpreter.merge(IntValue.of(1), IntValue.of(1))).isEqualTo(IntValue.of(1));
			assertThat(interpreter.merge(IntValue.of(1), IntValue.of(2))).isSameAs(IntValue.UNKNOWN);
			assertThat(interpreter.merge(LongValue.of(1), LongValue.of(1))).isEqualTo(LongValue.of(1));
			assertThat(interpreter.merge(ObjectValue.string("a"), ObjectValue.string("a"))).isEqualTo(ObjectValue.string("a"));
			assertThat(interpreter.merge(ObjectValue.string("a"), ObjectValue.string("b")).hasKnownValue()).isFalse();
		}

		@Test
		void uninitializedValuesAndMismatchedPrimitivesMergeToUninitialized() {
			ReInterpreter interpreter = newInterpreter();
			ReValue uninitialized = UninitializedValue.UNINITIALIZED_VALUE;
			assertThat(interpreter.merge(uninitialized, IntValue.VAL_0)).isSameAs(uninitialized);
			assertThat(interpreter.merge(IntValue.VAL_0, uninitialized)).isSameAs(uninitialized);
			assertThat(interpreter.merge(IntValue.VAL_0, LongValue.VAL_0)).isSameAs(uninitialized);
			assertThat(interpreter.merge(FloatValue.VAL_0, DoubleValue.VAL_0)).isSameAs(uninitialized);
			assertThat(interpreter.merge(IntValue.VAL_0, ObjectValue.VAL_OBJECT)).isSameAs(uninitialized);
			assertThat(interpreter.merge(ObjectValue.VAL_OBJECT, IntValue.VAL_0)).isSameAs(uninitialized);
		}

		@Test
		void unrelatedClassesMergeToTheirClosestCommonSuperclass() throws Exception {
			ReInterpreter interpreter = newInterpreter();

			// An interface cannot be walked up, and neither can unrelated classes sharing only 'Object'.
			ReValue list = notNull("java/util/ArrayList");
			ReValue linked = notNull("java/util/LinkedList");
			assertThat(interpreter.merge(list, linked).type()).isEqualTo(Type.getObjectType("java/util/AbstractList"));
			assertThat(interpreter.merge(linked, list).type()).isEqualTo(Type.getObjectType("java/util/AbstractList"));
			assertThat(interpreter.merge(notNull("java/lang/Integer"), notNull("java/lang/Long")).type()).isEqualTo(Type.getObjectType("java/lang/Number"));
			assertThat(interpreter.merge(notNull("java/lang/Integer"), notNull("java/lang/String")).type()).isEqualTo(Type.getObjectType("java/lang/Object"));
			assertThat(interpreter.merge(notNull("java/util/ArrayList"), notNull("java/lang/String")).type()).isEqualTo(Type.getObjectType("java/lang/Object"));
			assertThat(interpreter.merge(notNull("java/util/List"), notNull("java/util/Set")).type()).isEqualTo(Type.getObjectType("java/lang/Object"));

			// When one is a subtype of the other, the merge is the supertype.
			assertThat(interpreter.merge(notNull("java/util/ArrayList"), notNull("java/util/AbstractList")).type()).isEqualTo(Type.getObjectType("java/util/AbstractList"));
			assertThat(interpreter.merge(notNull("java/util/AbstractList"), notNull("java/util/ArrayList")).type()).isEqualTo(Type.getObjectType("java/util/AbstractList"));
			assertThat(interpreter.merge(notNull("java/util/ArrayList"), notNull("java/util/List")).type()).isEqualTo(Type.getObjectType("java/util/List"));
			assertThat(interpreter.merge(notNull("java/util/List"), notNull("java/util/ArrayList")).type()).isEqualTo(Type.getObjectType("java/util/List"));
		}

		@Test
		void classesFromTheWorkspaceMergeThroughTheirSuperclasses() {
			// Classes which the graph knows through their own class definitions.
			ReInterpreter interpreter = new ReInterpreter(new InheritanceGraph(TestClassUtils.fromBundle(TestClassUtils.fromClasses(
					TestClassUtils.createClass("a/Base", node -> {}),
					TestClassUtils.createClass("a/Left", node -> node.superName = "a/Base"),
					TestClassUtils.createClass("a/Right", node -> node.superName = "a/Base"),
					TestClassUtils.createClass("a/Deep", node -> node.superName = "a/Left")))));
			assertThat(interpreter.merge(notNull("a/Left"), notNull("a/Right")).type()).isEqualTo(Type.getObjectType("a/Base"));
			assertThat(interpreter.merge(notNull("a/Deep"), notNull("a/Right")).type()).isEqualTo(Type.getObjectType("a/Base"));
			assertThat(interpreter.merge(notNull("a/Right"), notNull("a/Deep")).type()).isEqualTo(Type.getObjectType("a/Base"));

			// Classes that the graph does not know are treated as extending 'Object'.
			assertThat(interpreter.merge(notNull("a/Left"), notNull("x/Unknown")).type()).isEqualTo(Type.getObjectType("java/lang/Object"));
			assertThat(interpreter.merge(notNull("x/Unknown"), notNull("y/Unknown")).type()).isEqualTo(Type.getObjectType("java/lang/Object"));
		}

		@Test
		void arraysMergeByDimensionAndElementType() {
			ReInterpreter interpreter = newInterpreter();
			ReValue ints = ArrayValue.of(Type.getType("[I"), Nullness.NOT_NULL, 2);
			ReValue longs = ArrayValue.of(Type.getType("[J"), Nullness.NOT_NULL, 2);
			ReValue strings = ArrayValue.of(Type.getType("[Ljava/lang/String;"), Nullness.NOT_NULL);
			ReValue integers = ArrayValue.of(Type.getType("[Ljava/lang/Integer;"), Nullness.NOT_NULL);
			ReValue numbers = ArrayValue.of(Type.getType("[Ljava/lang/Number;"), Nullness.NOT_NULL);
			ReValue matrix = ArrayValue.of(Type.getType("[[I"), Nullness.NOT_NULL);
			ReValue objectMatrix = ArrayValue.of(Type.getType("[[Ljava/lang/Object;"), Nullness.NOT_NULL);

			// Arrays of different primitives are both objects in the end.
			assertThat(interpreter.merge(ints, longs).type()).isEqualTo(Type.getObjectType("java/lang/Object"));

			// Arrays of references merge like their elements.
			assertThat(interpreter.merge(strings, integers).type()).isEqualTo(Type.getType("[Ljava/lang/Object;"));
			assertThat(interpreter.merge(integers, numbers).type()).isEqualTo(Type.getType("[Ljava/lang/Number;"));
			assertThat(interpreter.merge(numbers, integers).type()).isEqualTo(Type.getType("[Ljava/lang/Number;"));

			// Different dimensions are arrays of objects with the fewer dimensions. A primitive array is
			// just an object, so the result is not an array at all when it is one of the sides.
			assertThat(interpreter.merge(matrix, ints).type()).isEqualTo(Type.getObjectType("java/lang/Object"));
			assertThat(interpreter.merge(ints, matrix).type()).isEqualTo(Type.getObjectType("java/lang/Object"));
			assertThat(interpreter.merge(strings, objectMatrix).type()).isEqualTo(Type.getType("[Ljava/lang/Object;"));
			assertThat(interpreter.merge(matrix, strings).type()).isEqualTo(Type.getType("[Ljava/lang/Object;"));
			assertThat(interpreter.merge(matrix, ObjectValue.VAL_OBJECT).type()).isEqualTo(Type.getObjectType("java/lang/Object"));
		}

		@Test
		void nullsMergeToMaybeNullValuesOfTheOtherType() {
			ReInterpreter interpreter = newInterpreter();
			ReValue text = ObjectValue.string("text");
			ReValue merged = interpreter.merge(text, ObjectValue.VAL_OBJECT_NULL);
			assertThat(merged.type()).isEqualTo(text.type());
			assertThat(((ObjectValue) merged).nullness()).isEqualTo(Nullness.UNKNOWN);
			ReValue ints = ArrayValue.of(Type.getType("[I"), Nullness.NOT_NULL, 2);
			ReValue mergedArray = interpreter.merge(ObjectValue.VAL_OBJECT_NULL, ints);
			assertThat(mergedArray).isInstanceOf(ArrayValue.class);
			assertThat(mergedArray.type()).isEqualTo(Type.getType("[I"));
			assertThat(((ObjectValue) mergedArray).nullness()).isEqualTo(Nullness.UNKNOWN);
		}
	}

	@Nested
	class Invocations {
		@Test
		void staticInvocationsUseTheLookupForKnownArguments() {
			ReInterpreter interpreter = newInterpreter();
			MethodInsnNode insn = new MethodInsnNode(Opcodes.INVOKESTATIC, "a/B", "m", "(I)I");

			// Without a lookup the result is unknown, and void results are nothing at all.
			assertThat(interpreter.naryOperation(insn, List.of(IntValue.of(1))).hasKnownValue()).isFalse();
			assertThat(interpreter.naryOperation(new MethodInsnNode(Opcodes.INVOKESTATIC, "a/B", "m", "(I)V"), List.of(IntValue.of(1)))).isNull();

			// Make the lookup return a known value for the invocation.
			InvokeStaticLookup lookup = Mockito.mock(InvokeStaticLookup.class);
			Mockito.when(lookup.get(Mockito.eq(insn), Mockito.anyList())).thenReturn(IntValue.of(7));
			interpreter.setInvokeStaticLookup(lookup);
			assertThat(interpreter.naryOperation(insn, List.of(IntValue.of(1)))).isEqualTo(IntValue.of(7));

			// Unknown arguments are not given to the lookup.
			assertThat(interpreter.naryOperation(insn, List.of(IntValue.UNKNOWN)).hasKnownValue()).isFalse();
			Mockito.verify(lookup, Mockito.times(1)).get(Mockito.any(), Mockito.anyList());

			// Void methods never use the lookup.
			assertThat(interpreter.naryOperation(new MethodInsnNode(Opcodes.INVOKESTATIC, "a/B", "m", "(I)V"), List.of(IntValue.of(1)))).isNull();
			Mockito.verify(lookup, Mockito.times(1)).get(Mockito.any(), Mockito.anyList());
		}

		@Test
		void instanceInvocationsPassTheReceiverSeparately() {
			ReInterpreter interpreter = newInterpreter();
			ReValue receiver = ObjectValue.string("text");

			InvokeVirtualLookup lookup = Mockito.mock(InvokeVirtualLookup.class);
			interpreter.setInvokeVirtualLookup(lookup);

			for (int opcode : new int[]{Opcodes.INVOKEVIRTUAL, Opcodes.INVOKEINTERFACE, Opcodes.INVOKESPECIAL}) {
				MethodInsnNode insn = new MethodInsnNode(opcode, "java/lang/String", "charAt", "(I)C");
				Mockito.when(lookup.get(Mockito.eq(insn), Mockito.eq(receiver), Mockito.eq(List.of(IntValue.VAL_1)))).thenReturn(IntValue.of('e'));
				assertThat(interpreter.naryOperation(insn, List.of(receiver, IntValue.VAL_1))).as("Opcode %d", opcode).isEqualTo(IntValue.of('e'));

				// Unknown receivers are not given to the lookup.
				assertThat(interpreter.naryOperation(insn, List.of(StringValue.VAL_STRING, IntValue.VAL_1)).hasKnownValue()).isFalse();
			}
			Mockito.verify(lookup, Mockito.times(3)).get(Mockito.any(), Mockito.any(), Mockito.anyList());
		}

		@Test
		void dynamicInvocationsAreUnknownValuesOfTheirReturnType() {
			ReInterpreter interpreter = newInterpreter();
			Handle bootstrap = new Handle(Opcodes.H_INVOKESTATIC, "a/B", "bsm", "()V", false);
			ReValue value = interpreter.naryOperation(new InvokeDynamicInsnNode("run", "(I)Ljava/lang/Runnable;", bootstrap), List.of(IntValue.VAL_1));
			assertThat(value.type()).isEqualTo(Type.getObjectType("java/lang/Runnable"));
			assertThat(value.hasKnownValue()).isFalse();
		}
	}

	@Nonnull
	private static ReInterpreter newInterpreter() {
		return new ReInterpreter(new InheritanceGraph(TestClassUtils.fromBundle(new BasicJvmClassBundle())));
	}

	@Nonnull
	private static ObjectValue notNull(@Nonnull String internalName) {
		return ObjectValue.object(Type.getObjectType(internalName), Nullness.NOT_NULL);
	}

	@Nonnull
	private static OpSpec unary(@Nonnull String name, int opcode, @Nonnull Class<?> parameter, @Nonnull Class<?> result) {
		return new OpSpec(name, opcode, new Class<?>[]{parameter}, result, 0);
	}

	@Nonnull
	private static OpSpec binary(@Nonnull String name, int opcode, @Nonnull Class<?> left, @Nonnull Class<?> right, @Nonnull Class<?> result) {
		return new OpSpec(name, opcode, new Class<?>[]{left, right}, result, 0);
	}

	/**
	 * @param name
	 * 		JVM opcode name.
	 *
	 * @return Value of the opcode constant.
	 */
	private static int opcode(@Nonnull String name) {
		// TODO: We should move the toLowerCase upstream so we don't need this util wrapper.
		return JvmOpcodes.opcode(name.toLowerCase());
	}

	/**
	 * @param type
	 * 		Type of an operation's operand.
	 *
	 * @return List of sample values of the type that can be used to test an operation's behavior.
	 */
	@Nonnull
	private static List<Object> pool(@Nonnull Class<?> type) {
		if (type == int.class) return INTS;
		if (type == long.class) return LONGS;
		if (type == float.class) return FLOATS;
		if (type == double.class) return DOUBLES;
		throw new IllegalArgumentException(type.getName());
	}

	/**
	 * @param type
	 * 		Operand type of an operation.
	 *
	 * @return Known value of the type that no operation treats specially <i>(Not zero, one, or otherwise an identity)</i>.
	 */
	@Nonnull
	private static ReValue generic(@Nonnull Class<?> type) {
		return Values.toValue(switch (type.getName()) {
			case "int" -> 7;
			case "long" -> 7L;
			case "float" -> 1.5f;
			case "double" -> 1.5d;
			default -> throw new IllegalArgumentException(type.getName());
		}, type);
	}

	/**
	 * @param type
	 * 		Operand type of an operation.
	 *
	 * @return Values an operation of the type cannot compute a result for.
	 */
	@Nonnull
	private static List<ReValue> unknownOperands(@Nonnull Class<?> type) {
		ReValue unknown = switch (type.getName()) {
			case "int" -> IntValue.UNKNOWN;
			case "long" -> LongValue.UNKNOWN;
			case "float" -> FloatValue.UNKNOWN;
			case "double" -> DoubleValue.UNKNOWN;
			default -> throw new IllegalArgumentException(type.getName());
		};

		// The interpreter is handed values of whatever type the analysis frame holds,
		// so we need to tolerate the interpreter being given values of other types too.
		List<ReValue> values = new ArrayList<>(List.of(unknown, ObjectValue.VAL_OBJECT, ObjectValue.VAL_OBJECT_NULL));
		for (Class<?> other : List.of(int.class, long.class, float.class, double.class))
			if (other != type)
				values.add(Values.toValue(switch (other.getName()) {
					case "int" -> 1;
					case "long" -> 1L;
					case "float" -> 1f;
					default -> 1d;
				}, other));
		return values;
	}

	/**
	 * Asserts that a value is of the expected unknown kind for an operation's operand type.
	 *
	 * @param type
	 * 		Type of an operation's operand.
	 * @param value
	 * 		Value to check.
	 */
	private static void assertUnknownOf(@Nonnull Class<?> type, @Nonnull ReValue value) {
		Class<?> kind = switch (type.getName()) {
			case "int" -> IntValue.class;
			case "long" -> LongValue.class;
			case "float" -> FloatValue.class;
			case "double" -> DoubleValue.class;
			default -> throw new IllegalArgumentException(type.getName());
		};
		assertThat(value).isInstanceOf(kind);
		assertThat(value.hasKnownValue()).isFalse();
	}

	/**
	 * @param spec
	 * 		Operation to run.
	 * @param operands
	 * 		Operands of the operation.
	 *
	 * @return Result of running the operation in the JVM, or {@link #THREW}.
	 */
	@Nonnull
	private static Object oracle(@Nonnull OpSpec spec, @Nonnull Object... operands) throws Throwable {
		MethodHandle handle = ORACLES.computeIfAbsent(spec.opcode() * 100000 + spec.increment(), ignored -> createOracle(spec));
		try {
			return handle.invokeWithArguments(operands);
		} catch (ArithmeticException ex) {
			return THREW;
		}
	}

	/**
	 * @param spec
	 * 		Specification of an operation to run in the JVM.
	 *
	 * @return Method handle to a generated method that runs the operation in the JVM.
	 */
	@Nonnull
	private static MethodHandle createOracle(@Nonnull OpSpec spec) {
		// Generate 'static R f(A a, B b) { return a <op> b; }' with the operation as its only instruction.
		Type[] parameterTypes = Arrays.stream(spec.parameters())
				.map(Type::getType)
				.toArray(Type[]::new);
		Type resultType = Type.getType(spec.result());
		String descriptor = Type.getMethodDescriptor(resultType, parameterTypes);
		String name = "software/coley/recaf/util/analysis/Oracle";

		ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
		cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, name, null, "java/lang/Object", null);

		MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "f", descriptor, null, null);
		mv.visitCode();
		int slot = 0;
		for (Type parameter : parameterTypes) {
			if (spec.opcode() != Opcodes.IINC)
				mv.visitVarInsn(parameter.getOpcode(Opcodes.ILOAD), slot);
			slot += parameter.getSize();
		}
		if (spec.opcode() == Opcodes.IINC) {
			mv.visitIincInsn(0, spec.increment());
			mv.visitVarInsn(Opcodes.ILOAD, 0);
		} else {
			mv.visitInsn(spec.opcode());
		}
		mv.visitInsn(resultType.getOpcode(Opcodes.IRETURN));
		mv.visitMaxs(0, 0);
		mv.visitEnd();
		cw.visitEnd();
		try {
			MethodHandles.Lookup lookup = MethodHandles.lookup().defineHiddenClass(cw.toByteArray(), true);
			return lookup.findStatic(lookup.lookupClass(), "f", MethodType.fromMethodDescriptorString(descriptor, ReInterpreterTest.class.getClassLoader()));
		} catch (ReflectiveOperationException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * @param expected
	 * 		Result of the JVM.
	 * @param actual
	 * 		Result of the interpreter.
	 * @param type
	 * 		Type of the result.
	 *
	 * @return {@code null} when the interpreter agrees with the JVM, otherwise a description of the difference.
	 */
	@Nullable
	private static String compare(@Nonnull Object expected, @Nonnull ReValue actual, @Nonnull Class<?> type) {
		Object value = actual.hasKnownValue() ? Values.asTypedObject(actual, type) : UNKNOWN;

		// When the JVM throws, the interpreter is expected to decline rather than invent a value.
		if (expected == THREW)
			return value == UNKNOWN ? null : "JVM threw but interpreter gave " + value;

		// Boxed floats and doubles compare equal only if they hold the same bits, which is the right thing to check.
		return expected.equals(value) ? null : "expected " + expected + " but interpreter gave " + value;
	}

	/**
	 * @param component
	 * 		Component type of an array.
	 *
	 * @return Opcode for loading an element from an array of the component type.
	 */
	private static int loadOpcode(@Nonnull Class<?> component) {
		if (component == int.class) return Opcodes.IALOAD;
		if (component == boolean.class || component == byte.class) return Opcodes.BALOAD;
		if (component == char.class) return Opcodes.CALOAD;
		if (component == short.class) return Opcodes.SALOAD;
		if (component == float.class) return Opcodes.FALOAD;
		if (component == long.class) return Opcodes.LALOAD;
		if (component == double.class) return Opcodes.DALOAD;
		return Opcodes.AALOAD;
	}

	/**
	 * @param component
	 * 		Component type of an array.
	 *
	 * @return Opcode for storing an element into an array of the component type.
	 */
	private static int storeOpcode(@Nonnull Class<?> component) {
		return loadOpcode(component) + (Opcodes.IASTORE - Opcodes.IALOAD);
	}

	/**
	 * @param component
	 * 		Component type of an array.
	 * @param index
	 * 		Index to make a distinct value for.
	 *
	 * @return Value of the component type to store in an array.
	 */
	@Nonnull
	private static Object storableOf(@Nonnull Class<?> component, int index) {
		if (component == boolean.class) return index % 2 == 0;
		if (component == byte.class) return (byte) (index + 40);
		if (component == char.class) return (char) ('a' + index);
		if (component == short.class) return (short) (index + 400);
		if (component == int.class) return index + 4000;
		if (component == float.class) return index + 0.5f;
		if (component == long.class) return index + 5_000_000_000L;
		if (component == double.class) return index + 0.25d;
		return "s" + index;
	}

	/**
	 * @param component
	 * 		Component type of an array.
	 *
	 * @return Generic unknown value of the component type.
	 */
	@Nonnull
	private static ReValue unknownOf(@Nonnull Class<?> component) {
		if (component == float.class) return FloatValue.UNKNOWN;
		if (component == long.class) return LongValue.UNKNOWN;
		if (component == double.class) return DoubleValue.UNKNOWN;
		return IntValue.UNKNOWN;
	}

	/**
	 * @param array
	 * 		Array to copy.
	 *
	 * @return Copied array.
	 */
	@Nonnull
	private static Object copyOf(@Nonnull Object array) {
		int length = Array.getLength(array);
		Object copy = Array.newInstance(array.getClass().getComponentType(), length);
		System.arraycopy(array, 0, copy, 0, length);
		return copy;
	}

	/**
	 * @param value
	 * 		Result of an array load.
	 * @param component
	 * 		Component type of the array.
	 *
	 * @return Host form of the loaded value.
	 */
	@Nullable
	private static Object elementOf(@Nonnull ReValue value, @Nonnull Class<?> component) {
		if (!value.hasKnownValue() && !(value instanceof ObjectValue object && object.isNull()))
			return UNKNOWN;
		if (value instanceof InstancedObjectValue<?> instanced)
			return instanced.getRealInstance();
		return Values.asTypedObject(value, component.isPrimitive() || component.isArray() ? (component == boolean.class ? int.class : component) : Object.class);
	}

	/**
	 * @param element
	 * 		Element to normalize for comparison with the JVM.
	 *
	 * @return Normalized form of the element, or {@code null} if the element is {@code null}.
	 */
	@Nullable
	private static Object normalizeElement(@Nullable Object element) {
		return switch (element) {
			case null -> null;
			case Boolean b -> b ? 1 : 0;
			case Character c -> (int) c;
			case Byte b -> (int) b;
			case Short s -> (int) s;
			case boolean[] a -> toString(a);
			case byte[] a -> toString(a);
			case char[] a -> toString(a);
			case short[] a -> toString(a);
			case int[] a -> toString(a);
			case long[] a -> toString(a);
			case float[] a -> toString(a);
			case double[] a -> toString(a);
			case Object[] a -> toString(a);
			default -> element;
		};
	}

	@Nonnull
	private static String toString(@Nullable Object value) {
		if (value == null)
			return "null";
		if (value.getClass().isArray()) {
			StringBuilder sb = new StringBuilder("[");
			for (int i = 0; i < Array.getLength(value); i++)
				sb.append(i == 0 ? "" : ", ").append(toString(Array.get(value, i)));
			return sb.append(']').toString();
		}
		return String.valueOf(value);
	}

	/**
	 * @param name
	 * 		Readable name of the operation.
	 * @param opcode
	 * 		Opcode of the operation.
	 * @param parameters
	 * 		Operand types.
	 * @param result
	 * 		Result type.
	 * @param increment
	 * 		Amount to increment by, for {@link Opcodes#IINC}.
	 */
	private record OpSpec(@Nonnull String name,
	                      int opcode,
	                      @Nonnull Class<?>[] parameters,
	                      @Nonnull Class<?> result,
	                      int increment) {
		@Override
		public String toString() {
			return name;
		}
	}
}
