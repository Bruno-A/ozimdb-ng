package org.ozim.db.api.internal;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.ozim.db.api.DatabaseBuilder;
import org.ozim.db.api.Oid;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.config.ModuleOpeningPolicy;
import org.ozim.db.api.history.HistoricalState;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.HydrationOptions;
import org.ozim.db.api.history.MaterializedHistory;
import org.ozim.db.api.history.OfflineOptions;
import org.ozim.db.api.history.ResolvedHistoryTarget;
import org.ozim.db.api.history.RestoreOptions;
import org.ozim.db.api.history.RestoreResult;
import org.ozim.db.api.index.IndexCatalog;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.index.Tokenizer;
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.integrity.Authenticity;
import org.ozim.db.api.integrity.IntegrityConfig;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.SigningKeyProvider;
import org.ozim.db.api.integrity.VerificationIssue;
import org.ozim.db.api.integrity.VerificationKeyProvider;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.integrity.VerificationStatus;
import org.ozim.db.api.query.FieldAccessor;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaBindings;
import org.ozim.db.api.schema.SchemaCatalog;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.MigrationPath;
import org.ozim.db.api.schema.SchemaRegistration;
import org.ozim.db.api.schema.Upcaster;

/**
 * The internal bridge between the public API values and the engine that owns them.
 *
 * <p>Public API values keep their accepted surface: their constructors and
 * configuration accessors stay non-public, and no public member is added for the
 * engine's benefit. The engine reaches those members through this bridge, which
 * lives in the same module as the values it reads. Same-module access needs no
 * {@code opens} directive, no JVM opening flag, and no unsafe memory
 * access.</p>
 *
 * <p>This type is not compatibility API. It is qualified-exported only to
 * {@code ozimdb.internal.engine}.</p>
 */
public final class ApiInternals {

    private static final Map<Class<?>, MethodHandles.Lookup> LOOKUPS = new ConcurrentHashMap<>();

    private ApiInternals() {
    }

    /**
     * Returns the database directory of a builder.
     *
     * @param builder the builder to read
     * @return the configured directory
     */
    public static Path directory(DatabaseBuilder builder) {
        return (Path) read(DatabaseBuilder.class, builder, "directory", Path.class);
    }

    /**
     * Returns the lease timeout of a builder.
     *
     * @param builder the builder to read
     * @return the configured lease timeout
     */
    public static Duration leaseTimeout(DatabaseBuilder builder) {
        return (Duration) read(DatabaseBuilder.class, builder, "leaseTimeout", Duration.class);
    }

    /**
     * Returns the writer timeout of a builder.
     *
     * @param builder the builder to read
     * @return the configured writer timeout
     */
    public static Duration writerTimeout(DatabaseBuilder builder) {
        return (Duration) read(DatabaseBuilder.class, builder, "writerTimeout", Duration.class);
    }

    /**
     * Returns the durability profile of a builder.
     *
     * @param builder the builder to read
     * @return the configured durability profile
     */
    public static DurabilityProfile durabilityProfile(DatabaseBuilder builder) {
        return (DurabilityProfile) read(DatabaseBuilder.class, builder, "durabilityProfile", DurabilityProfile.class);
    }

    /**
     * Returns the registered adapters of a builder.
     *
     * @param builder the builder to read
     * @return the immutable adapter registry
     */
    public static Map<AdapterId, TypeAdapter<?>> adapters(DatabaseBuilder builder) {
        return (Map<AdapterId, TypeAdapter<?>>) read(DatabaseBuilder.class, builder, "adapters", Map.class);
    }

    /**
     * Returns the registered tokenizers of a builder.
     *
     * @param builder the builder to read
     * @return the immutable tokenizer registry
     */
    public static Map<TokenizerId, Tokenizer> tokenizers(DatabaseBuilder builder) {
        return (Map<TokenizerId, Tokenizer>) read(DatabaseBuilder.class, builder, "tokenizers", Map.class);
    }

    /**
     * Returns the module-opening policy of a builder.
     *
     * @param builder the builder to read
     * @return the configured module-opening policy
     */
    public static ModuleOpeningPolicy moduleOpening(DatabaseBuilder builder) {
        return (ModuleOpeningPolicy) read(DatabaseBuilder.class, builder, "moduleOpening", ModuleOpeningPolicy.class);
    }

