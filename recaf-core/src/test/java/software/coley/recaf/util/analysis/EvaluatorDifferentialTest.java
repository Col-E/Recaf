package software.coley.recaf.util.analysis;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Type;
import software.coley.recaf.info.JvmClassInfo;
import software.coley.recaf.services.deobfuscation.TransformerTestBase;
import software.coley.recaf.services.inheritance.InheritanceGraph;
import software.coley.recaf.services.transform.JvmTransformerContext;
import software.coley.recaf.test.TestClassUtils;
import software.coley.recaf.util.analysis.eval.EvaluationFailureResult;
import software.coley.recaf.util.analysis.eval.EvaluationResult;
import software.coley.recaf.util.analysis.eval.EvaluationThrowsResult;
import software.coley.recaf.util.analysis.eval.EvaluationYieldResult;
import software.coley.recaf.util.analysis.eval.Evaluator;
import software.coley.recaf.util.analysis.eval.FieldCacheManager;
import software.coley.recaf.util.analysis.value.ObjectValue;
import software.coley.recaf.util.analysis.value.ReValue;
import software.coley.recaf.util.analysis.value.Values;
import software.coley.recaf.workspace.model.Workspace;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link Evaluator} comparing its results against the JVM running the same compiled code.
 */
class EvaluatorDifferentialTest extends TransformerTestBase {
	// Steps allowed per evaluation. Loops in the tested methods are short, but not trivially so.
	private static final int MAX_STEPS = 100_000;

	// Pools of sample arguments for each parameter type.
	private static final List<Object> BOOLEANS = List.of(false, true);
	private static final List<Object> CHARS = List.of('a', '\0', 'é', '\uFFFF');
	private static final List<Object> BYTES = List.of((byte) 0, (byte) 1, (byte) -1, Byte.MIN_VALUE, Byte.MAX_VALUE);
	private static final List<Object> SHORTS = List.of((short) 0, (short) 1, (short) -1, Short.MIN_VALUE, Short.MAX_VALUE);
	private static final List<Object> INTS = List.of(0, 1, -1, 2, 3, 5, 7, 100, Integer.MAX_VALUE, Integer.MIN_VALUE);
	private static final List<Object> LONGS = List.of(0L, 1L, -1L, 5L, 70L, Long.MAX_VALUE, Long.MIN_VALUE);
	private static final List<Object> FLOATS = List.of(0f, -0f, 1.5f, -2.5f, 100f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY);
	private static final List<Object> DOUBLES = List.of(0d, -0d, 1.5d, -2.5d, 100d, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY);
	private static final List<Object> STRINGS = Arrays.asList(null, "", "x", "abc", "hello world");
	private static final List<Object> OBJECTS = Arrays.asList(null, "s", 5, new int[]{1, 2}, 2.5d);

	// Marker for arguments or results that are not comparable by value.
	private static final Object NOTHING = new Object();

	@Nested
	class Branches {
		@Test
		void integerComparisons() {
			differential("""
					static int ifeq(int a) { return a != 0 ? 1 : 2; }
					static int ifne(int a) { return a == 0 ? 1 : 2; }
					static int iflt(int a) { return a >= 0 ? 1 : 2; }
					static int ifge(int a) { return a < 0 ? 1 : 2; }
					static int ifgt(int a) { return a <= 0 ? 1 : 2; }
					static int ifle(int a) { return a > 0 ? 1 : 2; }
					static int icmpeq(int a, int b) { return a != b ? 1 : 2; }
					static int icmpne(int a, int b) { return a == b ? 1 : 2; }
					static int icmplt(int a, int b) { return a >= b ? 1 : 2; }
					static int icmpge(int a, int b) { return a < b ? 1 : 2; }
					static int icmpgt(int a, int b) { return a <= b ? 1 : 2; }
					static int icmple(int a, int b) { return a > b ? 1 : 2; }
					static boolean logic(int a, int b) { return (a > 0 && b > 0) || (a < 0 && b < 0); }
					static boolean logicBooleans(boolean a, boolean b) { return (a || !b) && !(a && b); }
					static int chars(char a, char b) { return a < b ? 1 : a == b ? 2 : 3; }
					static int bytes(byte a, short b) { return a < b ? 1 : a == b ? 2 : 3; }
					""");
		}

		@Test
		void wideComparisons() {
			differential("""
					static int lcmpeq(long a, long b) { return a != b ? 1 : 2; }
					static int lcmpne(long a, long b) { return a == b ? 1 : 2; }
					static int lcmplt(long a, long b) { return a >= b ? 1 : 2; }
					static int lcmpge(long a, long b) { return a < b ? 1 : 2; }
					static int lcmpgt(long a, long b) { return a <= b ? 1 : 2; }
					static int lcmple(long a, long b) { return a > b ? 1 : 2; }
					static int fcmpeq(float a, float b) { return a != b ? 1 : 2; }
					static int fcmpne(float a, float b) { return a == b ? 1 : 2; }
					static int fcmplt(float a, float b) { return a >= b ? 1 : 2; }
					static int fcmpge(float a, float b) { return a < b ? 1 : 2; }
					static int fcmpgt(float a, float b) { return a <= b ? 1 : 2; }
					static int fcmple(float a, float b) { return a > b ? 1 : 2; }
					static int dcmpeq(double a, double b) { return a != b ? 1 : 2; }
					static int dcmpne(double a, double b) { return a == b ? 1 : 2; }
					static int dcmplt(double a, double b) { return a >= b ? 1 : 2; }
					static int dcmpge(double a, double b) { return a < b ? 1 : 2; }
					static int dcmpgt(double a, double b) { return a <= b ? 1 : 2; }
					static int dcmple(double a, double b) { return a > b ? 1 : 2; }
					""");
		}

