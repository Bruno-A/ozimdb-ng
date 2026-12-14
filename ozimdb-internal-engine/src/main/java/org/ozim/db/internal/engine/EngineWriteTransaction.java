package org.ozim.db.internal.engine;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.ozim.db.api.Oid;
import org.ozim.db.api.query.Query;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.WriteTransaction;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.exception.TransactionException;
import org.ozim.db.api.index.IndexRegistry;
import org.ozim.db.api.internal.ApiInternals;
import org.ozim.db.api.query.FieldAccessor;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaRegistration;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.internal.schema.codec.DurableCatalogBinding;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;
import org.ozim.db.internal.schema.codec.SchemaValueCodec;
import org.ozim.db.internal.schema.codec.SchemaValueCodecException;
import org.ozim.db.internal.schema.runtime.ClassBinding;
import org.ozim.db.internal.schema.runtime.HydratedGraph;
import org.ozim.db.internal.schema.runtime.ResolvedRegistration;
import org.ozim.db.internal.schema.runtime.FieldSelection;
import org.ozim.db.internal.schema.runtime.SchemaRuntime;
import org.ozim.db.internal.storage.log.AbortReason;
import org.ozim.db.internal.storage.log.CommitRequest;
import org.ozim.db.internal.storage.log.LogTransaction;
import org.ozim.db.internal.storage.log.MutationLogException;
import org.ozim.db.internal.storage.log.MutationRecord;

/**
 * The write transaction of the Durable Core tracer.
 *
 * <p>Every change is staged in a private overlay and becomes durable and visible
 * only after the version-1 log publishes the forced terminal record. A rollback,
 * a failed operation, or a close without commit discards the complete overlay and
 * leaves no visible catalog or object mutation.</p>
 *
 * <p>Writers are serialized for the lifetime of this transaction. Object fields
 * are captured from the registered accessors and encoded in ascending Field ID
 * order; schema records precede object records, and objects are ordered by OID.</p>
 */
final class EngineWriteTransaction implements WriteTransaction {

    private enum State {
        ACTIVE,
        COMMITTED,
        ABORTED,
        FAILED
    }

    private final EngineSession session;
    private final EngineDatabase database;
    private final DatabaseState base;
    private final LogTransaction logTransaction;
    private final ThreadConfinement confinement;
    private final TransactionId transactionId;

    private final CatalogStaging catalogStaging;
    private final StagedUpcasters stagedUpcasters;
    private final Map<ClassId, ClassBinding> stagedBindings = new LinkedHashMap<>();
    private final Map<Class<?>, ClassId> stagedRuntimeBindings = new LinkedHashMap<>();
    private final Map<Oid, IRObject> stagedPuts = new TreeMap<>();
    private final Map<Oid, IRObject> stagedDeletes = new TreeMap<>();
    private final IdentityHashMap<Object, Oid> identity = new IdentityHashMap<>();
    private final Map<Oid, Object> loaded = new HashMap<>();
    private final Map<Oid, IRObject> loadedObjects = new HashMap<>();
    private final EngineIndexRegistry indexRegistry = new EngineIndexRegistry(this);

    private State state = State.ACTIVE;
    private boolean writerReleased;
    private boolean rollbackOnly;
    private SchemaException rollbackOnlyCause;
    private RuntimeException abortFailure;

    private EngineWriteTransaction(
            EngineSession session, EngineDatabase database, DatabaseState base, LogTransaction logTransaction) {
        this.session = session;
        this.database = database;
        this.base = base;
        this.catalogStaging = new CatalogStaging(base);
        this.stagedUpcasters = new StagedUpcasters(base);
        this.logTransaction = logTransaction;
        this.confinement = new ThreadConfinement(database, "write transaction");
        this.transactionId = TransactionId.of(logTransaction.transactionId());
    }

