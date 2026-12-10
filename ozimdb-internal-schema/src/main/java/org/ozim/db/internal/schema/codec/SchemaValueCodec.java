package org.ozim.db.internal.schema.codec;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.ozim.db.api.Oid;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaType;

/**
 * The version-1 scalar schema and value codec.
 *
 * <p>Encoding is all-or-nothing: a value that cannot be represented in its
 * canonical form fails before a byte is published. Decoding is all-or-nothing
 * too: every structure is validated against its enclosing payload and no
 * partially decoded descriptor, object, or value is returned.</p>
 *
 * <p>The scalar grammar of ticket 12a is a strict subset of the accepted version
 * 1 grammar. A version-1 tag outside that subset is rejected as
 * {@link SchemaValueCodecFailure#OUTSIDE_SCALAR_GRAMMAR}; a byte outside the
 * version-1 tables at all is rejected as
 * {@link SchemaValueCodecFailure#UNKNOWN_TAG}.</p>
 *
 * <p>The type table is in {@code SchemaTypeTags}, the value grammar in
 * {@code ScalarValueCodec}, and the descriptor and object grammar in
 * {@code PayloadCodec}; this class is the single public seam over them.</p>
 */
public final class SchemaValueCodec {

    private SchemaValueCodec() {
    }

    /**
     * Encodes one scalar {@code SchemaType} as its single version-1 tag byte.
     *
     * @param type the type
     * @return the encoded tag
     * @throws NullPointerException when {@code type} is null
     * @throws SchemaValueCodecException with {@code OUTSIDE_SCALAR_GRAMMAR} when
     *     the type is a temporal, container, reference, or opaque type, or with
     *     {@code UNKNOWN_TAG} for the deprecated targetless OID-reference token
     */
    public static byte[] encodeSchemaType(SchemaType type) {
        Objects.requireNonNull(type, "SchemaType cannot be null");
        return new byte[] {(byte) SchemaTypeTags.tagOf(type)};
    }

    /**
     * Decodes exactly one scalar {@code SchemaType} tag.
     *
     * @param encoded the encoded tag
     * @return the type
     * @throws NullPointerException when {@code encoded} is null
     * @throws SchemaValueCodecException with {@code UNKNOWN_TAG} for a byte
     *     outside the version-1 tables, {@code OUTSIDE_SCALAR_GRAMMAR} for a
     *     version-1 type outside the scalar grammar, or {@code TRAILING_BYTES}
     *     when more than one byte is supplied
     */
    public static SchemaType decodeSchemaType(byte[] encoded) {
        Objects.requireNonNull(encoded, "Encoded SchemaType cannot be null");
        PayloadReader reader = new PayloadReader(encoded);
        long offset = reader.position();
        int tag = reader.u8();
        SchemaType type = SchemaTypeTags.ofTag(tag, offset);
        if (reader.hasRemaining()) {
            throw CodecFailures.trailingBytes(reader.position(), "a single SchemaType tag");
        }
        return type;
    }

    /**
     * Encodes one scalar {@code IRValue}.
     *
     * @param value the value
     * @return the encoded value
     * @throws NullPointerException when {@code value} is null
     * @throws SchemaValueCodecException when the value cannot be represented in
     *     its canonical scalar form
     */
    public static byte[] encodeValue(IRValue value) {
        return ScalarValueCodec.encodeValue(value);
    }

    /**
     * Decodes exactly one scalar {@code IRValue} against its declared type.
     *
     * @param encoded the encoded value
     * @param expectedType the declared field type
     * @return the value
     * @throws NullPointerException when an argument is null
     * @throws SchemaValueCodecException when the bytes are malformed or do not
     *     match the declared type
     */
    public static IRValue decodeValue(byte[] encoded, SchemaType expectedType) {
        return ScalarValueCodec.decodeValue(encoded, expectedType);
    }

    /**
     * Encodes the body of one {@code SCHEMA_DEFINE} payload.
     *
     * <p>The body starts at the change flags: the payload version prefix, Class
     * ID, and schema version are framed by the mutation log.</p>
     *
     * @param descriptor the descriptor
     * @return the encoded body
     * @throws NullPointerException when {@code descriptor} is null
     * @throws SchemaValueCodecException when a field type is outside the scalar
     *     grammar or a descriptor rule is violated
     */
    public static byte[] encodeSchemaDefineBody(SchemaDescriptor descriptor) {
        return PayloadCodec.encodeSchemaDefineBody(descriptor);
    }

    /**
     * Decodes one complete {@code SCHEMA_DEFINE} payload.
     *
     * @param payload the payload bytes, including the version prefix and identity
     * @return the descriptor
     * @throws NullPointerException when {@code payload} is null
     * @throws SchemaValueCodecException when the payload is malformed
     */
    public static SchemaDescriptor decodeSchemaDefinePayload(byte[] payload) {
        return PayloadCodec.decodeSchemaDefinePayload(payload);
    }

