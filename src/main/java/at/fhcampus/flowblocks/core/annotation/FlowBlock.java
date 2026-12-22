package at.fhcampus.flowblocks.core.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares a class as a block - the short way to write one (like Easy Rules' @Rule).
 * Turn it into a {@link at.fhcampus.flowblocks.core.Block} with {@link AnnotatedBlock#of(Class)}.
 *
 * <pre>
 * &#64;FlowBlock(type = "records.count", label = "count {list} into {into}", category = "data",
 *            summary = "Counts the records of a list.", tags = {"count", "how many"})
 * public class CountBlock {
 *     &#64;Param(help = "list to count", role = ParamRole.READS)   String list = "records";
 *     &#64;Param(help = "result variable", role = ParamRole.WRITES) String into = "count";
 *
 *     &#64;Execute
 *     void run(StepContext ctx) { ctx.set(into, ctx.records(list).size()); }
 * }
 * </pre>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface FlowBlock {

    /** Unique id, e.g. "records.count". */
    String type();

    /** Sentence with inline parameters, e.g. "count {list} into {into}". */
    String label();

    String category() default "custom";

    /** Plain explanation for the assistant and the palette tooltip. */
    String summary();

    /** Words people might search for. */
    String[] tags() default {};

    /** Tiny before/after example. */
    String example() default "";

    /** Block types that usually come next. */
    String[] next() default {};

    /** True if the block writes files, sends messages etc. (skipped in a dry run). */
    boolean sideEffects() default false;
}
