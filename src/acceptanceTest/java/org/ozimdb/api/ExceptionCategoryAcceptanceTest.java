package org.ozimdb.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.ozim.db.api.Oid;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.config.DurabilityUnsupportedReason;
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
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;

class ExceptionCategoryAcceptanceTest {
    @Test
    void categoryConstructorsPreserveCodeOperationMessageAndCause() {
        Throwable cause = new IllegalStateException("original");
        List<OzimdbException> failures = List.of(
                new ConfigurationException(ErrorCode.INVALID_CONFIGURATION, "configure", "invalid", cause),
                new LifecycleException(ErrorCode.DATABASE_CLOSED, "session", "closed", cause),
                new TransactionException(ErrorCode.COMMIT_FAILED, "commit", "failed", cause),
                new EntityNotFoundException(ErrorCode.ENTITY_NOT_FOUND, "get", "missing", cause),
                new SchemaException(ErrorCode.UNSUPPORTED_GRAPH_CYCLE, "persist", "cycle", cause),
                new QueryException(ErrorCode.INVALID_QUERY, "where", "invalid", cause),
                new IntegrityException(ErrorCode.VERIFICATION_FAILED, "verify", "invalid", cause),
                new DurabilityException(ErrorCode.DURABILITY_UNSUPPORTED, "open", "unsupported", cause));
        List<ErrorCode> codes = List.of(
                ErrorCode.INVALID_CONFIGURATION,
                ErrorCode.DATABASE_CLOSED,
                ErrorCode.COMMIT_FAILED,
                ErrorCode.ENTITY_NOT_FOUND,
                ErrorCode.UNSUPPORTED_GRAPH_CYCLE,
                ErrorCode.INVALID_QUERY,
                ErrorCode.VERIFICATION_FAILED,
                ErrorCode.DURABILITY_UNSUPPORTED);

        for (int index = 0; index < failures.size(); index++) {
            OzimdbException failure = failures.get(index);
            assertEquals(codes.get(index), failure.code());
            assertSame(cause, failure.getCause());
        }
        assertNull(((ConfigurationException) failures.get(0)).context());
        assertNull(((LifecycleException) failures.get(1)).context());
        assertNull(((TransactionException) failures.get(2)).context());
        assertNull(((EntityNotFoundException) failures.get(3)).context());
        assertNull(((SchemaException) failures.get(4)).context());
        assertNull(((QueryException) failures.get(5)).context());
        assertNull(((IntegrityException) failures.get(6)).context());
        assertNull(((DurabilityException) failures.get(7)).context());

        List<OzimdbException> messageOnly = List.of(
                new ConfigurationException(ErrorCode.INVALID_CONFIGURATION, "configure", "invalid"),
                new LifecycleException(ErrorCode.DATABASE_CLOSED, "session", "closed"),
                new TransactionException(ErrorCode.COMMIT_FAILED, "commit", "failed"),
                new EntityNotFoundException(ErrorCode.ENTITY_NOT_FOUND, "get", "missing"),
                new SchemaException(ErrorCode.UNSUPPORTED_GRAPH_CYCLE, "persist", "cycle"),
                new QueryException(ErrorCode.INVALID_QUERY, "where", "invalid"),
                new IntegrityException(ErrorCode.VERIFICATION_FAILED, "verify", "invalid"),
                new DurabilityException(ErrorCode.DURABILITY_UNSUPPORTED, "open", "unsupported"));
        for (int index = 0; index < messageOnly.size(); index++) {
            assertEquals(codes.get(index), messageOnly.get(index).code());
            assertNull(messageOnly.get(index).getCause());
        }
    }