    /**
     * Returns the integrity configuration of a builder.
     *
     * @param builder the builder to read
     * @return the configured integrity configuration
     */
    public static IntegrityConfig integrity(DatabaseBuilder builder) {
        return (IntegrityConfig) read(DatabaseBuilder.class, builder, "integrity", IntegrityConfig.class);
    }

    /**
     * Returns the startup schema definitions of a builder.
     *
     * @param builder the builder to read
     * @return the immutable startup schema definition list
     */
    @SuppressWarnings("unchecked")
    public static List<SchemaDefinition> schemaDefinitions(DatabaseBuilder builder) {
        return (List<SchemaDefinition>) read(DatabaseBuilder.class, builder, "schemas", List.class);
    }

    /**
     * Returns the declared openings of a module-opening policy.
     *
     * @param policy the policy to read
     * @return the immutable map of owning module to declared package names
     */
    public static Map<Module, Set<String>> openings(ModuleOpeningPolicy policy) {
        return (Map<Module, Set<String>>) read(ModuleOpeningPolicy.class, policy, "openingsByModule", Map.class);
    }

    /**
     * Returns the integrity mode of an integrity configuration.
     *
     * @param config the configuration to read
     * @return the configured integrity mode
     */
    public static IntegrityMode integrityMode(IntegrityConfig config) {
        return (IntegrityMode) call(IntegrityConfig.class, config, "mode", IntegrityMode.class);
    }

    /**
     * Returns the active signer of an integrity configuration.
     *
     * @param config the configuration to read
     * @return the signer provider, or {@code null}
     */
    public static SigningKeyProvider signer(IntegrityConfig config) {
        return (SigningKeyProvider) call(IntegrityConfig.class, config, "signer", SigningKeyProvider.class);
    }

    /**
     * Returns the trusted key provider of an integrity configuration.
     *
     * @param config the configuration to read
     * @return the verification-key provider, or {@code null}
     */
    public static VerificationKeyProvider verifier(IntegrityConfig config) {
        return (VerificationKeyProvider) call(IntegrityConfig.class, config, "verifier", VerificationKeyProvider.class);
    }

    /**
     * Returns the expected source Database UUID of offline options.
     *
     * @param options the options to read
     * @return the expected UUID, or {@code null}
     */
    public static UUID expectedDatabaseUuid(OfflineOptions options) {
        return (UUID) call(OfflineOptions.class, options, "expectedDatabaseUuid", UUID.class);
    }

    /**
     * Returns the trusted verification keys of offline options.
     *
     * @param options the options to read
     * @return the key provider, or {@code null}
     */
    public static VerificationKeyProvider verificationKeys(OfflineOptions options) {
        return (VerificationKeyProvider) call(
                OfflineOptions.class, options, "verificationKeys", VerificationKeyProvider.class);
    }

    /**
     * Returns the explicit materialization class loader of hydration options.
     *
     * @param options the options to read
     * @return the class loader, or {@code null}
     */
    public static ClassLoader classLoader(HydrationOptions options) {
        return (ClassLoader) call(HydrationOptions.class, options, "classLoader", ClassLoader.class);
    }

    /**
     * Returns the Runtime Java Bindings of hydration options.
     *
     * @param options the options to read
     * @return the bindings, never {@code null}
     */
    public static SchemaBindings schemaBindings(HydrationOptions options) {
        return (SchemaBindings) call(HydrationOptions.class, options, "schemaBindings", SchemaBindings.class);
    }

    /**
     * Returns the executable Upcasters of hydration options.
     *
     * @param options the options to read
     * @return the immutable Upcaster list
     */
    @SuppressWarnings("unchecked")
    public static List<Upcaster> upcasters(HydrationOptions options) {
        return (List<Upcaster>) call(HydrationOptions.class, options, "upcasters", List.class);
    }

    /**
     * Returns the executable value adapters of hydration options.
     *
     * @param options the options to read
     * @return the immutable adapter list
     */
    @SuppressWarnings("unchecked")
    public static List<TypeAdapter<?>> adapters(HydrationOptions options) {
        return (List<TypeAdapter<?>>) call(HydrationOptions.class, options, "adapters", List.class);
    }

    /**
     * Returns the module-opening policy of hydration options.
     *
     * @param options the options to read
     * @return the policy, never {@code null}
     */
    public static ModuleOpeningPolicy moduleOpening(HydrationOptions options) {
        return (ModuleOpeningPolicy) call(
                HydrationOptions.class, options, "moduleOpening", ModuleOpeningPolicy.class);
    }

