package at.fhcampus.flowblocks.definition;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockRegistry;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamSpec;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Checks a definition against the registered blocks before anything is executed. */
public final class DefinitionValidator {

    private final BlockRegistry registry;

    public DefinitionValidator(BlockRegistry registry) {
        this.registry = registry;
    }

    public void validateOrThrow(WorkflowDefinition definition) {
        List<ValidationError> errors = validate(definition);
        if (!errors.isEmpty()) {
            throw new InvalidDefinitionException(errors);
        }
    }

    public List<ValidationError> validate(WorkflowDefinition definition) {
        List<ValidationError> errors = new ArrayList<>();
        if (definition == null) {
            errors.add(new ValidationError("", "definition is missing"));
            return errors;
        }
        if (isBlank(definition.id())) {
            errors.add(new ValidationError("", "workflow id is required"));
        }
        if (definition.steps().isEmpty()) {
            errors.add(new ValidationError("", "workflow has no steps"));
        }
        checkPolicy(definition.defaultOnError(), "", errors);
        for (WorkflowDefinition.Trigger t : definition.triggers()) {
            if ((t.on() == null || t.on().isBlank()) == (t.every() == null || t.every().isBlank())) {
                errors.add(new ValidationError("", "a trigger needs exactly one of 'on' (event name) or 'every' (interval)"));
            } else if (t.on() != null && !t.on().matches("[A-Za-z0-9._-]+\\*?")) {
                errors.add(new ValidationError("", "trigger event '" + t.on() + "' may only use letters, digits, '.', '-', '_' and a final '*'"));
            } else if (t.every() != null) {
                try {
                    if (at.fhcampus.flowblocks.coordination.TriggerService.parseDuration(t.every()).toSeconds() < 5) {
                        errors.add(new ValidationError("", "trigger interval must be at least 5s"));
                    }
                } catch (IllegalArgumentException e) {
                    errors.add(new ValidationError("", e.getMessage()));
                }
            }
        }
        validateSteps(definition.steps(), "", null, new HashSet<>(), errors);
        return errors;
    }

    private void validateSteps(List<StepDefinition> steps, String parent, String parentType, Set<String> ids,
                               List<ValidationError> errors) {
        for (int i = 0; i < steps.size(); i++) {
            StepDefinition step = steps.get(i);
            String path = join(parent, isBlank(step.id()) ? "#" + (i + 1) : step.id());

            if (isBlank(step.id())) {
                errors.add(new ValidationError(path, "step id is required"));
            } else if (!ids.add(step.id())) {
                errors.add(new ValidationError(path, "duplicate step id '" + step.id() + "'"));
            }
            checkPolicy(step.onError(), path, errors);

            Optional<Block> block = isBlank(step.type()) ? Optional.empty() : registry.find(step.type());
            if (block.isEmpty()) {
                errors.add(new ValidationError(path, isBlank(step.type())
                        ? "step type is required" : "unknown block type '" + step.type() + "'"));
                continue;
            }
            BlockSpec spec = block.get().spec();
            checkParams(spec, step.params(), path, errors);
            for (String problem : block.get().validateStep(step, parentType)) {
                errors.add(new ValidationError(path, problem));
            }

            if (!step.children().isEmpty() && !spec.container()) {
                errors.add(new ValidationError(path, "block '" + spec.type() + "' cannot contain nested steps"));
            }
            if (step.timeoutMs() != null) {
                if (step.timeoutMs() <= 0) {
                    errors.add(new ValidationError(path, "timeoutMs must be greater than 0"));
                } else if (spec.container()) {
                    errors.add(new ValidationError(path, "timeoutMs is only supported on single blocks, not on containers"));
                }
            }
            validateSteps(step.children(), path, step.type(), ids, errors);
            validateSteps(step.compensate(), path + "/compensate", null, ids, errors);
        }
    }

