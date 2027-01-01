package software.coley.recaf.util.io;

import com.sun.net.httpserver.HttpServer;
import jakarta.annotation.Nonnull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import software.coley.recaf.info.ApkFileInfo;
import software.coley.recaf.info.ArscFileInfo;
import software.coley.recaf.info.BinaryXmlFileInfo;
import software.coley.recaf.info.DexFileInfo;
import software.coley.recaf.info.FileInfo;
import software.coley.recaf.info.JModFileInfo;
import software.coley.recaf.info.JarFileInfo;
import software.coley.recaf.info.TextFileInfo;
import software.coley.recaf.info.WarFileInfo;
import software.coley.recaf.info.ZipFileInfo;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.io.StringWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;

/**
 * Tests for {@link IOUtil}.
 */
class IOUtilTest {
	private static final String UNICODE_TEXT = "héllo wörld ✓\nsecond line\nthird";

	@TempDir
	Path tempDir;

	@Test
	void closeQuietlySwallowsCloseFailuresAndNull() {
		AtomicInteger closes = new AtomicInteger();
		Closeable failingCloseable = () -> {
			closes.incrementAndGet();
			throw new IOException("close failed");
		};
		AutoCloseable failingAutoCloseable = () -> {
			closes.incrementAndGet();
			throw new Exception("close failed");
		};

		// Failures are swallowed, and the resource is still closed exactly once.
		IOUtil.closeQuietly(failingCloseable);
		IOUtil.closeQuietly(failingAutoCloseable);
		assertThat(closes).hasValue(2);

		// Passing null is a no-op.
		IOUtil.closeQuietly((Closeable) null);
		IOUtil.closeQuietly((AutoCloseable) null);
	}

	@ParameterizedTest
	@ValueSource(ints = {0, 1, 7, 16384, 16385, 50000})
	void toByteArrayReadsWholeStream(int size) throws IOException {
		byte[] data = sequence(size);
		assertThat(IOUtil.toByteArray(new ByteArrayInputStream(data))).isEqualTo(data);
		assertThat(IOUtil.toByteArray(new ByteArrayInputStream(data), new byte[3])).isEqualTo(data);
	}

	@Test
	void toByteArrayIsCorrectWhenAvailableIsWrong() throws IOException {
		byte[] data = sequence(100);

		// Over-reporting should not leave trailing garbage, under-reporting should not truncate.
		assertThat(IOUtil.toByteArray(streamReportingAvailable(data, 5000))).isEqualTo(data);
		assertThat(IOUtil.toByteArray(streamReportingAvailable(data, 0))).isEqualTo(data);
		assertThat(IOUtil.toByteArray(streamReportingAvailable(data, 10))).isEqualTo(data);

		// A stream that cannot report availability should fall back to a default size.
		InputStream throwing = new InputStream() {
			private final InputStream delegate = new ByteArrayInputStream(data);

			@Override
			public int read() throws IOException {
				return delegate.read();
			}

			@Override
			public int available() throws IOException {
				throw new IOException("unsupported");
			}
		};
		assertThat(IOUtil.toByteArray(throwing)).isEqualTo(data);
	}

	@Test
	void toByteArrayHandlesShortReads() throws IOException {
		byte[] data = sequence(1000);
		InputStream oneByteAtATime = new ByteArrayInputStream(data) {
			@Override
			public synchronized int read(byte[] b, int off, int len) {
				// Only read one byte at a time, even if the caller asks for more.
				// The utility should still end up reading the whole stream.
				return super.read(b, off, Math.min(len, 1));
			}
		};
		assertThat(IOUtil.toByteArray(oneByteAtATime)).isEqualTo(data);
	}

	@Test
	void toStringDecodesUsingCharset() throws IOException {
		// Default is UTF-8.
		byte[] utf8 = UNICODE_TEXT.getBytes(StandardCharsets.UTF_8);
		assertThat(IOUtil.toString(new ByteArrayInputStream(utf8))).isEqualTo(UNICODE_TEXT);

		// Explicit charsets are honored.
		for (Charset charset : new Charset[]{StandardCharsets.UTF_16LE, StandardCharsets.UTF_16BE, StandardCharsets.UTF_8}) {
			byte[] encoded = UNICODE_TEXT.getBytes(charset);
			assertThat(IOUtil.toString(new ByteArrayInputStream(encoded), charset)).isEqualTo(UNICODE_TEXT);
			assertThat(IOUtil.toString(new ByteArrayInputStream(encoded), charset, new char[2])).isEqualTo(UNICODE_TEXT);
		}
		assertThat(IOUtil.toString(new ByteArrayInputStream(utf8), new char[2])).isEqualTo(UNICODE_TEXT);

		// Decoding with the wrong charset should differ, showing the charset parameter is not ignored.
		assertThat(IOUtil.toString(new ByteArrayInputStream(utf8), StandardCharsets.ISO_8859_1)).isNotEqualTo(UNICODE_TEXT);
		assertThat(IOUtil.toString(new ByteArrayInputStream(new byte[0]))).isEmpty();
	}

