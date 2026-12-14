package org.ozim.db.internal.schema.accessor;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;

/**
 * Resolves a captured accessor token against one exact registered owner class.
 *
 * <p>Resolution uses only the owner class already in hand and its hierarchy: the implementation
 * class recorded by the lambda is located among the owner's superclasses and interfaces, and the
 * referenced zero-argument method is found by walking that class upward, most derived first,
 * skipping bridge and synthetic methods. Interface defaults are considered only when no class in
 * the chain declares the method. No class is loaded by name, no thread-context loader is consulted,
 * and no accessor is ever invoked.</p>
 */
public final class AccessorNormalizer {

    private AccessorNormalizer() {
    }

    /**
     * Resolves the exact method a captured accessor references for one owner class.
     *
     * @param owner the exact registered owner class
     * @param token the captured accessor identity
     * @param operation the operation name recorded in failure diagnostics
     * @return the resolved accessor method, declared by the owner or one of its supertypes
     * @throws SchemaException with {@code INVALID_SCHEMA_DEFINITION} when the token does not
     *     describe a zero-argument method applicable to the owner, or
     *     {@code AMBIGUOUS_FIELD_BINDING} when unrelated interface defaults both match
     */
    public static Method resolveMethod(Class<?> owner, AccessorToken token, String operation) {
        requireZeroArgument(token, owner, operation);
        Class<?> start = locateImplementation(owner, token, operation);
        Method referenced = null;
        for (Class<?> current = start; current != null && referenced == null; current = current.getSuperclass()) {
            referenced = declaredAccessor(current, token.methodName(), owner, operation);
        }
        if (referenced == null) {
            List<Method> defaults = new ArrayList<>();
            for (Class<?> current : interfaceHierarchy(start)) {
                Method method = declaredAccessor(current, token.methodName(), owner, operation);
                if (method != null && Modifier.isPublic(method.getModifiers())
                        && !Modifier.isAbstract(method.getModifiers())) {
                    defaults.add(method);
                }
            }
            if (defaults.size() == 1) {
                referenced = defaults.get(0);
            } else if (defaults.size() > 1) {
                throw new SchemaException(
                        ErrorCode.AMBIGUOUS_FIELD_BINDING,
                        operation,
                        "The accessor " + token.methodName() + " of " + owner.getTypeName()
                                + " matches multiple unrelated interface defaults; the binding is ambiguous");
            }
        }
        if (referenced == null) {
            throw new SchemaException(
                    ErrorCode.INVALID_SCHEMA_DEFINITION,
                    operation,
                    "The accessor " + token.methodName() + " is not declared by " + owner.getTypeName()
                            + " or one of its supertypes");
        }
        return mostDerivedOverride(owner, referenced, operation);
    }

