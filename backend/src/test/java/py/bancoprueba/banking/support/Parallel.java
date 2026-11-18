package py.bancoprueba.banking.support;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.IntFunction;

/**
 * Runs tasks at the same moment: every thread is ready and waits on a latch, then the latch opens for all of them.
 * A timeout turns a deadlock into a failed test instead of a build that never ends.
 */
public final class Parallel {

	private Parallel() {
	}

	/** Runs {@code count} tasks together; the results come back in task order. */
	public static <T> List<T> together(int count, IntFunction<Callable<T>> task, Duration timeout) {
		ExecutorService pool = Executors.newFixedThreadPool(count);
		try {
			CountDownLatch ready = new CountDownLatch(count);
			CountDownLatch go = new CountDownLatch(1);
			List<Future<T>> futures = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				Callable<T> work = task.apply(i);
				futures.add(pool.submit(() -> {
					ready.countDown();
					go.await();
					return work.call();
				}));
			}
			if (!ready.await(30, TimeUnit.SECONDS)) {
				throw new AssertionError("The threads did not get ready");
			}
			go.countDown();
			List<T> results = new ArrayList<>();
			long deadline = System.nanoTime() + timeout.toNanos();
			for (Future<T> future : futures) {
				results.add(future.get(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS));
			}
			return results;
		}
		catch (TimeoutException e) {
			throw new AssertionError("The parallel tasks did not finish in " + timeout + " (deadlock?)", e);
		}
		catch (ExecutionException e) {
			throw new AssertionError("A parallel task failed: " + e.getCause(), e.getCause());
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new AssertionError("Interrupted", e);
		}
		finally {
			pool.shutdownNow();
		}
	}

}
