package com.example.flowdemo;

import at.fhcampus.flowblocks.core.RunObserver;
import at.fhcampus.flowblocks.engine.RunEvent;

/** Observer: one line per finished run in the server console. */
public final class ConsoleSummaryObserver implements RunObserver {

    @Override
    public void onEvent(String workflowId, String runId, RunEvent event) {
        switch (event.type()) {
            case RUN_SUCCEEDED, RUN_FAILED, RUN_CANCELLED ->
                    System.out.println("[demo-plugin] " + workflowId + " -> " + event.type() + " (run " + runId.substring(0, 8) + ")");
            default -> { }
        }
    }
}
