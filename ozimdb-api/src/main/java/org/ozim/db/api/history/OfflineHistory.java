package org.ozim.db.api.history;

import java.nio.file.Path;
import org.ozim.db.api.exception.ConfigurationException;
import org.ozim.db.api.exception.DurabilityException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.LifecycleException;
import org.ozim.db.api.exception.OfflineErrorCode;
import org.ozim.db.api.exception.OfflineHistoryException;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.internal.EngineBootstrap;

/**
 * Thread-confined, read-only verified view of a quiescent Database Directory.
 *
 * <p>{@link #open(Path, OfflineOptions)} acquires the exclusive source lease
 * (held until {@link #close()}), then performs complete full-history
 * verification from genesis through the current head — every segment,
 * transaction, checkpoint, Manifest, chain link, and signature — without
 * modifying the source. A valid source returns a facade over its immutable
 * {@link VerificationReport}; an invalid or unverifiable source aborts with
 * {@link OfflineHistoryException} carrying that report. Reconstruction,
 * materialization, and export are class-independent, read-only operations
 * over the verified source. State Restore installs the verified selected
 * state into a new database identity in an isolated destination; it never
 * accepts an exported document as its input.</p>
 */
public interface OfflineHistory extends AutoCloseable {
    /**
     * Opens a quiescent source after complete full-history verification.
     *
     * <p>The exclusive source lease is acquired before verification and held
     * until {@link #close()}; acquiring it never creates or modifies a source
     * file. The source is verified from genesis in deterministic order; the
     * first failure stops the traversal and is localized in the report carried
     * by the failure. A recoverable short crash tail and an inconsistent
     * {@code LOCK} file are warnings in a {@code VALID} report, never
     * failures, and offline operations reconstruct only the committed prefix:
     * the source is never modified and no recovery ABORT is appended.</p>
    *
    * @param source source database directory
    * @param options offline verification options
    * @return an open offline facade over the verified source
    * @throws IllegalArgumentException if either argument is null
    * @throws ConfigurationException with {@link ErrorCode#INVALID_CONFIGURATION} when no single engine provider is
    *         resolvable; a consumer must require the ozimdb aggregate module
    * @throws OfflineHistoryException with {@link OfflineErrorCode#SOURCE_BUSY} when a live database or another
    *         offline facade holds the source lease
    * @throws DurabilityException with {@link ErrorCode#IO_ERROR} when the source lease cannot be acquired for a
    *         reason other than contention (for example the {@code LOCK} channel cannot be opened); the open fails
    *         closed and never verifies without the lease. Any other runtime failure of lease acquisition likewise
    *         propagates unchanged
    * @throws OfflineHistoryException with {@link OfflineErrorCode#VERIFICATION_FAILED} when the source is invalid
    *         or unverifiable; {@code context().verificationReport()} carries the complete report, including the
    *         localized first failure
    */
    static OfflineHistory open(Path source, OfflineOptions options) {
        if (source == null || options == null) {
            throw new IllegalArgumentException("Offline source and options cannot be null");
        }
        return EngineBootstrap.requireExactlyOne(source).openOffline(source, options);
    }

    /**
     * Returns the complete source verification report. The report remains
     * usable after {@link #close()}.
     *
     * @return the immutable report
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION} when called from a thread
     *         other than the opening thread
     */
    VerificationReport verificationReport();

    /**
     * Reconstructs class-independent state at the selected target.
     *
     * <p>Resolution is exact: transaction zero is the genesis empty state, a
     * positive transaction must name a committed transaction, and a timestamp
     * selects the greatest (commit timestamp, transaction ID) pair at or
     * before the instant. Reconstruction starts from the newest eligible
     * final checkpoint at or before the resolved transaction and replays
     * committed mutations through it; a defective eligible checkpoint fails
     * instead of falling back. No domain class, adapter, upcaster, or
     * tokenizer is loaded.</p>
     *
     * @param target a non-null history target
     * @return immutable historical state
     * @throws IllegalArgumentException if {@code target} is null
     * @throws IllegalStateException if this facade is closed
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION} when called from a thread
     *         other than the opening thread
     * @throws OfflineHistoryException with {@link OfflineErrorCode#TARGET_NOT_FOUND} when the target is aborted,
     *         unknown, or beyond the head
     * @throws OfflineHistoryException with {@link OfflineErrorCode#ELIGIBLE_CHECKPOINT_INVALID} when the newest
     *         eligible checkpoint at or before the target is defective
     * @throws OfflineHistoryException with {@link OfflineErrorCode#VERIFICATION_FAILED} when a committed payload
     *         cannot be reconstructed despite the valid verification report
     */
    HistoricalState reconstruct(HistoryTarget target);