    @Test
    void categoryContextConstructorsRetainTypedDetails() throws Exception {
        Path directory = Path.of("database");
        Oid oid = Oid.of(7);
        ClassId classId = ClassId.of(3);
        FieldId fieldId = FieldId.of(9);
        TransactionId transactionId = TransactionId.of(11);
        AdapterId adapterId = AdapterId.of("adapter");
        TokenizerId tokenizerId = TokenizerId.of("tokenizer");

        ConfigurationException.Context configuration = new ConfigurationException.Context(
                directory, adapterId, tokenizerId, IntegrityMode.HASH_CHAIN);
        ConfigurationException configurationFailure = new ConfigurationException(
                ErrorCode.INVALID_CONFIGURATION, "configure", configuration, "invalid", null);
        assertSame(configuration, configurationFailure.context());
        assertEquals(directory, configuration.directory());
        assertEquals(adapterId, configuration.adapterId());
        assertEquals(tokenizerId, configuration.tokenizerId());
        assertEquals(IntegrityMode.HASH_CHAIN, configuration.integrityMode());

        LifecycleException.Context lifecycle = new LifecycleException.Context(transactionId, "ACTIVE");
        LifecycleException lifecycleFailure = new LifecycleException(
                ErrorCode.ACTIVE_TRANSACTIONS, "close", lifecycle, "active", null);
        assertSame(lifecycle, lifecycleFailure.context());
        assertEquals(transactionId, lifecycle.transactionId());
        assertEquals("ACTIVE", lifecycle.transactionState());

        EntityNotFoundException.Context entity = new EntityNotFoundException.Context(oid, String.class);
        EntityNotFoundException entityFailure = new EntityNotFoundException(
                ErrorCode.TYPE_MISMATCH, "get", entity, "mismatch", null);
        assertSame(entity, entityFailure.context());
        assertEquals(oid, entity.oid());
        assertEquals(String.class, entity.requestedType());

        IntegrityException.Context integrity = new IntegrityException.Context(KeyId.of("key"), "manifest");
        IntegrityException integrityFailure = new IntegrityException(
                ErrorCode.KEY_CONFIGURATION_INVALID, "open", integrity, "key", null);
        assertSame(integrity, integrityFailure.context());
        assertEquals(KeyId.of("key"), integrity.keyId());
        assertEquals("manifest", integrity.artifact());

        DurabilityException.Context durability = new DurabilityException.Context(
                DurabilityProfile.strictLocal(), directory, "Linux",
                DurabilityUnsupportedReason.WINDOWS_DIRECTORY_SYNC_UNAVAILABLE);
        DurabilityException durabilityFailure = new DurabilityException(
                ErrorCode.DURABILITY_UNSUPPORTED, "open", durability, "unsupported", null);
        assertSame(durability, durabilityFailure.context());
        assertEquals(directory, durability.path());
        assertEquals("Linux", durability.osName());

        SchemaException.Context schema = context(SchemaException.Context.class,
                Map.of("oid", oid, "classId", classId, "fieldId", fieldId));
        SchemaException schemaFailure = new SchemaException(
                ErrorCode.FIELD_ACCESS_FAILED, "persist", schema, "access", null);
        assertSame(schema, schemaFailure.context());
        assertEquals(oid, schema.oid());
        assertEquals(classId, schema.classId());
        assertEquals(fieldId, schema.fieldId());

        QueryException.Context query = context(QueryException.Context.class,
                Map.of("requestedType", String.class, "fieldId", fieldId));
        QueryException queryFailure = new QueryException(
                ErrorCode.INVALID_QUERY, "where", query, "invalid", null);
        assertSame(query, queryFailure.context());
        assertEquals(String.class, query.requestedType());
        assertEquals(fieldId, query.fieldId());
    }