    static EngineWriteTransaction begin(EngineSession session, EngineDatabase database) {
        if (!database.acquireTransactionSlot()) {
            throw EngineFailures.databaseClosed(
                    database.directory(), database.databaseUuid(), database.stateName());
        }
        boolean writerAcquired = false;
        try {
            if (database.writerIsOwnedByCurrentThread()) {
                throw new IllegalStateException("The current thread already holds the serialized writer position; "
                        + "commit, roll back, or close the open write transaction before starting another");
            }
            try {
                if (!database.tryAcquireWriter()) {
                    throw EngineFailures.writerTimeout(
                            database.directory(), database.databaseUuid(), database.writerTimeout());
                }
                writerAcquired = true;
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw EngineFailures.writerTimeout(
                        database.directory(), database.databaseUuid(), database.writerTimeout());
            }
            LogTransaction logTransaction = database.log().begin();
            return new EngineWriteTransaction(session, database, database.state(), logTransaction);
        } catch (RuntimeException exception) {
            if (writerAcquired) {
                database.releaseWriter();
            }
            database.transactionFinished();
            if (exception instanceof MutationLogException logFailure) {
                RuntimeException mapped = EngineFailures.mapTransactionFailure(
                        logFailure,
                        database.durabilityProfile(),
                        database.directory(),
                        null,
                        "The transaction reservation could not be made durable");
                if (database.log().isPoisoned()) {
                    database.durableFailure(mapped);
                }
                throw mapped;
            }
            throw exception;
        }
    }

    @Override
    public TransactionId id() {
        confinement.require("id", transactionId);
        return transactionId;
    }

    @Override
    public <T> T get(Oid oid, Class<T> type) {
        requireActive("get");
        if (oid == null || type == null) {
            throw new IllegalArgumentException("OID and requested Java type cannot be null");
        }
        ClassId requestedClassId = resolveClassId(type);
        if (requestedClassId == null) {
            throw EngineFailures.classNotRegistered("get", type);
        }
        IRObject object = visibleObject(oid);
        if (object == null) {
            throw EngineFailures.entityNotFound("get", oid, type);
        }
        if (!object.classId().equals(requestedClassId)) {
            throw EngineFailures.entityTypeMismatch("get", oid, type);
        }
        Object cached = loaded.get(oid);
        if (cached != null) {
            if (!type.isInstance(cached)) {
                throw EngineFailures.entityTypeMismatch("get", oid, type);
            }
            return type.cast(cached);
        }
        Object hydrated = hydrate(oid, object, type);
        return type.cast(hydrated);
    }

    @Override
    public <T> Query<T> query(Class<T> type) {
        requireActive("query");
        if (type == null) {
            throw new IllegalArgumentException("Requested Java type cannot be null");
        }
        ClassId classId = resolveClassId(type);
        if (classId == null) {
            throw EngineFailures.classNotRegistered("query", type);
        }
        ClassBinding binding = binding(classId);
        SchemaDescriptor descriptor = descriptor(classId, currentVersion(classId));
        if (binding == null || descriptor == null) {
            throw EngineFailures.classNotRegistered("query", type);
        }
        return new EngineQuery<>(querySource(), type, classId, binding, descriptor);
    }

    /** Returns the query view over this transaction's live overlay (see {@link WriteQuerySource}). */
    QuerySource querySource() {
        return new WriteQuerySource(this);
    }

    EngineSession session() {
        return session;
    }

    EngineDatabase database() {
        return database;
    }

    TransactionId querySnapshotId() {
        return transactionId;
    }

    Oid identityOidOf(Object instance) {
        return identity.get(instance);
    }

    Map<Oid, IRObject> liveQueryObjects() {
        return liveObjects();
    }

    @Override
    public <T> Oid persist(T root) {
        requireActive("persist");
        requireWritable();
        if (root == null) {
            throw new IllegalArgumentException("The root object cannot be null");
        }
        Oid attached = identity.get(root);
        if (attached != null) {
            return attached;
        }
        requireNotOwnedElsewhere(root, "persist");
        Class<?> type = root.getClass();
        ClassId classId = resolveClassId(type);
        if (classId == null) {
            throw EngineFailures.classNotRegistered("persist", type);
        }
        WriteCaptureContext capture = new WriteCaptureContext(this, "persist");
        Oid oid;
        try {
            oid = SchemaRuntime.captureGraph(root, capture);
        } catch (SchemaException exception) {
            markRollbackOnly(exception);
            throw exception;
        }
        capture.merge();
        return oid;
    }