    /**
     * Materializes the selected state using explicit runtime hydration options.
     *
     * <p>Materialization uses only the explicit schema bindings, adapters,
     * upcasters, and module-opening policy of the options against the target
     * catalog: every reachable class must be bound at the catalog-pinned
     * version with every persisted field mapped, no class is loaded by name,
     * and the options class loader does not locate classes and has no effect on
     * the outcome. Shared references
     * and supported cycles preserve identity across the returned graph.</p>
     *
     * @param target a non-null history target
     * @param options non-null hydration options
     * @return an all-or-nothing materialized object graph
     * @throws IllegalArgumentException if either argument is null
     * @throws IllegalStateException if this facade is closed
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION} when called from a thread
     *         other than the opening thread
     * @throws OfflineHistoryException with {@link OfflineErrorCode#TARGET_NOT_FOUND},
     *         {@link OfflineErrorCode#ELIGIBLE_CHECKPOINT_INVALID}, or
     *         {@link OfflineErrorCode#VERIFICATION_FAILED} for the resolution and reconstruction failures above
     * @throws OfflineHistoryException when a required capability is missing or invalid, with
     *         {@link OfflineErrorCode#CLASS_UNAVAILABLE}, {@link OfflineErrorCode#CLASS_NOT_REGISTERED},
     *         {@link OfflineErrorCode#INVALID_SCHEMA_DEFINITION},
     *         {@link OfflineErrorCode#SCHEMA_VERSION_CONFLICT}, {@link OfflineErrorCode#MIGRATION_REQUIRED},
     *         {@link OfflineErrorCode#UPCASTER_MISSING}, {@link OfflineErrorCode#MIGRATION_FAILED},
     *         {@link OfflineErrorCode#MODULE_NOT_OPEN}, {@link OfflineErrorCode#AMBIGUOUS_FIELD_BINDING},
     *         {@link OfflineErrorCode#INCOMPATIBLE_FIELD_TYPE},
     *         {@link OfflineErrorCode#UNSUPPORTED_GRAPH_CYCLE}, {@link OfflineErrorCode#FIELD_ACCESS_FAILED},
     *         {@link OfflineErrorCode#UNSUPPORTED_CONTAINER_VALUE},
     *         {@link OfflineErrorCode#FINAL_POJO_FIELD_UNSUPPORTED},
     *         {@link OfflineErrorCode#CONSTRUCTOR_REJECTED},
     *         {@link OfflineErrorCode#CONSTRUCTOR_NORMALIZATION_UNSUPPORTED},
     *         {@link OfflineErrorCode#ADAPTER_UNAVAILABLE}, {@link OfflineErrorCode#ADAPTER_VERSION_MISMATCH}, or
     *         {@link OfflineErrorCode#ADAPTER_ROUNDTRIP_MISMATCH}; no partial graph is returned
     */
    MaterializedHistory materialize(HistoryTarget target, HydrationOptions options);

