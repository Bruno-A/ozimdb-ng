package org.ozim.db.internal.schema.accessor;

/**
 * The schema module's view of one captured accessor identity.
 *
 * <p>The engine converts the API-owned raw token into this type before normalization. It carries
 * only the identity evidence recorded by the serializable lambda: implementation class and method
 * name, erased and instantiated signatures, invocation kind, capture count, and the diagnostic
 * capturing class. Captured values never appear here.</p>
 *
 * @param implementationClass the binary name of the implementation class recorded by the lambda
 * @param methodName the recorded implementation method name
 * @param methodSignature the recorded erased method descriptor
 * @param instantiatedMethodType the instantiated method type recorded by the lambda
 * @param invocationKind the recorded invocation kind
 * @param capturedCount the number of captured arguments recorded by the lambda
 * @param capturingClass the binary name of the capturing class, diagnostic only
 */
public record AccessorToken(
        String implementationClass,
        String methodName,
        String methodSignature,
        String instantiatedMethodType,
        int invocationKind,
        int capturedCount,
        String capturingClass) {
}