    @Override
    public void update(Oid oid, Object replacement) {
        requireActive("update");
        requireWritable();
        if (oid == null || replacement == null) {
            throw new IllegalArgumentException("OID and replacement object cannot be null");
        }
        IRObject existing = visibleObject(oid);
        if (existing == null) {
            throw EngineFailures.entityNotFound("update", oid, replacement.getClass());
        }
        Class<?> replacementType = replacement.getClass();
        ClassId replacementClassId = resolveClassId(replacementType);
        if (replacementClassId == null) {
            throw EngineFailures.classNotRegistered("update", replacementType);
        }
        if (!replacementClassId.equals(existing.classId())) {
            throw EngineFailures.operationTypeMismatch(
                    database.directory(), database.databaseUuid(), id(), oid,
                    existing.classId(), replacementClassId);
        }
        Oid attached = identity.get(replacement);
        if (attached != null && !attached.equals(oid)) {
            throw EngineFailures.ambiguousAttachment(
                    "update", database.directory(), database.databaseUuid(), id(), attached,
                    "the replacement is already attached under another OID in this transaction");
        }
        requireUpdateAttachable(replacement, oid);
        WriteCaptureContext capture = new WriteCaptureContext(this, "update");
        try {
            SchemaRuntime.captureGraph(replacement, oid, capture);
        } catch (SchemaException exception) {
            markRollbackOnly(exception);
            throw exception;
        }
        capture.merge();
    }

    @Override
    public void delete(Oid oid) {
        requireActive("delete");
        requireWritable();
        if (oid == null) {
            throw new IllegalArgumentException("OID cannot be null");
        }
        IRObject existing = visibleObject(oid);
        if (existing == null) {
            throw EngineFailures.entityNotFound("delete", oid, null);
        }
        IRObject staged = stagedPuts.remove(oid);
        boolean createdInThisTransaction = staged != null && base.object(oid) == null;
        if (!createdInThisTransaction) {
            stagedDeletes.put(oid, staged == null ? existing : staged);
        }
        loaded.remove(oid);
        loadedObjects.remove(oid);
        identity.entrySet().removeIf(entry -> entry.getValue().equals(oid));
    }

    @Override
    public org.ozim.db.api.schema.SchemaRegistry schemas() {
        requireActive("schemas");
        return new EngineSchemaRegistry(this);
    }

    @Override
    public IndexRegistry indexes() {
        requireActive("indexes");
        return indexRegistry;
    }

    @Override
    public void commit() {
        requireActive("commit");
        database.requireDurableWork(transactionId);
        if (rollbackOnly) {
            abortAndFinish();
            throw EngineFailures.transactionRollbackOnly(id(), rollbackOnlyCause);
        }
        ReferentialIntegrity.requireNoDeletedReferences(
                liveObjects(), stagedDeletes.keySet(), database, id());
        List<MutationRecord> mutations;
        try {
            mutations = mutations();
        } catch (SchemaValueCodecException exception) {
            abortAndFinish();
            throw EngineFailures.codecEncodeFailure(exception);
        } catch (RuntimeException exception) {
            abortAndFinish();
            throw exception;
        }
        if (mutations.isEmpty()) {
            abortAndFinish();
            throw new TransactionException(
                    ErrorCode.EMPTY_TRANSACTION,
                    "commit",
                    new TransactionException.Context(id(), "ABORTED"),
                    "An empty transaction is rejected and resolved with a forced explicit abort",
                    null);
        }
        try {
            for (MutationRecord mutation : mutations) {
                logTransaction.append(mutation);
            }
            Instant timestamp = Instant.now();
            byte[] previous = base.chainHead();
            byte[] next = database.integrityKeys().advance(
                    previous,
                    database.databaseUuid(),
                    logTransaction.transactionId(),
                    timestamp.getEpochSecond(),
                    timestamp.getNano(),
                    logTransaction.mutationCount(),
                    logTransaction.mutationDigest());
            byte[] extension = database.integrityKeys().commitExtension(
                    previous, next, database.databaseUuid(), logTransaction.transactionId());
            logTransaction.commit(CommitRequest.of(timestamp, extension));
            database.publish(applied(next));
            registerCommittedAttachments();
            finish(State.COMMITTED);
            database.afterCommit();
        } catch (MutationLogException exception) {
            RuntimeException mapped = mapFailure(exception, id(), "The transaction could not be committed");
            database.durableFailure(mapped);
            finish(State.FAILED);
            throw mapped;
        }
    }

