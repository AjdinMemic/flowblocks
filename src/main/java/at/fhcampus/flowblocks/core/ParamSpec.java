package at.fhcampus.flowblocks.core;

import java.util.List;

/**
 * Describes one parameter of a block (name, type, default, allowed values).
 * Used by the validator, the engine (defaults) and the UI (input widgets).
 */
public record ParamSpec(String name, ParamType type, boolean required, Object defaultValue,
                        List<String> choices, String help, ParamRole role) {

    public ParamSpec {
        choices = choices == null ? List.of() : List.copyOf(choices);
        role = role == null ? ParamRole.VALUE : role;
    }

    /** Copy of this parameter that names a run variable, e.g. {@code text("into", ...).as(ParamRole.WRITES)}. */
    public ParamSpec as(ParamRole newRole) {
        return new ParamSpec(name, type, required, defaultValue, choices, help, newRole);
    }

    public static ParamSpec text(String name, boolean required, String def, String help) {
        return new ParamSpec(name, ParamType.TEXT, required, def, List.of(), help, ParamRole.VALUE);
    }

    public static ParamSpec number(String name, boolean required, Number def, String help) {
        return new ParamSpec(name, ParamType.NUMBER, required, def, List.of(), help, ParamRole.VALUE);
    }

    public static ParamSpec bool(String name, boolean def, String help) {
        return new ParamSpec(name, ParamType.BOOLEAN, false, def, List.of(), help, ParamRole.VALUE);
    }

    public static ParamSpec choice(String name, String def, List<String> choices, String help) {
        return new ParamSpec(name, ParamType.CHOICE, def == null, def, choices, help, ParamRole.VALUE);
    }

    public static ParamSpec expression(String name, boolean required, String def, String help) {
        return new ParamSpec(name, ParamType.EXPRESSION, required, def, List.of(), help, ParamRole.VALUE);
    }

    public static ParamSpec rules(String name, String help) {
        return new ParamSpec(name, ParamType.RULES, true, null, List.of(), help, ParamRole.VALUE);
    }

    /** Comma separated list, e.g. "name, email". */
    public static ParamSpec list(String name, boolean required, String def, String help) {
        return new ParamSpec(name, ParamType.LIST, required, def, List.of(), help, ParamRole.VALUE);
    }
}
