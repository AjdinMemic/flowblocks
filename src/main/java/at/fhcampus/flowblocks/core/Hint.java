package at.fhcampus.flowblocks.core;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Advice about a workflow definition, produced by the assistant before anything runs.
 *
 * @param stepId          step the hint is about (null = whole workflow)
 * @param suggestedBlock  block type that would fix the problem (null = none)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Hint(Severity severity, String stepId, String message, String suggestedBlock) {

    public enum Severity { INFO, WARNING }

    public static Hint warning(String stepId, String message, String suggestedBlock) {
        return new Hint(Severity.WARNING, stepId, message, suggestedBlock);
    }

    public static Hint info(String stepId, String message, String suggestedBlock) {
        return new Hint(Severity.INFO, stepId, message, suggestedBlock);
    }
}