    /**
     * Adjusts a referenced method to the override virtual dispatch from the owner would run.
     *
     * <p>An accessor written against a supertype still dispatches to the most-derived override
     * in the registered owner, and annotation locality follows that dispatched method: a base
     * getter's {@code @Transient} does not omit through an unannotated override, and an
     * annotated override omits even when the reference was written against the base.</p>
     */
    private static Method mostDerivedOverride(Class<?> owner, Method referenced, String operation) {
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            Method method = declaredAccessor(current, referenced.getName(), owner, operation);
            if (method != null) {
                return method;
            }
            if (current == referenced.getDeclaringClass()) {
                break;
            }
        }
        if (referenced.getDeclaringClass().isInterface()) {
            for (Class<?> current : interfaceHierarchy(owner)) {
                if (current == referenced.getDeclaringClass()) {
                    continue;
                }
                Method method = declaredAccessor(current, referenced.getName(), owner, operation);
                if (method != null
                        && referenced.getDeclaringClass().isAssignableFrom(current)
                        && referenced.getReturnType().isAssignableFrom(method.getReturnType())) {
                    return method;
                }
            }
        }
        return referenced;
    }

    /**
     * Resolves a captured accessor token to the exact record component it reads.
     *
     * @param owner the exact record class
     * @param token the captured accessor identity
     * @param operation the operation name recorded in failure diagnostics
     * @return the matched record component
     * @throws SchemaException with {@code INVALID_SCHEMA_DEFINITION} when the owner is not a
     *     record or the accessor is not one of its component accessors, or
     *     {@code AMBIGUOUS_FIELD_BINDING} when resolution is ambiguous
     */
    public static RecordComponent resolveRecordComponent(
            Class<?> owner, AccessorToken token, String operation) {
        if (!owner.isRecord()) {
            throw new SchemaException(
                    ErrorCode.INVALID_SCHEMA_DEFINITION,
                    operation,
                    "The type " + owner.getTypeName() + " is not a record; accessor-only selections "
                            + "apply only to record components");
        }
        Method method = resolveMethod(owner, token, operation);
        for (RecordComponent component : owner.getRecordComponents()) {
            if (component.getAccessor().equals(method)) {
                return component;
            }
        }
        throw new SchemaException(
                ErrorCode.INVALID_SCHEMA_DEFINITION,
                operation,
                "The accessor " + token.methodName() + " is not a record component accessor of "
                        + owner.getTypeName());
    }

    private static void requireZeroArgument(AccessorToken token, Class<?> owner, String operation) {
        String signature = token.methodSignature();
        int close = signature == null ? -1 : signature.indexOf(')');
        if (close != 1) {
            throw new SchemaException(
                    ErrorCode.INVALID_SCHEMA_DEFINITION,
                    operation,
                    "The accessor " + token.methodName() + " of " + owner.getTypeName()
                            + " must be a zero-argument method reference");
        }
    }

    private static Class<?> locateImplementation(Class<?> owner, AccessorToken token, String operation) {
        if (token.implementationClass().equals(owner.getName())) {
            return owner;
        }
        for (Class<?> current = owner.getSuperclass(); current != null; current = current.getSuperclass()) {
            if (current.getName().equals(token.implementationClass())) {
                return current;
            }
        }
        for (Class<?> current : interfaceHierarchy(owner)) {
            if (current.getName().equals(token.implementationClass())) {
                return current;
            }
        }
        throw new SchemaException(
                ErrorCode.INVALID_SCHEMA_DEFINITION,
                operation,
                "The accessor " + token.methodName() + " implementation " + token.implementationClass()
                        + " does not apply to the declared owner " + owner.getTypeName());
    }

    private static Method declaredAccessor(
            Class<?> type, String name, Class<?> owner, String operation) {
        Method found = null;
        for (Method method : type.getDeclaredMethods()) {
            if (!method.getName().equals(name)
                    || method.getParameterCount() != 0
                    || method.isBridge()
                    || method.isSynthetic()) {
                continue;
            }
            if (found != null && !found.equals(method)) {
                throw new SchemaException(
                        ErrorCode.AMBIGUOUS_FIELD_BINDING,
                        operation,
                        "The accessor " + name + " of " + owner.getTypeName()
                                + " matches multiple distinct methods declared by "
                                + type.getTypeName() + "; the binding is ambiguous");
            }
            found = method;
        }
        return found;
    }

    private static List<Class<?>> interfaceHierarchy(Class<?> start) {
        Set<Class<?>> seen = new LinkedHashSet<>();
        Deque<Class<?>> pending = new ArrayDeque<>();
        for (Class<?> current = start; current != null; current = current.getSuperclass()) {
            for (Class<?> iface : current.getInterfaces()) {
                pending.addLast(iface);
            }
        }
        while (!pending.isEmpty()) {
            Class<?> iface = pending.removeFirst();
            if (seen.add(iface)) {
                for (Class<?> parent : iface.getInterfaces()) {
                    pending.addLast(parent);
                }
            }
        }
        return new ArrayList<>(seen);
    }
}
