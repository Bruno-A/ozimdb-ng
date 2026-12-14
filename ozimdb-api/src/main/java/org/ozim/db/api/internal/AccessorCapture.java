package org.ozim.db.api.internal;

import java.lang.invoke.MethodHandleInfo;
import java.lang.invoke.SerializedLambda;
import java.lang.reflect.InaccessibleObjectException;
import java.lang.reflect.Method;
import java.util.Objects;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.query.FieldAccessor;

/**
 * API-owned capture of field-accessor identity from serializable lambda classes.
 *
 * <p>The API module owns capture because applications open their callsite packages to
 * {@code ozimdb.api}. Only JVM-generated synthetic hidden lambda classes are inspected, and
 * only their {@code writeReplace} method is reflected, so no user-supplied {@code writeReplace}
 * is ever invoked and no captured value is read. The engine carries the resulting raw token to
 * schema-owned normalization; capture never resolves the accessor against a model class.</p>
 */
final class AccessorCapture {

    private AccessorCapture() {
    }

    /**
     * Captures the raw identity token of one field accessor from its serializable lambda.
     *
     * <p>The result must be a {@link SerializedLambda} describing a direct virtual or interface
     * instance method reference with no captured arguments; ordinary lambdas, bound or captured
     * accessors, and static or constructor references are unsupported.</p>
     *
     * @param accessor the field accessor to capture
     * @param operation the operation name recorded in failure diagnostics
     * @return the raw identity token
     * @throws SchemaException with {@code UNSUPPORTED_FIELD_ACCESSOR} when the accessor is not a
     *     direct serializable method reference, or {@code MODULE_NOT_OPEN} when the callsite
     *     package is not open to this module
     */
    static RawAccessorToken capture(FieldAccessor<?, ?> accessor, String operation) {
        Objects.requireNonNull(accessor, "Field accessor cannot be null");
        Class<?> lambdaClass = accessor.getClass();
        if (!lambdaClass.isSynthetic() || !lambdaClass.isHidden()) {
            throw unsupported(operation,
                    "The field accessor is not a direct serializable method reference", null);
        }
        Method writeReplace;
        try {
            writeReplace = lambdaClass.getDeclaredMethod("writeReplace");
        } catch (NoSuchMethodException exception) {
            throw unsupported(operation,
                    "The field accessor lambda has no writeReplace identity method", exception);
        }
        try {
            writeReplace.setAccessible(true);
        } catch (InaccessibleObjectException exception) {
            String packageName = lambdaClass.getPackageName();
            throw new SchemaException(
                    ErrorCode.MODULE_NOT_OPEN,
                    operation,
                    "The package " + packageName + " is not open to ozimdb.api, so the accessor "
                            + "identity cannot be captured. Declare opens " + packageName
                            + " to ozimdb.api in that module.",
                    exception);
        }
        Object captured;
        try {
            captured = writeReplace.invoke(accessor);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            throw unsupported(operation,
                    "The field accessor identity could not be captured", exception);
        }
        if (!(captured instanceof SerializedLambda lambda)) {
            throw unsupported(operation,
                    "The field accessor lambda did not produce a SerializedLambda identity", null);
        }
        if (lambda.getCapturedArgCount() != 0) {
            throw unsupported(operation,
                    "Bound or captured field accessors are unsupported; use a direct method reference",
                    null);
        }
        int kind = lambda.getImplMethodKind();
        if (kind != MethodHandleInfo.REF_invokeVirtual
                && kind != MethodHandleInfo.REF_invokeInterface) {
            throw unsupported(operation,
                    "Only direct instance method references are supported as field accessors", null);
        }
        return new RawAccessorToken(
                lambda.getImplClass().replace('/', '.'),
                lambda.getImplMethodName(),
                lambda.getImplMethodSignature(),
                lambda.getInstantiatedMethodType(),
                kind,
                lambda.getCapturedArgCount(),
                lambda.getCapturingClass().replace('/', '.'));
    }

    private static SchemaException unsupported(String operation, String message, Throwable cause) {
        return new SchemaException(ErrorCode.UNSUPPORTED_FIELD_ACCESSOR, operation, message, cause);
    }
}