    @Override
    public void rollback() {
        requireActive("rollback");
        database.requireDurableWork(id());
        try {
            logTransaction.abort(AbortReason.EXPLICIT_ROLLBACK);
            finish(State.ABORTED);
        } catch (MutationLogException exception) {
            RuntimeException mapped = mapFailure(exception, id(), "The transaction could not be aborted");
            database.durableFailure(mapped);
            finish(State.FAILED);
            throw mapped;
        }
    }

    @Override
    public void close() {
        confinement.require("close", transactionId);
        if (state != State.ACTIVE) {
            return;
        }
        if (database.isPoisoned() || database.isFailed()) {
            finish(State.FAILED);
            return;
        }
        rollback();
    }

    SchemaRegistration register(SchemaDefinition... definitions) {
        return new SchemaRegistrar(this).register(definitions);
    }

    DatabaseState baseState() {
        return base;
    }

    java.util.Set<ClassId> stagedClassIds() {
        return catalogStaging.stagedClassIds();
    }

    void stageRegistration(
            ClassId classId, Class<?> type, ResolvedRegistration registration) {
        catalogStaging.stageRegistration(classId, type, registration);
        stagedUpcasters.stage(classId, registration.boundPaths());
        stagedBindings.put(classId, registration.binding());
        stagedRuntimeBindings.values().removeIf(classId::equals);
        stagedRuntimeBindings.put(type, classId);
    }

    /** Returns the descriptor of the pre-transaction catalog current for one Class ID. */
    SchemaDescriptor baseCurrentDescriptor(ClassId classId) {
        return catalogStaging.baseCurrentDescriptor(classId);
    }

    /** Returns the descriptor staged by this transaction for one Class ID, if any. */
    SchemaDescriptor stagedDescriptor(ClassId classId) {
        return catalogStaging.stagedDescriptor(classId);
    }

    /** Returns every Field ID retained by any version of one Class ID, staged or committed. */
    Set<FieldId> retainedFieldIds(ClassId classId) {
        return catalogStaging.retainedFieldIds(classId);
    }

    /** Returns the migration paths retained for one Class ID, staged or committed. */
    List<DurableMigrationPath> retainedMigrationPaths(ClassId classId) {
        return catalogStaging.retainedMigrationPaths(classId);
    }

    /** Returns the informational current binary name bound to one Class ID. */
    String boundBinaryName(ClassId classId) {
        return catalogStaging.boundBinaryName(classId);
    }

    Oid allocateOid() {
        return Oid.of(logTransaction.allocateOid());
    }

    Oid attachedOid(Object instance) {
        return identity.get(instance);
    }

    void stageCaptured(Object instance, Oid oid, IRObject object) {
        stagedPuts.put(oid, object);
        putIdentity(instance, oid);
        loaded.put(oid, instance);
    }

    private void putIdentity(Object instance, Oid oid) {
        identity.entrySet().removeIf(
                entry -> entry.getValue().equals(oid) && entry.getKey() != instance);
        identity.put(instance, oid);
    }

    IRObject visibleObjectForCapture(Oid oid) {
        return visibleObject(oid);
    }

