package org.ozimdb.api;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.ozim.db.api.Database;
import org.ozim.db.api.DatabaseBuilder;
import org.ozim.db.api.Oid;
import org.ozim.db.api.ReadTransaction;
import org.ozim.db.api.Session;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.WriteTransaction;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.config.DurabilityUnsupportedReason;
import org.ozim.db.api.config.ModuleOpeningPolicy;
import org.ozim.db.api.exception.ConfigurationException;
import org.ozim.db.api.exception.DurabilityException;
import org.ozim.db.api.exception.EntityNotFoundException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.IntegrityException;
import org.ozim.db.api.exception.LifecycleException;
import org.ozim.db.api.exception.OfflineErrorCode;
import org.ozim.db.api.exception.OfflineHistoryException;
import org.ozim.db.api.exception.OzimdbException;
import org.ozim.db.api.exception.QueryException;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.exception.TransactionException;
import org.ozim.db.api.history.HistoricalState;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.HydrationOptions;
import org.ozim.db.api.history.MaterializedHistory;
import org.ozim.db.api.history.OfflineHistory;
import org.ozim.db.api.history.OfflineOptions;
import org.ozim.db.api.history.ResolvedHistoryTarget;
import org.ozim.db.api.history.RestoreOptions;
import org.ozim.db.api.history.RestoreResult;
import org.ozim.db.api.index.IndexCatalog;
import org.ozim.db.api.index.IndexDefinition;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.index.IndexId;
import org.ozim.db.api.index.IndexKind;
import org.ozim.db.api.index.IndexRegistry;
import org.ozim.db.api.index.Tokenizer;
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.integrity.Authenticity;
import org.ozim.db.api.integrity.IntegrityConfig;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.api.integrity.SigningKey;
import org.ozim.db.api.integrity.SigningKeyProvider;
import org.ozim.db.api.integrity.VerificationIssue;
import org.ozim.db.api.integrity.VerificationIssueCode;
import org.ozim.db.api.integrity.VerificationKey;
import org.ozim.db.api.integrity.VerificationKeyProvider;
import org.ozim.db.api.integrity.VerificationPhase;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.integrity.VerificationStatus;
import org.ozim.db.api.query.FieldAccessor;
import org.ozim.db.api.query.FieldRef;
import org.ozim.db.api.query.Predicate;
import org.ozim.db.api.query.Query;
import org.ozim.db.api.query.Sort;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.MigrationPath;
import org.ozim.db.api.schema.SchemaBindings;
import org.ozim.db.api.schema.SchemaCatalog;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaRegistration;
import org.ozim.db.api.schema.SchemaRegistry;
import org.ozim.db.api.schema.SchemaType;
import org.ozim.db.api.schema.Transient;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.api.schema.UpcasterId;

/** Compile-only consumer fixture covering the accepted Foundation API. */
final class PublicApiCompilationFixture {
    private PublicApiCompilationFixture() {}

    record Model(String name) {}

    static void coreSignatures(
            Database database,
            DatabaseBuilder builder,
            Session session,
            ReadTransaction read,
            WriteTransaction write,
            Oid oid,
            TransactionId transactionId) {
        DatabaseBuilder copy = builder
                .leaseTimeout(java.time.Duration.ofSeconds(1))
                .writerTimeout(java.time.Duration.ofSeconds(2))
                .durabilityProfile(DurabilityProfile.strictLocal())
                .moduleOpening(ModuleOpeningPolicy.builder().build())
                .integrity(IntegrityConfig.none());
        Database opened = copy.open();
        Session openedSession = opened.session();
        ReadTransaction readTransaction = openedSession.read();
        WriteTransaction writeTransaction = openedSession.write();
        TransactionId snapshot = readTransaction.snapshotTransactionId();
        Model value = readTransaction.get(oid, Model.class);
        Query<Model> query = readTransaction.query(Model.class);
        SchemaCatalog schemas = readTransaction.schemas();
        IndexCatalog indexes = readTransaction.indexes();
        Oid persisted = writeTransaction.persist(value);
        writeTransaction.update(persisted, value);
        writeTransaction.delete(persisted);
        SchemaRegistry schemaRegistry = writeTransaction.schemas();
        IndexRegistry indexRegistry = writeTransaction.indexes();
        writeTransaction.commit();
        writeTransaction.rollback();
        database.close();
        session.close();
        read.close();
        write.close();
    }

    // A generic varargs parameter makes every call site allocate an unchecked
    // array, and the index builder returns its raw type. Both are the accepted
    // public shape, so the fixture proves they compile rather than changing them.
    @SuppressWarnings("unchecked")
    static void querySignatures(FieldAccessor<Model, String> accessor) {
        FieldRef<Model, String> field = FieldRef.field(accessor);
        Predicate<Model> predicate = field.eq("x")
                .and(field.ne("y"))
                .or(Predicate.not(field.isNull()));
        Predicate<Model> text = Predicate.fullText(field, "one", "two");
        Predicate<Model> any = Predicate.fullTextAny(field, "one");
        Sort<Model> sort = field.asc();
        Query<Model> query = null;
        query.where(predicate).orderBy(sort, field.desc()).offset(0).limit(1).list();
    }