		@Test
		void referenceComparisons() {
			differential("""
					static int acmpeq(String a, String b) { return a != b ? 1 : 2; }
					static int acmpne(String a, String b) { return a == b ? 1 : 2; }
					static int ifnull(String a) { return a != null ? 1 : 2; }
					static int ifnonnull(String a) { return a == null ? 1 : 2; }
					static int nullChain(String a, String b) { return a == null ? (b == null ? 1 : 2) : (b == null ? 3 : 4); }
					""");
		}

		@Test
		void loops() {
			differential("""
					static int sum(int n) { int r = 0; for (int i = 0; i < (n & 15); i++) r += i; return r; }
					static int whileLoop(int n) { int r = 1; int i = n & 15; while (i > 0) { r *= 2; i--; } return r; }
					static int doWhile(int n) { int r = 0; int i = n & 15; do { r += i; i -= 3; } while (i > 0); return r; }
					static int nested(int n) { int r = 0; for (int i = 0; i < (n & 7); i++) for (int j = 0; j < i; j++) r += j ^ i; return r; }
					static long longLoop(long n) { long r = 0; for (long i = 0; i < (n & 15); i++) r += i * i; return r; }
					static int continues(int n) { int r = 0; for (int i = 0; i < 10; i++) { if ((i & 1) == (n & 1)) continue; if (i > 7) break; r += i; } return r; }
					""");
		}
	}

	@Nested
	class Switches {
		@Test
		void integerSwitches() {
			differential("""
					static int tableSwitch(int a) { switch (a) { case 0: return 10; case 1: return 11; case 2: return 12; case 3: return 13; default: return -1; } }
					static int negativeTable(int a) { switch (a) { case -2: return 1; case -1: return 2; case 0: return 3; default: return 0; } }
					static int lookupSwitch(int a) {
						switch (a) {
							case -1: return 1;
							case 7: return 2;
							case 100: return 3;
							case Integer.MAX_VALUE: return 4;
							case Integer.MIN_VALUE: return 5;
							default: return 0;
						}
					}
					static int fallthrough(int a) {
						int r = 0;
						switch (a & 7) {
							case 0: r += 1;
							case 1: r += 2; break;
							case 2: r += 4;
							default: r += 8;
						}
						return r;
					}
					static int arrow(int a) {
						return switch (a) {
							case 1, 2 -> 10;
							case 5 -> 20;
							default -> { int t = a * 2; yield t; }
						};
					}
					static char charSwitch(char c) { switch (c) { case 'a': return 'A'; case 'z': return 'Z'; default: return c; } }
					static int emptySwitch(int a) { switch (a) { default: return 1; } }
					""");
		}

		@Test
		void stringSwitches() {
			differential("""
					static int stringSwitch(String s) { switch (s) { case "x": return 1; case "abc": return 2; case "": return 3; default: return 0; } }
					static int collidingHashes(String s) { switch (s) { case "Aa": return 1; case "BB": return 2; default: return 0; } }
					static String stringArrow(String s) { return switch (s) { case "x", "abc" -> "short"; default -> "other"; }; }
					""");
		}
	}

	@Nested
	class Arithmetic {
		@Test
		void integerOperations() {
			differential("""
					static int add(int a, int b) { return a + b; }
					static int sub(int a, int b) { return a - b; }
					static int mul(int a, int b) { return a * b; }
					static int div(int a, int b) { return a / b; }
					static int rem(int a, int b) { return a % b; }
					static int and(int a, int b) { return a & b; }
					static int or(int a, int b) { return a | b; }
					static int xor(int a, int b) { return a ^ b; }
					static int shl(int a, int b) { return a << b; }
					static int shr(int a, int b) { return a >> b; }
					static int ushr(int a, int b) { return a >>> b; }
					static int neg(int a) { return -a; }
					static int not(int a) { return ~a; }
					static int increments(int a) { a++; a += 5; a -= 300; a += 40000; --a; return a; }
					static int postIncrement(int a) { int b = a++; return b * 1000 + a; }
					static byte toByte(int a) { return (byte) a; }
					static char toChar(int a) { return (char) a; }
					static short toShort(int a) { return (short) a; }
					static int narrowed(int a) { return (byte) a + (short) a + (char) a; }
					static int compound(int a, int b) { return (a + b) * (a - b) ^ (a | b) & ~a; }
					""");
		}

