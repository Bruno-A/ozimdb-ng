package org.ozim.db.internal.schema.codec;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.index.IndexId;
import org.ozim.db.api.index.IndexKind;
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;

/**
 * The version-1 index-definition payload grammar of {@code Schema Value Binary
 * Codec and Adapter Metadata} (ticket 30), as completed by ticket 20.
 *
 * <p>One {@code IndexDefinitionBody} is {@code indexId u64, classId u64, kind u8,
 * fieldCount u32, fieldIds u64[fieldCount], tokenizer opt<text>}, with kind tags
 * 1 = {@code SINGLE_FIELD}, 2 = {@code COMPOSITE}, and 3 = {@code FULL_TEXT}. The
 * mutation-log framing of an {@code INDEX_DEFINE} already carries the payload
 * prefix and the Index ID identity prefix (the storage-owned prefix every other
 * record uses), so the body this codec writes for a mutation record starts at
 * the Class ID; the checkpoint entry carries the complete body including the
 * Index ID, exactly as the checkpoint block grammar states. An
 * {@code INDEX_DROP} payload is {@code PV1 || indexId u64}, which the log
 * framing already writes, so decode validates that framing and returns the ID.</p>
 */
final class IndexPayloadCodec {

    private static final int KIND_SINGLE_FIELD = 1;
    private static final int KIND_COMPOSITE = 2;
    private static final int KIND_FULL_TEXT = 3;

    private IndexPayloadCodec() {
    }

    /** Encodes the mutation-log body of one index definition, starting at its Class ID. */
    static byte[] encodeDefineBody(IndexDescriptor descriptor) {
        Objects.requireNonNull(descriptor, "IndexDescriptor cannot be null");
        PayloadWriter writer = new PayloadWriter(64);
        writeBodyAfterIndexId(writer, descriptor);
        return writer.toByteArray();
    }

    /** Encodes one complete checkpoint index-definition entry, starting at its Index ID. */
    static byte[] encodeCheckpointEntry(IndexDescriptor descriptor) {
        Objects.requireNonNull(descriptor, "IndexDescriptor cannot be null");
        PayloadWriter writer = new PayloadWriter(64);
        writer.u64(descriptor.indexId().value());
        writeBodyAfterIndexId(writer, descriptor);
        return writer.toByteArray();
    }

    /** Decodes one complete {@code INDEX_DEFINE} payload (prefix, Index ID, body). */
    static IndexDescriptor decodeDefinePayload(byte[] payload) {
        Objects.requireNonNull(payload, "Encoded INDEX_DEFINE payload cannot be null");
        PayloadReader reader = new PayloadReader(payload);
        PayloadCodec.requirePayloadPrefix(reader);
        long indexId = PayloadCodec.readPositiveIdentity(reader, "Index ID");
        IndexDescriptor descriptor = readBodyAfterIndexId(reader, indexId);
        if (reader.hasRemaining()) {
            throw CodecFailures.trailingBytes(reader.position(), "an INDEX_DEFINE payload");
        }
        return descriptor;
    }

    /** Decodes one complete {@code INDEX_DROP} payload (prefix, Index ID). */
    static IndexId decodeDropPayload(byte[] payload) {
        Objects.requireNonNull(payload, "Encoded INDEX_DROP payload cannot be null");
        PayloadReader reader = new PayloadReader(payload);
        PayloadCodec.requirePayloadPrefix(reader);
        long indexId = PayloadCodec.readPositiveIdentity(reader, "Index ID");
        if (reader.hasRemaining()) {
            throw CodecFailures.trailingBytes(reader.position(), "an INDEX_DROP payload");
        }
        return IndexId.of(indexId);
    }

