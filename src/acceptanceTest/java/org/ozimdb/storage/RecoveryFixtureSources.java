package org.ozimdb.storage;

import java.util.Map;

/** Inline sources of the public-API recovery and lifecycle fixture. */
final class RecoveryFixtureSources {

    private RecoveryFixtureSources() {
    }

    static String personClass() {
        return """
                package org.ozimdb.test.recovery;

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

    static String mainClass() {
        return """
                package org.ozimdb.test.recovery;

                import java.lang.reflect.Field;
                import java.nio.file.Files;
                import java.nio.file.Path;
                import java.security.KeyFactory;
                import java.security.KeyPair;
                import java.security.PrivateKey;
                import java.security.PublicKey;
                import java.security.spec.PKCS8EncodedKeySpec;
                import java.util.HashMap;
                import java.util.List;
                import java.util.Map;
                import java.util.Arrays;
                import java.util.concurrent.ExecutionException;
                import java.util.concurrent.ExecutorService;
                import java.util.concurrent.Executors;
                import java.util.concurrent.Future;
                import java.util.stream.Stream;
                import java.util.zip.CRC32C;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.ReadTransaction;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.integrity.IntegrityConfig;
                import org.ozim.db.api.integrity.IntegrityMode;
                import org.ozim.db.api.integrity.KeyId;
                import org.ozim.db.api.integrity.SigningKey;
                import org.ozim.db.api.integrity.VerificationKey;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.test.support.fault.FaultEvent;
                import org.ozim.db.test.support.fault.FaultPlan;
                import org.ozim.db.test.support.fault.FaultRecorder;
                import org.ozim.db.test.support.fault.InjectionMode;
                import org.ozim.db.test.support.storage.CheckpointControl;
                import org.ozim.db.test.support.storage.EngineCheckpointControl;
                import org.ozim.db.test.support.storage.EngineSeamInjection;
                import org.ozim.db.test.support.storage.SeamTrace;

                public final class RecoveryMain {

                    private static Path directory;
                    private static IntegrityMode mode;
                    private static KeyPair keyPair;
                    private static final Map<String, String> options = new HashMap<>();

                    private RecoveryMain() {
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
                        if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                            keyPair = signingKeyPair();
                        }
                        try (CheckpointControl checkpoints = EngineCheckpointControl.install(1000)) {
                            switch (options.getOrDefault("scenario", "confirm-clean")) {
                                case "confirm-clean" -> confirmClean();
                                case "confirm-repair" -> confirmRepair();
                                case "confirm-empty-segment" -> confirmEmptySegment();
                                case "fatal-classification" -> fatalClassification();
                                case "confirmation-failure" -> confirmationFailure();
                                case "failed-open-cleanup" -> failedOpenCleanup();
                                case "reopen-after-failed-open" -> reopenAfterFailedOpen();
                                case "ambiguous-commit" -> ambiguousCommit();
                                case "definitive-commit" -> definitiveCommit();
                                case "definitive-close-abort" -> definitiveCloseAbort();
                                case "ambiguous-close-abort" -> ambiguousCloseAbort();
                                case "ambiguous-close-abort-force" -> ambiguousCloseAbortForce();
                                case "poison-checkpoint" -> poisonCheckpoint(checkpoints);
                                case "corrupt-chain" -> corruptCommit(false);
                                case "corrupt-signature" -> corruptCommit(true);
                                default -> throw new IllegalArgumentException("Unknown recovery scenario");
                            }
                        } finally {
                            if (EngineSeamInjection.isInstalled()) {
                                EngineSeamInjection.clear();
                            }
                        }
                        print("scenario.ok", "true");
                    }

                    private static void confirmClean() throws Exception {
                        seed(false);
                        SeamTrace trace = EngineSeamInjection.record();
                        try (Database database = open()) {
                            printOperations(trace, "open", 0);
                            print("state", read(database, lastOid()));
                        } finally {
                            EngineSeamInjection.clear();
                        }
                    }

                    private static void confirmRepair() throws Exception {
                        Oid person = seed(true);
                        truncateLastSegment(10);
                        SeamTrace trace = EngineSeamInjection.record();
                        try (Database database = open()) {
                            printOperations(trace, "open", 0);
                            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                                print("nextTransaction", transaction.id().value());
                                transaction.rollback();
                            }
                            print("state", read(database, person));
                        } finally {
                            EngineSeamInjection.clear();
                        }
                    }

