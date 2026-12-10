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
import org.ozim.db.internal.schema.codec.SchemaValueCodec;
import org.ozim.db.internal.schema.codec.SchemaValueCodecException;
import org.ozim.db.internal.schema.runtime.ClassBinding;
import org.ozim.db.internal.schema.runtime.FieldSelection;
import org.ozim.db.internal.schema.runtime.ScalarSchemaRuntime;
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

    private final Map<ClassId, SchemaDescriptor> stagedDescriptors = new TreeMap<>();
    private final Map<ClassId, ClassBinding> stagedBindings = new LinkedHashMap<>();
    private final Map<Class<?>, ClassId> stagedRuntimeBindings = new LinkedHashMap<>();
    private final Map<Oid, IRObject> stagedPuts = new TreeMap<>();
    private final Map<Oid, IRObject> stagedDeletes = new TreeMap<>();
    private final IdentityHashMap<Object, Oid> identity = new IdentityHashMap<>();
    private final Map<Oid, Object> loaded = new HashMap<>();
    private final EngineIndexRegistry indexRegistry = new EngineIndexRegistry(this);

    private State state = State.ACTIVE;
    private boolean writerReleased;
    private boolean rollbackOnly;
    private RuntimeException abortFailure;

    private EngineWriteTransaction(
            EngineSession session, EngineDatabase database, DatabaseState base, LogTransaction logTransaction) {
        this.session = session;
        this.database = database;
        this.base = base;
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
        throw new UnsupportedOperationException(
                "Query support arrives with the Query/Index milestone; the Durable Core tracer loads by OID only");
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
        Class<?> type = root.getClass();
        ClassId classId = resolveClassId(type);
        if (classId == null) {
            throw EngineFailures.classNotRegistered("persist", type);
        }
        int version = currentVersion(classId);
        SchemaDescriptor descriptor = requireDescriptor(classId, version);
        ClassBinding binding = requireBinding(classId);
        IRObject object = capture(root, descriptor, binding);
        Oid oid = Oid.of(logTransaction.allocateOid());
        stagedPuts.put(oid, object);
        loaded.put(oid, root);
        identity.put(root, oid);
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
                    "update", oid, replacementType, existing.classId(), replacementClassId);
        }
        Oid attached = identity.get(replacement);
        if (attached != null && !attached.equals(oid)) {
            throw EngineFailures.ambiguousAttachment(database.directory(), database.databaseUuid(), id(), attached);
        }
        SchemaDescriptor descriptor = requireDescriptor(existing.classId(), existing.schemaVersion());
        ClassBinding binding = requireBinding(existing.classId());
        IRObject captured = capture(replacement, descriptor, binding);
        stagedPuts.put(oid, captured);
        loaded.put(oid, replacement);
        identity.put(replacement, oid);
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
            throw EngineFailures.transactionRollbackOnly(id());
        }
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
        requireActive("register");
        requireWritable();
        if (definitions == null || definitions.length == 0) {
            throw new IllegalArgumentException("A schema registration requires at least one definition");
        }
        List<PlannedRegistration> plans = new ArrayList<>(definitions.length);
        Set<Class<?>> types = new HashSet<>();
        Set<ClassId> claimed = new HashSet<>();
        long nextClassId = maximumClassId();
        for (SchemaDefinition definition : definitions) {
            if (definition == null) {
                throw new IllegalArgumentException("A schema definition cannot be null");
            }
            Class<?> type = ApiInternals.schemaDefinitionType(definition);
            if (!types.add(type)) {
                throw EngineFailures.invalidSchemaDefinition(
                        "register", null, null, "The type " + type.getTypeName() + " is registered more than once");
            }
            ClassId classId = resolveRegistrationClassId(definition, type, claimed, nextClassId);
            if (!claimed.add(classId)) {
                throw EngineFailures.invalidSchemaDefinition(
                        "register", classId, null,
                        "Two definitions of this registration resolve to the same Class ID");
            }
            nextClassId = Math.max(nextClassId, classId.value());
            List<FieldSelection> selections = selections(definition, classId);
            SchemaDescriptor existing = descriptor(classId, currentVersion(classId));
            SchemaDescriptor descriptor = ScalarSchemaRuntime.resolve(type, classId, existing, selections);
            ClassBinding binding = ScalarSchemaRuntime.bind(type, descriptor, selections);
            plans.add(new PlannedRegistration(type, classId, existing == null, descriptor, binding));
        }

        Map<Class<?>, ClassId> bindings = new LinkedHashMap<>();
        for (PlannedRegistration plan : plans) {
            if (plan.newDescriptor) {
                SchemaDescriptor clash = stagedDescriptors.putIfAbsent(plan.classId, plan.descriptor);
                if (clash != null && !clash.equals(plan.descriptor)) {
                    throw EngineFailures.invalidSchemaDefinition(
                            "register", plan.classId, null,
                            "The Class ID is staged with a different descriptor");
                }
            }
            stagedBindings.put(plan.classId, plan.binding);
            stagedRuntimeBindings.put(plan.type, plan.classId);
            bindings.put(plan.type, plan.classId);
        }
        return ApiInternals.schemaRegistration(bindings);
    }

    private List<FieldSelection> selections(SchemaDefinition definition, ClassId classId) {
        int unsupported = ApiInternals.schemaDefinitionAdapterCount(definition)
                + ApiInternals.schemaDefinitionRenameCount(definition)
                + ApiInternals.schemaDefinitionMigrationCount(definition);
        if (unsupported > 0) {
            throw EngineFailures.invalidSchemaDefinition(
                    "register", classId, null,
                    "Adapter, rename, and migration declarations arrive with later tickets; "
                            + "the scalar tracer accepts persisted field selections only");
        }
        List<FieldSelection> selections = new ArrayList<>();
        Set<String> names = new HashSet<>();
        int count = ApiInternals.schemaDefinitionFieldCount(definition);
        for (int index = 0; index < count; index++) {
            FieldId fieldId = ApiInternals.schemaDefinitionFieldId(definition, index);
            Field field = ApiInternals.schemaDefinitionField(definition, index);
            FieldAccessor<?, ?> accessor = ApiInternals.schemaDefinitionAccessor(definition, index);
            if (field == null) {
                throw EngineFailures.invalidSchemaDefinition(
                        "register", classId, fieldId,
                        "An accessor-only selection is a record component; record support arrives with ticket 13. "
                                + "Declare the persisted POJO field with field(Field, FieldAccessor).");
            }
            if (!names.add(field.getName())) {
                throw EngineFailures.invalidSchemaDefinition(
                        "register", classId, fieldId,
                        "The field " + field.getName() + " is selected more than once");
            }
            selections.add(new FieldSelection(fieldId, field, accessor));
        }
        int transientCount = ApiInternals.schemaDefinitionTransientCount(definition);
        for (int index = 0; index < transientCount; index++) {
            Field transientField = ApiInternals.schemaDefinitionTransientField(definition, index);
            if (transientField == null) {
                throw EngineFailures.invalidSchemaDefinition(
                        "register", classId, null,
                        "An accessor-only transientField is invalid in the MVP; declare the backing field");
            }
            if (names.contains(transientField.getName())) {
                throw EngineFailures.invalidSchemaDefinition(
                        "register", classId, null,
                        "The field " + transientField.getName() + " is both persisted and transient");
            }
        }
        return selections;
    }

    private ClassId resolveRegistrationClassId(
            SchemaDefinition definition, Class<?> type, Set<ClassId> claimed, long nextClassId) {
        ClassId requested = ApiInternals.schemaDefinitionClassId(definition);
        if (requested != null) {
            SchemaDescriptor existing = descriptor(requested, currentVersion(requested));
            if (existing != null && !Objects.equals(existing.javaBinaryName(), type.getName())) {
                throw EngineFailures.invalidSchemaDefinition(
                        "register", requested, null,
                        "The Class ID is already bound to " + existing.javaBinaryName());
            }
            return requested;
        }
        ClassId bound = resolveClassId(type);
        if (bound != null) {
            return bound;
        }
        ClassId byName = uniqueClassIdByName(type, claimed);
        if (byName != null) {
            return byName;
        }
        long candidate = nextClassId;
        while (classIdExists(ClassId.of(candidate + 1)) || claimed.contains(ClassId.of(candidate + 1))) {
            candidate++;
        }
        return ClassId.of(candidate + 1);
    }

    private ClassId uniqueClassIdByName(Class<?> type, Set<ClassId> claimed) {
        ClassId match = null;
        for (ClassId classId : allClassIds()) {
            if (claimed.contains(classId)) {
                continue;
            }
            SchemaDescriptor descriptor = descriptor(classId, currentVersion(classId));
            if (descriptor != null && type.getName().equals(descriptor.javaBinaryName())) {
                if (match != null) {
                    throw EngineFailures.invalidSchemaDefinition(
                            "register", classId, null,
                            "More than one Class ID retains the Java binary name " + type.getName());
                }
                match = classId;
            }
        }
        return match;
    }

    private Set<ClassId> allClassIds() {
        Set<ClassId> classIds = new TreeSet<>(base.descriptors().keySet());
        classIds.addAll(stagedDescriptors.keySet());
        return classIds;
    }

    private boolean classIdExists(ClassId classId) {
        return base.descriptors().containsKey(classId) || stagedDescriptors.containsKey(classId);
    }

    private long maximumClassId() {
        long maximum = base.maximumClassId();
        for (ClassId classId : stagedDescriptors.keySet()) {
            maximum = Math.max(maximum, classId.value());
        }
        return maximum;
    }

    private List<MutationRecord> mutations() {
        List<MutationRecord> records = new ArrayList<>();
        for (Map.Entry<ClassId, SchemaDescriptor> entry : stagedDescriptors.entrySet()) {
            SchemaDescriptor descriptor = entry.getValue();
            records.add(new MutationRecord.SchemaDefine(
                    descriptor.classId().value(),
                    descriptor.schemaVersion(),
                    SchemaValueCodec.encodeSchemaDefineBody(descriptor)));
        }
        Set<Oid> oids = new TreeSet<>(stagedPuts.keySet());
        oids.addAll(stagedDeletes.keySet());
        for (Oid oid : oids) {
            IRObject put = stagedPuts.get(oid);
            if (put != null) {
                SchemaDescriptor descriptor = requireDescriptor(put.classId(), put.schemaVersion());
                records.add(new MutationRecord.ObjectPut(
                        oid.value(),
                        put.classId().value(),
                        put.schemaVersion(),
                        descriptor.fields().size(),
                        SchemaValueCodec.encodeObjectPutBody(put, descriptor)));
            } else {
                IRObject deleted = stagedDeletes.get(oid);
                records.add(new MutationRecord.ObjectDelete(
                        oid.value(), deleted.classId().value(), deleted.schemaVersion()));
            }
        }
        return records;
    }

    private DatabaseState applied(byte[] chainHead) {
        Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors = new TreeMap<>();
        for (Map.Entry<ClassId, Map<Integer, SchemaDescriptor>> entry : base.descriptors().entrySet()) {
            descriptors.put(entry.getKey(), new TreeMap<>(entry.getValue()));
        }
        for (Map.Entry<ClassId, SchemaDescriptor> entry : stagedDescriptors.entrySet()) {
            SchemaDescriptor descriptor = entry.getValue();
            descriptors.computeIfAbsent(entry.getKey(), key -> new TreeMap<>())
                    .put(descriptor.schemaVersion(), descriptor);
        }
        Map<ClassId, ClassBinding> bindings = new LinkedHashMap<>(base.bindings());
        bindings.putAll(stagedBindings);
        Map<Class<?>, ClassId> runtimeBindings = new LinkedHashMap<>(base.runtimeBindings());
        runtimeBindings.putAll(stagedRuntimeBindings);
        Map<Oid, IRObject> objects = new TreeMap<>(base.objects());
        objects.keySet().removeAll(stagedDeletes.keySet());
        objects.putAll(stagedPuts);
        return new DatabaseState(
                descriptors,
                bindings,
                runtimeBindings,
                objects,
                logTransaction.transactionId(),
                chainHead);
    }

    private Object hydrate(Oid oid, IRObject object, Class<?> type) {
        SchemaDescriptor descriptor = descriptor(object.classId(), object.schemaVersion());
        ClassBinding binding = binding(object.classId());
        if (descriptor == null || binding == null) {
            throw EngineFailures.classNotRegistered("get", type);
        }
        Object hydrated = ScalarSchemaRuntime.hydrate(object, descriptor, binding);
        if (!type.isInstance(hydrated)) {
            throw EngineFailures.entityTypeMismatch("get", oid, type);
        }
        loaded.put(oid, hydrated);
        identity.put(hydrated, oid);
        return hydrated;
    }

    private IRObject visibleObject(Oid oid) {
        IRObject staged = stagedPuts.get(oid);
        if (staged != null) {
            return staged;
        }
        if (stagedDeletes.containsKey(oid)) {
            return null;
        }
        return base.object(oid);
    }

    private ClassId resolveClassId(Class<?> type) {
        ClassId staged = stagedRuntimeBindings.get(type);
        return staged != null ? staged : base.classId(type);
    }

    private SchemaDescriptor descriptor(ClassId classId, int version) {
        SchemaDescriptor staged = stagedDescriptors.get(classId);
        if (staged != null && staged.schemaVersion() == version) {
            return staged;
        }
        return base.descriptor(classId, version);
    }

    private int currentVersion(ClassId classId) {
        SchemaDescriptor staged = stagedDescriptors.get(classId);
        return staged != null ? staged.schemaVersion() : base.currentVersion(classId);
    }

    private ClassBinding binding(ClassId classId) {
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

    private ClassBinding requireBinding(ClassId classId) {
        ClassBinding binding = binding(classId);
        if (binding == null) {
            throw new IllegalStateException("No runtime binding exists for Class ID " + classId + "; register the class explicitly");
        }
        return binding;
    }

    private IRObject capture(Object root, SchemaDescriptor descriptor, ClassBinding binding) {
        try {
            return ScalarSchemaRuntime.capture(root, descriptor, binding);
        } catch (SchemaException exception) {
            if (exception.code() == ErrorCode.FIELD_ACCESS_FAILED) {
                rollbackOnly = true;
            }
            throw exception;
        }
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
            throw EngineFailures.transactionRollbackOnly(id());
        }
    }
}