    void requireNotOwnedElsewhere(Object instance, String operation) {
        AttachmentRegistry.Attachment attachment = database.attachments().get(instance);
        if (attachment == null) {
            return;
        }
        throw EngineFailures.ambiguousAttachment(
                operation,
                database.directory(), database.databaseUuid(), id(), attachment.oid(),
                attachment.session() == session
                        ? "it is owned by this session under an earlier transaction; "
                                + "reattach it only through an explicit update(OID, instance)"
                        : "it is owned by another session; "
                                + "an owned instance is never adopted under a new OID");
    }

    private void requireUpdateAttachable(Object replacement, Oid oid) {
        AttachmentRegistry.Attachment attachment = database.attachments().get(replacement);
        if (attachment == null) {
            return;
        }
        if (attachment.session() != session) {
            throw EngineFailures.ambiguousAttachment(
                    "update", database.directory(), database.databaseUuid(), id(), attachment.oid(),
                    "it is owned by another session; update through OID only in its owning session");
        }
        if (!attachment.oid().equals(oid)) {
            throw EngineFailures.ambiguousAttachment(
                    "update", database.directory(), database.databaseUuid(), id(), attachment.oid(),
                    "it is owned by this session under another OID");
        }
    }

    private void markRollbackOnly(SchemaException exception) {
        if (exception.code() == ErrorCode.FIELD_ACCESS_FAILED
                || exception.code() == ErrorCode.UNSUPPORTED_CONTAINER_VALUE
                || exception.code() == ErrorCode.UNSUPPORTED_GRAPH_CYCLE) {
            rollbackOnly = true;
            rollbackOnlyCause = exception;
        }
    }

    private Map<Oid, IRObject> liveObjects() {
        Map<Oid, IRObject> live = new TreeMap<>(base.objects());
        live.putAll(stagedPuts);
        live.keySet().removeAll(stagedDeletes.keySet());
        return live;
    }

    private void registerCommittedAttachments() {
        stagedDeletes.keySet().forEach(oid -> database.attachments().removeByOid(oid));
        database.attachments().registerAll(session, new IdentityHashMap<>(identity));
    }

    private List<MutationRecord> mutations() {
        List<MutationRecord> records = new ArrayList<>();
        records.addAll(catalogStaging.schemaDefines());
        records.addAll(catalogStaging.objectRecords(stagedPuts, stagedDeletes, this::requireDescriptor));
        return records;
    }

    private DatabaseState applied(byte[] chainHead) {
        Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors = new TreeMap<>();
        for (Map.Entry<ClassId, Map<Integer, SchemaDescriptor>> entry : base.descriptors().entrySet()) {
            descriptors.put(entry.getKey(), new TreeMap<>(entry.getValue()));
        }
        for (Map.Entry<ClassId, SchemaDescriptor> entry : catalogStaging.descriptorOverlay().entrySet()) {
            SchemaDescriptor descriptor = entry.getValue();
            descriptors.computeIfAbsent(entry.getKey(), key -> new TreeMap<>())
                    .put(descriptor.schemaVersion(), descriptor);
        }
        Map<ClassId, DurableCatalogBinding> catalogBindings = new TreeMap<>(base.catalogBindings());
        catalogBindings.putAll(catalogStaging.bindingOverlay());
        Map<ClassId, ClassBinding> bindings = new LinkedHashMap<>(base.bindings());
        bindings.putAll(stagedBindings);
        Map<Class<?>, ClassId> runtimeBindings = new LinkedHashMap<>(base.runtimeBindings());
        for (ClassId changed : stagedBindings.keySet()) {
            runtimeBindings.values().removeIf(changed::equals);
        }
        runtimeBindings.putAll(stagedRuntimeBindings);
        Map<ClassId, List<DurableMigrationPath>> migrationPaths =
                catalogStaging.appliedMigrationPaths();
        Map<Oid, IRObject> objects = new TreeMap<>(base.objects());
        objects.keySet().removeAll(stagedDeletes.keySet());
        objects.putAll(stagedPuts);
        return new DatabaseState(
                descriptors,
                catalogBindings,
                migrationPaths,
                stagedUpcasters.applied(),
                bindings,
                runtimeBindings,
                objects,
                logTransaction.transactionId(),
                chainHead);
    }