		@Test
		void longOperations() {
			differential("""
					static long add(long a, long b) { return a + b; }
					static long sub(long a, long b) { return a - b; }
					static long mul(long a, long b) { return a * b; }
					static long div(long a, long b) { return a / b; }
					static long rem(long a, long b) { return a % b; }
					static long and(long a, long b) { return a & b; }
					static long or(long a, long b) { return a | b; }
					static long xor(long a, long b) { return a ^ b; }
					static long shl(long a, int b) { return a << b; }
					static long shr(long a, int b) { return a >> b; }
					static long ushr(long a, int b) { return a >>> b; }
					static long neg(long a) { return -a; }
					static long not(long a) { return ~a; }
					static long widen(int a) { return a; }
					static int narrow(long a) { return (int) a; }
					static float toFloat(long a) { return a; }
					static double toDouble(long a) { return a; }
					static long constants(long a) { return a + 1L + 0L + 4294967296L; }
					""");
		}

		@Test
		void floatingPointOperations() {
			differential("""
					static float fadd(float a, float b) { return a + b; }
					static float fsub(float a, float b) { return a - b; }
					static float fmul(float a, float b) { return a * b; }
					static float fdiv(float a, float b) { return a / b; }
					static float frem(float a, float b) { return a % b; }
					static float fneg(float a) { return -a; }
					static double dadd(double a, double b) { return a + b; }
					static double dsub(double a, double b) { return a - b; }
					static double dmul(double a, double b) { return a * b; }
					static double ddiv(double a, double b) { return a / b; }
					static double drem(double a, double b) { return a % b; }
					static double dneg(double a) { return -a; }
					static int floatToInt(float a) { return (int) a; }
					static long floatToLong(float a) { return (long) a; }
					static double floatToDouble(float a) { return a; }
					static int doubleToInt(double a) { return (int) a; }
					static long doubleToLong(double a) { return (long) a; }
					static float doubleToFloat(double a) { return (float) a; }
					static float intToFloat(int a) { return a; }
					static double intToDouble(int a) { return a; }
					static int nanChecks(double a) { return a != a ? 1 : (a == Double.POSITIVE_INFINITY ? 2 : 3); }
					static float constants(float a) { return a + 0f + 1f + 2f + 3.5f; }
					static double doubleConstants(double a) { return a + 0d + 1d + 3.5d; }
					""");
		}
	}

	@Nested
	class StackManipulation {
		@Test
		void duplicationOfEveryShape() {
			differential("""
					int i;
					long l;
					static int si;
					static long sl;
					void bump() { i += 2; }
					static int dup(int a) { int r = si = a; return r + si; }
					static long dup2(long a) { long r = sl = a; return r + sl; }
					static int dupX1(int a) { Example e = new Example(); int r = e.i = a; return r + e.i; }
					static long dup2X1(long a) { Example e = new Example(); long r = e.l = a; return r + e.l; }
					static int dupX2(int a) { int[] arr = new int[2]; int r = arr[1] = a; return r + arr[1]; }
					static long dup2X2(long a) { long[] arr = new long[2]; long r = arr[1] = a; return r + arr[1]; }
					static int dup2Array(int a) { int[] arr = {a, 2}; arr[0] += 7; arr[1]++; return arr[0] * 100 + arr[1]; }
					static long dup2LongArray(long a) { long[] arr = {a, 2}; arr[0] += 7; arr[1]++; return arr[0] * 100 + arr[1]; }
					static int dupInstance(int a) { Example e = new Example(); e.i = a; e.bump(); e.i++; return e.i; }
					static int popValues(int a) { id(a); idLong(a); return si; }
					static int id(int a) { si += a; return a; }
					static long idLong(long a) { sl += a; return a; }
					static int statics(int a) { si = a; sl = a; si++; sl += si; return (int) sl; }
					""");
		}
	}

