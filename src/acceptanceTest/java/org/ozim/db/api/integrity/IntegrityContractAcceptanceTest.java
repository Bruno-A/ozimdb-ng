package org.ozim.db.api.integrity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.exception.ConfigurationException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.integrity.Authenticity;
import org.ozim.db.api.integrity.IntegrityConfig;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.api.integrity.SigningKeyProvider;
import org.ozim.db.api.integrity.VerificationIssue;
import org.ozim.db.api.integrity.VerificationIssueCode;
import org.ozim.db.api.integrity.VerificationKeyProvider;
import org.ozim.db.api.integrity.VerificationPhase;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.integrity.VerificationStatus;

class IntegrityContractAcceptanceTest {
    private static final SigningKeyProvider UNINVOKED_SIGNER = () -> {
        throw new AssertionError("Configuration building must not invoke the signer");
    };
    private static final VerificationKeyProvider UNINVOKED_VERIFIER = () -> {
        throw new AssertionError("Configuration building must not invoke the verifier");
    };

    @Test
    void integrityEnumsMatchTheClosedVersionOneContract() {
        assertEquals(
                List.of(IntegrityMode.NONE, IntegrityMode.HASH_CHAIN, IntegrityMode.SIGNED_HASH_CHAIN),
                Arrays.asList(IntegrityMode.values()));
        assertEquals(
                List.of(VerificationStatus.VALID, VerificationStatus.INVALID, VerificationStatus.UNVERIFIABLE),
                Arrays.asList(VerificationStatus.values()));
        assertEquals(
                List.of(Authenticity.NOT_PROVIDED, Authenticity.VERIFIED),
                Arrays.asList(Authenticity.values()));
        assertEquals(
                List.of(
                        VerificationPhase.CONFIGURATION,
                        VerificationPhase.MANIFEST,
                        VerificationPhase.CHECKPOINT,
                        VerificationPhase.SEGMENT,
                        VerificationPhase.RECORD,
                        VerificationPhase.COMMIT,
                        VerificationPhase.CHAIN,
                        VerificationPhase.KEY),
                Arrays.asList(VerificationPhase.values()));
        assertEquals(
                List.of(
                        VerificationIssueCode.MISSING_ARTIFACT,
                        VerificationIssueCode.UNSUPPORTED_FORMAT,
                        VerificationIssueCode.UNSUPPORTED_ALGORITHM,
                        VerificationIssueCode.DATABASE_UUID_MISMATCH,
                        VerificationIssueCode.INVALID_FIELD,
                        VerificationIssueCode.INVALID_FRAME,
                        VerificationIssueCode.INVALID_PAYLOAD_VERSION,
                        VerificationIssueCode.CRC_MISMATCH,
                        VerificationIssueCode.DIGEST_MISMATCH,
                        VerificationIssueCode.METADATA_MISMATCH,
                        VerificationIssueCode.SEQUENCE_MISMATCH,
                        VerificationIssueCode.LINK_MISMATCH,
                        VerificationIssueCode.COUNT_MISMATCH,
                        VerificationIssueCode.HIGH_WATER_MISMATCH,
                        VerificationIssueCode.UNKNOWN_CORE_RECORD,
                        VerificationIssueCode.TRANSACTION_BOUNDARY_ERROR,
                        VerificationIssueCode.MISSING_SIGNATURE,
                        VerificationIssueCode.SIGNATURE_MISMATCH,
                        VerificationIssueCode.UNTRUSTED_KEY,
                        VerificationIssueCode.KEY_FINGERPRINT_MISMATCH,
                        VerificationIssueCode.KEY_ID_REUSE,
                        VerificationIssueCode.CHAIN_LINK_MISMATCH,
                        VerificationIssueCode.CHAIN_HEAD_MISMATCH,
                        VerificationIssueCode.MISSING_TRUST_CONFIGURATION,
                        VerificationIssueCode.INVALID_KEY_CONFIGURATION,
                        VerificationIssueCode.CRYPTO_UNAVAILABLE,
                        VerificationIssueCode.IO_ERROR,
                        VerificationIssueCode.RECOVERABLE_CRASH_TAIL,
                        VerificationIssueCode.LOCK_METADATA_MISMATCH),
                Arrays.asList(VerificationIssueCode.values()));
    }

