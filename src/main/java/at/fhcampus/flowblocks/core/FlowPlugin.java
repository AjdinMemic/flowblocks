package at.fhcampus.flowblocks.core;

import java.util.List;

/**
 * The extension point for other teams. A plugin can contribute any combination of
 * blocks, assistant rules, step interceptors, run observers and data sources/sinks.
 * All methods are optional. Discovered via {@link java.util.ServiceLoader}: list the class in
 * {@code META-INF/services/at.fhcampus.flowblocks.core.FlowPlugin}.
 */
public interface FlowPlugin {

    String name();

    default List<Block> blocks() {
        return List.of();
    }

    default List<AdviceRule> adviceRules() {
        return List.of();
    }

    default List<StepInterceptor> interceptors() {
        return List.of();
    }

    default List<RunObserver> observers() {
        return List.of();
    }

    default List<DataSource> sources() {
        return List.of();
    }

    default List<DataSink> sinks() {
        return List.of();
    }
}