    /**
     * Returns the integrity-mode override of restore options.
     *
     * @param options the options to read
     * @return the override, or {@code null}
     */
    public static IntegrityMode integrityMode(RestoreOptions options) {
        return (IntegrityMode) call(RestoreOptions.class, options, "integrityMode", IntegrityMode.class);
    }

    /**
     * Returns the active signer of restore options.
     *
     * @param options the options to read
     * @return the signer provider, or {@code null}
     */
    public static SigningKeyProvider signer(RestoreOptions options) {
        return (SigningKeyProvider) call(RestoreOptions.class, options, "signer", SigningKeyProvider.class);
    }

    /**
     * Creates a schema catalog owned by the engine.
     *
     * @param descriptors the durable descriptors by class and version
     * @param runtimeJavaBindings the Runtime Java Bindings by class
     * @param classes the registered classes
     * @return the immutable catalog
     */
    public static SchemaCatalog schemaCatalog(
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors,
            Map<Class<?>, ClassId> runtimeJavaBindings,
            Set<ClassId> classes) {
        return construct(SchemaCatalog.class,
                MethodType.methodType(void.class, Map.class, Map.class, Set.class),
                descriptors, runtimeJavaBindings, classes);
    }

    /**
     * Creates an index catalog owned by the engine.
     *
     * @param descriptors the index descriptors
     * @return the immutable catalog
     */
    public static IndexCatalog indexCatalog(Collection<IndexDescriptor> descriptors) {
        return construct(IndexCatalog.class,
                MethodType.methodType(void.class, Collection.class),
                descriptors);
    }

    /**
     * Creates a verification report owned by the engine.
     *
     * @param status the resolved verification status
     * @param authenticity the resolved authenticity
     * @param integrityMode the resolved integrity mode
     * @param databaseUuid the source Database UUID
     * @param checkpointSequence the verified checkpoint sequence
     * @param verifiedThroughTransactionId the verified transaction identity
     * @param chainHead the verified chain head
     * @param counts the verified counts
     * @param warnings the verification warnings
     * @param ignoredUnpublishedCheckpoints the ignored checkpoint paths
     * @param firstFailure the first verification failure
     * @return the immutable report
     */
    public static VerificationReport verificationReport(
            VerificationStatus status,
            Authenticity authenticity,
            IntegrityMode integrityMode,
            UUID databaseUuid,
            Long checkpointSequence,
            TransactionId verifiedThroughTransactionId,
            byte[] chainHead,
            VerificationReport.Counts counts,
            List<VerificationIssue> warnings,
            List<String> ignoredUnpublishedCheckpoints,
            Optional<VerificationIssue> firstFailure) {
        return construct(VerificationReport.class,
                MethodType.methodType(void.class,
                        VerificationStatus.class,
                        Authenticity.class,
                        IntegrityMode.class,
                        UUID.class,
                        Long.class,
                        TransactionId.class,
                        byte[].class,
                        VerificationReport.Counts.class,
                        List.class,
                        List.class,
                        Optional.class),
                status, authenticity, integrityMode, databaseUuid, checkpointSequence,
                verifiedThroughTransactionId, chainHead, counts, warnings,
                ignoredUnpublishedCheckpoints, firstFailure);
    }

    /**
     * Creates a historical state owned by the engine.
     *
     * @param target the resolved target
     * @param verificationReport the verification report
     * @param schemas the schema catalog
     * @param indexes the index catalog
     * @param objects the reconstructed objects
     * @param oidHighWater the OID high-water mark
     * @return the immutable state
     */
    public static HistoricalState historicalState(
            ResolvedHistoryTarget target,
            VerificationReport verificationReport,
            SchemaCatalog schemas,
            IndexCatalog indexes,
            Map<Oid, IRObject> objects,
            Oid oidHighWater) {
        return construct(HistoricalState.class,
                MethodType.methodType(void.class,
                        ResolvedHistoryTarget.class,
                        VerificationReport.class,
                        SchemaCatalog.class,
                        IndexCatalog.class,
                        Map.class,
                        Oid.class),
                target, verificationReport, schemas, indexes, objects, oidHighWater);
    }

