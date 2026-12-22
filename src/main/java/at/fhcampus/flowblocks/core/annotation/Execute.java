package at.fhcampus.flowblocks.core.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The method that does the work of a {@link FlowBlock}. Signature: no parameters or one {@code StepContext};
 * it may throw any exception (the engine applies the step's error policy).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Execute {
}