	@Nested
	class ArrayOperations {
		@Test
		void arraysOfEveryKind() {
			differential("""
					static int create(int n) { int[] a = new int[n % 10]; for (int i = 0; i < a.length; i++) a[i] = i * i; return a.length > 0 ? a[a.length - 1] : -1; }
					static int outOfBounds(int i) { int[] a = {1, 2, 3}; return a[i]; }
					static byte bytes(int v) { byte[] b = new byte[2]; b[0] = (byte) v; return b[0]; }
					static boolean booleans(int v) { boolean[] b = new boolean[1]; b[0] = v != 0; return b[0]; }
					static char chars(int v) { char[] c = new char[1]; c[0] = (char) v; return c[0]; }
					static short shorts(int v) { short[] s = new short[1]; s[0] = (short) v; return s[0]; }
					static long longs(long v) { long[] l = new long[2]; l[1] = v; return l[1] + l[0]; }
					static float floats(float v) { float[] f = new float[2]; f[1] = v; return f[1] + f[0]; }
					static double doubles(double v) { double[] d = new double[2]; d[1] = v; return d[1] + d[0]; }
					static String references(String v) { String[] s = new String[2]; s[1] = v; return s[1] + s[0]; }
					static int lengths(int a) { return new int[a & 7].length + new String[3].length; }
					static int nullLength(String s) { int[] a = s == null ? null : new int[s.length()]; return a.length; }
					static int nullLoad(String s) { int[] a = s == null ? null : new int[1]; return a[0]; }
					static int nullStore(String s) { int[] a = s == null ? null : new int[1]; a[0] = 1; return a[0]; }
					static int multi(int a, int b) { int[][] m = new int[(a & 3) + 1][(b & 3) + 1]; m[0][0] = a; return m.length * 10 + m[0].length + m[0][0]; }
					static int jagged(int a) { int[][] m = new int[3][]; m[1] = new int[]{4, 5}; return m[a & 1] == null ? -1 : m[1][1]; }
					static int[] returned(int n) { return new int[]{n, n + 1}; }
					static int[][] returnedMatrix(int n) { return new int[][]{{n}, {n, n}}; }
					static String[] returnedStrings(String s) { return new String[]{s, s + s}; }
					static Object storeMismatch(int v) { Object[] o = new String[1]; o[0] = v == 0 ? "a" : (Object) v; return o[0]; }
					static int cloned(int n) { int[] a = {n}; int[] b = a.clone(); b[0]++; return a[0] * 100 + b[0]; }
					static int initializers(int n) { int[] a = {n, 1, 2, 3}; long[] b = {n, 2}; return a.length + (int) b[0]; }
					static String asString(int n) { return java.util.Arrays.toString(new int[]{n, n + 1}); }
					static int negativeSize(int n) { return new int[n % 100].length; }
					""");
		}
	}

	@Nested
	class Types {
		@Test
		void castsAndInstanceChecks() {
			differential("""
					static Object make(int k) {
						switch (k & 3) {
							case 0: return null;
							case 1: return "s";
							case 2: return Integer.valueOf(k);
							default: return new int[1];
						}
					}
					static int instances(int k) {
						Object o = make(k);
						return (o instanceof String ? 1 : 0) + (o instanceof Number ? 2 : 0) + (o instanceof CharSequence ? 4 : 0)
							+ (o instanceof int[] ? 8 : 0) + (o instanceof Object[] ? 16 : 0) + (o instanceof Comparable ? 32 : 0) + (o instanceof Object ? 64 : 0);
					}
					static String castString(int k) { return (String) make(k); }
					static Number castNumber(int k) { return (Number) make(k); }
					static CharSequence castCharSequence(int k) { return (CharSequence) make(k); }
					static int[] castIntArray(int k) { return (int[]) make(k); }
					static Object[] castObjectArray(int k) { return (Object[]) make(k); }
					static Comparable<?> castComparable(int k) { return (Comparable<?>) make(k); }
					static Object castObject(int k) { return (Object) make(k); }
					""");
		}

		@Test
		void constants() {
			differential("""
					static Object constants(int a) {
						switch (a & 7) {
							case 0: return 1L;
							case 1: return 1.5f;
							case 2: return 2.5d;
							case 3: return "text";
							case 4: return (byte) 7;
							case 5: return (short) 8;
							case 6: return true;
							default: return 'c';
						}
					}
					static int boxing(int a) { Integer i = a; Long l = (long) a; return i + (int) (long) l; }
					static boolean boxedEquality(int a) { Integer x = a, y = a; return x.equals(y); }
					static String className(int a) { return (a & 1) == 0 ? String.class.getName() : int[].class.getName(); }
					""");
		}
	}

	@Nested
	class Exceptions {
		@Test
		void handlerOrderWithSubclassOfThrown() {
			differential("""
					static class Child extends RuntimeException { }
					static int parentThrown(int a) {
						try { if (a == 0) throw new RuntimeException(); return 0; } catch (Child e) { return 1; } catch (RuntimeException e) { return 2; }
					}
					static int childThrown(int a) {
						try { if (a == 0) throw new Child(); return 0; } catch (Child e) { return 1; } catch (RuntimeException e) { return 2; }
					}
					static int siblingThrown(int a) {
						try { if (a == 0) throw new IllegalStateException(); return 0; } catch (Child e) { return 1; } catch (RuntimeException e) { return 2; }
					}
					static int uncaughtParent(int a) { try { if (a == 0) throw new RuntimeException(); return 0; } catch (Child e) { return 1; } }
					""", "Example$Child");
		}