    /** Decodes one complete checkpoint index block payload (prefix, count, entries). */
    static List<IndexDescriptor> decodeCheckpointPayload(byte[] payload) {
        PayloadReader reader = new PayloadReader(payload);
        PayloadCodec.requirePayloadPrefix(reader);
        long countOffset = reader.position();
        long count = reader.u32();
        if (count == 0) {
            throw CodecFailures.failure(
                    SchemaValueCodecFailure.NONCANONICAL_ORDER,
                    "A zero-entry checkpoint index type uses the 12-byte empty block",
                    countOffset,
                    "an empty block payload",
                    "PV1 with entryCount zero",
                    null);
        }
        if (count > Integer.MAX_VALUE || count > reader.remaining() / 21) {
            throw CodecFailures.lengthOutOfRange(
                    "The index-definition count does not fit the enclosing block", countOffset);
        }
        List<IndexDescriptor> descriptors = new ArrayList<>((int) count);
        for (long index = 0; index < count; index++) {
            long indexId = PayloadCodec.readPositiveIdentity(reader, "Index ID");
            descriptors.add(readBodyAfterIndexId(reader, indexId));
        }
        if (reader.hasRemaining()) {
            throw CodecFailures.trailingBytes(reader.position(), "a checkpoint index block");
        }
        return List.copyOf(descriptors);
    }

    private static void writeBodyAfterIndexId(PayloadWriter writer, IndexDescriptor descriptor) {
        writer.u64(descriptor.classId().value());
        writer.u8(kindTag(descriptor.kind()));
        writer.u32(descriptor.fieldIds().size());
        for (FieldId fieldId : descriptor.fieldIds()) {
            writer.u64(fieldId.value());
        }
        if (descriptor.tokenizerId() == null) {
            writer.u8(0);
        } else {
            writer.u8(1);
            ScalarLeafCodec.writeText(writer, descriptor.tokenizerId().value());
        }
    }

    private static IndexDescriptor readBodyAfterIndexId(PayloadReader reader, long indexId) {
        ClassId classId = ClassId.of(PayloadCodec.readPositiveIdentity(reader, "Class ID"));
        long kindOffset = reader.position();
        int kindTag = reader.u8();
        IndexKind kind = switch (kindTag) {
            case KIND_SINGLE_FIELD -> IndexKind.SINGLE_FIELD;
            case KIND_COMPOSITE -> IndexKind.COMPOSITE;
            case KIND_FULL_TEXT -> IndexKind.FULL_TEXT;
            default -> throw CodecFailures.failure(
                    SchemaValueCodecFailure.UNKNOWN_TAG,
                    "An index kind tag is 1 (SINGLE_FIELD), 2 (COMPOSITE), or 3 (FULL_TEXT)",
                    kindOffset,
                    "1, 2, or 3",
                    Integer.toString(kindTag),
                    null);
        };
        long countOffset = reader.position();
        long fieldCount = reader.u32();
        if (fieldCount > Integer.MAX_VALUE || fieldCount > reader.remaining() / 8) {
            throw CodecFailures.lengthOutOfRange(
                    "The index field count does not fit the enclosing payload", countOffset);
        }
        List<FieldId> fieldIds = new ArrayList<>((int) fieldCount);
        for (long index = 0; index < fieldCount; index++) {
            fieldIds.add(FieldId.of(PayloadCodec.readPositiveIdentity(reader, "Field ID")));
        }
        TokenizerId tokenizerId = null;
        if (PayloadCodec.readPresence(reader, "tokenizer") == 1) {
            long tokenizerOffset = reader.position();
            String tokenizerText = ScalarLeafCodec.readText(reader);
            if (tokenizerText.isBlank()) {
                throw CodecFailures.failure(
                        SchemaValueCodecFailure.INVALID_IDENTITY,
                        "A tokenizer ID is non-blank opaque text",
                        tokenizerOffset,
                        "a non-blank tokenizer ID",
                        tokenizerText,
                        null);
            }
            tokenizerId = TokenizerId.of(tokenizerText);
        }
        try {
            return new IndexDescriptor(IndexId.of(indexId), classId, kind, fieldIds, tokenizerId);
        } catch (IllegalArgumentException exception) {
            throw CodecFailures.invalidDescriptor(
                    "The index-definition body violates an index rule", null, exception);
        }
    }

    private static int kindTag(IndexKind kind) {
        return switch (kind) {
            case SINGLE_FIELD -> KIND_SINGLE_FIELD;
            case COMPOSITE -> KIND_COMPOSITE;
            case FULL_TEXT -> KIND_FULL_TEXT;
        };
    }
}