                    private static void confirmEmptySegment() throws Exception {
                        seed(false);
                        appendEmptySegment();
                        SeamTrace trace = EngineSeamInjection.record();
                        try (Database database = open()) {
                            printOperations(trace, "open", 0);
                            print("state", read(database, lastOid()));
                        } finally {
                            EngineSeamInjection.clear();
                        }
                    }

                    private static void fatalClassification() throws Exception {
                        seed(false);
                        Path segment = lastSegment();
                        byte[] bytes = Files.readAllBytes(segment);
                        bytes[bytes.length - 1] ^= 1;
                        Files.write(segment, bytes);
                        String before = segmentSnapshot();
                        SeamTrace trace = EngineSeamInjection.record();
                        try {
                            open().close();
                            print("failure.code", "none");
                        } catch (OzimdbException exception) {
                            print("failure.code", exception.code());
                        } finally {
                            EngineSeamInjection.clear();
                        }
                        printOperations(trace, "open", 0);
                        print("failure.unchanged", before.equals(segmentSnapshot()));
                    }

                    private static void confirmationFailure() throws Exception {
                        Oid person = seed(false);
                        FaultRecorder faults = new FaultRecorder();
                        EngineSeamInjection.fault(FaultPlan.at(FaultEvent.BEFORE_FORCE, InjectionMode.BEFORE), faults);
                        try {
                            open().close();
                            print("failure.code", "none");
                        } catch (OzimdbException exception) {
                            print("failure.code", exception.code());
                        } finally {
                            EngineSeamInjection.clear();
                        }
                        print("failure.faults", faults.records().size());
                        print("failure.firstFault", faults.records().isEmpty() ? "none" : faults.records().get(0).event());
                        try (Database database = open()) {
                            print("retry.state", read(database, person));
                        }
                    }

                    private static void failedOpenCleanup() throws Exception {
                        seed(false);
                        FaultRecorder faults = new FaultRecorder();
                        EngineSeamInjection.fault(
                                FaultPlan.at(FaultEvent.BEFORE_FORCE, InjectionMode.BEFORE)
                                        .with(FaultEvent.BEFORE_LOCK_RELEASE, InjectionMode.BEFORE),
                                faults);
                        try {
                            open().close();
                            print("cleanup.code", "none");
                        } catch (OzimdbException exception) {
                            print("cleanup.code", exception.code());
                            print("cleanup.cause", exception.getCause() != null);
                            print("cleanup.suppressed", exception.getSuppressed().length);
                        }
                        print("cleanup.faults", faults.records().size());
                    }

                    private static void reopenAfterFailedOpen() throws Exception {
                        try (Database database = open()) {
                            print("reopen.state", read(database, lastOid()));
                        }
                    }