		@Test
		void thrownAndCaught() {
			differential("""
					static int caught(int a) { try { return 100 / a; } catch (ArithmeticException e) { return -1; } }
					static int finallyFlow(int a) {
						int r = 0;
						try { r += 1; if (a > 0) throw new IllegalStateException("x"); r += 2; } catch (IllegalStateException e) { r += 4; } finally { r += 8; }
						return r;
					}
					static int nestedTries(int a) {
						try {
							try { return 100 / (a & 1); } finally { si += 1; }
						} catch (ArithmeticException e) {
							return -si;
						}
					}
					static int multiCatch(int a) {
						try {
							switch (a & 3) {
								case 0: throw new IllegalArgumentException();
								case 1: throw new UnsupportedOperationException();
								case 2: return "abc".charAt(a);
								default: return java.util.Objects.requireNonNull((String) null).length();
							}
						} catch (IllegalArgumentException | UnsupportedOperationException e) {
							return 1;
						} catch (IndexOutOfBoundsException e) {
							return 2;
						} catch (RuntimeException e) {
							return 3;
						}
					}
					static int uncaught(int a) {
						switch (a & 3) {
							case 0: throw new IllegalStateException();
							case 1: throw new ArithmeticException();
							case 2: { Object o = "s"; return (Integer) o; }
							default: return 1 / (a - a);
						}
					}
					static int throwNull() { RuntimeException e = null; throw e; }
					static int finallyOverrides(int a) { try { return a; } finally { if (a > 0) return -a; } }
					static int synchronizedBlock(String lock, int a) { synchronized (lock) { a++; } return a; }
					static int recursion(int n) { return (n & 7) <= 1 ? 1 : (n & 7) * recursion((n & 7) - 1); }
					static int nullReceiver(String s) { return s.length(); }
					static int nullMessage(String s) { return java.util.Objects.requireNonNull(s, "msg").length(); }
					static int negativeArray(int a) { return new int[a % 100].length; }
					static int storeException(int a) { Object[] o = new String[1]; o[0] = a; return 0; }
					static int castException(int a) { Object o = a; return ((String) o).length(); }
					static int si;
					""");
		}
	}

	@Nested
	class Unmodeled {
		@Test
		void exceptionsThatCannotBeModeledAreUnknown() {
			// Library calls with modeled results give an unknown result when the real call would have thrown.
			differential(Declines.WHEN_JVM_THROWS, """
					static int compare(String a, String b) { return a.compareTo(b); }
					static int stringIndex(String s) { return s.charAt(1); }
					static int parse(String s) { return Integer.parseInt(s); }
					static int huge(int a) { return new int[a].length; }
					static int hugeMatrix(int a) { return new int[a][a].length; }
					""");
		}

		@Test
		void unsupportedCallsAreDeclined() {
			// The evaluator has no model for these, so it gives up instead of guessing.
			differential(Declines.ALWAYS, """
					static Object allocation(int a) { return new Object(); }
					static String methodReference(int a) { java.util.function.Function<Object, String> f = String::valueOf; return f.apply(a); }
					static int tryWithResources(int a) throws Exception {
						try (java.io.ByteArrayInputStream in = new java.io.ByteArrayInputStream(new byte[]{1, 2})) {
							return in.read() + a;
						}
					}
					static int lock(int a) { Object lock = new Object(); synchronized (lock) { a++; } return a; }
					static int messages(int a) { try { Integer.parseInt("x" + a); } catch (NumberFormatException e) { return e.getMessage().length(); } return 0; }
					static int objects(Object o) { return o.hashCode(); }
					static String objectString(Object o) { return o.toString(); }
					""");
		}

		@Test
		void enumsAreDeclined() {
			differential(Declines.ALWAYS, """
					enum Color {
						RED, GREEN;
						Color next() { return values()[(ordinal() + 1) % values().length]; }
					}
					static int ordinals(int a) { return Color.GREEN.ordinal() + Color.valueOf(a == 0 ? "RED" : "GREEN").ordinal() + Color.values().length; }
					static String names(int a) { return Color.values()[a & 1].name() + Color.RED.next().name(); }
					static boolean identity(int a) { return Color.valueOf(a == 0 ? "RED" : "GREEN") == Color.RED; }
					""", "Example$Color");
		}
	}

	@Nested
	class Classes {
		@Test
		void dispatchAndFields() {
			differential("""
					interface Shape {
						int sides();
						default int doubled() { return sides() * 2; }
						static int describe(Shape s) { return s.sides() + 100; }
					}
					static abstract class Base implements Shape {
						int base = 5;
						int twice() { return sides() * 2 + base; }
					}
					static class Tri extends Base {
						public int sides() { return 3; }
						@Override int twice() { return super.twice() + 1; }
					}
					static class Quad extends Base {
						public int sides() { return 4; }
						public int doubled() { return 99; }
					}
					static int dispatch(int a) {
						Shape s = (a & 1) == 0 ? new Tri() : new Quad();
						return s.doubled() + s.sides() + ((Base) s).twice() + Shape.describe(s);
					}
					static int fields(int a) { Tri t = new Tri(); t.base += a; return t.base; }
					static int casts(int a) { Object o = (a & 1) == 0 ? new Tri() : new Quad(); return (o instanceof Tri ? 1 : 0) + (o instanceof Shape ? 2 : 0) + (o instanceof Base ? 4 : 0) + ((Shape) o).sides(); }
					static int badCast(int a) { Object o = (a & 1) == 0 ? new Tri() : new Quad(); return ((Tri) o).sides(); }
					""", "Example$Shape", "Example$Base", "Example$Tri", "Example$Quad");
		}

