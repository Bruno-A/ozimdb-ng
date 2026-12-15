package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the full-history verification fixture.
 *
 * <p>The fixture is a plain class-path consumer of the public API. One
 * scenario builds a quiescent database (genesis, two commits, one aborted
 * reservation, and one captured checkpoint between the commits); another
 * scenario verifies a directory through {@code OfflineHistory.open} and prints
 * the report fields the suite asserts. Tampering between build and verify is
 * the suite's own byte surgery on its copies, never the fixture's.</p>
 */
final class FullHistoryFixtureSources {

    private FullHistoryFixtureSources() {
    }

    static String mainClass() {
        return "org.ozimdb.test.history.HistoryMain";
    }

    static Map<String, String> sources() {
        return Map.of(
                SigningKeySource.FILE,
                SigningKeySource.content(),
                "org/ozimdb/test/key/OtherFixtureKey.java",
                otherKeyClass(),
                "org/ozimdb/test/history/Person.java",
                personClass(),
                "org/ozimdb/test/history/HistoryMain.java",
                mainSource());
    }

    static String personClass() {
        return """
                package org.ozimdb.test.history;

                public final class Person {

                    private String name;
                    private int age;

                    public Person() {
                    }

                    public Person(String name, int age) {
                        this.name = name;
                        this.age = age;
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public int getAge() {
                        return age;
                    }

                    public void setAge(int age) {
                        this.age = age;
                    }
                }
                """;
    }

    static String otherKeyClass() {
        return """
                package org.ozimdb.test.key;

                import java.security.KeyFactory;
                import java.security.KeyPair;
                import java.security.PrivateKey;
                import java.security.PublicKey;
                import java.security.spec.PKCS8EncodedKeySpec;

                public final class OtherFixtureKey {

                    private OtherFixtureKey() {
                    }

                    // RFC 8032 test vector 2: a second fixed key whose Key ID and
                    // fingerprint differ from the fixture signing key's.
                    public static KeyPair pair() throws Exception {
                        byte[] seed = unhex(
                                "4ccd089b28ff96da9db6c346ec114e0f5b8a319f35aba624da8cf6ed4fb8a6fb");
                        byte[] encoded = new byte[seed.length + 16];
                        System.arraycopy(
                                unhex("302e020100300506032b657004220420"), 0, encoded, 0, 16);
                        System.arraycopy(seed, 0, encoded, 16, seed.length);
                        KeyFactory factory = KeyFactory.getInstance("Ed25519");
                        PrivateKey privateKey = factory.generatePrivate(new PKCS8EncodedKeySpec(encoded));
                        PublicKey publicKey = factory.generatePublic(
                                new java.security.spec.X509EncodedKeySpec(unhex(
                                        "302a300506032b6570032100"
                                                + "3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c")));
                        return new KeyPair(publicKey, privateKey);
                    }

                    private static byte[] unhex(String text) {
                        byte[] bytes = new byte[text.length() / 2];
                        for (int index = 0; index < bytes.length; index++) {
                            bytes[index] = (byte) Integer.parseInt(
                                    text.substring(index * 2, index * 2 + 2), 16);
                        }
                        return bytes;
                    }
                }
                """;
    }