    @Test
    void nestedContextRecordsDefensivelyCopyCollections() throws Exception {
        List<Oid> cycle = new ArrayList<>(List.of(Oid.of(1), Oid.of(2)));
        List<String> finalFields = new ArrayList<>(List.of("first", "second"));
        List<FieldId> fields = new ArrayList<>(List.of(FieldId.of(3), FieldId.of(4)));
        List<Oid> references = new ArrayList<>(List.of(Oid.of(5), Oid.of(6)));

        SchemaException.Context schema = context(SchemaException.Context.class,
                Map.of("cyclePath", cycle, "finalFields", finalFields));
        QueryException.Context query = context(QueryException.Context.class, Map.of("fieldIds", fields));
        TransactionException.Context transaction = context(TransactionException.Context.class,
                Map.of("referencePath", references));
        OfflineHistoryException.Context offline = context(OfflineHistoryException.Context.class,
                Map.of("cyclePath", cycle));

        cycle.clear();
        finalFields.clear();
        fields.clear();
        references.clear();

        assertEquals(List.of(Oid.of(1), Oid.of(2)), schema.cyclePath());
        assertEquals(List.of("first", "second"), schema.finalFields());
        assertEquals(List.of(FieldId.of(3), FieldId.of(4)), query.fieldIds());
        assertEquals(List.of(Oid.of(5), Oid.of(6)), transaction.referencePath());
        assertEquals(List.of(Oid.of(1), Oid.of(2)), offline.cyclePath());
        assertThrows(UnsupportedOperationException.class, () -> schema.cyclePath().add(Oid.of(9)));
        assertThrows(UnsupportedOperationException.class, () -> query.fieldIds().add(FieldId.of(9)));
        assertThrows(UnsupportedOperationException.class, () -> transaction.referencePath().add(Oid.of(9)));
        assertThrows(UnsupportedOperationException.class, () -> offline.cyclePath().add(Oid.of(9)));
    }

    @Test
    void offlineContextMatchesTheAcceptedRecordExactly() throws Exception {
        List<String> componentNames = Arrays.stream(OfflineHistoryException.Context.class.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();
        assertEquals(List.of(
                "source", "requestedTarget", "resolvedTarget", "output", "destination",
                "verificationReport", "oid", "classId", "fieldId", "expectedSchemaType",
                "actualSchemaType", "referenceTargetClassId", "bindingJavaBinaryName", "cyclePath",
                "sourceSchemaVersion", "targetSchemaVersion", "upcasterId"), componentNames);
        assertTrue(OfflineHistoryException.Context.class.isRecord());

        Throwable cause = new IllegalStateException("offline");
        OfflineHistoryException.Context context = new OfflineHistoryException.Context();
        OfflineHistoryException failure = new OfflineHistoryException(
                OfflineErrorCode.SOURCE_BUSY, "open", context, "busy", cause);
        assertEquals(OfflineErrorCode.SOURCE_BUSY, failure.code());
        assertEquals("open", failure.operation());
        assertSame(context, failure.context());
        assertSame(cause, failure.getCause());
        assertFalse(OzimdbException.class.isAssignableFrom(failure.getClass()));
    }

    @Test
    void baseAndOfflineExceptionsRejectMissingCodesAndBlankOperations() {
        assertThrows(IllegalArgumentException.class,
                () -> new ConfigurationException(null, "open", "invalid", null));
        assertThrows(IllegalArgumentException.class,
                () -> new ConfigurationException(ErrorCode.INVALID_CONFIGURATION, " ", "invalid", null));
        assertThrows(IllegalArgumentException.class,
                () -> new OfflineHistoryException(null, "open", null, "invalid", null));
        assertThrows(IllegalArgumentException.class,
                () -> new OfflineHistoryException(OfflineErrorCode.SOURCE_BUSY, "", null, "invalid", null));
    }

    @SuppressWarnings("unchecked")
    private static <T> T context(Class<T> type, Map<String, Object> values) throws Exception {
        RecordComponent[] components = type.getRecordComponents();
        Class<?>[] parameterTypes = Arrays.stream(components)
                .map(RecordComponent::getType)
                .toArray(Class<?>[]::new);
        Constructor<T> constructor = type.getDeclaredConstructor(parameterTypes);
        Object[] arguments = new Object[components.length];
        for (int index = 0; index < components.length; index++) {
            arguments[index] = values.get(components[index].getName());
        }
        return constructor.newInstance(arguments);
    }
}