    /**
     * Encodes the field body of one {@code OBJECT_PUT} payload.
     *
     * <p>The body starts at the first field: the payload version prefix, OID,
     * Class ID, schema version, and field count are framed by the mutation log.</p>
     *
     * @param object the object
     * @param descriptor the descriptor the object must match
     * @return the encoded body
     * @throws NullPointerException when an argument is null
     * @throws SchemaValueCodecException when the object does not match the
     *     descriptor or a value is outside the scalar grammar
     */
    public static byte[] encodeObjectPutBody(IRObject object, SchemaDescriptor descriptor) {
        return PayloadCodec.encodeObjectPutBody(object, descriptor);
    }

    /**
     * Decodes one complete {@code OBJECT_PUT} payload against its descriptor.
     *
     * @param payload the payload bytes, including the version prefix and identity
     * @param descriptor the retained descriptor
     * @return the object identity and values
     * @throws NullPointerException when an argument is null
     * @throws SchemaValueCodecException when the payload is malformed or does not
     *     match the descriptor
     */
    public static DecodedObject decodeObjectPutPayload(byte[] payload, SchemaDescriptor descriptor) {
        return PayloadCodec.decodeObjectPutPayload(payload, descriptor);
    }

    /**
     * Reads the descriptor lookup key of one complete {@code OBJECT_PUT} payload.
     *
     * <p>The payload is only partially decoded: the version prefix and identity
     * are validated, and the field body is left for
     * {@link #decodeObjectPutPayload(byte[], SchemaDescriptor)}.</p>
     *
     * @param payload the payload bytes, including the version prefix and identity
     * @return the Class ID, schema version, and declared field count
     * @throws NullPointerException when {@code payload} is null
     * @throws SchemaValueCodecException when the identity prefix is malformed
     */
    public static DecodedObjectIdentity decodeObjectPutIdentity(byte[] payload) {
        return PayloadCodec.decodeObjectPutIdentity(payload);
    }

    /**
     * Decodes one complete {@code OBJECT_DELETE} payload.
     *
     * @param payload the payload bytes, including the version prefix and identity
     * @return the deleted object identity and last schema version
     * @throws NullPointerException when {@code payload} is null
     * @throws SchemaValueCodecException when the payload is malformed
     */
    public static DecodedDelete decodeObjectDeletePayload(byte[] payload) {
        return PayloadCodec.decodeObjectDeletePayload(payload);
    }

    /**
     * Encodes one tagged checkpoint {@code DescriptorFull} entry.
     *
     * <p>The entry grammar belongs to <em>Schema Value Binary Codec and Adapter
     * Metadata</em>: the tag, Class ID, schema version, and the complete
     * descriptor body, in that order.</p>
     *
     * @param descriptor the retained descriptor
     * @return the encoded entry
     * @throws NullPointerException when the descriptor is null
     */
    public static byte[] encodeCheckpointDescriptor(SchemaDescriptor descriptor) {
        return CheckpointPayloadCodec.encodeDescriptor(descriptor);
    }

    /**
     * Encodes one tagged checkpoint current {@code CatalogBindingFull} entry.
     *
     * @param current the current descriptor of the bound Class ID
     * @return the encoded entry
     * @throws NullPointerException when the descriptor is null
     */
    public static byte[] encodeCheckpointBinding(SchemaDescriptor current) {
        return CheckpointPayloadCodec.encodeBinding(current);
    }

    /**
     * Encodes one checkpoint {@code ObjectBody} entry, including its enclosing OID.
     *
     * @param oid the object identity
     * @param object the captured object
     * @param descriptor the retained descriptor the object must match
     * @return the encoded entry
     * @throws NullPointerException when an argument is null
     * @throws SchemaValueCodecException when the object does not match the descriptor
     */
    public static byte[] encodeCheckpointObject(Oid oid, IRObject object, SchemaDescriptor descriptor) {
        return CheckpointPayloadCodec.encodeObject(oid, object, descriptor);
    }

    /**
     * Decodes one complete checkpoint schema block payload.
     *
     * @param payload the block payload, including its version prefix and entry count
     * @return the decoded descriptor and binding entries in canonical order
     * @throws NullPointerException when the payload is null
     * @throws SchemaValueCodecException when the payload is malformed or not canonical
     */
    public static List<CheckpointSchemaEntry> decodeCheckpointSchemaPayload(byte[] payload) {
        return CheckpointPayloadCodec.decodeSchemaPayload(payload);
    }

    /**
     * Decodes one complete checkpoint object block against retained descriptors.
     *
     * @param payload the block payload, including its version prefix and entry count
     * @param descriptors the retained descriptors by Class ID and schema version
     * @return the decoded objects in ascending OID order
     * @throws NullPointerException when an argument is null
     * @throws SchemaValueCodecException when the payload is malformed or names an unretained descriptor
     */
    public static List<DecodedObject> decodeCheckpointObjectPayload(
            byte[] payload, Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors) {
        return CheckpointPayloadCodec.decodeObjectPayload(payload, descriptors);
    }
}