    /**
     * Atomically exports the selected state as a canonical JSON document.
     *
     * <p>The output path must not exist. The canonical document is written to
     * a unique sibling temporary file, forced, and published atomically; a
     * failure before the move leaves no output document. A parent-directory
     * synchronization failure after the move is ambiguous: the output was
     * published, cleanup is best-effort, and the output may still exist.</p>
     *
     * @param output a non-existent output path
     * @param target a non-null history target
     * @throws IllegalArgumentException if either argument is null
     * @throws IllegalStateException if this facade is closed
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION} when called from a thread
     *         other than the opening thread
     * @throws DurabilityException with {@link ErrorCode#DURABILITY_UNSUPPORTED} on Windows, before any file is
     *         created
     * @throws OfflineHistoryException with {@link OfflineErrorCode#OUTPUT_EXISTS} when the output path exists
     * @throws OfflineHistoryException with {@link OfflineErrorCode#OUTPUT_IO_ERROR} when the document cannot be
     *         represented or published before its atomic move
     * @throws OfflineHistoryException with {@link OfflineErrorCode#PUBLICATION_FAILED} when the output was
     *         published by the atomic move but the parent directory could not be confirmed durable; the
     *         outcome is ambiguous and the output may exist
     * @throws OfflineHistoryException with {@link OfflineErrorCode#TARGET_NOT_FOUND},
     *         {@link OfflineErrorCode#ELIGIBLE_CHECKPOINT_INVALID}, or
     *         {@link OfflineErrorCode#VERIFICATION_FAILED} for the resolution and reconstruction failures above
     */
    void export(Path output, HistoryTarget target);

    /**
     * Publishes a new database containing the selected state.
     *
     * <p>State Restore creates a new database with a new Database UUID and
     * fresh transaction and integrity-chain history: creation publishes the
     * empty genesis state, then one atomic initial import transaction
     * installs the complete catalogs visible at the target (historical
     * descriptors, current bindings, Migration Paths, and index definitions)
     * and every live object at its preserved OID and stored schema version,
     * so the new committed history starts at transaction {@code 1}. Source
     * transaction IDs, signatures, and chain head are not transplanted. The
     * source OID high-water mark and the target-visible index high-water
     * mark are preserved as allocator floors, including gaps from deleted
     * objects and dropped indexes. Semantically available indexes rebuild
     * from the restored state; custom-tokenizer or migration-dependent
     * definitions remain pending rather than substituting semantics. The
     * database is built in a unique sibling staging directory on the
     * destination filesystem, validated, and published atomically; the
     * destination must be absent or a completely empty real directory, its
     * parent must exist, and source and destination must be distinct with
     * neither containing the other. The restored integrity mode defaults to
     * the source mode; changing it requires an explicit override, and a
     * signed target requires a signer in the options. No failure leaves a
     * partial destination or a staging publication.</p>
     *
     * @param destination a non-null destination path
     * @param target a non-null history target
     * @param options non-null restore options
     * @return immutable State Restore provenance and counts
     * @throws IllegalArgumentException if any argument is null
     * @throws IllegalStateException if this facade is closed
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION} when called from a thread
     *         other than the opening thread
     * @throws DurabilityException with {@link ErrorCode#DURABILITY_UNSUPPORTED} on Windows, before any file is
     *         created
     * @throws OfflineHistoryException with {@link OfflineErrorCode#TARGET_NOT_FOUND},
     *         {@link OfflineErrorCode#ELIGIBLE_CHECKPOINT_INVALID}, or
     *         {@link OfflineErrorCode#VERIFICATION_FAILED} for the resolution and reconstruction failures above
     * @throws OfflineHistoryException with {@link OfflineErrorCode#DESTINATION_NOT_EMPTY} when the destination
     *         exists and is not a completely empty real directory
     * @throws OfflineHistoryException with {@link OfflineErrorCode#DESTINATION_IO_ERROR} when the source and
     *         destination alias or contain each other, the destination parent is missing, the source is not an
     *         existing real directory, a signed target has no valid signer, or the staged database cannot be
     *         built or validated
     * @throws OfflineHistoryException with {@link OfflineErrorCode#DESTINATION_IO_ERROR} when the staged
     *         database cannot be published atomically onto the destination (the destination is unchanged)
     * @throws OfflineHistoryException with {@link OfflineErrorCode#PUBLICATION_FAILED} when the staged
     *         database was published by the atomic move but the parent directory could not be confirmed
     *         durable; the outcome is ambiguous and the destination may exist
     */
    RestoreResult restore(Path destination, HistoryTarget target, RestoreOptions options);

    /**
     * Idempotently releases the source lease and channels. Immutable result values
     * remain usable after close.
     *
     * @throws LifecycleException with {@link ErrorCode#CLOSE_FAILED} when the source lease cannot be released;
     *         the facade stays open and {@code close()} may be retried
     */
    @Override
    void close();
}
