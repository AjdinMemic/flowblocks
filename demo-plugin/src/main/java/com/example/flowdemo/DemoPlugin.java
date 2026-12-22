package com.example.flowdemo;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.DataSource;
import at.fhcampus.flowblocks.core.FlowPlugin;
import at.fhcampus.flowblocks.core.RunObserver;
import at.fhcampus.flowblocks.core.StepInterceptor;
import at.fhcampus.flowblocks.core.annotation.AnnotatedBlock;

import java.util.List;

/**
 * Everything this team adds to FlowBlocks, in one place. FlowBlocks finds this class through
 * META-INF/services/at.fhcampus.flowblocks.core.FlowPlugin - no line of the engine is changed.
 */
public final class DemoPlugin implements FlowPlugin {

    @Override
    public String name() {
        return "demo-plugin";
    }

    /** Two new blocks, written with annotations. */
    @Override
    public List<Block> blocks() {
        return List.of(AnnotatedBlock.of(AnonymizeBlock.class), AnnotatedBlock.of(MarkdownReportBlock.class));
    }

    /** A new data format: "sample:people?count=10" generates test data. */
    @Override
    public List<DataSource> sources() {
        return List.of(new SampleDataSource());
    }

    /** Wraps every step of every workflow: warns about slow steps (Decorator). */
    @Override
    public List<StepInterceptor> interceptors() {
        return List.of(new SlowStepInterceptor(200));
    }

    /** Watches every run: prints a one-line summary to the server console (Observer). */
    @Override
    public List<RunObserver> observers() {
        return List.of(new ConsoleSummaryObserver());
    }
}