		@Test
		void defaultMethodResolution() {
			differential("""
					interface A { default int v() { return 1; } }
					interface B extends A { default int v() { return 2; } }
					interface C extends A { }
					interface E extends B { default int v() { return 4; } }
					interface F { default int v() { return 5; } }
					static class Diamond implements B, C { }
					static class Deep implements A, B, E { }
					static class Override implements F { public int v() { return F.super.v() + 10; } }
					static class Inherits extends Deep { }
					static int diamond(int a) { return new Diamond().v() + a; }
					static int deep(int a) { return new Deep().v() + a; }
					static int override(int a) { return new Override().v() + a; }
					static int inherited(int a) { A x = new Inherits(); return x.v() + a; }
					static int viaInterface(int a) { C x = new Diamond(); return x.v() + a; }
					""", "Example$A", "Example$B", "Example$C", "Example$E", "Example$F", "Example$Diamond", "Example$Deep",
					"Example$Override", "Example$Inherits");
		}

		@Test
		void failedInitialization() {
			differential("""
					static int zero;
					static class Bad {
						static int value = 10 / zero;
						static int read() { return value; }
						int instance = 3;
					}
					static int getStatic(int a) { try { return Bad.value + a; } catch (ExceptionInInitializerError e) { return -1; } }
					static int putStatic(int a) { try { Bad.value = a; return 1; } catch (ExceptionInInitializerError e) { return -1; } }
					static int invokeStatic(int a) { try { return Bad.read() + a; } catch (ExceptionInInitializerError e) { return -1; } }
					static int allocation(int a) { try { return new Bad().instance + a; } catch (ExceptionInInitializerError e) { return -1; } }
					static int twice(int a) {
						int r = 0;
						try { r += Bad.value; } catch (ExceptionInInitializerError e) { r += 1; }
						try { r += Bad.value; } catch (NoClassDefFoundError e) { r += 10; }
						return r;
					}
					static int uncaught(int a) { return Bad.value + a; }
					static class Erroring {
						static int value = fail();
						static int fail() { throw new IllegalAccessError("error"); }
					}
					static int errorsAreNotWrapped(int a) {
						try { return Erroring.value; } catch (IllegalAccessError e) { return -1; } catch (ExceptionInInitializerError e) { return -2; }
					}
					""", "Example$Bad", "Example$Erroring");
		}

		@Test
		void exceptionsAcrossCalls() {
			differential("""
					interface Thrower { int call(int a); }
					static class Divider implements Thrower {
						public int call(int a) { return 100 / a; }
						int self(int a) { return call(a) + 1; }
					}
					static int divide(int a) { return 100 / a; }
					static int nested(int a) { try { return divide(a); } catch (ArithmeticException e) { return -1; } }
					static int unwound(int a) { return divide(a) + 1; }
					static int virtual(int a) { Divider d = new Divider(); return d.self(a); }
					static int virtualCaught(int a) { try { return new Divider().self(a); } catch (RuntimeException e) { return -2; } }
					static int interfaceCall(int a) { Thrower t = new Divider(); return t.call(a); }
					static int nullReceiver(int a) { Divider d = a == 0 ? null : new Divider(); return d.self(a); }
					static int nullInterface(int a) { Thrower t = a == 0 ? null : new Divider(); return t.call(a); }
					static int lambdaThrows(int a) { java.util.function.IntUnaryOperator f = x -> 100 / x; return f.applyAsInt(a); }
					static int lambdaCaught(int a) { java.util.function.IntUnaryOperator f = x -> 100 / x; try { return f.applyAsInt(a); } catch (ArithmeticException e) { return -3; } }
					static int constructorThrows(int a) { return new Throwing(a).value; }
					static class Throwing { int value; Throwing(int a) { value = 100 / a; } }
					static int finallyAcrossCalls(int a) { try { return divide(a); } finally { a = 0; } }
					""", "Example$Thrower", "Example$Divider", "Example$Throwing");
		}

		@Test
		void arraysHeldInFields() {
			differential("""
					static int[] table = {5, 6, 7, 8};
					static String[] names = {"a", "b"};
					int[] own = {1, 2};
					static int staticArray(int a) { table[a & 3] += a; return table[0] + table[1] + table[2] + table[3]; }
					static int staticTwice(int a) { table[0] = a; return table[0] + staticArray(1); }
					static String staticStrings(int a) { names[a & 1] = names[0] + a; return names[0] + names[1]; }
					static int instanceArray(int a) { Example e = new Example(); e.own[a & 1] = a; return e.own[0] * 100 + e.own[1]; }
					static int instancesAreIndependent(int a) { Example x = new Example(); Example y = new Example(); x.own[0] = a; return y.own[0] + x.own[0]; }
					static int aliasedInstance(int a) { Example x = new Example(); Example y = x; y.own[1] = a; return x.own[1]; }
					""");
		}

		@Test
		void staticInitialization() {
			differential("""
					static int counter;
					static class Lazy {
						static int value = init();
						static int init() { counter += 10; return 7; }
					}
					static int lazy(int a) { int before = counter; int v = Lazy.value; return before * 100 + counter + v + a; }
					static int twice(int a) { int v = Lazy.value; v += Lazy.value; return v + counter; }
					""", "Example$Lazy");
		}

