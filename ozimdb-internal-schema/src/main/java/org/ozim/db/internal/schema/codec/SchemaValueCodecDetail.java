package org.ozim.db.internal.schema.codec;

/**
 * One precise location of a codec finding.
 *
 * <p>The fields mirror the accepted verification issue shape so the engine can
 * copy them without inventing data: no artifact is named because the codec never
 * knows the file, and expected and actual are canonical text.</p>
 *
 * @param byteOffset the absolute byte offset inside the supplied payload, or
 *     {@code null} when the failure has no location
 * @param expected the canonical expected text, or {@code null}
 * @param actual the canonical actual text, or {@code null}
 */
public record SchemaValueCodecDetail(Long byteOffset, String expected, String actual) {
}
