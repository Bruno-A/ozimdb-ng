package org.ozim.db.internal.storage.log;

import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.internal.storage.seam.DurableStorage;

/**
 * The immutable configuration of one mutation log.
 *
 * <p>The operational limits are configuration, never format constants: the
 * version-1 binary format encodes no default segment size and no default
 * maximum frame length.</p>
 *
 * <p>Version 1 starts every log at segment sequence one, linked back to
 * sequence zero. A checkpoint-referenced start belongs to checkpoint
 * publication, not here.</p>
 */
public final class MutationLogConfig {

    /** The default active-segment size in bytes. */
    public static final long DEFAULT_SEGMENT_SIZE_BYTES = 64L * 1024 * 1024;

    /** The default maximum complete frame length in bytes. */
    public static final int DEFAULT_MAX_FRAME_LENGTH_BYTES = 256 * 1024 * 1024;

    private final Path mutationsDirectory;
    private final UUID databaseUuid;
    private final IntegrityMode integrityMode;
    private final DurableStorage storage;
    private final long segmentSizeBytes;
    private final int maxFrameLengthBytes;

    private MutationLogConfig(Builder builder) {
        this.mutationsDirectory = builder.mutationsDirectory;
        this.databaseUuid = builder.databaseUuid;
        this.integrityMode = builder.integrityMode;
        this.storage = builder.storage;
        this.segmentSizeBytes = builder.segmentSizeBytes;
        this.maxFrameLengthBytes = builder.maxFrameLengthBytes;
    }

    /**
     * Starts a configuration builder.
     *
     * @param mutationsDirectory the directory that holds the segment files
     * @param databaseUuid the database identity
     * @param integrityMode the database integrity mode
     * @param storage the durable-storage seam every durable operation goes through
     * @return the builder
     */
    public static Builder builder(
            Path mutationsDirectory, UUID databaseUuid, IntegrityMode integrityMode, DurableStorage storage) {
        return new Builder(mutationsDirectory, databaseUuid, integrityMode, storage);
    }

    Path mutationsDirectory() {
        return mutationsDirectory;
    }

    UUID databaseUuid() {
        return databaseUuid;
    }

    IntegrityMode integrityMode() {
        return integrityMode;
    }

    DurableStorage storage() {
        return storage;
    }

    long segmentSizeBytes() {
        return segmentSizeBytes;
    }

    int maxFrameLengthBytes() {
        return maxFrameLengthBytes;
    }

    /**
     * Returns the durable integrity-mode identifier of the configured mode.
     *
     * @return the identifier
     */
    int integrityModeId() {
        return switch (integrityMode) {
            case NONE -> StorageFormat.MODE_NONE;
            case HASH_CHAIN -> StorageFormat.MODE_HASH_CHAIN;
            case SIGNED_HASH_CHAIN -> StorageFormat.MODE_SIGNED_HASH_CHAIN;
        };
    }

    /**
     * The validated builder of a mutation log configuration.
     */
    public static final class Builder {

        private final Path mutationsDirectory;
        private final UUID databaseUuid;
        private final IntegrityMode integrityMode;
        private final DurableStorage storage;
        private long segmentSizeBytes = DEFAULT_SEGMENT_SIZE_BYTES;
        private int maxFrameLengthBytes = DEFAULT_MAX_FRAME_LENGTH_BYTES;

        private Builder(
                Path mutationsDirectory, UUID databaseUuid, IntegrityMode integrityMode, DurableStorage storage) {
            this.mutationsDirectory = mutationsDirectory;
            this.databaseUuid = databaseUuid;
            this.integrityMode = integrityMode;
            this.storage = storage;
        }

        /**
         * Sets the active-segment size.
         *
         * @param bytes the size in bytes, at least one minimum frame plus header
         * @return this builder
         */
        public Builder segmentSizeBytes(long bytes) {
            this.segmentSizeBytes = bytes;
            return this;
        }

        /**
         * Sets the maximum complete frame length.
         *
         * @param bytes the maximum in bytes
         * @return this builder
         */
        public Builder maxFrameLengthBytes(int bytes) {
            this.maxFrameLengthBytes = bytes;
            return this;
        }

        /**
         * Validates and builds the configuration.
         *
         * @return the immutable configuration
         * @throws IllegalArgumentException when a required value is null or a
         *     limit is outside its accepted range
         */
        public MutationLogConfig build() {
            Objects.requireNonNull(mutationsDirectory, "Mutations directory cannot be null");
            Objects.requireNonNull(databaseUuid, "Database UUID cannot be null");
            Objects.requireNonNull(integrityMode, "Integrity mode cannot be null");
            Objects.requireNonNull(storage, "Durable storage cannot be null");
            if (segmentSizeBytes < StorageFormat.SEGMENT_HEADER_LENGTH + StorageFormat.MIN_FRAME_LENGTH) {
                throw new IllegalArgumentException(
                        "A segment must hold its header and one minimum frame");
            }
            if (maxFrameLengthBytes < StorageFormat.MIN_FRAME_LENGTH) {
                throw new IllegalArgumentException(
                        "The maximum frame length is at least " + StorageFormat.MIN_FRAME_LENGTH);
            }
            if (maxFrameLengthBytes
                    > Integer.MAX_VALUE - StorageFormat.FRAME_HEADER_LENGTH - StorageFormat.FRAME_CRC_LENGTH) {
                throw new IllegalArgumentException("The maximum frame length exceeds the addressable range");
            }
            return new MutationLogConfig(this);
        }
    }
}