		@Test
		void lambdas() {
			differential("""
					static int lambdaStatic(int a) { java.util.function.IntUnaryOperator f = x -> x * 2; return f.applyAsInt(a); }
					static int lambdaCapture(int a) { java.util.function.IntUnaryOperator f = x -> x + a; return f.applyAsInt(3); }
					static int supplier(int a) { java.util.function.IntSupplier s = () -> a / (a & 3); return s.getAsInt(); }
					""");
		}
	}

	@Nested
	class Invocations {
		@Test
		void libraryCalls() {
			differential("""
					static String concat(int a, String s) { return s + a + 'c' + 1.5 + true + null; }
					static int strings(String s) { return s.length() + s.indexOf('b') + s.hashCode(); }
					static String builder(int a) { StringBuilder sb = new StringBuilder(); for (int i = 0; i < (a & 7); i++) sb.append(i).append(','); return sb.toString(); }
					static boolean equals(String a, String b) { return a.equals(b); }
					static int math(int a, int b) { return Math.max(a, b) + Math.abs(a) + Math.floorMod(a, b == 0 ? 1 : b); }
					static double mathDouble(double a, double b) { return Math.sqrt(a) + Math.pow(a, b) + Math.floor(b); }
					static String valueOf(int a) { return String.valueOf(a) + Integer.toHexString(a) + Long.toString(a); }
					static int objectArgument(Object o) { return o instanceof String ? 1 : o instanceof Integer ? 2 : o instanceof int[] ? 3 : 0; }
					""");
		}
	}

	/**
	 * Compiles the source as the body of a class, then runs each of its static methods in the JVM and the evaluator.
	 *
	 * @param source
	 * 		Members of the class to compile.
	 * @param nestedClasses
	 * 		Internal names of classes nested in the compiled class, which the methods use.
	 */
	private void differential(@Nonnull String source, @Nonnull String... nestedClasses) {
		differential(Declines.NEVER, source, nestedClasses);
	}

	/**
	 * Compiles the source as the body of a class, then runs each of its static methods in the JVM and the evaluator.
	 *
	 * @param declines
	 * 		Policy for runs the evaluator gives no result for.
	 * @param source
	 * 		Members of the class to compile.
	 * @param nestedClasses
	 * 		Internal names of classes nested in the compiled class, which the methods use.
	 */
	private void differential(@Nonnull Declines declines, @Nonnull String source, @Nonnull String... nestedClasses) {
		compile(source);

		// Collect the compiled classes, including any nested classes, so the evaluator can load them.
		List<JvmClassInfo> classes = new ArrayList<>();
		classes.add(get(CLASS_NAME));
		for (String nested : nestedClasses)
			classes.add(get(nested));

		// Wrap them up in a workspace.
		Workspace workspace = TestClassUtils.fromBundle(TestClassUtils.fromClasses(classes.toArray(JvmClassInfo[]::new)));
		JvmTransformerContext context = new JvmTransformerContext(workspace, workspace.getPrimaryResource(), Collections.emptyList());
		ReInterpreter interpreter = context.newInterpreter(new InheritanceGraph(workspace));
		Map<String, byte[]> code = new TreeMap<>();
		for (JvmClassInfo cls : classes)
			code.put(cls.getName().replace('/', '.'), cls.getBytecode());

		// Run each method with each combination of sample arguments, comparing the JVM result to the evaluator result.
		List<String> mismatches = new ArrayList<>();
		List<String> declined = new ArrayList<>();
		int runs = 0;
		int allowedDeclines = 0;
		Method[] methods = load(code).getDeclaredMethods();
		Arrays.sort(methods, Comparator.comparing(Method::getName));
		for (Method method : methods) {
			if (!Modifier.isStatic(method.getModifiers()) || method.isSynthetic())
				continue;

			// The JVM must be able to run the method for there to be anything to compare to.
			String desc = Type.getMethodDescriptor(method);
			for (Object[] arguments : argumentTuples(method.getParameterTypes())) {
				runs++;
				Object expected = run(load(code), method, arguments);
				Evaluator evaluator = new Evaluator(workspace, interpreter, new FieldCacheManager(), MAX_STEPS, false, true);

				// The same object passed twice is the same value for the evaluator too.
				Map<Object, ReValue> valueByObject = new IdentityHashMap<>();
				List<ReValue> values = new ArrayList<>();
				for (int i = 0; i < arguments.length; i++) {
					Class<?> type = method.getParameterTypes()[i];
					values.add(type.isPrimitive() ? Values.toValue(arguments[i], type) :
							valueByObject.computeIfAbsent(arguments[i], o -> Values.toValue(o, type)));
				}

				// The evaluator may give a result, throw an exception, or decline to give a result.
				//  - If it gives a result or throws, it must match what the JVM did.
				//  - If it declines, the policy determines whether that is allowed.
				EvaluationResult result = evaluator.evaluate(CLASS_NAME, method.getName(), desc, null, values);
				String call = method.getName() + Arrays.deepToString(arguments);
				String declinedReason = null;
				Object actual = NOTHING;
				switch (result) {
					case EvaluationYieldResult(ReValue value) -> {
						// A null reference is a known result, even when the value type has no content to know.
						if (value.hasKnownValue() || (value instanceof ObjectValue object && object.isNull()))
							actual = Values.asTypedObject(value, method.getReturnType());
						else
							declinedReason = "gave an unknown value";
					}
					case EvaluationThrowsResult(ReValue exception) ->
							actual = new Thrown(Objects.requireNonNull(exception.type()).getInternalName());
					case EvaluationFailureResult failure -> declinedReason = "failed: " + failure.reason();
				}
				if (declinedReason != null) {
					boolean allowed = declines == Declines.ALWAYS || (declines == Declines.WHEN_JVM_THROWS && expected instanceof Thrown);
					if (allowed)
						allowedDeclines++;
					else
						declined.add(call + " " + declinedReason);
				}
				if (actual != NOTHING && !same(expected, actual))
					mismatches.add(call + " expected " + render(expected) + " but evaluator gave " + render(actual));
			}
		}

		// Any result the evaluator does give must match what the JVM did.
		assertThat(runs).as("Runs").isGreaterThan(0);
		assertThat(mismatches).as("Mismatches").isEmpty();
		assertThat(declined).as("Declined runs").isEmpty();
		if (declines == Declines.ALWAYS)
			assertThat(allowedDeclines).as("Declined runs").isEqualTo(runs);
	}

