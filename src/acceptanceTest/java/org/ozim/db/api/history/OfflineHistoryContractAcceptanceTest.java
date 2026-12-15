package org.ozim.db.api.history;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.ozim.db.api.Oid;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.history.HistoricalState;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.HydrationOptions;
import org.ozim.db.api.history.MaterializedHistory;
import org.ozim.db.api.history.OfflineHistory;
import org.ozim.db.api.history.OfflineOptions;
import org.ozim.db.api.history.ResolvedHistoryTarget;
import org.ozim.db.api.history.RestoreOptions;
import org.ozim.db.api.history.RestoreResult;
import org.ozim.db.api.exception.ConfigurationException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.index.IndexCatalog;
import org.ozim.db.api.integrity.Authenticity;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.api.integrity.SigningKeyProvider;
import org.ozim.db.api.integrity.VerificationIssue;
import org.ozim.db.api.integrity.VerificationIssueCode;
import org.ozim.db.api.integrity.VerificationKeyProvider;
import org.ozim.db.api.integrity.VerificationPhase;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.integrity.VerificationStatus;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaCatalog;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.api.schema.UpcasterId;

class OfflineHistoryContractAcceptanceTest {
    private static final SigningKeyProvider UNINVOKED_SIGNER = () -> {
        throw new AssertionError("Options building must not invoke the signer");
    };
    private static final VerificationKeyProvider UNINVOKED_VERIFIER = () -> {
        throw new AssertionError("Options building must not invoke the verifier");
    };

    @Test
    void historyTargetsAreClosedAndRejectNullSelectors() {
        TransactionId transaction = TransactionId.of(7);
        Instant instant = Instant.parse("2026-11-27T14:45:36Z");
        HistoryTarget transactionTarget = HistoryTarget.atTransaction(transaction);
        HistoryTarget timestampTarget = HistoryTarget.atOrBefore(instant);

        assertTrue(HistoryTarget.class.isSealed());
        assertEquals(
                java.util.Set.of(HistoryTarget.AtTransaction.class, HistoryTarget.AtOrBefore.class),
                java.util.Set.of(HistoryTarget.class.getPermittedSubclasses()));
        assertEquals(new HistoryTarget.AtTransaction(transaction), transactionTarget);
        assertEquals(new HistoryTarget.AtOrBefore(instant), timestampTarget);
        assertThrows(IllegalArgumentException.class, () -> HistoryTarget.atTransaction(null));
        assertThrows(IllegalArgumentException.class, () -> HistoryTarget.atOrBefore(null));
        assertThrows(IllegalArgumentException.class, () -> new HistoryTarget.AtTransaction(null));
        assertThrows(IllegalArgumentException.class, () -> new HistoryTarget.AtOrBefore(null));
    }

    @Test
    void resolvedTargetDefensivelyCopiesDigestAndChainHead() {
        HistoryTarget requested = HistoryTarget.atTransaction(TransactionId.of(7));
        byte[] digest = {1, 2, 3};
        byte[] chainHead = {4, 5, 6};
        ResolvedHistoryTarget target = new ResolvedHistoryTarget(
                requested,
                TransactionId.of(7),
                Instant.EPOCH,
                2L,
                digest,
                chainHead,
                KeyId.of("key"),
                Oid.of(8));

        digest[0] = 99;
        chainHead[0] = 99;
        byte[] returnedDigest = target.mutationDigest();
        byte[] returnedChainHead = target.chainHead();
        returnedDigest[0] = 88;
        returnedChainHead[0] = 88;

        assertArrayEquals(new byte[] {1, 2, 3}, target.mutationDigest());
        assertArrayEquals(new byte[] {4, 5, 6}, target.chainHead());
        assertEquals(
                new ResolvedHistoryTarget(
                        requested,
                        TransactionId.of(7),
                        Instant.EPOCH,
                        2L,
                        new byte[] {1, 2, 3},
                        new byte[] {4, 5, 6},
                        KeyId.of("key"),
                        Oid.of(8)),
                target);
        assertEquals(
                new ResolvedHistoryTarget(
                        requested,
                        TransactionId.of(7),
                        Instant.EPOCH,
                        2L,
                        new byte[] {1, 2, 3},
                        new byte[] {4, 5, 6},
                        KeyId.of("key"),
                        Oid.of(8)).hashCode(),
                target.hashCode());
    }