	@Test
	void copyStreamToStreamWithAnyBufferSize() throws IOException {
		byte[] data = sequence(40000);
		ByteArrayOutputStream defaultBuffer = new ByteArrayOutputStream();
		IOUtil.copy(new ByteArrayInputStream(data), defaultBuffer);
		assertThat(defaultBuffer.toByteArray()).isEqualTo(data);

		ByteArrayOutputStream tinyBuffer = new ByteArrayOutputStream();
		IOUtil.copy(new ByteArrayInputStream(data), tinyBuffer, new byte[7]);
		assertThat(tinyBuffer.toByteArray()).isEqualTo(data);
	}

	@Test
	void copyReaderToWriterWithAnyBufferSize() throws IOException {
		StringWriter defaultBuffer = new StringWriter();
		IOUtil.copy(new StringReader(UNICODE_TEXT), defaultBuffer);
		assertThat(defaultBuffer).hasToString(UNICODE_TEXT);

		StringWriter tinyBuffer = new StringWriter();
		IOUtil.copy(new StringReader(UNICODE_TEXT), tinyBuffer, new char[3]);
		assertThat(tinyBuffer).hasToString(UNICODE_TEXT);
	}

	@Test
	void copyStreamToWriterOverloadsAgree() throws IOException {
		byte[] utf8 = UNICODE_TEXT.getBytes(StandardCharsets.UTF_8);
		byte[] utf16 = UNICODE_TEXT.getBytes(StandardCharsets.UTF_16LE);

		// Overloads without a charset assume UTF-8.
		StringWriter implicitCharset = new StringWriter();
		IOUtil.copy(new ByteArrayInputStream(utf8), implicitCharset);
		assertThat(implicitCharset).hasToString(UNICODE_TEXT);
		StringWriter implicitCharsetWithBuffer = new StringWriter();
		IOUtil.copy(new ByteArrayInputStream(utf8), implicitCharsetWithBuffer, new char[2]);
		assertThat(implicitCharsetWithBuffer).hasToString(UNICODE_TEXT);

		// Overloads with a charset honor it.
		StringWriter explicitCharset = new StringWriter();
		IOUtil.copy(new ByteArrayInputStream(utf16), StandardCharsets.UTF_16LE, explicitCharset);
		assertThat(explicitCharset).hasToString(UNICODE_TEXT);
		StringWriter explicitCharsetWithBuffer = new StringWriter();
		IOUtil.copy(new ByteArrayInputStream(utf16), explicitCharsetWithBuffer, StandardCharsets.UTF_16LE, new char[2]);
		assertThat(explicitCharsetWithBuffer).hasToString(UNICODE_TEXT);
	}

	@Test
	void toBufferedReaderFromStreamReadsContent() throws IOException {
		byte[] utf8 = UNICODE_TEXT.getBytes(StandardCharsets.UTF_8);
		byte[] utf16 = UNICODE_TEXT.getBytes(StandardCharsets.UTF_16BE);
		String[] lines = UNICODE_TEXT.split("\n");

		// Every overload should produce a reader yielding the same lines.
		assertThat(readLines(IOUtil.toBufferedReader(new ByteArrayInputStream(utf8))))
				.containsExactly(lines);
		assertThat(readLines(IOUtil.toBufferedReader(new ByteArrayInputStream(utf16), StandardCharsets.UTF_16BE)))
				.containsExactly(lines);
		assertThat(readLines(IOUtil.toBufferedReader(new ByteArrayInputStream(utf16), StandardCharsets.UTF_16BE, 8)))
				.containsExactly(lines);
		assertThat(readLines(IOUtil.toBufferedReader(new ByteArrayInputStream(utf16), StandardCharsets.UTF_16BE, new char[4])))
				.containsExactly(lines);
	}