    private Object hydrate(Oid oid, IRObject object, Class<?> type) {
        return TransactionHydration.hydrate(this, oid, object, type);
    }

    /** Returns the instance already materialized in this transaction for one OID. */
    Object cachedLoaded(Oid oid) {
        return loaded.get(oid);
    }

    /** Returns the migrated intermediate object already produced in this transaction for one OID. */
    IRObject cachedLoadedObject(Oid oid) {
        return loadedObjects.get(oid);
    }

    /** Returns the staged or committed executable bound for one durable migration step. */
    Upcaster upcasterOf(ClassId classId, DurableMigrationStep step) {
        return stagedUpcasters.lookup(classId, step);
    }

    /** Registers one hydrated graph in the transaction identity overlay. */
    void registerLoaded(HydratedGraph graph) {
        graph.instances().forEach((instanceOid, instance) -> {
            loaded.put(instanceOid, instance);
            putIdentity(instance, instanceOid);
            database.attachments().register(session, instance, instanceOid);
        });
        loadedObjects.putAll(graph.objects());
    }

    IRObject visibleObject(Oid oid) {
        IRObject staged = stagedPuts.get(oid);
        if (staged != null) {
            return staged;
        }
        if (stagedDeletes.containsKey(oid)) {
            return null;
        }
        return base.object(oid);
    }

    ClassId resolveClassId(Class<?> type) {
        ClassId staged = stagedRuntimeBindings.get(type);
        return staged != null ? staged : base.classId(type);
    }

    SchemaDescriptor descriptor(ClassId classId, int version) {
        return catalogStaging.descriptor(classId, version);
    }

    int currentVersion(ClassId classId) {
        return catalogStaging.currentVersion(classId);
    }

    ClassBinding binding(ClassId classId) {
        ClassBinding staged = stagedBindings.get(classId);
        return staged != null ? staged : base.binding(classId);
    }

    private SchemaDescriptor requireDescriptor(ClassId classId, int version) {
        SchemaDescriptor descriptor = descriptor(classId, version);
        if (descriptor == null) {
            throw new IllegalStateException("No retained descriptor for Class ID " + classId + " version " + version);
        }
        return descriptor;
    }

    private RuntimeException mapFailure(MutationLogException failure, TransactionId transactionId, String message) {
        return EngineFailures.mapTransactionFailure(failure, database.durabilityProfile(), database.directory(), transactionId, message);
    }

    private void abortAndFinish() {
        boolean aborted = abortQuietly();
        finish(aborted ? State.ABORTED : State.FAILED);
        if (!aborted) {
            database.durableFailure(abortFailure);
        }
    }

    private boolean abortQuietly() {
        try {
            logTransaction.abort(AbortReason.EXPLICIT_ROLLBACK);
            return true;
        } catch (RuntimeException failure) {
            abortFailure = failure instanceof MutationLogException logFailure
                    ? mapFailure(logFailure, id(), "The transaction could not be aborted")
                    : failure;
            return false;
        }
    }

    private void finish(State terminal) {
        state = terminal;
        identity.clear();
        loaded.clear();
        loadedObjects.clear();
        if (!writerReleased) {
            writerReleased = true;
            database.releaseWriter();
        }
        session.transactionFinished(this);
    }

    void requireActive(String operation) {
        confinement.require(operation, transactionId);
        if (state != State.ACTIVE) {
            throw EngineFailures.transactionClosed(database.directory(), database.databaseUuid(), transactionId, state.name());
        }
    }

    // The registry surfaces ask the transaction itself, so the poison fence and
    // the rollback-only fence stay in one place instead of being re-implemented.
    void requireWritable() {
        database.requireDurableWork(transactionId);
        if (rollbackOnly) {
            throw EngineFailures.transactionRollbackOnly(id(), rollbackOnlyCause);
        }
    }
}