    /**
     * Creates a materialized history owned by the engine.
     *
     * @param source the class-independent source state
     * @param objects the materialized objects
     * @return the immutable result
     */
    public static MaterializedHistory materializedHistory(HistoricalState source, Map<Oid, Object> objects) {
        return construct(MaterializedHistory.class,
                MethodType.methodType(void.class, HistoricalState.class, Map.class),
                source, objects);
    }

    /**
     * Creates a restore result owned by the engine.
     *
     * @param sourceDatabaseUuid the source Database UUID
     * @param requestedTarget the requested target
     * @param resolvedTarget the resolved target
     * @param sourceIntegrityMode the source integrity mode
     * @param targetIntegrityMode the target integrity mode
     * @param destination the restore destination
     * @param counts the restored counts
     * @param oidHighWater the restored OID high-water mark
     * @param verificationReport the source verification report
     * @return the immutable result
     */
    public static RestoreResult restoreResult(
            UUID sourceDatabaseUuid,
            HistoryTarget requestedTarget,
            ResolvedHistoryTarget resolvedTarget,
            IntegrityMode sourceIntegrityMode,
            IntegrityMode targetIntegrityMode,
            Path destination,
            RestoreResult.Counts counts,
            Oid oidHighWater,
            VerificationReport verificationReport) {
        return construct(RestoreResult.class,
                MethodType.methodType(void.class,
                        UUID.class,
                        HistoryTarget.class,
                        ResolvedHistoryTarget.class,
                        IntegrityMode.class,
                        IntegrityMode.class,
                        Path.class,
                        RestoreResult.Counts.class,
                        Oid.class,
                        VerificationReport.class),
                sourceDatabaseUuid, requestedTarget, resolvedTarget, sourceIntegrityMode,
                targetIntegrityMode, destination, counts, oidHighWater, verificationReport);
    }

    /**
     * Creates a schema registration result owned by the engine.
     *
     * @param bindings the registered Java classes by their assigned Class ID
     * @return the immutable registration result
     */
    public static SchemaRegistration schemaRegistration(Map<Class<?>, ClassId> bindings) {
        return construct(SchemaRegistration.class,
                MethodType.methodType(void.class, Map.class),
                bindings);
    }

    /** Returns the Java type of one schema definition. Delegates to {@code SchemaDefinitionAccess}. */
    public static Class<?> schemaDefinitionType(SchemaDefinition definition) {
        return SchemaDefinitionAccess.schemaDefinitionType(definition);
    }

    /** Returns the explicitly requested Class ID of one schema definition. Delegates to {@code SchemaDefinitionAccess}. */
    public static ClassId schemaDefinitionClassId(SchemaDefinition definition) {
        return SchemaDefinitionAccess.schemaDefinitionClassId(definition);
    }

    /** Returns the persisted-field selection count of one schema definition. Delegates to {@code SchemaDefinitionAccess}. */
    public static int schemaDefinitionFieldCount(SchemaDefinition definition) {
        return SchemaDefinitionAccess.schemaDefinitionFieldCount(definition);
    }

    /** Returns the requested Field ID of one persisted-field selection. Delegates to {@code SchemaDefinitionAccess}. */
    public static FieldId schemaDefinitionFieldId(SchemaDefinition definition, int index) {
        return SchemaDefinitionAccess.schemaDefinitionFieldId(definition, index);
    }

    /** Returns the backing field of one persisted-field selection. Delegates to {@code SchemaDefinitionAccess}. */
    public static Field schemaDefinitionField(SchemaDefinition definition, int index) {
        return SchemaDefinitionAccess.schemaDefinitionField(definition, index);
    }

    /** Returns the accessor of one persisted-field selection. Delegates to {@code SchemaDefinitionAccess}. */
    public static FieldAccessor<?, ?> schemaDefinitionAccessor(SchemaDefinition definition, int index) {
        return SchemaDefinitionAccess.schemaDefinitionAccessor(definition, index);
    }

    /** Returns the explicit-omission selection count of one schema definition. Delegates to {@code SchemaDefinitionAccess}. */
    public static int schemaDefinitionTransientCount(SchemaDefinition definition) {
        return SchemaDefinitionAccess.schemaDefinitionTransientCount(definition);
    }

    /** Returns the backing field of one explicit-omission selection. Delegates to {@code SchemaDefinitionAccess}. */
    public static Field schemaDefinitionTransientField(SchemaDefinition definition, int index) {
        return SchemaDefinitionAccess.schemaDefinitionTransientField(definition, index);
    }

