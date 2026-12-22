package at.fhcampus.flowblocks.core.annotation;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockDoc;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.ParamType;
import at.fhcampus.flowblocks.core.StepContext;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Adapter that turns a {@link FlowBlock}-annotated class into a {@link Block} (reads the annotations once,
 * creates a fresh instance per execution so annotated blocks are stateless by construction).
 */
public final class AnnotatedBlock implements Block {

    private final Class<?> type;
    private final Constructor<?> constructor;
    private final List<Field> fields;
    private final Method execute;
    private final boolean wantsContext;
    private final BlockSpec spec;
    private final boolean sideEffects;

    private AnnotatedBlock(Class<?> type) {
        FlowBlock fb = type.getAnnotation(FlowBlock.class);
        if (fb == null) {
            throw new IllegalArgumentException(type.getName() + " has no @FlowBlock annotation");
        }
        this.type = type;
        try {
            this.constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
        } catch (NoSuchMethodException e) {
            throw new IllegalArgumentException(type.getName() + " needs a constructor without parameters");
        }
        Object defaults = newInstance();

        this.fields = new ArrayList<>();
        List<ParamSpec> params = new ArrayList<>();
        for (Field f : type.getDeclaredFields()) {
            Param p = f.getAnnotation(Param.class);
            if (p == null) continue;
            if (Modifier.isStatic(f.getModifiers()) || Modifier.isFinal(f.getModifiers())) {
                throw new IllegalArgumentException(type.getSimpleName() + "." + f.getName() + ": @Param fields must not be static or final");
            }
            f.setAccessible(true);
            fields.add(f);
            params.add(paramSpec(f, p, read(f, defaults)));
        }

        Method found = null;
        for (Method m : type.getDeclaredMethods()) {
            if (m.isAnnotationPresent(Execute.class)) {
                if (found != null) throw new IllegalArgumentException(type.getSimpleName() + " has more than one @Execute method");
                found = m;
            }
        }
        if (found == null) throw new IllegalArgumentException(type.getSimpleName() + " has no @Execute method");
        if (found.getParameterCount() > 1 || (found.getParameterCount() == 1 && found.getParameterTypes()[0] != StepContext.class)) {
            throw new IllegalArgumentException(type.getSimpleName() + "." + found.getName() + ": @Execute takes no parameter or one StepContext");
        }
        found.setAccessible(true);
        this.execute = found;
        this.wantsContext = found.getParameterCount() == 1;
        this.sideEffects = fb.sideEffects();
        this.spec = new BlockSpec(fb.type(), fb.label(), fb.category(), fb.summary(), params, false,
                new BlockDoc(fb.summary(), Arrays.asList(fb.tags()), fb.example().isEmpty() ? null : fb.example(), Arrays.asList(fb.next())));
    }

    /** Reads the annotations of the class; fails fast with a clear message if something is missing. */
    public static AnnotatedBlock of(Class<?> type) {
        return new AnnotatedBlock(type);
    }

    @Override
    public BlockSpec spec() {
        return spec;
    }

    @Override
    public boolean hasSideEffects() {
        return sideEffects;
    }

    @Override
    public void execute(StepContext ctx) throws Exception {
        Object instance = newInstance();
        for (Field f : fields) {
            f.set(instance, value(f, ctx));
        }
        try {
            if (wantsContext) execute.invoke(instance, ctx); else execute.invoke(instance);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof Exception ex) throw ex;
            throw e;
        }
    }

    // ------------------------------------------------------------------ helpers

    private Object newInstance() {
        try {
            return constructor.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot create " + type.getName() + ": " + e.getMessage(), e);
        }
    }

    private static Object read(Field f, Object instance) {
        try {
            return f.get(instance);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ParamSpec paramSpec(Field f, Param p, Object def) {
        Class<?> t = f.getType();
        ParamType pt;
        List<String> choices = List.of();
        if (p.overrideType()) pt = p.type();
        else if (t == String.class) pt = ParamType.TEXT;
        else if (t == boolean.class || t == Boolean.class) pt = ParamType.BOOLEAN;
        else if (t.isEnum()) {
            pt = ParamType.CHOICE;
            choices = Arrays.stream(t.getEnumConstants()).map(c -> ((Enum<?>) c).name()).toList();
        } else if (List.class.isAssignableFrom(t)) pt = ParamType.LIST;
        else if (isNumber(t)) pt = ParamType.NUMBER;
        else throw new IllegalArgumentException(f.getDeclaringClass().getSimpleName() + "." + f.getName()
                    + ": unsupported parameter type " + t.getSimpleName());
        Object defaultValue = def == null ? null
                : def instanceof Enum<?> e ? e.name()
                : def instanceof List<?> l ? String.join(", ", l.stream().map(String::valueOf).toList())
                : def;
        return new ParamSpec(f.getName(), pt, p.required(), defaultValue, choices, p.help(), p.role());
    }

    private static boolean isNumber(Class<?> t) {
        return t == int.class || t == Integer.class || t == long.class || t == Long.class
                || t == double.class || t == Double.class || t == BigDecimal.class;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object value(Field f, StepContext ctx) {
        Class<?> t = f.getType();
        String name = f.getName();
        if (t == String.class) return ctx.text(name);
        if (t == boolean.class || t == Boolean.class) return ctx.bool(name);
        if (t.isEnum()) {
            String v = ctx.text(name);
            return v == null ? null : Enum.valueOf((Class<Enum>) t, v);
        }
        if (List.class.isAssignableFrom(t)) return ctx.list(name);
        String raw = ctx.text(name);
        if (raw == null || raw.isBlank()) return t.isPrimitive() ? (t == boolean.class ? false : 0) : null;
        double d = ctx.number(name);
        if (t == int.class || t == Integer.class) return (int) d;
        if (t == long.class || t == Long.class) return (long) d;
        if (t == BigDecimal.class) return new BigDecimal(raw.trim());
        return d;
    }
}