	@Test
	void toBufferedReaderFromReaderUsesSuppliedBuffer() throws IOException {
		String[] lines = UNICODE_TEXT.split("\n");
		InputStreamReader streamReader = new InputStreamReader(new ByteArrayInputStream(UNICODE_TEXT.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
		assertThat(readLines(IOUtil.toBufferedReader(streamReader))).containsExactly(lines);

		// The caller-provided buffer is swapped in, so a tiny one should still read everything correctly.
		assertThat(readLines(IOUtil.toBufferedReader(new StringReader(UNICODE_TEXT), new char[4]))).containsExactly(lines);
		assertThat(readLines(IOUtil.toBufferedReader(new StringReader(UNICODE_TEXT), 4))).containsExactly(lines);
		assertThat(readLines(IOUtil.toBufferedReader(new StringReader(UNICODE_TEXT)))).containsExactly(lines);
		assertThat(readLines(IOUtil.toBufferedReader(newStreamReader(), new char[4]))).containsExactly(lines);
		assertThat(readLines(IOUtil.toBufferedReader(newStreamReader(), 4))).containsExactly(lines);
	}

	@Test
	void toBufferedReaderReusesExistingBufferedReaders() {
		// Re-wrapping a buffered reader would needlessly add another layer of buffering.
		BufferedReader existing = new BufferedReader(new StringReader(UNICODE_TEXT));
		assertSame(existing, IOUtil.toBufferedReader((Reader) existing));
		assertSame(existing, IOUtil.toBufferedReader((Reader) existing, 4));
		assertSame(existing, IOUtil.toBufferedReader((Reader) existing, new char[4]));
	}

	@ParameterizedTest
	@CsvSource(nullValues = "null", value = {
			"Foo.class, class",
			"a.b.c, c",
			"archive.tar.gz, gz",
			"noextension, null",
			"trailingdot., null",
			".hidden, null",
			"'', null",
			"a.b, b",
			"dir.d/file, null",
			"dir.d\\file, null",
			"dir.d/file.txt, txt",
			"dir.d\\file.txt, txt",
			"dir/.hidden, null",
			"dir/.hidden.txt, txt",
			"dir.d/, null",
	})
	void getExtensionFromName(String name, String expected) {
		assertThat(IOUtil.getExtension(name)).isEqualTo(expected);
	}

	@Test
	void getExtensionFromPathIgnoresDirectoryNames() {
		assertThat(IOUtil.getExtension(Path.of("some.dir", "file.jar"))).isEqualTo("jar");
		assertThat(IOUtil.getExtension(Path.of("some.dir", "file"))).isNull();
	}

	@Test
	void getExtensionFromFileInfoMatchesType() {
		assertThat(IOUtil.getExtensionFromFileInfo(mock(ApkFileInfo.class))).isEqualTo("apk");
		assertThat(IOUtil.getExtensionFromFileInfo(mock(ArscFileInfo.class))).isEqualTo("arsc");
		assertThat(IOUtil.getExtensionFromFileInfo(mock(BinaryXmlFileInfo.class))).isEqualTo("xml");
		assertThat(IOUtil.getExtensionFromFileInfo(mock(DexFileInfo.class))).isEqualTo("dex");
		assertThat(IOUtil.getExtensionFromFileInfo(mock(JarFileInfo.class))).isEqualTo("jar");
		assertThat(IOUtil.getExtensionFromFileInfo(mock(JModFileInfo.class))).isEqualTo("jmod");
		assertThat(IOUtil.getExtensionFromFileInfo(mock(WarFileInfo.class))).isEqualTo("war");
		assertThat(IOUtil.getExtensionFromFileInfo(mock(ZipFileInfo.class))).isEqualTo("zip");

		// Types with no dedicated extension, and null, yield nothing.
		assertThat(IOUtil.getExtensionFromFileInfo(mock(TextFileInfo.class))).isNull();
		assertThat(IOUtil.getExtensionFromFileInfo(mock(FileInfo.class))).isNull();
		assertThat(IOUtil.getExtensionFromFileInfo(null)).isNull();
	}

	@Test
	void copyFromFileUrl() throws IOException {
		byte[] data = sequence(50000);
		Path source = Files.write(tempDir.resolve("source.bin"), data);
		URL url = source.toUri().toURL();

		ByteArrayOutputStream withDefaultBuffer = new ByteArrayOutputStream();
		IOUtil.copy(url, withDefaultBuffer, 1000, 1000);
		assertThat(withDefaultBuffer.toByteArray()).isEqualTo(data);

		ByteArrayOutputStream withTinyBuffer = new ByteArrayOutputStream();
		IOUtil.copy(url, withTinyBuffer, new byte[5], 1000, 1000);
		assertThat(withTinyBuffer.toByteArray()).isEqualTo(data);

		Path targetA = tempDir.resolve("a.bin");
		IOUtil.copy(url, targetA, 1000, 1000);
		assertThat(targetA).hasBinaryContent(data);

		Path targetB = tempDir.resolve("b.bin");
		IOUtil.copy(url, targetB, new byte[5], 1000, 1000);
		assertThat(targetB).hasBinaryContent(data);
	}

	@Test
	void copyFromMissingUrlFails() throws IOException {
		URL missing = tempDir.resolve("missing.bin").toUri().toURL();
		assertThatThrownBy(() -> IOUtil.copy(missing, new ByteArrayOutputStream(), 1000, 1000))
				.isInstanceOf(IOException.class);
	}

	@Test
	void copyFromHttpUrl() throws Exception {
		byte[] data = sequence(30000);
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/data", exchange -> {
			exchange.sendResponseHeaders(200, data.length);
			try (var body = exchange.getResponseBody()) {
				body.write(data);
			}
		});
		server.start();
		try {
			URL url = URI.create("http://" + InetAddress.getLoopbackAddress().getHostAddress() + ":" +
					server.getAddress().getPort() + "/data").toURL();
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			IOUtil.copy(url, out, 5000, 5000);
			assertThat(out.toByteArray()).isEqualTo(data);
		} finally {
			server.stop(0);
		}
	}