    static void schemaSignatures(FieldAccessor<Model, String> accessor) {
        SchemaDefinition definition = SchemaDefinition.builder(Model.class)
                .classId(ClassId.of(1))
                .field(FieldId.of(1), accessor)
                .migration(MigrationPath.builder(ClassId.of(1), 1, 2).build())
                .build();
        SchemaRegistration registration = null;
        SchemaBindings bindings = SchemaBindings.builder()
                .bind(Model.class, ClassId.of(1), 1)
                .field(FieldId.of(1), accessor)
                .build();
        SchemaType type = new SchemaType.ListType(SchemaType.SimpleType.STRING);
        IRObject object = new IRObject(ClassId.of(1), 1, Map.of(FieldId.of(1), new IRValue.StringValue("x")));
        FieldDescriptor field = new FieldDescriptor(
                FieldId.of(1), "name", type, AdapterId.of("adapter"), 1, List.of("A"));
        SchemaDescriptor descriptor = new SchemaDescriptor(
                ClassId.of(1), 1, null, Model.class.getName(), List.of(field));
    }

    static void irSignatures() {
        List<IRValue> values = List.of(
                IRValue.NullValue.INSTANCE,
                new IRValue.BooleanValue(true),
                new IRValue.IntegralValue(IRValue.IntegralWidth.INT, 1),
                new IRValue.FloatingValue(IRValue.FloatingWidth.DOUBLE, 1.0),
                new IRValue.DecimalValue(IRValue.DecimalKind.BIG_DECIMAL, BigDecimal.ONE),
                new IRValue.StringValue("x"),
                new IRValue.EnumValue("A"),
                new IRValue.UuidValue(UUID.randomUUID()),
                new IRValue.BytesValue(new byte[0]),
                new IRValue.ArrayValue(List.of()),
                new IRValue.ListValue(List.of()),
                new IRValue.SetValue(Set.of()),
                new IRValue.MapValue(Map.of()),
                new IRValue.OptionalValue(IRValue.NullValue.INSTANCE),
                new IRValue.TemporalValue(IRValue.TemporalKind.INSTANT, Instant.EPOCH),
                new IRValue.OidReference(Oid.of(1)),
                new IRValue.OpaqueValue(AdapterId.of("adapter"), 1, new byte[0]));
    }

    @SuppressWarnings("unchecked")
    static void indexSignatures(FieldAccessor<Model, String> accessor, Tokenizer tokenizer) {
        IndexDefinition<Model> definition = IndexDefinition.builder(Model.class)
                .fullText(accessor, tokenizer)
                .build();
        IndexDescriptor descriptor = new IndexDescriptor(
                IndexId.of(1), ClassId.of(1), IndexKind.FULL_TEXT, List.of(FieldId.of(1)), TokenizerId.of("t"));
        IndexCatalog catalog = null;
        Optional<IndexDescriptor> found = catalog.find(IndexId.of(1));
    }

    static void integritySignatures(
            SigningKeyProvider signer,
            VerificationKeyProvider verifier,
            PrivateKey privateKey,
            PublicKey publicKey) {
        SigningKey signingKey = new SigningKey(KeyId.of("key"), privateKey, publicKey);
        VerificationKey verificationKey = new VerificationKey(KeyId.of("key"), publicKey);
        IntegrityConfig config = IntegrityConfig.builder()
                .mode(IntegrityMode.SIGNED_HASH_CHAIN)
                .signer(signer)
                .verifier(verifier)
                .build();
        VerificationReport.Counts counts = new VerificationReport.Counts(1, 2, 3, 4);
        VerificationIssue issue = new VerificationIssue(
                VerificationIssueCode.CRC_MISMATCH,
                VerificationPhase.RECORD,
                "artifact",
                1L,
                2L,
                3L,
                TransactionId.of(1),
                4L,
                KeyId.of("key"),
                "expected",
                "actual");
        VerificationReport report = null;
    }

    static void historySignatures(
            OfflineHistory history,
            HistoryTarget target,
            HydrationOptions hydration,
            RestoreOptions restore) {
        VerificationReport report = history.verificationReport();
        HistoricalState state = history.reconstruct(target);
        MaterializedHistory materialized = history.materialize(target, hydration);
        RestoreResult restored = history.restore(Path.of("destination"), target, restore);
        history.export(Path.of("output"), target);
        history.close();
    }

    static void exceptionSignatures() {
        OzimdbException core = new ConfigurationException(ErrorCode.INVALID_CONFIGURATION, "open", "message", null);
        OzimdbException lifecycle = new LifecycleException(ErrorCode.DATABASE_CLOSED, "session", "message", null);
        OzimdbException transaction = new TransactionException(ErrorCode.TRANSACTION_CLOSED, "write", "message", null);
        OzimdbException entity = new EntityNotFoundException(ErrorCode.ENTITY_NOT_FOUND, "get", "message", null);
        OzimdbException schema = new SchemaException(ErrorCode.INVALID_SCHEMA_DEFINITION, "register", "message", null);
        OzimdbException query = new QueryException(ErrorCode.INVALID_QUERY, "where", "message", null);
        OzimdbException integrity = new IntegrityException(ErrorCode.VERIFICATION_FAILED, "verify", "message", null);
        OzimdbException durability = new DurabilityException(ErrorCode.DURABILITY_UNSUPPORTED, "open", "message", null);
        OfflineHistoryException offline = new OfflineHistoryException(
                OfflineErrorCode.SOURCE_BUSY, "open", null, "message", null);
    }

    static void extensionSignatures(TypeAdapter<?> adapter, Tokenizer tokenizer, Upcaster upcaster) {
        AdapterId adapterId = adapter.id();
        SchemaType adapterType = adapter.schemaType();
        List<String> enumNames = adapter.enumNames();
        TokenizerId tokenizerId = tokenizer.id();
        UpcasterId upcasterId = upcaster.id();
        Collection<VerificationKey> keys = List.of();
    }
}