    static String mainSource() {
        return """
                package org.ozimdb.test.history;

                import java.lang.reflect.Field;
                import java.nio.file.Path;
                import java.security.KeyPair;
                import java.security.Security;
                import java.util.HashMap;
                import java.util.List;
                import java.util.Map;
                import java.util.UUID;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.TransactionId;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.exception.OfflineHistoryException;
                import org.ozim.db.api.history.HistoryTarget;
                import org.ozim.db.api.history.OfflineHistory;
                import org.ozim.db.api.history.OfflineOptions;
                import org.ozim.db.api.integrity.IntegrityConfig;
                import org.ozim.db.api.integrity.IntegrityMode;
                import org.ozim.db.api.integrity.KeyId;
                import org.ozim.db.api.integrity.SigningKey;
                import org.ozim.db.api.integrity.VerificationKey;
                import org.ozim.db.api.integrity.VerificationKeyProvider;
                import org.ozim.db.api.integrity.VerificationReport;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozimdb.test.key.FixtureSigningKey;
                import org.ozimdb.test.key.OtherFixtureKey;

                public final class HistoryMain {

                    private static final KeyId FIXTURE_KEY_ID = KeyId.of("fixture-key");
                    private static final KeyId OTHER_KEY_ID = KeyId.of("other-key");

                    private static Path directory;
                    private static IntegrityMode mode;
                    private static final Map<String, String> options = new HashMap<>();

                    private HistoryMain() {
                    }

                    public static void main(String[] args) throws Exception {
                        directory = Path.of(args[0]);
                        for (int index = 1; index < args.length; index++) {
                            int equals = args[index].indexOf('=');
                            if (equals > 0) {
                                options.put(args[index].substring(0, equals), args[index].substring(equals + 1));
                            }
                        }
                        mode = IntegrityMode.valueOf(options.getOrDefault("mode", "NONE"));
                        print("mode.name", mode.name());
                        String scenario = options.getOrDefault("scenario", "build");
                        switch (scenario) {
                            case "build" -> build();
                            case "buildReuse" -> buildReuse();
                            case "buildRotation" -> buildRotation();
                            case "verify" -> verify();
                            default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
                        }
                        print("scenario.ok", "true");
                    }

                    private static void build() throws Exception {
                        KeyPair signer = mode == IntegrityMode.SIGNED_HASH_CHAIN ? FixtureSigningKey.pair() : null;
                        if (signer != null) {
                            print("signed.privateEncoded", hex(signer.getPrivate().getEncoded()));
                        }
                        List<VerificationKey> trusted = signer == null
                                ? List.of()
                                : List.of(new VerificationKey(FIXTURE_KEY_ID, signer.getPublic()));
                        // The checkpoint control is reached reflectively: naming
                        // the test-support storage package at compile time makes
                        // javac-in-the-suite misread the modular jars on its
                        // class path, while the child JVM resolves the module
                        // normally. The control itself is the same one every
                        // checkpoint fixture installs.
                        try (AutoCloseable checkpoints = installCheckpointControl()) {
                            try (Database database = openSigned(signer, trusted)) {
                                if ("true".equals(options.get("genesisOnly"))) {
                                    print("build.genesisOnly", "true");
                                    return;
                                }
                                Oid first;
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(personDefinition());
                                    first = tx.persist(new Person("A0", 0));
                                    tx.persist(new Person("B0", 0));
                                    print("build.tx1", tx.id().value());
                                    tx.commit();
                                }
                                requestCheckpoint(checkpoints);
                                print("build.checkpointed", "true");
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(personDefinition());
                                    tx.update(first, new Person("A1", 1));
                                    print("build.tx2", tx.id().value());
                                    tx.commit();
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(personDefinition());
                                    tx.persist(new Person("C0", 2));
                                    print("build.abortedTx", tx.id().value());
                                    tx.rollback();
                                }
                            }
                        }
                    }

                    private static void buildReuse() throws Exception {
                        KeyPair firstKey = FixtureSigningKey.pair();
                        KeyPair secondKey = OtherFixtureKey.pair();
                        Oid person;
                        try (Database database = openSigned(firstKey,
                                List.of(new VerificationKey(FIXTURE_KEY_ID, firstKey.getPublic())))) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                person = tx.persist(new Person("A0", 0));
                                print("build.tx1", tx.id().value());
                                tx.commit();
                            }
                        }
                        try (Database database = openSigned(secondKey,
                                List.of(new VerificationKey(FIXTURE_KEY_ID, firstKey.getPublic())))) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                tx.update(person, new Person("A1", 1));
                                print("build.tx2", tx.id().value());
                                tx.commit();
                            }
                        }
                        print("build.reuse.closed", "true");
                    }

                    private static void buildRotation() throws Exception {
                        KeyPair firstKey = FixtureSigningKey.pair();
                        KeyPair secondKey = OtherFixtureKey.pair();
                        KeyId firstId = KeyId.of("key-one");
                        KeyId secondId = KeyId.of("key-two");
                        Oid person;
                        try (Database database = openSigned(firstKey, firstId,
                                List.of(new VerificationKey(firstId, firstKey.getPublic())))) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                person = tx.persist(new Person("A0", 0));
                                print("build.tx1", tx.id().value());
                                tx.commit();
                            }
                        }
                        try (Database database = openSigned(secondKey, secondId,
                                List.of(
                                        new VerificationKey(firstId, firstKey.getPublic()),
                                        new VerificationKey(secondId, secondKey.getPublic())))) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                tx.update(person, new Person("A1", 1));
                                print("build.tx2", tx.id().value());
                                tx.commit();
                            }
                        }
                        print("build.rotation.closed", "true");
                    }

                    private static void verify() throws Exception {
                        VerificationKeyProvider provider = verificationKeys();
                        OfflineOptions.Builder builder = OfflineOptions.builder();
                        if (provider != null) {
                            builder = builder.verificationKeys(provider);
                        }
                        String expectedUuid = options.get("expectUuid");
                        if (expectedUuid != null) {
                            builder = builder.expectDatabaseUuid(UUID.fromString(expectedUuid));
                        }
                        OfflineOptions offline = builder.build();
                        if ("true".equals(options.get("removeSunEC"))) {
                            Security.removeProvider("SunEC");
                            print("sunec.removed", Security.getProvider("SunEC") == null);
                        }
                        try (OfflineHistory history = OfflineHistory.open(directory, offline)) {
                            print("outcome", "opened");
                            VerificationReport report = history.verificationReport();
                            printReport(report);
                            print("report.stable", history.verificationReport().equals(report));
                            try {
                                history.reconstruct(
                                        HistoryTarget.atTransaction(TransactionId.genesis()));
                                print("reconstruct.outcome", "returned");
                            } catch (RuntimeException failure) {
                                print("reconstruct.outcome", failure.getClass().getSimpleName());
                            }
                            history.close();
                            print("close.second", "called");
                            history.close();
                            print("afterClose.status", history.verificationReport().status());
                        } catch (OfflineHistoryException failure) {
                            print("outcome", "failed");
                            print("exception.code", failure.code());
                            print("exception.operation", failure.operation());
                            if (failure.context() != null && failure.context().verificationReport() != null) {
                                printReport(failure.context().verificationReport());
                            }
                        } catch (RuntimeException failure) {
                            print("outcome", "other");
                            print("exception.type", failure.getClass().getName());
                            print("exception.message", String.valueOf(failure.getMessage()));
                            for (int index = 0; index < Math.min(6, failure.getStackTrace().length); index++) {
                                print("exception.frame." + index, failure.getStackTrace()[index]);
                            }
                        }
                    }

                    private static VerificationKeyProvider verificationKeys() throws Exception {
                        String kind = options.getOrDefault("keys", "trusted");
                        KeyPair fixture = FixtureSigningKey.pair();
                        java.security.PublicKey otherPublic = OtherFixtureKey.pair().getPublic();
                        VerificationKey fixtureKey =
                                new VerificationKey(FIXTURE_KEY_ID, fixture.getPublic());
                        switch (kind) {
                            case "none":
                                return null;
                            case "trusted":
                                return () -> List.of(fixtureKey);
                            case "both":
                                return () -> List.of(fixtureKey,
                                        new VerificationKey(OTHER_KEY_ID, otherPublic));
                            case "otherId":
                                return () -> List.of(new VerificationKey(OTHER_KEY_ID, otherPublic));
                            case "otherSameId":
                                return () -> List.of(new VerificationKey(FIXTURE_KEY_ID, otherPublic));
                            case "duplicate":
                                return () -> List.of(fixtureKey,
                                        new VerificationKey(FIXTURE_KEY_ID, otherPublic));
                            case "rotation":
                                return () -> List.of(
                                        new VerificationKey(KeyId.of("key-one"), fixture.getPublic()),
                                        new VerificationKey(KeyId.of("key-two"), otherPublic));
                            default:
                                throw new IllegalArgumentException("Unknown keys " + kind);
                        }
                    }

                    private static void printReport(VerificationReport report) {
                        print("report.status", report.status());
                        print("report.authenticity", report.authenticity());
                        print("report.integrityMode", String.valueOf(report.integrityMode()));
                        print("report.databaseUuid", String.valueOf(report.databaseUuid()));
                        print("report.checkpointSequence", String.valueOf(report.checkpointSequence()));
                        print("report.verifiedThrough", report.verifiedThroughTransactionId() == null
                                ? "null"
                                : report.verifiedThroughTransactionId().value());
                        print("report.chainHead", report.chainHead() == null ? "null" : hex(report.chainHead()));
                        print("report.counts.transactions", report.counts().transactions());
                        print("report.counts.mutationRecords", report.counts().mutationRecords());
                        print("report.counts.segments", report.counts().segments());
                        print("report.counts.checkpoints", report.counts().checkpoints());
                        print("report.warnings.count", report.warnings().size());
                        for (int index = 0; index < report.warnings().size(); index++) {
                            var warning = report.warnings().get(index);
                            print("report.warning." + index + ".code", warning.code());
                            print("report.warning." + index + ".phase", warning.phase());
                            print("report.warning." + index + ".artifact", String.valueOf(warning.artifact()));
                            print("report.warning." + index + ".byteOffset",
                                    String.valueOf(warning.byteOffset()));
                            print("report.warning." + index + ".transactionId", warning.transactionId() == null
                                    ? "null"
                                    : warning.transactionId().value());
                        }
                        print("report.ignored.count", report.ignoredUnpublishedCheckpoints().size());
                        for (int index = 0; index < report.ignoredUnpublishedCheckpoints().size(); index++) {
                            print("report.ignored." + index,
                                    report.ignoredUnpublishedCheckpoints().get(index));
                        }
                        print("report.failure.present", report.firstFailure().isPresent());
                        report.firstFailure().ifPresent(failure -> {
                            print("failure.code", failure.code());
                            print("failure.phase", failure.phase());
                            print("failure.artifact", String.valueOf(failure.artifact()));
                            print("failure.byteOffset", String.valueOf(failure.byteOffset()));
                            print("failure.segmentSequence", String.valueOf(failure.segmentSequence()));
                            print("failure.recordTypeId", String.valueOf(failure.recordTypeId()));
                            print("failure.transactionId", failure.transactionId() == null
                                    ? "null"
                                    : failure.transactionId().value());
                            print("failure.checkpointSequence", String.valueOf(failure.checkpointSequence()));
                            print("failure.keyId", failure.keyId() == null ? "null" : failure.keyId().value());
                            print("failure.expected", String.valueOf(failure.expected()));
                            print("failure.actual", String.valueOf(failure.actual()));
                        });
                    }

                    private static AutoCloseable installCheckpointControl() throws Exception {
                        Class<?> type = Class.forName(
                                "org.ozim.db.test.support.storage.EngineCheckpointControl");
                        return (AutoCloseable) type.getMethod("install", long.class).invoke(null, 1000L);
                    }

                    private static void requestCheckpoint(AutoCloseable control) throws Exception {
                        control.getClass().getMethod("requestAndAwait").invoke(control);
                    }

                    private static Database openSigned(KeyPair signer, List<VerificationKey> trusted)
                            throws Exception {
                        return openSigned(signer, FIXTURE_KEY_ID, trusted);
                    }

                    private static Database openSigned(
                            KeyPair signer, KeyId signerId, List<VerificationKey> trusted) {
                        DatabaseBuilder builder = Database.builder(directory);
                        if (mode != IntegrityMode.NONE) {
                            IntegrityConfig.Builder integrity = IntegrityConfig.builder().mode(mode);
                            if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                                SigningKey signing = new SigningKey(
                                        signerId, signer.getPrivate(), signer.getPublic());
                                integrity = integrity
                                        .signer(() -> signing)
                                        .verifier(() -> trusted);
                            }
                            builder = builder.integrity(integrity.build());
                        }
                        return builder.open();
                    }

                    private static SchemaDefinition personDefinition() {
                        return SchemaDefinition.builder(Person.class)
                                .field(field(Person.class, "name"), Person::getName)
                                .field(field(Person.class, "age"), Person::getAge)
                                .build();
                    }

                    private static Field field(Class<?> owner, String name) {
                        try {
                            return owner.getDeclaredField(name);
                        } catch (NoSuchFieldException exception) {
                            throw new IllegalStateException("Missing fixture field " + name, exception);
                        }
                    }

                    private static String hex(byte[] bytes) {
                        StringBuilder text = new StringBuilder(bytes.length * 2);
                        for (byte value : bytes) {
                            text.append(String.format("%02x", value & 0xFF));
                        }
                        return text.toString();
                    }

                    private static void print(String key, Object value) {
                        System.out.println(key + "=" + value);
                    }
                }
                """;
    }
}
