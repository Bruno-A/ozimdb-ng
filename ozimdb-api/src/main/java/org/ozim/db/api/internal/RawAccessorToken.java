package org.ozim.db.api.internal;

/**
 * The raw identity evidence recovered from one serializable {@code FieldAccessor} lambda.
 *
 * <p>The API captures this token from the JVM-generated serializable lambda class before any
 * binding decision is made. It contains only identity evidence - implementation class and method
 * name, erased and instantiated signatures, invocation kind, and capture count - never captured
 * values, the original accessor, or any public normalized identity. The capturing class is
 * diagnostic provenance only and is excluded from normalized equality.</p>
 *
 * @param implementationClass the binary name of the implementation class recorded by the lambda
 * @param methodName the recorded implementation method name
 * @param methodSignature the recorded erased method descriptor
 * @param instantiatedMethodType the instantiated method type recorded by the lambda
 * @param invocationKind the recorded invocation kind
 * @param capturedCount the number of captured arguments recorded by the lambda
 * @param capturingClass the binary name of the capturing class, diagnostic only
 */
public record RawAccessorToken(
        String implementationClass,
        String methodName,
        String methodSignature,
        String instantiatedMethodType,
        int invocationKind,
        int capturedCount,
        String capturingClass) {
}