    @Test
    void genesisResolutionHasNoCommitOnlyMetadata() {
        ResolvedHistoryTarget genesis = new ResolvedHistoryTarget(
                HistoryTarget.atTransaction(TransactionId.genesis()),
                TransactionId.genesis(),
                null,
                null,
                null,
                null,
                null,
                Oid.of(1));

        assertEquals(TransactionId.genesis(), genesis.resolvedTransactionId());
        assertNull(genesis.commitTimestamp());
        assertNull(genesis.mutationCount());
        assertNull(genesis.mutationDigest());
        assertNull(genesis.chainHead());
        assertNull(genesis.signingKeyId());
        assertEquals(Oid.of(1), genesis.oidHighWater());
        assertThrows(
                IllegalArgumentException.class,
                () -> new ResolvedHistoryTarget(
                        HistoryTarget.atTransaction(TransactionId.genesis()),
                        TransactionId.genesis(),
                        Instant.EPOCH,
                        null,
                        null,
                        null,
                        null,
                        Oid.of(1)));
    }

    @Test
    void optionClassesExposeOnlyTheAcceptedFactoriesAndBuilders() {
        for (Class<?> type : List.of(OfflineOptions.class, HydrationOptions.class, RestoreOptions.class)) {
            assertEquals(
                    List.of("builder"),
                    Arrays.stream(type.getDeclaredMethods())
                            .filter(method -> Modifier.isPublic(method.getModifiers()))
                            .map(method -> method.getName())
                            .toList(),
                    type.getName());
        }
    }

    @Test
    void offlineOptionsAreImmutableAndDoNotInvokeProviders() {
        UUID expected = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
        OfflineOptions.Builder base = OfflineOptions.builder();
        OfflineOptions options = base
                .expectDatabaseUuid(expected)
                .verificationKeys(UNINVOKED_VERIFIER)
                .build();

        assertEquals(expected, options.expectedDatabaseUuid());
        assertSame(UNINVOKED_VERIFIER, options.verificationKeys());
        assertNull(base.build().expectedDatabaseUuid());
        assertNull(base.build().verificationKeys());
        assertThrows(IllegalArgumentException.class, () -> base.expectDatabaseUuid(null));
        assertThrows(IllegalArgumentException.class, () -> base.verificationKeys(null));
    }

    @Test
    void hydrationOptionsSnapshotCollectionsAndReturnImmutableLists() {
        ClassLoader loader = new ClassLoader(null) {};
        Upcaster upcaster = new TestUpcaster();
        TypeAdapter<Object> adapter = new TestAdapter();
        List<Upcaster> upcasters = new ArrayList<>();
        upcasters.add(upcaster);
        List<TypeAdapter<?>> adapters = new ArrayList<>();
        adapters.add(adapter);

        HydrationOptions.Builder base = HydrationOptions.builder();
        HydrationOptions.Builder configured = base
                .classLoader(loader)
                .upcasters(upcasters)
                .adapters(adapters);
        upcasters.clear();
        adapters.clear();
        HydrationOptions options = configured.build();

        assertSame(loader, options.classLoader());
        assertEquals(List.of(upcaster), options.upcasters());
        assertEquals(List.of(adapter), options.adapters());
        assertTrue(options.schemaBindings() != null);
        assertTrue(options.moduleOpening() != null);
        assertTrue(base.build().upcasters().isEmpty());
        assertTrue(base.build().adapters().isEmpty());
        assertNull(base.build().classLoader());
        assertThrows(UnsupportedOperationException.class, () -> options.upcasters().add(upcaster));
        assertThrows(UnsupportedOperationException.class, () -> options.adapters().add(adapter));
        assertThrows(IllegalArgumentException.class, () -> base.classLoader(null));
        assertThrows(IllegalArgumentException.class, () -> base.schemaBindings(null));
        assertThrows(IllegalArgumentException.class, () -> base.upcasters(null));
        assertThrows(IllegalArgumentException.class, () -> base.adapters(null));
        assertThrows(IllegalArgumentException.class, () -> base.moduleOpening(null));
        assertThrows(
                IllegalArgumentException.class,
                () -> base.upcasters(Collections.<Upcaster>singletonList(null)));
        assertThrows(
                IllegalArgumentException.class,
                () -> base.adapters(Collections.<TypeAdapter<?>>singletonList(null)));
    }