	@Test
	void copyFromHttpUrlHonorsReadTimeout() throws Exception {
		// The handler stalls before responding, so the read timeout is what ends the request.
		ExecutorService executor = Executors.newSingleThreadExecutor();
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.setExecutor(executor);
		server.createContext("/slow", exchange -> {
			try {
				Thread.sleep(5000);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				return;
			}
			exchange.sendResponseHeaders(200, -1);
			exchange.close();
		});
		server.start();
		try {
			URL url = URI.create("http://" + InetAddress.getLoopbackAddress().getHostAddress() + ":" +
					server.getAddress().getPort() + "/slow").toURL();
			assertThatThrownBy(() -> IOUtil.copy(url, new ByteArrayOutputStream(), 5000, 150))
					.isInstanceOf(SocketTimeoutException.class);
		} finally {
			server.stop(0);
			executor.shutdownNow();
		}
	}

	@Test
	void defaultFileSystemDetection() throws IOException {
		assertThat(IOUtil.isOnDefaultFileSystem(tempDir)).isTrue();
		try (FileSystem zipFs = newZipFileSystem()) {
			assertThat(IOUtil.isOnDefaultFileSystem(zipFs.getPath("/x"))).isFalse();
		}
	}

	@Test
	void isRegularFileDistinguishesFilesFromDirectoriesAndMissing() throws IOException {
		Path file = Files.writeString(tempDir.resolve("file.txt"), "x");
		assertThat(IOUtil.isRegularFile(file)).isTrue();
		assertThat(IOUtil.isRegularFile(tempDir)).isFalse();
		assertThat(IOUtil.isRegularFile(tempDir.resolve("missing"))).isFalse();

		// The non-default file system takes a different code path.
		try (FileSystem zipFs = newZipFileSystem()) {
			Path inner = Files.writeString(zipFs.getPath("/inner.txt"), "x");
			Path dir = Files.createDirectory(zipFs.getPath("/dir"));
			assertThat(IOUtil.isRegularFile(inner)).isTrue();
			assertThat(IOUtil.isRegularFile(dir)).isFalse();
			assertThat(IOUtil.isRegularFile(zipFs.getPath("/missing"))).isFalse();
		}
	}

	@Test
	void cleanDirectoryRemovesNestedContent() throws IOException {
		Path root = Files.createDirectory(tempDir.resolve("root"));
		Path nestedFile = Files.writeString(Files.createDirectories(root.resolve("a/b")).resolve("f.txt"), "x");
		Path topFile = Files.writeString(root.resolve("top.txt"), "x");
		Path emptyDir = Files.createDirectory(root.resolve("empty"));

		IOUtil.cleanDirectory(root);
		assertThat(nestedFile).doesNotExist();
		assertThat(topFile).doesNotExist();
		assertThat(emptyDir).doesNotExist();
		assertThat(root.resolve("a")).doesNotExist();
		assertThatThrownBy(() -> IOUtil.cleanDirectory(tempDir.resolve("never-existed")))
				.isInstanceOf(NoSuchFileException.class);
	}

