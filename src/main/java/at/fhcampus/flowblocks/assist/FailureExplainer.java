package at.fhcampus.flowblocks.assist;

import at.fhcampus.flowblocks.engine.StepFailure;

/** Turns a technical step failure into a plain explanation with a concrete next action. */
public final class FailureExplainer {

    public record Explanation(String title, String text) {
    }

    public Explanation explain(StepFailure f) {
        String msg = f.message() == null ? "" : f.message();
        String retried = f.attempts() > 1 ? " It was tried " + f.attempts() + " times and failed every time." : "";

        if ("NoSuchFileException".equals(f.errorType())) {
            return new Explanation("File not found",
                    "The file '" + msg.replaceAll(":.*$", "") + "' does not exist. Relative paths start in the folder "
                            + "the server was started from. Check the spelling and the folder in the block's file parameter.");
        }
        if ("StepTimeoutException".equals(f.errorType())) {
            return new Explanation("Timeout",
                    "The step took longer than its timeout." + retried + " Raise 'timeout ms' in the block options, "
                            + "or set the error policy to RETRY if the cause is temporary.");
        }
        if (msg.contains("does not exist")) {
            return new Explanation("Missing data",
                    "This block needs data that no earlier block created. Add a block that creates it above this one "
                            + "(for records: 'read CSV'), or check that the variable name matches.");
        }
        if (msg.contains("is not a number")) {
            return new Explanation("Not a number",
                    "A parameter that needs a number got text. Enter digits only, e.g. 3 or 500.");
        }
        if (msg.contains("secret") && msg.contains("not configured")) {
            return new Explanation("Secret missing",
                    "The workflow uses a ${secret:...} value that is not set. Set it as environment variable "
                            + "before starting the server.");
        }
        if (msg.contains(" is invalid: ")) {
            return new Explanation("Invalid record",
                    "The check block is set to fail on the first invalid record. Set 'invalid ->' to reject "
                            + "to collect bad records in 'rejected' and continue.");
        }
        if (msg.startsWith("unknown operation")) {
            return new Explanation("Unknown operation", msg + ". Combine operations with + or a comma.");
        }
        if ("fail".equals(f.blockType())) {
            return new Explanation("Intentional failure",
                    "This is the test block that fails on purpose." + retried
                            + " Open its options to try SKIP (continue) or RETRY (try again).");
        }
        return new Explanation("Step failed",
                "The block reported: " + msg + "." + retried
                        + " If the problem is temporary, set the step's error policy to RETRY; "
                        + "if the step is optional, set it to SKIP.");
    }
}
