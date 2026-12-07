package software.coley.recaf.ui;

import javafx.application.Platform;
import org.junit.jupiter.api.BeforeAll;
import software.coley.recaf.util.TestEnvironment;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Ensures child classes are marked as test env via {@link TestEnvironment#isTestEnv()}.
 *
 * @author Matt Coley
 */
public class BaseFxTest {
	private static boolean fxAvailable;
	private static boolean fxStarted;

	@BeforeAll
	static void setup() {
		TestEnvironment.initTestEnv();
		startFx();

		// Constructing most FX controls blocks forever when the platform is not running, so skip instead.
		assumeTrue(fxAvailable, "FX platform unavailable");
	}

	/**
	 * Starts the JavaFX platform if no test class has done so yet.
	 */
	private static synchronized void startFx() {
		if (fxStarted)
			return;
		fxStarted = true;

		try {
			CountDownLatch started = new CountDownLatch(1);
			Platform.startup(() -> {
				// Tests show and hide windows. Without this the platform shuts down when the last one is hidden,
				// and it cannot be started again, which would hang every later test that uses it.
				Platform.setImplicitExit(false);
				started.countDown();
			});
			fxAvailable = started.await(10, TimeUnit.SECONDS);
		} catch (IllegalStateException e) {
			// Already running
			fxAvailable = true;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			fxAvailable = false;
		} catch (Throwable t) {
			fxAvailable = false;
		}
	}

	/**
	 * Runs the given action on the FX thread and waits for it to complete.
	 *
	 * @param action
	 * 		Action to run.
	 */
	protected static void runOnFx(Runnable action) {
		AtomicReference<Throwable> error = new AtomicReference<>();
		CountDownLatch done = new CountDownLatch(1);
		Platform.runLater(() -> {
			try {
				action.run();
			} catch (Throwable t) {
				error.set(t);
			} finally {
				done.countDown();
			}
		});

		try {
			assertTrue(done.await(30, TimeUnit.SECONDS), "FX task timed out");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}

		// Rethrow on the test thread so the failure is reported against the test.
		Throwable t = error.get();
		if (t instanceof RuntimeException re) throw re;
		if (t instanceof Error err) throw err;
		if (t != null) throw new IllegalStateException(t);
	}
}