	/**
	 * @param code
	 * 		Bytecode of the sample class and any nested classes.
	 *
	 * @return Loaded class.
	 */
	@Nonnull
	private static Class<?> load(@Nonnull Map<String, byte[]> code) {
		ClassLoader loader = new ClassLoader(EvaluatorDifferentialTest.class.getClassLoader()) {
			@Override
			protected Class<?> findClass(String name) throws ClassNotFoundException {
				byte[] bytes = code.get(name);
				if (bytes == null)
					throw new ClassNotFoundException(name);
				return defineClass(name, bytes, 0, bytes.length);
			}
		};
		try {
			return loader.loadClass(CLASS_NAME);
		} catch (ClassNotFoundException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * @param type
	 * 		Loaded class containing the method.
	 * @param method
	 * 		Method to run, from any loading of the class.
	 * @param arguments
	 * 		Arguments to pass.
	 *
	 * @return Result of the call, or a {@link Thrown} of the exception type it threw.
	 */
	@Nullable
	private static Object run(@Nonnull Class<?> type, @Nonnull Method method, @Nonnull Object[] arguments) {
		try {
			Method target = type.getDeclaredMethod(method.getName(), method.getParameterTypes());
			target.setAccessible(true);
			return target.invoke(null, arguments);
		} catch (InvocationTargetException ex) {
			return new Thrown(Type.getInternalName(ex.getCause().getClass()));
		} catch (ReflectiveOperationException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * @param types
	 * 		Parameter types of a method.
	 *
	 * @return Argument lists to call the method with, every combination of samples for each type.
	 */
	@Nonnull
	private static List<Object[]> argumentTuples(@Nonnull Class<?>[] types) {
		List<Object[]> tuples = new ArrayList<>();
		tuples.add(new Object[0]);
		for (Class<?> type : types) {
			List<Object> pool = poolOf(type);

			// Many parameters would be a lot of tuples, so only the start of each pool is used.
			if (types.length > 2)
				pool = pool.subList(0, Math.min(pool.size(), 4));

			List<Object[]> extended = new ArrayList<>();
			for (Object[] tuple : tuples) {
				for (Object sample : pool) {
					Object[] next = Arrays.copyOf(tuple, tuple.length + 1);
					next[tuple.length] = sample;
					extended.add(next);
				}
			}
			tuples = extended;
		}
		return tuples;
	}

	@Nonnull
	private static List<Object> poolOf(@Nonnull Class<?> type) {
		if (type == boolean.class) return BOOLEANS;
		if (type == char.class) return CHARS;
		if (type == byte.class) return BYTES;
		if (type == short.class) return SHORTS;
		if (type == int.class) return INTS;
		if (type == long.class) return LONGS;
		if (type == float.class) return FLOATS;
		if (type == double.class) return DOUBLES;
		if (type == String.class) return STRINGS;
		if (type == Object.class) return OBJECTS;
		throw new IllegalArgumentException("No samples for " + type.getName());
	}

	private static boolean same(@Nullable Object expected, @Nullable Object actual) {
		// Boxed floating point values are equal for the same bits, except for different NaNs.
		// Arrays are equal by content.
		return Objects.deepEquals(expected, actual);
	}

	@Nonnull
	private static String render(@Nullable Object value) {
		if (value == null) return "null";
		if (value.getClass().isArray()) return Arrays.deepToString(new Object[]{value});
		return value + " (" + value.getClass().getSimpleName() + ")";
	}

	/**
	 * Policy for runs that the evaluator declines to give a result for.
	 */
	private enum Declines {
		/** The evaluator must give a result for every run. */
		NEVER,
		/** The evaluator may decline a run that throws in the JVM, but not any other. */
		WHEN_JVM_THROWS,
		/** The evaluator must decline every run. */
		ALWAYS
	}

	/**
	 * Result of a call that threw.
	 *
	 * @param type
	 * 		Internal name of the thrown exception's class.
	 */
	private record Thrown(@Nonnull String type) {}
}
