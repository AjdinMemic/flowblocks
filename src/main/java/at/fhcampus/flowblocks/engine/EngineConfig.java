package at.fhcampus.flowblocks.engine;

import java.nio.file.Path;
import java.time.Clock;
import java.util.function.Function;

/**
 * Engine configuration.
 *
 * @param workDir        base directory for relative file parameters
 * @param secretResolver resolves {@code ${secret:NAME}} placeholders (default: environment variables)
 * @param maxThreads     how many runs may execute in parallel
 * @param clock          source of "today" for date functions (fixed clock = reproducible runs and tests)
 */
public record EngineConfig(Path workDir, Function<String, String> secretResolver, int maxThreads, Clock clock) {

    public static EngineConfig defaults() {
        return new EngineConfig(Path.of("."), System::getenv, 4, Clock.systemDefaultZone());
    }

    public EngineConfig withWorkDir(Path dir) {
        return new EngineConfig(dir, secretResolver, maxThreads, clock);
    }

    public EngineConfig withSecrets(Function<String, String> resolver) {
        return new EngineConfig(workDir, resolver, maxThreads, clock);
    }

    public EngineConfig withClock(Clock newClock) {
        return new EngineConfig(workDir, secretResolver, maxThreads, newClock);
    }
}