    @Test
    void hydrationAdaptersRejectInvalidMetadataAndDuplicateIds() {
        HydrationOptions.Builder base = HydrationOptions.builder();
        assertThrows(IllegalArgumentException.class,
                () -> base.adapters(List.of(adapter(null, 1))));
        assertThrows(IllegalArgumentException.class,
                () -> base.adapters(List.of(adapter(AdapterId.of("invalid"), 0))));

        AdapterId duplicate = AdapterId.of("duplicate");
        ConfigurationException failure = assertThrows(
                ConfigurationException.class,
                () -> base.adapters(List.of(adapter(duplicate, 1), adapter(duplicate, 2))));
        assertEquals(ErrorCode.DUPLICATE_ADAPTER, failure.code());
        assertEquals(duplicate, failure.context().adapterId());
    }

    @Test
    void restoreOptionsAreImmutableAndDoNotInvokeTheSigner() {
        RestoreOptions.Builder base = RestoreOptions.builder();
        RestoreOptions options = base
                .integrityMode(IntegrityMode.SIGNED_HASH_CHAIN)
                .signer(UNINVOKED_SIGNER)
                .build();

        assertEquals(IntegrityMode.SIGNED_HASH_CHAIN, options.integrityMode());
        assertSame(UNINVOKED_SIGNER, options.signer());
        assertNull(base.build().integrityMode());
        assertNull(base.build().signer());
        assertThrows(IllegalArgumentException.class, () -> base.integrityMode(null));
        assertThrows(IllegalArgumentException.class, () -> base.signer(null));
    }

    @Test
    void offlineOpenValidatesArgumentsAndRequiresTheEngineProvider() {
        assertThrows(
                IllegalArgumentException.class,
                () -> OfflineHistory.open(null, OfflineOptions.builder().build()));
        assertThrows(IllegalArgumentException.class, () -> OfflineHistory.open(Path.of("source"), null));
        // The acceptance suite runs on the class path, where no engine
        // provider is resolvable: opening must name the aggregate module
        // instead of silently doing nothing (the module-path behaviour is
        // proven by FullHistoryVerificationAcceptanceTest).
        ConfigurationException failure = assertThrows(
                ConfigurationException.class,
                () -> OfflineHistory.open(Path.of("source-that-does-not-exist"), OfflineOptions.builder().build()));
        assertEquals(ErrorCode.INVALID_CONFIGURATION, failure.code());
        assertTrue(failure.getMessage().contains("require the ozimdb aggregate"));
    }

