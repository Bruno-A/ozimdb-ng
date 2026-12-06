package org.ozim.db.internal.storage.log;

/**
 * One net mutation of a transaction.
 *
 * <p>Storage owns the payload version prefix and the identity prefix it orders
 * by. Everything after the identity prefix is the opaque body owned by the
 * schema/value/index codec of a later milestone: this type never interprets a
 * descriptor, a field value, or an index definition.</p>
 *
 * <p>The canonical order is fixed by the Storage Format Contract: schema
 * defines by Class ID then schema version, then index drops by Index ID, then
 * index defines by Index ID, then object mutations by ascending OID.</p>
 */
public sealed interface MutationRecord permits
        MutationRecord.SchemaDefine,
        MutationRecord.IndexDefine,
        MutationRecord.IndexDrop,
        MutationRecord.ObjectPut,
        MutationRecord.ObjectDelete {

    /** The metadata class rank of a schema define. */
    int ORDER_SCHEMA_DEFINE = 0;

    /** The metadata class rank of an index drop. */
    int ORDER_INDEX_DROP = 1;

    /** The metadata class rank of an index define. */
    int ORDER_INDEX_DEFINE = 2;

    /** The metadata class rank of an object mutation. */
    int ORDER_OBJECT = 3;

    /**
     * Returns the record type.
     *
     * @return the record type
     */
    RecordType type();

    /**
     * Returns the canonical ordering key.
     *
     * @return the ordering key
     */
    Ordering ordering();

    /**
     * Encodes the complete payload, including the version prefix.
     *
     * @return the payload bytes
     */
    byte[] encode();

    /**
     * The canonical ordering key of a mutation.
     *
     * @param orderClass the metadata class rank
     * @param id the Class ID, Index ID, or OID the record is ordered by
     * @param subId the schema version for a schema define, otherwise zero
     */
    record Ordering(int orderClass, long id, int subId) implements Comparable<Ordering> {

        @Override
        public int compareTo(Ordering other) {
            int byClass = Integer.compare(orderClass, other.orderClass);
            if (byClass != 0) {
                return byClass;
            }
            int byId = Long.compare(id, other.id);
            if (byId != 0) {
                return byId;
            }
            return Integer.compare(subId, other.subId);
        }
    }

    /**
     * A schema descriptor, catalog-binding, or migration-path change.
     *
     * @param classId the affected Class ID
     * @param schemaVersion the affected schema version
     * @param body the opaque codec body starting at the change flags
     */
    record SchemaDefine(long classId, int schemaVersion, byte[] body) implements MutationRecord {

        /**
         * Validates and copies the record.
         *
         * @throws IllegalArgumentException when an identity is not positive, a
         *     version is not positive, a field count is negative, or the body is null
         */
        public SchemaDefine {
            if (classId <= 0) {
                throw new IllegalArgumentException("A Class ID is positive");
            }
            if (schemaVersion <= 0) {
                throw new IllegalArgumentException("A schema version is positive");
            }
            if (body == null) {
                throw new IllegalArgumentException("A schema define body cannot be null");
            }
            body = body.clone();
        }

        @Override
        public byte[] body() {
            return body.clone();
        }

        @Override
        public RecordType type() {
            return RecordType.SCHEMA_DEFINE;
        }

        @Override
        public Ordering ordering() {
            return new Ordering(ORDER_SCHEMA_DEFINE, classId, schemaVersion);
        }

        @Override
        public byte[] encode() {
            return new Writer(body.length + 16)
                    .raw(Frame.payloadPrefix())
                    .u64(classId)
                    .u32(schemaVersion)
                    .raw(body)
                    .toByteArray();
        }
    }

    /**
     * An index definition.
     *
     * @param indexId the affected Index ID
     * @param body the opaque codec body starting at the Class ID
     */
    record IndexDefine(long indexId, byte[] body) implements MutationRecord {

        /**
         * Validates and copies the record.
         *
         * @throws IllegalArgumentException when an identity is not positive, a
         *     version is not positive, a field count is negative, or the body is null
         */
        public IndexDefine {
            if (indexId <= 0) {
                throw new IllegalArgumentException("An Index ID is positive");
            }
            if (body == null) {
                throw new IllegalArgumentException("An index define body cannot be null");
            }
            body = body.clone();
        }

        @Override
        public byte[] body() {
            return body.clone();
        }

        @Override
        public RecordType type() {
            return RecordType.INDEX_DEFINE;
        }

        @Override
        public Ordering ordering() {
            return new Ordering(ORDER_INDEX_DEFINE, indexId, 0);
        }

        @Override
        public byte[] encode() {
            return new Writer(body.length + 12)
                    .raw(Frame.payloadPrefix())
                    .u64(indexId)
                    .raw(body)
                    .toByteArray();
        }
    }

    /**
     * An index drop.
     *
     * @param indexId the affected Index ID
     */
    record IndexDrop(long indexId) implements MutationRecord {

        /**
         * Validates the record.
         *
         * @throws IllegalArgumentException when an identity is not positive or a
         *     version is not positive
         */
        public IndexDrop {
            if (indexId <= 0) {
                throw new IllegalArgumentException("An Index ID is positive");
            }
        }

        @Override
        public RecordType type() {
            return RecordType.INDEX_DROP;
        }

        @Override
        public Ordering ordering() {
            return new Ordering(ORDER_INDEX_DROP, indexId, 0);
        }

        @Override
        public byte[] encode() {
            return new Writer(12)
                    .raw(Frame.payloadPrefix())
                    .u64(indexId)
                    .toByteArray();
        }
    }

    /**
     * An object creation or replacement.
     *
     * @param oid the affected OID
     * @param classId the object Class ID
     * @param schemaVersion the persisted schema version
     * @param fieldCount the persisted field count
     * @param body the opaque codec body starting at the first field
     */
    record ObjectPut(long oid, long classId, int schemaVersion, int fieldCount, byte[] body)
            implements MutationRecord {

        /**
         * Validates and copies the record.
         *
         * @throws IllegalArgumentException when an identity is not positive, a
         *     version is not positive, a field count is negative, or the body is null
         */
        public ObjectPut {
            if (oid <= 0) {
                throw new IllegalArgumentException("An OID is positive");
            }
            if (classId <= 0) {
                throw new IllegalArgumentException("A Class ID is positive");
            }
            if (schemaVersion <= 0) {
                throw new IllegalArgumentException("A schema version is positive");
            }
            if (fieldCount < 0) {
                throw new IllegalArgumentException("A field count cannot be negative");
            }
            if (body == null) {
                throw new IllegalArgumentException("An object put body cannot be null");
            }
            body = body.clone();
        }

        @Override
        public byte[] body() {
            return body.clone();
        }

        @Override
        public RecordType type() {
            return RecordType.OBJECT_PUT;
        }

        @Override
        public Ordering ordering() {
            return new Ordering(ORDER_OBJECT, oid, 0);
        }

        @Override
        public byte[] encode() {
            return new Writer(body.length + 28)
                    .raw(Frame.payloadPrefix())
                    .u64(oid)
                    .u64(classId)
                    .u32(schemaVersion)
                    .u32(fieldCount)
                    .raw(body)
                    .toByteArray();
        }
    }

    /**
     * An object deletion.
     *
     * @param oid the affected OID
     * @param classId the object Class ID
     * @param lastSchemaVersion the last persisted schema version
     */
    record ObjectDelete(long oid, long classId, int lastSchemaVersion) implements MutationRecord {

        /**
         * Validates the record.
         *
         * @throws IllegalArgumentException when an identity is not positive or a
         *     version is not positive
         */
        public ObjectDelete {
            if (oid <= 0) {
                throw new IllegalArgumentException("An OID is positive");
            }
            if (classId <= 0) {
                throw new IllegalArgumentException("A Class ID is positive");
            }
            if (lastSchemaVersion <= 0) {
                throw new IllegalArgumentException("A schema version is positive");
            }
        }

        @Override
        public RecordType type() {
            return RecordType.OBJECT_DELETE;
        }

        @Override
        public Ordering ordering() {
            return new Ordering(ORDER_OBJECT, oid, 0);
        }

        @Override
        public byte[] encode() {
            return new Writer(24)
                    .raw(Frame.payloadPrefix())
                    .u64(oid)
                    .u64(classId)
                    .u32(lastSchemaVersion)
                    .toByteArray();
        }
    }
}