    private void checkParams(BlockSpec spec, Map<String, Object> params, String path, List<ValidationError> errors) {
        for (String given : params.keySet()) {
            if (spec.param(given).isEmpty()) {
                errors.add(new ValidationError(path, "unknown parameter '" + given + "' for block '" + spec.type() + "'"));
            }
        }
        for (ParamSpec p : spec.params()) {
            Object value = params.get(p.name());
            boolean missing = value == null || value.toString().isBlank();
            if (missing) {
                if (p.required() && p.defaultValue() == null) {
                    errors.add(new ValidationError(path, "parameter '" + p.name() + "' is required"));
                }
                continue;
            }
            if (p.type() == at.fhcampus.flowblocks.core.ParamType.RULES) {
                checkRules(p.name(), value, path, errors);
                continue;
            }
            String text = value.toString();
            if (p.type() == at.fhcampus.flowblocks.core.ParamType.EXPRESSION) {
                checkExpression(p.name(), text, false, path, errors);
                continue;
            }
            if (text.contains("${")) {
                continue; // resolved at runtime
            }
            switch (p.type()) {
                case NUMBER -> {
                    if (!(value instanceof Number) && !isNumber(text)) {
                        errors.add(new ValidationError(path, "parameter '" + p.name() + "' must be a number, got '" + text + "'"));
                    }
                }
                case BOOLEAN -> {
                    if (!(value instanceof Boolean) && !text.equalsIgnoreCase("true") && !text.equalsIgnoreCase("false")) {
                        errors.add(new ValidationError(path, "parameter '" + p.name() + "' must be true or false"));
                    }
                }
                case CHOICE -> {
                    if (!p.choices().contains(text)) {
                        errors.add(new ValidationError(path, "parameter '" + p.name() + "' must be one of " + p.choices()));
                    }
                }
                default -> { /* TEXT / LIST: anything goes */ }
            }
        }
    }

    /** Rules must be a list of {name?, when, then}; both parts are parsed now, not when the run reaches them. */
    private static void checkRules(String param, Object value, String path, List<ValidationError> errors) {
        if (!(value instanceof List<?> list)) {
            errors.add(new ValidationError(path, "parameter '" + param + "' must be a list of rules"));
            return;
        }
        if (list.isEmpty()) {
            errors.add(new ValidationError(path, "add at least one rule"));
        }
        for (int i = 0; i < list.size(); i++) {
            if (!(list.get(i) instanceof Map<?, ?> rule)) {
                errors.add(new ValidationError(path, "rule " + (i + 1) + " must have 'when' and 'then'"));
                continue;
            }
            String label = "rule " + (i + 1) + (rule.get("name") != null && !rule.get("name").toString().isBlank()
                    ? " '" + rule.get("name") + "'" : "");
            Object when = rule.get("when"), then = rule.get("then");
            if (when == null || when.toString().isBlank()) {
                errors.add(new ValidationError(path, label + ": 'when' is empty (use true for 'always')"));
            } else {
                checkExpression(label + " when", when.toString(), false, path, errors);
            }
            if (then == null || then.toString().isBlank()) {
                errors.add(new ValidationError(path, label + ": 'then' is empty, e.g. level = 1"));
            } else {
                checkExpression(label + " then", then.toString(), true, path, errors);
            }
        }
    }

    private static void checkExpression(String what, String text, boolean assignments, String path, List<ValidationError> errors) {
        String probe = text.replaceAll("\\$\\{[^}]*}", "0"); // placeholders are filled at runtime
        try {
            if (assignments) {
                at.fhcampus.flowblocks.expr.Expressions.parseAssignments(probe);
            } else {
                at.fhcampus.flowblocks.expr.Expressions.parse(probe);
            }
        } catch (at.fhcampus.flowblocks.expr.ExpressionException e) {
            errors.add(new ValidationError(path, what + ": " + e.getMessage()));
        }
    }

    private static void checkPolicy(ErrorPolicy policy, String path, List<ValidationError> errors) {
        if (policy == null) {
            return;
        }
        if (policy.retries() < 0) {
            errors.add(new ValidationError(path, "retries must be >= 0"));
        }
        if (policy.backoffMs() < 0) {
            errors.add(new ValidationError(path, "backoffMs must be >= 0"));
        }
    }

    private static boolean isNumber(String s) {
        try {
            Double.parseDouble(s.trim());
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String join(String parent, String id) {
        return parent.isEmpty() ? id : parent + "/" + id;
    }
}
