package at.fhcampus.flowblocks.core.annotation;

import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamType;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a field of a {@link FlowBlock} class as parameter. The field name is the parameter name, the field's
 * initial value is the default. The type follows the field: String = TEXT, int/long/double/BigDecimal = NUMBER,
 * boolean = BOOLEAN, enum = CHOICE (its constants), List&lt;String&gt; = LIST. Before each execution a fresh
 * instance is created and the fields are filled with the step's (resolved) values.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface Param {

    String help() default "";

    /** Required without default -> the validator reports a missing value before the run. */
    boolean required() default false;

    /** Whether the value names a run variable the block reads/creates/changes (for the assistant's data flow). */
    ParamRole role() default ParamRole.VALUE;

    /** Override the derived type, e.g. EXPRESSION for a String condition. */
    ParamType type() default ParamType.TEXT;

    /** Set to true together with {@link #type()} to use the override. */
    boolean overrideType() default false;
}