	@Test
	void deleteQuietlyRemovesFilesAndTreesOnDefaultFileSystem() throws IOException {
		Path file = Files.writeString(tempDir.resolve("file.txt"), "x");
		IOUtil.deleteQuietly(file);
		assertThat(file).doesNotExist();

		Path tree = tempDir.resolve("tree");
		Path nested = Files.writeString(Files.createDirectories(tree.resolve("a/b")).resolve("f.txt"), "x");
		IOUtil.deleteQuietly(tree);
		assertThat(nested).doesNotExist();
		assertThat(tree).doesNotExist();

		// Same for the File overload.
		File fileTree = tempDir.resolve("file-tree").toFile();
		Path nestedInFile = Files.writeString(Files.createDirectories(fileTree.toPath().resolve("c")).resolve("f.txt"), "x");
		IOUtil.deleteQuietly(fileTree);
		assertThat(nestedInFile).doesNotExist();
		assertThat(fileTree).doesNotExist();
	}

	@Test
	void deleteQuietlyIgnoresMissingPaths() {
		IOUtil.deleteQuietly(tempDir.resolve("missing"));
		IOUtil.deleteQuietly(tempDir.resolve("missing").toFile());
	}

	@Test
	void deleteQuietlyRemovesFilesAndTreesOnNonDefaultFileSystem() throws IOException {
		try (FileSystem zipFs = newZipFileSystem()) {
			Path file = Files.writeString(zipFs.getPath("/file.txt"), "x");
			IOUtil.deleteQuietly(file);
			assertThat(file).doesNotExist();

			Path nested = Files.writeString(Files.createDirectories(zipFs.getPath("/tree/a")).resolve("f.txt"), "x");
			IOUtil.deleteQuietly(zipFs.getPath("/tree"));
			assertThat(nested).doesNotExist();
			assertThat(zipFs.getPath("/tree")).doesNotExist();

			// Missing paths and failures are silent here as well.
			IOUtil.deleteQuietly(zipFs.getPath("/missing"));
		}
	}

	@Test
	void readFirstNBytesReadsPrefix() throws IOException {
		byte[] data = sequence(100);
		Path file = Files.write(tempDir.resolve("data.bin"), data);
		assertThat(IOUtil.readFirstNBytes(file, 4)).containsExactly(Arrays.copyOf(data, 4));
		assertThat(IOUtil.readFirstNBytes(file, 0)).isEmpty();
		assertThat(IOUtil.readHeader(file)).containsExactly(Arrays.copyOf(data, 16));

		// Files shorter than the request leave the remainder of the result zeroed.
		Path shortFile = Files.write(tempDir.resolve("short.bin"), new byte[]{1, 2, 3});
		assertThat(IOUtil.readHeader(shortFile)).hasSize(16).startsWith(1, 2, 3).endsWith(0);
		assertThat(IOUtil.readFirstNBytes(Files.write(tempDir.resolve("empty.bin"), new byte[0]), 4))
				.containsExactly(0, 0, 0, 0);

		assertThatThrownBy(() -> IOUtil.readHeader(tempDir.resolve("missing.bin")))
				.isInstanceOf(NoSuchFileException.class);
	}

	/**
	 * @return New ZIP file system in the temporary directory.
	 *
	 * @throws IOException
	 * 		When creation fails.
	 */
	@Nonnull
	private FileSystem newZipFileSystem() throws IOException {
		return FileSystems.newFileSystem(tempDir.resolve("fs-" + System.nanoTime() + ".zip"), Map.of("create", "true"));
	}

	/**
	 * @return New stream reader for {@link #UNICODE_TEXT} using UTF-8.
	 */
	@Nonnull
	private static InputStreamReader newStreamReader() {
		return new InputStreamReader(new ByteArrayInputStream(UNICODE_TEXT.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
	}

	/**
	 * @param reader
	 * 		Reader to read all lines from.
	 *
	 * @return All lines read from the reader.
	 *
	 * @throws IOException
	 * 		When reading fails.
	 */
	@Nonnull
	private static String[] readLines(@Nonnull BufferedReader reader) throws IOException {
		try (reader) {
			return reader.lines().toArray(String[]::new);
		}
	}

	/**
	 * @param size
	 * 		Size of the sequence to generate.
	 *
	 * @return Byte array of the given size with a repeating sequence of bytes.
	 */
	@Nonnull
	private static byte[] sequence(int size) {
		byte[] data = new byte[size];
		for (int i = 0; i < size; i++)
			data[i] = (byte) (i * 31 + 7);
		return data;
	}

	/**
	 * @return Stream of the given data which reports a fixed, possibly inaccurate, value from {@code available()}.
	 */
	@Nonnull
	private static InputStream streamReportingAvailable(@Nonnull byte[] data, int reported) {
		return new ByteArrayInputStream(data) {
			@Override
			public synchronized int available() {
				return reported;
			}
		};
	}
}
