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
 * The version-1 schema and value codec.
 *
 * <p>Encoding is all-or-nothing: a value that cannot be represented in its
 * canonical form fails before a byte is published. Decoding is all-or-nothing
 * too: every structure is validated against its enclosing payload and no
 * partially decoded descriptor, object, or value is returned.</p>
 *
 * <p>The scalar grammar of ticket 12a is a strict byte-identical subset of
 * the accepted version-1 grammar implemented here; a byte outside the
 * version-1 tables is rejected as
 * {@link SchemaValueCodecFailure#UNKNOWN_TAG}.</p>
 *
 * <p>The type table is in {@code SchemaTypeTags}, the scalar leaves in
 * {@code ScalarLeafCodec}, the recursive value grammar in {@code ValueCodec},
 * the temporal bodies in {@code TemporalCodec}, and the descriptor and object
 * grammar in {@code PayloadCodec}; this class is the single public seam over
 * them.</p>
 */
public final class SchemaValueCodec {

    private SchemaValueCodec() {
    }

    /**
     * Encodes one {@code SchemaType} in the version-1 grammar: a scalar or
     * temporal simple type is its single tag byte, a reference carries its
     * target Class ID, and a container type carries its component types
     * recursively.
     *
     * @param type the type
     * @return the encoded type
     * @throws NullPointerException when {@code type} is null
     * @throws SchemaValueCodecException with {@code UNKNOWN_TAG} for the
     *     deprecated targetless OID-reference token, or with
     *     {@code NESTING_TOO_DEEP} beyond the hard nesting-depth limit of 256
     */
    public static byte[] encodeSchemaType(SchemaType type) {
        Objects.requireNonNull(type, "SchemaType cannot be null");
        PayloadWriter writer = new PayloadWriter(16);
        SchemaTypeTags.writeType(writer, type);
        return writer.toByteArray();
    }

    /**
     * Decodes exactly one {@code SchemaType}.
     *
     * @param encoded the encoded type
     * @return the type
     * @throws NullPointerException when {@code encoded} is null
     * @throws SchemaValueCodecException with {@code UNKNOWN_TAG} for a byte
     *     outside the version-1 tables, {@code NESTING_TOO_DEEP} beyond the hard
     *     nesting-depth limit of 256, or {@code TRAILING_BYTES} when bytes
     *     remain after the type
     */
    public static SchemaType decodeSchemaType(byte[] encoded) {
        Objects.requireNonNull(encoded, "Encoded SchemaType cannot be null");
        PayloadReader reader = new PayloadReader(encoded);
        SchemaType type = SchemaTypeTags.readType(reader);
        if (reader.hasRemaining()) {
            throw CodecFailures.trailingBytes(reader.position(), "a single SchemaType");
        }
        return type;
    }

    /**
     * Returns the temporal kind of a temporal simple type.
     *
     * @param type the schema type
     * @return its temporal kind, or {@code null} when the type is not temporal
     * @throws NullPointerException when {@code type} is null
     */
    public static IRValue.TemporalKind temporalKindOf(SchemaType type) {
        Objects.requireNonNull(type, "SchemaType cannot be null");
        return type instanceof SchemaType.SimpleType simple ? TemporalCodec.kindOfSimple(simple) : null;
    }

    /**
     * Validates migration paths against the catalog rules: ascending source
     * and target versions, unique paths, and step chains that meet exactly.
     *
     * @param paths the paths to validate
     * @throws NullPointerException when {@code paths} is null
     * @throws SchemaValueCodecException when a path rule is violated
     */
    public static void requireValidMigrationPaths(java.util.List<DurableMigrationPath> paths) {
        Objects.requireNonNull(paths, "Migration paths cannot be null");
        PayloadCodec.requireValidPaths(paths);
    }

    /**
     * Encodes one {@code IRValue}.
     *
     * @param value the value
     * @return the encoded value
     * @throws NullPointerException when {@code value} is null
     * @throws SchemaValueCodecException when the value cannot be represented in
     *     its canonical form
     */
    public static byte[] encodeValue(IRValue value) {
        return ValueCodec.encodeValue(value);
    }

    /**
     * Decodes exactly one {@code IRValue} against its declared type.
     *
     * @param encoded the encoded value
     * @param expectedType the declared field type
     * @return the value
     * @throws NullPointerException when an argument is null
     * @throws SchemaValueCodecException when the bytes are malformed or do not
     *     match the declared type
     */
    public static IRValue decodeValue(byte[] encoded, SchemaType expectedType) {
        return ValueCodec.decodeValue(encoded, expectedType);
    }

    /**
     * Encodes the body of one {@code SCHEMA_DEFINE} payload carrying only a
     * descriptor body.
     *
     * <p>The body starts at the change flags: the payload version prefix, Class
     * ID, and schema version are framed by the mutation log.</p>
     *
     * @param descriptor the descriptor
     * @return the encoded body
     * @throws NullPointerException when {@code descriptor} is null
     * @throws SchemaValueCodecException when a descriptor rule is violated
     */
    public static byte[] encodeSchemaDefineBody(SchemaDescriptor descriptor) {
        return PayloadCodec.encodeSchemaDefineBody(descriptor);
    }

    /**
     * Encodes the body of one {@code SCHEMA_DEFINE} payload from its change
     * kinds. At least one of descriptor or binding must be present; migration
     * paths ride along only with one of them. A {@code null} argument leaves
     * its flag unset.
     *
     * @param descriptor the descriptor body, or {@code null} for a binding-only rename
     * @param binding the catalog binding body, or {@code null} when unchanged
     * @param migrationPaths the additive migration paths, or {@code null} when none are published
     * @return the encoded body
     * @throws NullPointerException when {@code migrationPaths} elements are null
     * @throws SchemaValueCodecException when a change-body rule is violated
     */
    public static byte[] encodeSchemaDefineBody(
            SchemaDescriptor descriptor, DurableCatalogBinding binding,
            List<DurableMigrationPath> migrationPaths) {
        return PayloadCodec.encodeSchemaDefineBody(descriptor, binding, migrationPaths);
    }

    /**
     * Decodes one complete {@code SCHEMA_DEFINE} payload.
     *
     * @param payload the payload bytes, including the version prefix and identity
     * @return every change body the payload carries
     * @throws NullPointerException when {@code payload} is null
     * @throws SchemaValueCodecException when the payload is malformed
     */
    public static DecodedSchemaDefine decodeSchemaDefinePayload(byte[] payload) {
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
     *     descriptor or a value violates a descriptor rule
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
     * @param binding the current durable catalog binding
     * @return the encoded entry
     * @throws NullPointerException when the binding is null
     */
    public static byte[] encodeCheckpointBinding(DurableCatalogBinding binding) {
        return CheckpointPayloadCodec.encodeBinding(binding);
    }

    /**
     * Encodes one tagged checkpoint {@code MigrationPathFull} entry.
     *
     * @param classId the Class ID the path belongs to
     * @param path the retained migration path
     * @return the encoded entry
     * @throws NullPointerException when an argument is null
     */
    public static byte[] encodeCheckpointMigrationPath(ClassId classId, DurableMigrationPath path) {
        return CheckpointPayloadCodec.encodePath(classId, path);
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
     * Encodes the body of one {@code INDEX_DEFINE} payload.
     *
     * <p>The body starts at the Class ID: the payload version prefix and Index ID
     * identity prefix are framed by the mutation log.</p>
     *
     * @param descriptor the index descriptor
     * @return the encoded body
     * @throws NullPointerException when {@code descriptor} is null
     */
    public static byte[] encodeIndexDefineBody(org.ozim.db.api.index.IndexDescriptor descriptor) {
        return IndexPayloadCodec.encodeDefineBody(descriptor);
    }

    /**
     * Decodes one complete {@code INDEX_DEFINE} payload.
     *
     * @param payload the payload bytes, including the version prefix and Index ID
     * @return the decoded descriptor
     * @throws NullPointerException when {@code payload} is null
     * @throws SchemaValueCodecException when the payload is malformed or violates an index rule
     */
    public static org.ozim.db.api.index.IndexDescriptor decodeIndexDefinePayload(byte[] payload) {
        return IndexPayloadCodec.decodeDefinePayload(payload);
    }

    /**
     * Decodes one complete {@code INDEX_DROP} payload.
     *
     * @param payload the payload bytes, including the version prefix and Index ID
     * @return the dropped Index ID
     * @throws NullPointerException when {@code payload} is null
     * @throws SchemaValueCodecException when the payload is malformed
     */
    public static org.ozim.db.api.index.IndexId decodeIndexDropPayload(byte[] payload) {
        return IndexPayloadCodec.decodeDropPayload(payload);
    }

    /**
     * Encodes one checkpoint index-definition entry, starting at its Index ID.
     *
     * @param descriptor the index descriptor
     * @return the encoded entry
     * @throws NullPointerException when {@code descriptor} is null
     */
    public static byte[] encodeCheckpointIndexDefinition(
            org.ozim.db.api.index.IndexDescriptor descriptor) {
        return IndexPayloadCodec.encodeCheckpointEntry(descriptor);
    }

    /**
     * Decodes one complete checkpoint index block payload.
     *
     * @param payload the block payload, including its version prefix and entry count
     * @return the decoded descriptors in block order
     * @throws NullPointerException when {@code payload} is null
     * @throws SchemaValueCodecException when the payload is malformed or violates an index rule
     */
    public static List<org.ozim.db.api.index.IndexDescriptor> decodeCheckpointIndexPayload(byte[] payload) {
        return IndexPayloadCodec.decodeCheckpointPayload(payload);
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