                    private static void definitiveCommit() throws Exception {
                        SeamTrace trace = EngineSeamInjection.record();
                        Oid person;
                        try (Database database = open()) {
                            person = commitPerson(database, "A", 1);
                            try (Session failing = database.session(); WriteTransaction transaction = failing.write()) {
                                transaction.update(person, new Person("B", 2));
                                trace.failBeforeNext("FORCE", ".log", 1);
                                try {
                                    transaction.commit();
                                    print("commit.code", "none");
                                } catch (OzimdbException exception) {
                                    print("commit.code", exception.code());
                                }
                                print("newSession.code", errorCode(() -> database.session().close()));
                                int beforeClose = trace.size();
                                database.close();
                                printOperationsSince(trace, "failedClose", beforeClose);
                            }
                        } finally {
                            EngineSeamInjection.clear();
                        }
                        try (Database database = open()) {
                            print("reopen.aborts", countFrames(6));
                            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                                print("reopen.nextTransaction", transaction.id().value());
                                transaction.rollback();
                            }
                            print("reopen.state", read(database, person));
                        }
                    }

                    private static void ambiguousCommit() throws Exception {
                        SeamTrace trace = EngineSeamInjection.record();
                        Oid person;
                        try (Database database = open()) {
                            person = commitPerson(database, "A", 1);
                            try (Session session = database.session(); ReadTransaction pinned = session.read()) {
                                try (Session failing = database.session(); WriteTransaction transaction = failing.write()) {
                                    transaction.update(person, new Person("B", 2));
                                    trace.failAfterNext("PUBLISH_COMMIT", ".log", 1);
                                    try {
                                        transaction.commit();
                                        print("commit.code", "none");
                                    } catch (OzimdbException exception) {
                                        print("commit.code", exception.code());
                                    }
                                    print("newSession.code", errorCode(() -> database.session().close()));
                                    print("newSession.cause", causeCode(() -> database.session().close()));
                                    print("existingRead.code", errorCode(session::read));
                                    print("existingWrite.code", errorCode(session::write));
                                    print("pinned.state", describe(pinned.get(person, Person.class)));
                                    int beforeClose = trace.size();
                                    transaction.close();
                                    print("transaction.closeWrites", trace.size() - beforeClose);
                                }
                                print("pinned.state", describe(pinned.get(person, Person.class)));
                                pinned.close();
                                int beforeDatabaseClose = trace.size();
                                database.close();
                                printOperationsSince(trace, "poisonClose", beforeDatabaseClose);
                                print("afterClose.session", errorCode(() -> database.session().close()));
                            }
                        } finally {
                            EngineSeamInjection.clear();
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                                print("reopen.nextTransaction", transaction.id().value());
                                transaction.rollback();
                            }
                            print("reopen.state", read(database, person));
                        }
                    }

                    private static void definitiveCloseAbort() throws Exception {
                        SeamTrace trace = EngineSeamInjection.record();
                        Oid person;
                        try (Database database = open()) {
                            person = commitPerson(database, "A", 1);
                            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                                trace.failBeforeNext("WRITE", ".log", 1);
                                try {
                                    transaction.close();
                                    print("abort.code", "none");
                                } catch (OzimdbException exception) {
                                    print("abort.code", exception.code());
                                }
                                print("afterAbort.session", errorCode(() -> database.session().close()));
                                int beforeClose = trace.size();
                                database.close();
                                printOperationsSince(trace, "failedClose", beforeClose);
                            }
                        } finally {
                            EngineSeamInjection.clear();
                        }
                        try (Database database = open()) {
                            print("reopen.aborts", countFrames(6));
                            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                                print("reopen.nextTransaction", transaction.id().value());
                                transaction.rollback();
                            }
                            print("reopen.state", read(database, person));
                        }
                    }

                    private static void ambiguousCloseAbort() throws Exception {
                        SeamTrace trace = EngineSeamInjection.record();
                        Oid person;
                        try (Database database = open()) {
                            person = commitPerson(database, "A", 1);
                            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                                trace.failAfterNext("WRITE", ".log", 1);
                                try {
                                    transaction.close();
                                    print("abort.code", "none");
                                } catch (OzimdbException exception) {
                                    print("abort.code", exception.code());
                                }
                                int beforeClose = trace.size();
                                database.close();
                                printOperationsSince(trace, "poisonClose", beforeClose);
                            }
                        } finally {
                            EngineSeamInjection.clear();
                        }
                        try (Database database = open()) {
                            print("reopen.aborts", countFrames(6));
                            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                                print("reopen.nextTransaction", transaction.id().value());
                                transaction.rollback();
                            }
                            print("reopen.state", read(database, person));
                        }
                    }

                    private static void ambiguousCloseAbortForce() throws Exception {
                        SeamTrace trace = EngineSeamInjection.record();
                        Oid person;
                        try (Database database = open()) {
                            person = commitPerson(database, "A", 1);
                            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                                trace.failAfterNext("FORCE", ".log", 1);
                                try {
                                    transaction.close();
                                    print("abort.code", "none");
                                } catch (OzimdbException exception) {
                                    print("abort.code", exception.code());
                                }
                                print("afterAbort.session", errorCode(() -> database.session().close()));
                                int beforeClose = trace.size();
                                database.close();
                                printOperationsSince(trace, "poisonClose", beforeClose);
                            }
                        } finally {
                            EngineSeamInjection.clear();
                        }
                        try (Database database = open()) {
                            print("reopen.aborts", countFrames(6));
                            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                                print("reopen.nextTransaction", transaction.id().value());
                                transaction.rollback();
                            }
                            print("reopen.state", read(database, person));
                        }
                    }

                    private static void poisonCheckpoint(CheckpointControl checkpoints) throws Exception {
                        ExecutorService executor = Executors.newSingleThreadExecutor();
                        SeamTrace trace = EngineSeamInjection.record();
                        try (Database database = open()) {
                            Oid person = commitPerson(database, "A", 1);
                            try (Session session = database.session(); ReadTransaction pinned = session.read()) {
                                trace.pauseNext("FORCE", ".checkpoint-0000000000000002.bin.tmp-");
                                Future<?> publication = executor.submit(checkpoints::requestAndAwait);
                                trace.awaitPaused();
                                try (Session writer = database.session(); WriteTransaction transaction = writer.write()) {
                                    transaction.update(person, new Person("B", 2));
                                    trace.failAfterNext("ATOMIC_MOVE", "checkpoint-0000000000000002.bin", 1);
                                    trace.resumePaused();
                                    try {
                                        publication.get();
                                        print("publication.code", "none");
                                    } catch (ExecutionException exception) {
                                        Throwable cause = exception.getCause();
                                        print("publication.code", cause instanceof OzimdbException ozimdb
                                                ? ozimdb.code() : cause.getClass().getSimpleName());
                                    }
                                    print("overlay.state", describe(transaction.get(person, Person.class)));
                                    print("overlay.updateCode", errorCode(() -> transaction.update(person, new Person("C", 3))));
                                    print("overlay.commitCode", errorCode(transaction::commit));
                                    print("overlay.rollbackCode", errorCode(transaction::rollback));
                                    print("newSession.code", errorCode(() -> database.session().close()));
                                    print("newSession.cause", causeCode(() -> database.session().close()));
                                    print("activeClose.code", errorCode(database::close));
                                    int beforeClose = trace.size();
                                    transaction.close();
                                    print("transaction.closeWrites", trace.size() - beforeClose);
                                }
                                print("pinned.state", describe(pinned.get(person, Person.class)));
                                pinned.close();
                                int beforeDatabaseClose = trace.size();
                                database.close();
                                printOperationsSince(trace, "poisonClose", beforeDatabaseClose);
                            }
                        } finally {
                            resumeQuietly(trace);
                            executor.shutdownNow();
                            EngineSeamInjection.clear();
                        }
                        try (Database database = open()) {
                            print("reopen.aborts", countFrames(6));
                            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                                print("reopen.nextTransaction", transaction.id().value());
                                transaction.rollback();
                            }
                            print("reopen.state", read(database, lastOid()));
                        }
                    }

                    private static void corruptCommit(boolean signature) throws Exception {
                        seed(false);
                        Path segment = lastSegment();
                        byte[] bytes = Files.readAllBytes(segment);
                        int offset = lastFrameOffset(bytes);
                        int length = (int) readU32(bytes, offset);
                        int payload = offset + 16;
                        int integrity = payload + 56;
                        int changed;
                        if (signature) {
                            changed = offset + length - 5;
                        } else {
                            changed = integrity + 38;
                        }
                        bytes[changed] ^= 1;
                        CRC32C crc = new CRC32C();
                        crc.update(bytes, offset, length - 4);
                        writeU32(bytes, offset + length - 4, (int) crc.getValue());
                        Files.write(segment, bytes);
                        String before = segmentSnapshot();
                        SeamTrace trace = EngineSeamInjection.record();
                        try {
                            open().close();
                            print("failure.code", "none");
                        } catch (OzimdbException exception) {
                            print("failure.code", exception.code());
                        } finally {
                            EngineSeamInjection.clear();
                        }
                        printOperations(trace, "open", 0);
                        print("failure.unchanged", before.equals(segmentSnapshot()));
                    }

                    private static Oid seed(boolean twoCommits) {
                        try (Database database = open()) {
                            Oid person = commitPerson(database, "A", 1);
                            if (twoCommits) {
                                try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                                    transaction.update(person, new Person("B", 2));
                                    transaction.commit();
                                }
                            }
                            return person;
                        }
                    }

                    private static Oid commitPerson(Database database, String name, int age) {
                        try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                            transaction.schemas().register(personDefinition());
                            Oid person = transaction.persist(new Person(name, age));
                            transaction.commit();
                            return person;
                        }
                    }

                    private static String read(Database database, Oid person) {
                        try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                            transaction.schemas().register(personDefinition());
                            return describe(transaction.get(person, Person.class));
                        }
                    }

                    private static Database open() {
                        DatabaseBuilder builder = Database.builder(directory);
                        if (mode != IntegrityMode.NONE) {
                            IntegrityConfig.Builder integrity = IntegrityConfig.builder().mode(mode);
                            if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                                KeyId keyId = KeyId.of("recovery-key");
                                SigningKey signing = new SigningKey(keyId, keyPair.getPrivate(), keyPair.getPublic());
                                VerificationKey verification = new VerificationKey(keyId, keyPair.getPublic());
                                integrity = integrity.signer(() -> signing).verifier(() -> List.of(verification));
                            }
                            builder = builder.integrity(integrity.build());
                        }
                        return builder.open();
                    }

                    // The signing key is fixed, never generated, so a later open of
                    // the same directory verifies the genesis it signed and the
                    // retained evidence stays byte-for-byte reproducible.
                    private static KeyPair signingKeyPair() throws Exception {
                        byte[] seed = unhex(
                                "9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60");
                        byte[] encoded = new byte[seed.length + 16];
                        System.arraycopy(
                                unhex("302e020100300506032b657004220420"), 0, encoded, 0, 16);
                        System.arraycopy(seed, 0, encoded, 16, seed.length);
                        KeyFactory factory = KeyFactory.getInstance("Ed25519");
                        PrivateKey privateKey = factory.generatePrivate(new PKCS8EncodedKeySpec(encoded));
                        PublicKey publicKey = factory.generatePublic(
                                new java.security.spec.X509EncodedKeySpec(
                                        unhex("302a300506032b6570032100"
                                                + "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a")));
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

                    private static String describe(Person person) {
                        return person.getName() + "|" + person.getAge();
                    }

                    private static String errorCode(Runnable action) {
                        try {
                            action.run();
                            return "none";
                        } catch (OzimdbException exception) {
                            return exception.code().name();
                        }
                    }

                    private static String causeCode(Runnable action) {
                        try {
                            action.run();
                            return "none";
                        } catch (OzimdbException exception) {
                            return exception.getCause() instanceof OzimdbException cause
                                    ? cause.code().name()
                                    : "none";
                        }
                    }

                    private static void resumeQuietly(SeamTrace trace) {
                        try {
                            trace.resumePaused();
                        } catch (IllegalStateException ignored) {
                            // The scenario already resumed the only armed pause.
                        }
                    }

                    private static Path lastSegment() throws Exception {
                        try (Stream<Path> entries = Files.list(directory.resolve("mutations"))) {
                            return entries.filter(path -> path.getFileName().toString().endsWith(".log"))
                                    .sorted().reduce((first, second) -> second).orElseThrow();
                        }
                    }

                    private static void truncateLastSegment(int count) throws Exception {
                        Path segment = lastSegment();
                        byte[] bytes = Files.readAllBytes(segment);
                        Files.write(segment, Arrays.copyOf(bytes, bytes.length - count));
                    }

                    private static void appendEmptySegment() throws Exception {
                        Path first = directory.resolve("mutations").resolve("segment-0000000000000001.log");
                        byte[] header = java.util.Arrays.copyOf(Files.readAllBytes(first), 56);
                        writeU64(header, 36, 2);
                        writeU64(header, 44, 1);
                        CRC32C crc = new CRC32C();
                        crc.update(header, 0, 52);
                        writeU32(header, 52, (int) crc.getValue());
                        Files.write(directory.resolve("mutations").resolve("segment-0000000000000002.log"), header);
                    }

                    private static int lastFrameOffset(byte[] bytes) {
                        int offset = 56;
                        while (true) {
                            int length = (int) readU32(bytes, offset);
                            if (offset + length == bytes.length) {
                                return offset;
                            }
                            offset += length;
                        }
                    }

                    private static long readU32(byte[] bytes, int offset) {
                        return ((long) (bytes[offset] & 0xFF) << 24)
                                | ((long) (bytes[offset + 1] & 0xFF) << 16)
                                | ((long) (bytes[offset + 2] & 0xFF) << 8)
                                | (bytes[offset + 3] & 0xFF);
                    }

                    private static void writeU32(byte[] bytes, int offset, long value) {
                        bytes[offset] = (byte) (value >>> 24);
                        bytes[offset + 1] = (byte) (value >>> 16);
                        bytes[offset + 2] = (byte) (value >>> 8);
                        bytes[offset + 3] = (byte) value;
                    }

                    private static void writeU64(byte[] bytes, int offset, long value) {
                        for (int index = 0; index < 8; index++) {
                            bytes[offset + index] = (byte) (value >>> (56 - index * 8));
                        }
                    }

                    private static int countFrames(int typeId) throws Exception {
                        int count = 0;
                        try (Stream<Path> entries = Files.list(directory.resolve("mutations"))) {
                            for (Path segment : entries.filter(path -> path.getFileName().toString().endsWith(".log")).sorted().toList()) {
                                byte[] bytes = Files.readAllBytes(segment);
                                int offset = 56;
                                while (offset < bytes.length) {
                                    int length = (int) readU32(bytes, offset);
                                    if (((bytes[offset + 4] & 0xFF) << 8 | bytes[offset + 5] & 0xFF) == typeId) {
                                        count++;
                                    }
                                    offset += length;
                                }
                            }
                        }
                        return count;
                    }

                    private static String segmentSnapshot() throws Exception {
                        StringBuilder text = new StringBuilder();
                        try (Stream<Path> entries = Files.list(directory.resolve("mutations"))) {
                            for (Path segment : entries.filter(path -> path.getFileName().toString().endsWith(".log")).sorted().toList()) {
                                text.append(segment.getFileName()).append(':').append(hex(Files.readAllBytes(segment))).append('\\n');
                            }
                        }
                        return text.toString();
                    }

                    private static Oid lastOid() {
                        return options.containsKey("oid") ? Oid.of(Long.parseLong(options.get("oid"))) : Oid.of(1);
                    }

                    private static void printOperations(SeamTrace trace, String prefix, int start) {
                        int count = trace.size() - start;
                        print(prefix + ".op.count", count);
                        for (int index = 0; index < count; index++) {
                            int operation = start + index;
                            print(prefix + ".op." + index + ".kind", trace.kind(operation));
                            Path artifact = Path.of(trace.artifact(operation));
                            String relative = directory.relativize(artifact).toString().replace('\\\\', '/');
                            print(prefix + ".op." + index + ".artifact", relative.isEmpty() ? "." : relative);
                        }
                    }

                    private static void printOperationsSince(SeamTrace trace, String prefix, int start) {
                        printOperations(trace, prefix, start);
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

    static Map<String, String> sources() {
        return Map.of(
                "org/ozimdb/test/recovery/RecoveryMain.java", mainClass(),
                "org/ozimdb/test/recovery/Person.java", personClass());
    }
}
