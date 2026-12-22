package at.fhcampus.flowblocks.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceLoader;

/**
 * Everything plugins contribute: blocks (by type id), assistant rules, step interceptors, run observers and
 * data sources/sinks (by scheme).
 */
public final class BlockRegistry {

    private final Map<String, Block> blocks = new LinkedHashMap<>();
    private final List<AdviceRule> adviceRules = new ArrayList<>();
    private final List<StepInterceptor> interceptors = new ArrayList<>();
    private final List<RunObserver> observers = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final Map<String, DataSource> sources = new LinkedHashMap<>();
    private final Map<String, DataSink> sinks = new LinkedHashMap<>();
    private final List<String> plugins = new ArrayList<>();

    /** Registry containing every plugin found on the classpath (FlowPlugin and legacy BlockPack entries). */
    public static BlockRegistry withDiscoveredPacks() {
        BlockRegistry registry = new BlockRegistry();
        java.util.Set<Class<?>> seen = new java.util.HashSet<>();
        for (FlowPlugin plugin : ServiceLoader.load(FlowPlugin.class)) {
            if (seen.add(plugin.getClass())) registry.registerPlugin(plugin);
        }
        for (BlockPack pack : ServiceLoader.load(BlockPack.class)) {
            if (seen.add(pack.getClass())) registry.registerPlugin(pack);
        }
        return registry;
    }

    public BlockRegistry register(Block block) {
        String type = block.type();
        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("Block type must not be blank: " + block.getClass().getName());
        }
        if (blocks.containsKey(type)) {
            throw new IllegalArgumentException("Block type already registered: " + type);
        }
        blocks.put(type, block);
        return this;
    }

    /** Adds or replaces a user-defined block. Built-in blocks cannot be replaced. */
    public BlockRegistry replaceCustom(Block block) {
        Block existing = blocks.get(block.type());
        if (existing != null && !(existing instanceof at.fhcampus.flowblocks.blocks.custom.CompositeBlock)) {
            throw new IllegalArgumentException("'" + block.type() + "' is a built-in block and cannot be replaced");
        }
        blocks.put(block.type(), block);
        return this;
    }

    public boolean unregister(String type) {
        return blocks.remove(type) != null;
    }

    public BlockRegistry registerPack(BlockPack pack) {
        return registerPlugin(pack);
    }

    /** Registers everything a plugin contributes. */
    public BlockRegistry registerPlugin(FlowPlugin plugin) {
        plugin.blocks().forEach(this::register);
        adviceRules.addAll(plugin.adviceRules());
        interceptors.addAll(plugin.interceptors());
        observers.addAll(plugin.observers());
        plugin.sources().forEach(this::registerSource);
        plugin.sinks().forEach(this::registerSink);
        plugins.add(plugin.name());
        return this;
    }

    public BlockRegistry registerInterceptor(StepInterceptor interceptor) {
        interceptors.add(interceptor);
        return this;
    }

    public BlockRegistry registerObserver(RunObserver observer) {
        observers.add(observer);
        return this;
    }

    public BlockRegistry registerSource(DataSource source) {
        sources.put(source.scheme(), source);
        return this;
    }

    public BlockRegistry registerSink(DataSink sink) {
        sinks.put(sink.scheme(), sink);
        return this;
    }

    public List<StepInterceptor> interceptors() {
        return List.copyOf(interceptors);
    }

    public List<RunObserver> observers() {
        return List.copyOf(observers);
    }

    public Optional<DataSource> source(String scheme) {
        return Optional.ofNullable(sources.get(scheme));
    }

    public Optional<DataSink> sink(String scheme) {
        return Optional.ofNullable(sinks.get(scheme));
    }

    public java.util.Set<String> sourceSchemes() {
        return java.util.Collections.unmodifiableSet(sources.keySet());
    }

    public java.util.Set<String> sinkSchemes() {
        return java.util.Collections.unmodifiableSet(sinks.keySet());
    }

    /** Names of the registered plugins, in registration order. */
    public List<String> plugins() {
        return List.copyOf(plugins);
    }

    public BlockRegistry registerRule(AdviceRule rule) {
        adviceRules.add(rule);
        return this;
    }

    public List<AdviceRule> adviceRules() {
        return List.copyOf(adviceRules);
    }

    public Optional<Block> find(String type) {
        return Optional.ofNullable(blocks.get(type));
    }

    public Block require(String type) {
        return find(type).orElseThrow(() -> new IllegalArgumentException("Unknown block type: " + type));
    }

    public Collection<Block> all() {
        return List.copyOf(blocks.values());
    }

    public List<BlockSpec> specs() {
        List<BlockSpec> specs = new ArrayList<>();
        blocks.values().forEach(b -> specs.add(b.spec()));
        return specs;
    }
}