    /** Returns the accessor of one explicit-omission selection. Delegates to {@code SchemaDefinitionAccess}. */
    public static FieldAccessor<?, ?> schemaDefinitionTransientAccessor(SchemaDefinition definition, int index) {
        return SchemaDefinitionAccess.schemaDefinitionTransientAccessor(definition, index);
    }

    /** Returns the adapter selection count of one schema definition. Delegates to {@code SchemaDefinitionAccess}. */
    public static int schemaDefinitionAdapterCount(SchemaDefinition definition) {
        return SchemaDefinitionAccess.schemaDefinitionAdapterCount(definition);
    }

    /** Returns the accessor of one adapter selection. Delegates to {@code SchemaDefinitionAccess}. */
    public static FieldAccessor<?, ?> schemaDefinitionAdapterAccessor(SchemaDefinition definition, int index) {
        return SchemaDefinitionAccess.schemaDefinitionAdapterAccessor(definition, index);
    }

    /** Returns the adapter of one adapter selection. Delegates to {@code SchemaDefinitionAccess}. */
    public static TypeAdapter<?> schemaDefinitionAdapter(SchemaDefinition definition, int index) {
        return SchemaDefinitionAccess.schemaDefinitionAdapter(definition, index);
    }

    /** Returns the rename selection count of one schema definition. Delegates to {@code SchemaDefinitionAccess}. */
    public static int schemaDefinitionRenameCount(SchemaDefinition definition) {
        return SchemaDefinitionAccess.schemaDefinitionRenameCount(definition);
    }

    /** Returns the migration-path count of one schema definition. Delegates to {@code SchemaDefinitionAccess}. */
    public static int schemaDefinitionMigrationCount(SchemaDefinition definition) {
        return SchemaDefinitionAccess.schemaDefinitionMigrationCount(definition);
    }

    /** Returns the stable Field ID of one rename selection. Delegates to {@code SchemaDefinitionAccess}. */
    public static FieldId schemaDefinitionRenameFieldId(SchemaDefinition definition, int index) {
        return SchemaDefinitionAccess.schemaDefinitionRenameFieldId(definition, index);
    }

    /** Returns the backing field of one rename selection, or {@code null} for an Delegates to {@code SchemaDefinitionAccess}. */
    public static Field schemaDefinitionRenameField(SchemaDefinition definition, int index) {
        return SchemaDefinitionAccess.schemaDefinitionRenameField(definition, index);
    }

    /** Returns the accessor of one rename selection. Delegates to {@code SchemaDefinitionAccess}. */
    public static FieldAccessor<?, ?> schemaDefinitionRenameAccessor(SchemaDefinition definition, int index) {
        return SchemaDefinitionAccess.schemaDefinitionRenameAccessor(definition, index);
    }

    /** Returns one migration path declaration of a definition. Delegates to {@code SchemaDefinitionAccess}. */
    public static MigrationPath schemaDefinitionMigration(SchemaDefinition definition, int index) {
        return SchemaDefinitionAccess.schemaDefinitionMigration(definition, index);
    }

    /** Returns the Class ID a migration path is declared for. Delegates to {@code SchemaDefinitionAccess}. */
    public static ClassId migrationClassId(MigrationPath path) {
        return SchemaDefinitionAccess.migrationClassId(path);
    }

    /** Returns the source schema version of a migration path. Delegates to {@code SchemaDefinitionAccess}. */
    public static int migrationFromVersion(MigrationPath path) {
        return SchemaDefinitionAccess.migrationFromVersion(path);
    }

    /** Returns the target schema version of a migration path. Delegates to {@code SchemaDefinitionAccess}. */
    public static int migrationToVersion(MigrationPath path) {
        return SchemaDefinitionAccess.migrationToVersion(path);
    }

    /** Returns the ordered upcaster steps of a migration path. Delegates to {@code SchemaDefinitionAccess}. */
    public static java.util.List<org.ozim.db.api.schema.Upcaster> migrationSteps(MigrationPath path) {
        return SchemaDefinitionAccess.migrationSteps(path);
    }