    @Test
    void engineOwnedResultsDefensivelyCopyAndExposeImmutableMaps() throws Exception {
        VerificationReport report = validReport();
        ResolvedHistoryTarget target = new ResolvedHistoryTarget(
                HistoryTarget.atTransaction(TransactionId.genesis()),
                TransactionId.genesis(),
                null,
                null,
                null,
                new byte[32],
                null,
                Oid.of(2));
        SchemaCatalog schemas = construct(SchemaCatalog.class, new Class<?>[0]);
        IndexCatalog indexes = construct(IndexCatalog.class, new Class<?>[] {Collection.class}, List.of());
        Oid oid = Oid.of(1);
        IRObject object = new IRObject(ClassId.of(1), 1, Map.of());
        Map<Oid, IRObject> rawObjects = new LinkedHashMap<>();
        rawObjects.put(oid, object);

        HistoricalState state = construct(
                HistoricalState.class,
                new Class<?>[] {
                    ResolvedHistoryTarget.class,
                    VerificationReport.class,
                    SchemaCatalog.class,
                    IndexCatalog.class,
                    Map.class,
                    Oid.class
                },
                target,
                report,
                schemas,
                indexes,
                rawObjects,
                Oid.of(2));
        rawObjects.clear();

        assertEquals(target, state.target());
        assertSame(report, state.verificationReport());
        assertSame(schemas, state.schemas());
        assertSame(indexes, state.indexes());
        assertSame(object, state.objects().get(oid));
        assertEquals(1, state.objects().size());
        assertThrows(UnsupportedOperationException.class, () -> state.objects().clear());

        Object materialized = new Object();
        Map<Oid, Object> materializedInput = new LinkedHashMap<>();
        materializedInput.put(oid, materialized);
        MaterializedHistory history = construct(
                MaterializedHistory.class,
                new Class<?>[] {HistoricalState.class, Map.class},
                state,
                materializedInput);
        materializedInput.clear();

        assertSame(state, history.source());
        assertSame(materialized, history.objects().get(oid));
        assertEquals(1, history.objects().size());
        assertThrows(UnsupportedOperationException.class, () -> history.objects().clear());
        assertEquals(0, HistoricalState.class.getConstructors().length);
        assertEquals(0, MaterializedHistory.class.getConstructors().length);
        assertEquals(0, RestoreResult.class.getConstructors().length);
    }

    @Test
    void restoreCountsRejectNegativeValues() {
        assertThrows(IllegalArgumentException.class, () -> new RestoreResult.Counts(-1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new RestoreResult.Counts(0, -1, 0));
        assertThrows(IllegalArgumentException.class, () -> new RestoreResult.Counts(0, 0, -1));
    }

    private static VerificationReport validReport() throws Exception {
        return construct(
                VerificationReport.class,
                new Class<?>[] {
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
                    Optional.class
                },
                VerificationStatus.VALID,
                Authenticity.NOT_PROVIDED,
                IntegrityMode.HASH_CHAIN,
                UUID.fromString("123e4567-e89b-12d3-a456-426614174000"),
                0L,
                TransactionId.genesis(),
                new byte[32],
                new VerificationReport.Counts(0, 0, 1, 1),
                List.of(),
                List.of(),
                Optional.empty());
    }

    private static <T> T construct(Class<T> type, Class<?>[] parameterTypes, Object... arguments) throws Exception {
        Constructor<T> constructor = type.getDeclaredConstructor(parameterTypes);
        constructor.setAccessible(true);
        try {
            return constructor.newInstance(arguments);
        } catch (InvocationTargetException ex) {
            if (ex.getCause() instanceof RuntimeException failure) {
                throw failure;
            }
            throw ex;
        }
    }

    private static final class TestUpcaster implements Upcaster {
        @Override
        public UpcasterId id() {
            return UpcasterId.of("test-upcaster");
        }

        @Override
        public ClassId classId() {
            return ClassId.of(1);
        }

        @Override
        public int fromVersion() {
            return 1;
        }

        @Override
        public int toVersion() {
            return 2;
        }

        @Override
        public IRObject upgrade(IRObject source) {
            return source;
        }
    }

    private static TypeAdapter<Object> adapter(AdapterId id, int version) {
        return new TypeAdapter<>() {
            @Override
            public AdapterId id() {
                return id;
            }

            @Override
            public int version() {
                return version;
            }

            @Override
            public IRValue encode(Object value) {
                return new IRValue.StringValue("test");
            }

            @Override
            public Object decode(IRValue value) {
                return value;
            }
        };
    }

    private static final class TestAdapter implements TypeAdapter<Object> {
        @Override
        public AdapterId id() {
            return AdapterId.of("test-adapter");
        }

        @Override
        public int version() {
            return 1;
        }

        @Override
        public IRValue encode(Object value) {
            return new IRValue.StringValue("test");
        }

        @Override
        public Object decode(IRValue value) {
            return value;
        }
    }
}
