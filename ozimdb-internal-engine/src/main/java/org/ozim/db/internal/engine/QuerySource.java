package org.ozim.db.internal.engine;

import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import org.ozim.db.api.Oid;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.index.Tokenizer;
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.internal.schema.runtime.ClassBinding;
import org.ozim.db.internal.schema.runtime.HydrationContext;

/**
 * The transaction view a snapshot-bound query binds and executes against.
 *
 * <p>A read transaction serves its pinned committed state; a write transaction serves its
 * private overlay at execution time while schema binding stays pinned to the generation
 * captured when the query was created. Both enforce thread confinement before lifecycle
 * state on every query operation.</p>
 */
interface QuerySource {

    /** Enforces confinement and open state for one query operation. */
    void requireOpen(String operation);

    /** Returns the Class ID bound to one Java type in this view, or {@code null}. */
    ClassId classIdOf(Class<?> type);

    /** Returns the runtime binding of one Class ID in this view, or {@code null}. */
    ClassBinding bindingOf(ClassId classId);

    /** Returns the current descriptor of one Class ID in this view, or {@code null}. */
    SchemaDescriptor currentDescriptor(ClassId classId);

    /** Returns the snapshot transaction identity recorded in binding diagnostics. */
    TransactionId snapshotTransactionId();

    /** Returns the tokenizer catalog captured at database open. */
    Map<TokenizerId, Tokenizer> tokenizers();

    /** Returns the rows of one exact Class ID visible to this view. */
    Map<Oid, IRObject> objectsOf(ClassId classId);

    /** Returns this view's index catalog snapshot for one exact Class ID. */
    java.util.List<IndexDescriptor> indexesOf(ClassId classId);

    /** Returns this view's internally pending Index IDs for one exact Class ID. */
    java.util.Set<org.ozim.db.api.index.IndexId> pendingIndexesOf(ClassId classId);

    /** Hydrates one visible row through this transaction. */
    Object hydrate(Oid oid, Class<?> type);

    /**
     * Returns the hydration context of this view, for migrating stored rows to
     * the pinned current version at the intermediate-representation level
     * during query evaluation (no Java construction).
     */
    HydrationContext hydrationContext();

    /** Returns the OID one exact instance is attached under in this transaction/session. */
    Oid attachedOidOf(Object instance);

    /** Returns the database directory for structured diagnostics. */
    Path directory();

    /** Returns the database UUID for structured diagnostics. */
    UUID databaseUuid();
}