    @Test
    void integrityConfigExposesOnlyTheAcceptedFactoryAndBuilder() {
        var publicMethods = Arrays.stream(IntegrityConfig.class.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .map(method -> method.getName())
                .toList();
        assertTrue(publicMethods.contains("builder"));
        assertFalse(publicMethods.stream().anyMatch(List.of("mode", "signer", "verifier")::contains));
    }

    @Test
    void nonSignedModesRequireNoProviders() {
        assertEquals(IntegrityMode.NONE, IntegrityConfig.none().mode());
        assertNull(IntegrityConfig.none().signer());
        assertNull(IntegrityConfig.none().verifier());

        IntegrityConfig hash = IntegrityConfig.builder().mode(IntegrityMode.HASH_CHAIN).build();
        assertEquals(IntegrityMode.HASH_CHAIN, hash.mode());
        assertNull(hash.signer());
        assertNull(hash.verifier());
    }

    @Test
    void signedConfigurationRetainsProvidersWithoutInvokingThem() {
        IntegrityConfig config = IntegrityConfig.builder()
                .mode(IntegrityMode.SIGNED_HASH_CHAIN)
                .signer(UNINVOKED_SIGNER)
                .verifier(UNINVOKED_VERIFIER)
                .build();

        assertEquals(IntegrityMode.SIGNED_HASH_CHAIN, config.mode());
        assertSame(UNINVOKED_SIGNER, config.signer());
        assertSame(UNINVOKED_VERIFIER, config.verifier());
    }

    @Test
    void inconsistentModeProviderCombinationsFailWithTheStableConfigurationCode() {
        assertInvalidConfiguration(IntegrityMode.SIGNED_HASH_CHAIN, null, null);
        assertInvalidConfiguration(IntegrityMode.SIGNED_HASH_CHAIN, UNINVOKED_SIGNER, null);
        assertInvalidConfiguration(IntegrityMode.SIGNED_HASH_CHAIN, null, UNINVOKED_VERIFIER);
        assertInvalidConfiguration(IntegrityMode.NONE, UNINVOKED_SIGNER, null);
        assertInvalidConfiguration(IntegrityMode.NONE, null, UNINVOKED_VERIFIER);
        assertInvalidConfiguration(IntegrityMode.NONE, UNINVOKED_SIGNER, UNINVOKED_VERIFIER);
        assertInvalidConfiguration(IntegrityMode.HASH_CHAIN, UNINVOKED_SIGNER, null);
        assertInvalidConfiguration(IntegrityMode.HASH_CHAIN, null, UNINVOKED_VERIFIER);
        assertInvalidConfiguration(IntegrityMode.HASH_CHAIN, UNINVOKED_SIGNER, UNINVOKED_VERIFIER);
    }

    @Test
    void configurationBuilderIsImmutableAndRejectsNullArguments() {
        IntegrityConfig.Builder base = IntegrityConfig.builder();
        IntegrityConfig.Builder signed = base
                .mode(IntegrityMode.SIGNED_HASH_CHAIN)
                .signer(UNINVOKED_SIGNER)
                .verifier(UNINVOKED_VERIFIER);

        assertEquals(IntegrityMode.NONE, base.build().mode());
        assertNull(base.build().signer());
        assertNull(base.build().verifier());
        assertEquals(IntegrityMode.SIGNED_HASH_CHAIN, signed.build().mode());

        assertThrows(IllegalArgumentException.class, () -> base.mode(null));
        assertThrows(IllegalArgumentException.class, () -> base.signer(null));
        assertThrows(IllegalArgumentException.class, () -> base.verifier(null));
    }

    @Test
    void reportAndIssueSnapshotCollectionsAndBytes() throws Exception {
        VerificationIssue issue = issue(VerificationIssueCode.CRC_MISMATCH, VerificationPhase.RECORD);
        List<VerificationIssue> warnings = new ArrayList<>();
        warnings.add(issue);
        List<String> ignored = new ArrayList<>();
        ignored.add("checkpoints/final-0000000000000002");
        ignored.add("checkpoints/final-0000000000000001");
        byte[] chainHead = new byte[32];
        chainHead[0] = 42;

        VerificationReport report = constructReport(
                VerificationStatus.INVALID,
                Authenticity.NOT_PROVIDED,
                IntegrityMode.HASH_CHAIN,
                UUID.fromString("123e4567-e89b-12d3-a456-426614174000"),
                2L,
                TransactionId.of(3),
                chainHead,
                new VerificationReport.Counts(1, 2, 3, 1),
                warnings,
                ignored,
                Optional.of(issue));

        chainHead[0] = 99;
        warnings.clear();
        ignored.clear();
        byte[] returned = report.chainHead();
        returned[0] = 77;

        assertEquals(1, report.schemaVersion());
        assertEquals(42, report.chainHead()[0]);
        assertEquals(List.of(issue), report.warnings());
        assertEquals(
                List.of(
                        "checkpoints/final-0000000000000001",
                        "checkpoints/final-0000000000000002"),
                report.ignoredUnpublishedCheckpoints());
        assertEquals(Optional.of(issue), report.firstFailure());
        assertThrows(UnsupportedOperationException.class, () -> report.warnings().clear());
        assertThrows(UnsupportedOperationException.class, () -> report.ignoredUnpublishedCheckpoints().add("x"));
        assertEquals(0, VerificationReport.class.getConstructors().length);
    }

    @Test
    void preManifestReportFieldsRemainNullable() throws Exception {
        VerificationIssue failure = new VerificationIssue(
                VerificationIssueCode.MISSING_TRUST_CONFIGURATION,
                VerificationPhase.CONFIGURATION,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);

        VerificationReport report = constructReport(
                VerificationStatus.UNVERIFIABLE,
                Authenticity.NOT_PROVIDED,
                null,
                null,
                null,
                null,
                null,
                new VerificationReport.Counts(0, 0, 0, 0),
                List.of(),
                List.of(),
                Optional.of(failure));

        assertNull(report.integrityMode());
        assertNull(report.databaseUuid());
        assertNull(report.checkpointSequence());
        assertNull(report.verifiedThroughTransactionId());
        assertNull(report.chainHead());
        assertEquals(Optional.of(failure), report.firstFailure());
    }

    @Test
    void reportAndIssueRejectInvalidValueShapes() throws Exception {
        VerificationIssue failure = issue(VerificationIssueCode.IO_ERROR, VerificationPhase.CONFIGURATION);
        assertThrows(
                IllegalArgumentException.class,
                () -> constructReport(
                        VerificationStatus.VALID,
                        Authenticity.NOT_PROVIDED,
                        IntegrityMode.HASH_CHAIN,
                        null,
                        null,
                        null,
                        null,
                        new VerificationReport.Counts(0, 0, 0, 0),
                        List.of(),
                        List.of(),
                        Optional.of(failure)));
        assertThrows(
                IllegalArgumentException.class,
                () -> constructReport(
                        VerificationStatus.INVALID,
                        Authenticity.NOT_PROVIDED,
                        IntegrityMode.HASH_CHAIN,
                        null,
                        null,
                        null,
                        null,
                        new VerificationReport.Counts(0, 0, 0, 0),
                        List.of(),
                        List.of(),
                        Optional.empty()));
        assertThrows(
                IllegalArgumentException.class,
                () -> constructReport(
                        VerificationStatus.VALID,
                        Authenticity.NOT_PROVIDED,
                        IntegrityMode.NONE,
                        null,
                        null,
                        TransactionId.genesis(),
                        new byte[32],
                        new VerificationReport.Counts(0, 0, 0, 0),
                        List.of(),
                        List.of(),
                        Optional.empty()));
        assertThrows(IllegalArgumentException.class, () -> new VerificationReport.Counts(-1, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new VerificationReport.Counts(0, 0, 0, 2));
        assertThrows(
                IllegalArgumentException.class,
                () -> new VerificationIssue(
                        VerificationIssueCode.INVALID_FIELD,
                        VerificationPhase.MANIFEST,
                        null,
                        -1L,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null));
    }

    private static void assertInvalidConfiguration(
            IntegrityMode mode,
            SigningKeyProvider signer,
            VerificationKeyProvider verifier) {
        IntegrityConfig.Builder builder = IntegrityConfig.builder().mode(mode);
        if (signer != null) {
            builder = builder.signer(signer);
        }
        if (verifier != null) {
            builder = builder.verifier(verifier);
        }
        ConfigurationException failure = assertThrows(ConfigurationException.class, builder::build);
        assertEquals(ErrorCode.INVALID_INTEGRITY_CONFIGURATION, failure.code());
        assertEquals(mode, failure.context().integrityMode());
    }

    private static VerificationIssue issue(VerificationIssueCode code, VerificationPhase phase) {
        return new VerificationIssue(
                code,
                phase,
                "mutations/segment-0000000000000001.log",
                54L,
                1L,
                4L,
                TransactionId.of(42),
                1L,
                KeyId.of("key"),
                "expected",
                "actual");
    }

    private static VerificationReport constructReport(
            VerificationStatus status,
            Authenticity authenticity,
            IntegrityMode mode,
            UUID databaseUuid,
            Long checkpointSequence,
            TransactionId verifiedThrough,
            byte[] chainHead,
            VerificationReport.Counts counts,
            List<VerificationIssue> warnings,
            List<String> ignored,
            Optional<VerificationIssue> firstFailure) throws Exception {
        Constructor<VerificationReport> constructor = VerificationReport.class.getDeclaredConstructor(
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
                Optional.class);
        constructor.setAccessible(true);
        try {
            return constructor.newInstance(
                    status,
                    authenticity,
                    mode,
                    databaseUuid,
                    checkpointSequence,
                    verifiedThrough,
                    chainHead,
                    counts,
                    warnings,
                    ignored,
                    firstFailure);
        } catch (InvocationTargetException ex) {
            if (ex.getCause() instanceof RuntimeException failure) {
                throw failure;
            }
            throw ex;
        }
    }
}
