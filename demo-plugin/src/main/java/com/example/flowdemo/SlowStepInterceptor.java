package com.example.flowdemo;

import at.fhcampus.flowblocks.core.StepInterceptor;
import at.fhcampus.flowblocks.core.StepInvocation;

/** Decorator around every step of every workflow: logs a warning if a step takes longer than a threshold. */
public final class SlowStepInterceptor implements StepInterceptor {

    private final long thresholdMs;

    public SlowStepInterceptor(long thresholdMs) {
        this.thresholdMs = thresholdMs;
    }

    @Override
    public void around(StepInvocation call) throws Exception {
        long t0 = System.nanoTime();
        try {
            call.proceed();
        } finally {
            long ms = (System.nanoTime() - t0) / 1_000_000;
            if (ms > thresholdMs && !call.block().spec().container()) {
                call.context().log("[demo-plugin] slow step: " + call.block().type() + " took " + ms + " ms");
            }
        }
    }
}