    /**
     * Captures the raw identity token of one field accessor from its serializable lambda.
     *
     * <p>Only JVM-generated synthetic hidden lambda classes are inspected, and only their
     * {@code writeReplace} method is reflected, so no user-supplied {@code writeReplace} is ever
     * invoked. The result must describe a direct virtual or interface instance method reference
     * with no captured arguments.</p>
     *
     * @param accessor the field accessor to capture
     * @param operation the operation name recorded in failure diagnostics
     * @return the raw identity token
     * @throws SchemaException with {@code UNSUPPORTED_FIELD_ACCESSOR} when the accessor is not a
     *     direct serializable method reference, or {@code MODULE_NOT_OPEN} when the callsite
     *     package is not open to this module
     */
    public static RawAccessorToken captureAccessor(FieldAccessor<?, ?> accessor, String operation) {
        return AccessorCapture.capture(accessor, operation);
    }

    /**
     * Returns the raw accessor token captured when a field reference was created.
     *
     * @param field the field reference created by {@code FieldRef.field(...)}
     * @return the captured raw token
     * @throws IllegalStateException when the reference was not created by {@code FieldRef.field(...)}
     */
    public static RawAccessorToken fieldRefToken(org.ozim.db.api.query.FieldRef<?, ?> field) {
        return QueryAccess.fieldRefToken(field);
    }

    /**
     * Converts a predicate built through the public query API into its node tree.
     *
     * @param predicate the predicate to convert
     * @return the root node
     * @throws IllegalStateException when the predicate was not built by the public query API
     */
    public static PredicateNode predicateNode(org.ozim.db.api.query.Predicate<?> predicate) {
        return QueryAccess.predicateNode(predicate);
    }

    /** Returns the model type of one index definition. Delegates to {@code IndexDefinitionAccess}. */
    public static Class<?> indexDefinitionType(org.ozim.db.api.index.IndexDefinition<?> definition) {
        return IndexDefinitionAccess.indexDefinitionType(definition);
    }

    /** Returns the kind of one index definition. Delegates to {@code IndexDefinitionAccess}. */
    public static org.ozim.db.api.index.IndexKind indexDefinitionKind(
            org.ozim.db.api.index.IndexDefinition<?> definition) {
        return IndexDefinitionAccess.indexDefinitionKind(definition);
    }

    /** Returns the field accessors of one index definition. Delegates to {@code IndexDefinitionAccess}. */
    public static java.util.List<FieldAccessor<?, ?>> indexDefinitionFields(
            org.ozim.db.api.index.IndexDefinition<?> definition) {
        return IndexDefinitionAccess.indexDefinitionFields(definition);
    }

    /** Returns the explicit tokenizer of one index definition, or {@code null}. Delegates to {@code IndexDefinitionAccess}. */
    public static Tokenizer indexDefinitionTokenizer(org.ozim.db.api.index.IndexDefinition<?> definition) {
        return IndexDefinitionAccess.indexDefinitionTokenizer(definition);
    }

    private static Object read(Class<?> owner, Object target, String fieldName, Class<?> fieldType) {
        try {
            MethodHandle getter = lookupFor(owner).findGetter(owner, fieldName, fieldType);
            return getter.invoke(target);
        } catch (Throwable throwable) {
            throw new IllegalStateException("Cannot read " + owner.getName() + "." + fieldName, throwable);
        }
    }

    static Object call(Class<?> owner, Object target, String methodName, Class<?> returnType) {
        try {
            MethodHandle method = lookupFor(owner).findVirtual(owner, methodName, MethodType.methodType(returnType));
            return method.invoke(target);
        } catch (Throwable throwable) {
            throw new IllegalStateException("Cannot call " + owner.getName() + "." + methodName, throwable);
        }
    }

    private static <T> T construct(Class<T> owner, MethodType signature, Object... arguments) {
        try {
            MethodHandle constructor = lookupFor(owner).findConstructor(owner, signature);
            return owner.cast(constructor.invokeWithArguments(arguments));
        } catch (Throwable throwable) {
            throw new IllegalStateException("Cannot construct " + owner.getName(), throwable);
        }
    }

    private static MethodHandles.Lookup lookupFor(Class<?> owner) {
        return LOOKUPS.computeIfAbsent(owner, type -> {
            try {
                return MethodHandles.privateLookupIn(type, MethodHandles.lookup());
            } catch (IllegalAccessException exception) {
                throw new IllegalStateException("Cannot access " + type.getName(), exception);
            }
        });
    }
}
