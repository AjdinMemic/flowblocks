package at.fhcampus.flowblocks.core;

/**
 * Decorator around every step execution. Interceptors form a chain: each one may add behaviour before and
 * after {@link StepInvocation#proceed()}, change nothing, or not proceed at all (e.g. dry run).
 * Typical uses: timing, audit, dry run, caching, access checks.
 *
 * <pre>
 * public final class TimingInterceptor implements StepInterceptor {
 *     public void around(StepInvocation call) throws Exception {
 *         long t0 = System.nanoTime();
 *         try { call.proceed(); }
 *         finally { call.context().log("took " + (System.nanoTime() - t0) / 1_000_000 + " ms"); }
 *     }
 * }
 * </pre>
 */
@FunctionalInterface
public interface StepInterceptor {

    void around(StepInvocation invocation) throws Exception;
}
