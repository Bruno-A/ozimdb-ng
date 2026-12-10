package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the Durable Core crash-matrix fixture.
 *
 * <p>The fixture is a plain class-path consumer of the public API. It runs one
 * crash-matrix case per child JVM, installs the deterministic fault driver on
 * the real engine, and prints the evidence record of the crash matrix: the
 * durable-operation ordering, the visible and durable images of every injected
 * boundary, the caller outcome, the poison state, the recovered committed
 * prefix, the allocator high-waters, and the artifact inventory.</p>
 */
final class CrashMatrixFixtureSources {

    private CrashMatrixFixtureSources() {
    }

    static String personClass() {
        return """
                package org.ozimdb.test.crash;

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
                package org.ozimdb.test.crash;

                import java.io.IOException;
                import java.io.UncheckedIOException;
                import java.lang.reflect.Field;
                import java.nio.file.Files;
                import java.nio.file.Path;
                import java.security.KeyFactory;
                import java.security.KeyPair;
                import java.security.KeyPairGenerator;
                import java.security.PrivateKey;
                import java.security.PublicKey;
                import java.security.spec.PKCS8EncodedKeySpec;
                import java.security.spec.X509EncodedKeySpec;
                import java.util.ArrayList;
                import java.util.Base64;
                import java.util.List;
                import java.util.stream.Collectors;
                import java.util.stream.Stream;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.ReadTransaction;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.exception.ErrorCode;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.integrity.IntegrityConfig;
                import org.ozim.db.api.integrity.IntegrityMode;
                import org.ozim.db.api.integrity.KeyId;
                import org.ozim.db.api.integrity.SigningKey;
                import org.ozim.db.api.integrity.VerificationKey;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.test.support.fault.FaultEvent;
                import org.ozim.db.test.support.fault.FaultPlan;
                import org.ozim.db.test.support.fault.FaultRecord;
                import org.ozim.db.test.support.fault.FaultRecorder;
                import org.ozim.db.test.support.fault.InjectionMode;
                import org.ozim.db.test.support.storage.CheckpointControl;
                import org.ozim.db.test.support.storage.EngineCheckpointControl;
                import org.ozim.db.test.support.storage.EngineSeamInjection;
                import org.ozim.db.test.support.storage.SeamTrace;

                public final class CrashMain {

                    private static final String SEGMENT_ONE = "segment-0000000000000001.log";
                    private static final String CHECKPOINT_TWO = "checkpoint-0000000000000002.bin";
                    private static final String MANIFEST = "MANIFEST";
                    private static final String LOCK = "LOCK";
                    private static final KeyId KEY_ID = KeyId.of("crash-matrix-key");

                    private static Path workspace;
                    private static Path directory;
                    private static IntegrityMode mode;
                    private static String caseId;
                    private static KeyPair keyPair;
                    private static CheckpointControl checkpoints;
                    private static boolean observe = true;

                    private CrashMain() {
                    }

                    public static void main(String[] args) throws Exception {
                        workspace = Path.of(args[0]);
                        mode = IntegrityMode.valueOf(args[1]);
                        caseId = args[2];
                        String phase = args.length > 3 ? args[3] : "run";
                        directory = workspace.resolve("db");
                        Files.createDirectories(directory);
                        if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                            keyPair = loadOrCreateKeyPair(workspace.resolve("signing.key"));
                        }
                        checkpoints = EngineCheckpointControl.install(1000);
                        try {
                            if ("reopen".equals(phase)) {
                                observeRecovery();
                            } else {
                                execute();
                            }
                            print("scenario.ok", "true");
                        } catch (Throwable failure) {
                            print("scenario.ok", "false");
                            print("case.error", failure.toString());
                            throw failure;
                        } finally {
                            checkpoints.close();
                        }
                    }

                    private static void execute() throws Exception {
                        switch (caseId) {
                            case "tx-begin-force-before" -> txBeginForceBefore();
                            case "tx-begin-partial" -> txBeginPartial();
                            case "tx-mutation-partial" -> txMutationPartial();
                            case "tx-precommit-force-before" -> txPrecommitForceBefore();
                            case "tx-commit-partial" -> txCommitPartial();
                            case "tx-commit-force-after" -> txCommitForceAfter();
                            case "tx-publication-after" -> txPublicationAfter();
                            case "tx-rollback" -> txRollback();
                            case "tx-empty" -> txEmpty();
                            case "cp-checkpoint-write-partial" -> cpCheckpointWritePartial();
                            case "cp-manifest-move-after" -> cpManifestMoveAfter();
                            case "cp-pinned-reader" -> cpPinnedReader();
                            case "ls-active-transaction" -> lsActiveTransaction();
                            case "ls-lock-retained" -> lsLockRetained();
                            case "ls-unlock-failure" -> lsUnlockFailure();
                            case "rc-confirmation-failure" -> rcConfirmationFailure();
                            case "tl-repeated-repair" -> tlRepeatedRepair();
                            default -> throw new IllegalArgumentException("Unknown crash-matrix case " + caseId);
                        }
                    }

                    private static void txBeginForceBefore() {
                        run(FaultPlan.at(FaultEvent.BEFORE_FORCE, InjectionMode.BEFORE)
                                .onArtifact(FaultEvent.BEFORE_FORCE, SEGMENT_ONE, 1));
                    }

                    private static void txBeginPartial() {
                        run(FaultPlan.at(FaultEvent.AFTER_PARTIAL_WRITE, InjectionMode.PARTIAL)
                                .onArtifact(FaultEvent.AFTER_PARTIAL_WRITE, SEGMENT_ONE, 1)
                                .withPartialLengthMinusOne());
                    }

                    private static void txMutationPartial() {
                        run(FaultPlan.at(FaultEvent.AFTER_PARTIAL_WRITE, InjectionMode.PARTIAL)
                                .onArtifact(FaultEvent.AFTER_PARTIAL_WRITE, SEGMENT_ONE, 3)
                                .withPartialLengthMinusOne());
                    }

                    private static void txPrecommitForceBefore() {
                        run(FaultPlan.at(FaultEvent.BEFORE_FORCE, InjectionMode.BEFORE)
                                .onArtifact(FaultEvent.BEFORE_FORCE, SEGMENT_ONE, 2));
                    }

                    private static void txCommitPartial() {
                        run(FaultPlan.at(FaultEvent.AFTER_PARTIAL_WRITE, InjectionMode.PARTIAL)
                                .onArtifact(FaultEvent.AFTER_PARTIAL_WRITE, SEGMENT_ONE, 4)
                                .withPartialLengthMinusOne());
                    }

                    private static void txCommitForceAfter() {
                        run(FaultPlan.at(FaultEvent.AFTER_FORCE, InjectionMode.AFTER)
                                .onArtifact(FaultEvent.AFTER_FORCE, SEGMENT_ONE, 3));
                    }

                    private static void txPublicationAfter() {
                        run(FaultPlan.at(FaultEvent.AFTER_COMMIT_PUBLICATION, InjectionMode.AFTER));
                    }

                    private static void txRollback() {
                        run(FaultPlan.none());
                    }

                    private static void txEmpty() {
                        run(FaultPlan.none());
                    }

                    private static void cpCheckpointWritePartial() {
                        run(FaultPlan.at(FaultEvent.AFTER_PARTIAL_WRITE, InjectionMode.PARTIAL)
                                .onArtifact(FaultEvent.AFTER_PARTIAL_WRITE, CHECKPOINT_TWO)
                                .withPartialLengthMinusOne());
                    }

                    private static void cpManifestMoveAfter() {
                        run(FaultPlan.at(FaultEvent.AFTER_ATOMIC_MOVE, InjectionMode.AFTER)
                                .onArtifact(FaultEvent.AFTER_ATOMIC_MOVE, MANIFEST, 1));
                    }

                    private static void cpPinnedReader() {
                        run(FaultPlan.at(FaultEvent.AFTER_PARTIAL_WRITE, InjectionMode.PARTIAL)
                                .onArtifact(FaultEvent.AFTER_PARTIAL_WRITE, CHECKPOINT_TWO)
                                .withPartialLengthMinusOne());
                    }

                    private static void lsActiveTransaction() {
                        run(FaultPlan.none());
                    }

                    private static void lsLockRetained() {
                        run(FaultPlan.none());
                    }

                    private static void lsUnlockFailure() {
                        observe = false;
                        run(FaultPlan.at(FaultEvent.BEFORE_LOCK_RELEASE, InjectionMode.BEFORE)
                                .onArtifact(FaultEvent.BEFORE_LOCK_RELEASE, LOCK));
                    }

                    private static void rcConfirmationFailure() {
                        try (Database database = open()) {
                            Session session = database.session();
                            WriteTransaction transaction = session.write();
                            transaction.schemas().register(personDefinition());
                            Oid oid = transaction.persist(new Person("Ada", 41));
                            rememberOid(oid);
                            transaction.commit();
                            session.close();
                        }
                        FaultRecorder faults = new FaultRecorder();
                        SeamTrace trace = EngineSeamInjection.fault(
                                FaultPlan.at(FaultEvent.BEFORE_FORCE, InjectionMode.BEFORE)
                                        .onArtifact(FaultEvent.BEFORE_FORCE, SEGMENT_ONE),
                                faults);
                        try {
                            open().close();
                            print("case.outcome", "success");
                        } catch (OzimdbException failure) {
                            print("case.outcome", "failure");
                            print("case.code", failure.code().name());
                        } finally {
                            EngineSeamInjection.clear();
                        }
                        report(faults, trace);
                    }

                    private static void tlRepeatedRepair() {
                        FaultRecorder first = new FaultRecorder();
                        SeamTrace firstTrace = EngineSeamInjection.fault(
                                FaultPlan.at(FaultEvent.AFTER_PARTIAL_WRITE, InjectionMode.PARTIAL)
                                        .onArtifact(FaultEvent.AFTER_PARTIAL_WRITE, SEGMENT_ONE, 3)
                                        .withPartialLengthMinusOne(),
                                first);
                        try {
                            commitPerson();
                        } finally {
                            EngineSeamInjection.clear();
                        }
                        printFaults(first);
                        print("case.operations", operations(firstTrace));

                        FaultRecorder second = new FaultRecorder();
                        SeamTrace secondTrace = EngineSeamInjection.fault(
                                FaultPlan.at(FaultEvent.BEFORE_TRUNCATE, InjectionMode.BEFORE)
                                        .onArtifact(FaultEvent.BEFORE_TRUNCATE, SEGMENT_ONE),
                                second);
                        try {
                            open().close();
                            print("case.repair.outcome", "success");
                        } catch (OzimdbException failure) {
                            print("case.repair.outcome", "failure");
                            print("case.repair.code", failure.code().name());
                        } finally {
                            EngineSeamInjection.clear();
                        }
                        printFaults(second);
                        print("case.operations", operations(secondTrace));

                        try (Database database = open()) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("case.recovered.snapshot", read.snapshotTransactionId().value());
                            }
                            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                                print("case.recovered.nextTransaction", transaction.id().value());
                                transaction.schemas().register(personDefinition());
                                print("case.recovered.nextOid", transaction.persist(new Person("Probe", 1)).value());
                                transaction.rollback();
                            }
                        } catch (OzimdbException failure) {
                            print("case.recovered.error", failure.code().name());
                        }
                        printSegments();
                        print("case.artifacts", artifacts());
                        print("case.lockRetained", Files.exists(directory.resolve(LOCK)));
                    }

                    private static void run(FaultPlan plan) {
                        FaultRecorder faults = new FaultRecorder();
                        SeamTrace trace = EngineSeamInjection.fault(plan, faults);
                        try {
                            switch (caseId) {
                                case "tx-rollback" -> rollbackPerson();
                                case "tx-empty" -> emptyTransaction();
                                case "cp-checkpoint-write-partial" -> checkpointPublication();
                                case "cp-manifest-move-after" -> checkpointPublication();
                                case "cp-pinned-reader" -> checkpointPublicationWithPinnedReader();
                                case "ls-active-transaction" -> closeWithActiveTransaction();
                                case "ls-lock-retained" -> closeAndRelease();
                                case "ls-unlock-failure" -> closeAndRelease();
                                default -> commitPerson();
                            }
                        } finally {
                            EngineSeamInjection.clear();
                        }
                        report(faults, trace);
                    }

                    private static void commitPerson() {
                        Database database = null;
                        try {
                            database = open();
                            Session session = database.session();
                            WriteTransaction transaction = session.write();
                            try {
                                transaction.schemas().register(personDefinition());
                                Oid oid = transaction.persist(new Person("Ada", 41));
                                rememberOid(oid);
                                transaction.commit();
                                print("case.outcome", "success");
                            } catch (OzimdbException failure) {
                                print("case.outcome", "failure");
                                print("case.code", failure.code().name());
                            }
                        } catch (OzimdbException failure) {
                            print("case.outcome", "failure");
                            print("case.code", failure.code().name());
                        } finally {
                            printPoison(database);
                            close(database);
                        }
                    }

                    private static void rollbackPerson() {
                        Database database = null;
                        try {
                            database = open();
                            Session session = database.session();
                            WriteTransaction transaction = session.write();
                            try {
                                transaction.schemas().register(personDefinition());
                                Oid oid = transaction.persist(new Person("Ghost", 7));
                                rememberOid(oid);
                                transaction.rollback();
                                print("case.outcome", "success");
                            } catch (OzimdbException failure) {
                                print("case.outcome", "failure");
                                print("case.code", failure.code().name());
                            }
                        } catch (OzimdbException failure) {
                            print("case.outcome", "failure");
                            print("case.code", failure.code().name());
                        } finally {
                            printPoison(database);
                            close(database);
                        }
                    }

                    private static void emptyTransaction() {
                        Database database = null;
                        try {
                            database = open();
                            Session session = database.session();
                            WriteTransaction transaction = session.write();
                            try {
                                transaction.commit();
                                print("case.outcome", "success");
                            } catch (OzimdbException failure) {
                                print("case.outcome", "failure");
                                print("case.code", failure.code().name());
                            }
                        } catch (OzimdbException failure) {
                            print("case.outcome", "failure");
                            print("case.code", failure.code().name());
                        } finally {
                            printPoison(database);
                            close(database);
                        }
                    }

                    private static void checkpointPublication() {
                        Database database = null;
                        try {
                            database = open();
                            Session session = database.session();
                            WriteTransaction transaction = session.write();
                            transaction.schemas().register(personDefinition());
                            Oid oid = transaction.persist(new Person("Ada", 41));
                            rememberOid(oid);
                            transaction.commit();
                            checkpoints.requestAndAwait();
                            print("case.outcome", "success");
                        } catch (OzimdbException failure) {
                            print("case.outcome", "failure");
                            print("case.code", failure.code().name());
                        } finally {
                            close(database);
                        }
                    }

                    private static void checkpointPublicationWithPinnedReader() {
                        Database database = null;
                        try {
                            database = open();
                            Session writer = database.session();
                            WriteTransaction transaction = writer.write();
                            transaction.schemas().register(personDefinition());
                            Oid oid = transaction.persist(new Person("Ada", 41));
                            rememberOid(oid);
                            transaction.commit();
                            Session readerSession = database.session();
                            ReadTransaction read = readerSession.read();
                            print("case.pinned.snapshot", read.snapshotTransactionId().value());
                            try {
                                checkpoints.requestAndAwait();
                                print("case.outcome", "success");
                            } catch (OzimdbException failure) {
                                print("case.outcome", "failure");
                                print("case.code", failure.code().name());
                            }
                            try {
                                Person person = read.get(oid, Person.class);
                                print("case.pinned.read", person.getName());
                            } catch (OzimdbException failure) {
                                print("case.pinned.read", "failed:" + failure.code().name());
                            }
                            printPoison(database);
                            read.close();
                            readerSession.close();
                        } catch (OzimdbException failure) {
                            print("case.outcome", "failure");
                            print("case.code", failure.code().name());
                        } finally {
                            close(database);
                        }
                    }

                    private static void closeWithActiveTransaction() {
                        Database database = null;
                        try {
                            database = open();
                            Session session = database.session();
                            WriteTransaction transaction = session.write();
                            transaction.schemas().register(personDefinition());
                            Oid oid = transaction.persist(new Person("Ada", 41));
                            rememberOid(oid);
                            try {
                                database.close();
                                print("case.outcome", "success");
                            } catch (OzimdbException failure) {
                                print("case.outcome", "failure");
                                print("case.code", failure.code().name());
                            }
                            transaction.rollback();
                            session.close();
                        } catch (OzimdbException failure) {
                            print("case.outcome", "failure");
                            print("case.code", failure.code().name());
                        } finally {
                            close(database);
                        }
                    }

                    private static void closeAndRelease() {
                        Database database = null;
                        try {
                            database = open();
                            Session session = database.session();
                            WriteTransaction transaction = session.write();
                            transaction.schemas().register(personDefinition());
                            Oid oid = transaction.persist(new Person("Ada", 41));
                            rememberOid(oid);
                            transaction.commit();
                            database.close();
                            print("case.outcome", "success");
                        } catch (OzimdbException failure) {
                            print("case.outcome", "failure");
                            print("case.code", failure.code().name());
                        } finally {
                            close(database);
                        }
                    }

                    private static void close(Database database) {
                        if (database == null) {
                            return;
                        }
                        try {
                            database.close();
                            print("case.close", "ok");
                        } catch (RuntimeException failure) {
                            print("case.close", "failed");
                            print("case.close.code",
                                    failure instanceof OzimdbException code ? code.code().name() : "UNKNOWN");
                        }
                    }

                    private static void printPoison(Database database) {
                        if (database == null) {
                            return;
                        }
                        try {
                            Session session = database.session();
                            session.close();
                            print("case.poison", "none");
                        } catch (OzimdbException failure) {
                            if (failure.code() == ErrorCode.TRANSACTION_POISONED) {
                                print("case.poison", "poisoned");
                            } else if (failure.code() == ErrorCode.DATABASE_CLOSED) {
                                print("case.poison", "closed");
                            } else {
                                print("case.poison", failure.code().name());
                            }
                        }
                    }

                    private static void report(FaultRecorder faults, SeamTrace trace) {
                        printFaults(faults);
                        print("case.operations", trace.isAttached() ? operations(trace) : "none");
                        printSegments();
                        print("case.artifacts", artifacts());
                        print("case.lockRetained", Files.exists(directory.resolve(LOCK)));
                        if (observe) {
                            observeRecovery();
                        }
                    }

                    private static void printFaults(FaultRecorder faults) {
                        List<FaultRecord> records = faults.records();
                        print("case.boundaries", records.size());
                        List<FaultRecord> injected = new ArrayList<>();
                        for (FaultRecord record : records) {
                            if (record.mode() != null) {
                                injected.add(record);
                            }
                        }
                        print("case.faults", injected.size());
                        for (int index = 0; index < injected.size(); index++) {
                            FaultRecord record = injected.get(index);
                            print("case.fault." + index + ".event", record.event().name());
                            print("case.fault." + index + ".mode", record.mode().name());
                            print("case.fault." + index + ".visible", record.visibleState().name());
                            print("case.fault." + index + ".durable", record.durableStates().stream()
                                    .map(Enum::name).collect(Collectors.joining(",")));
                            print("case.fault." + index + ".artifact", record.point().artifact() == null
                                    ? "none"
                                    : stable(record.point().artifact().getFileName().toString()));
                        }
                    }

                    private static void printSegments() {
                        Path mutations = directory.resolve("mutations");
                        if (!Files.isDirectory(mutations)) {
                            print("case.segments", 0);
                            return;
                        }
                        List<Path> files;
                        try (Stream<Path> entries = Files.list(mutations)) {
                            files = entries.filter(path -> path.getFileName().toString().startsWith("segment-"))
                                    .sorted()
                                    .toList();
                        } catch (IOException exception) {
                            throw new UncheckedIOException(exception);
                        }
                        print("case.segments", files.size());
                        for (int index = 0; index < files.size(); index++) {
                            try {
                                print("case.segment." + index + ".name", files.get(index).getFileName().toString());
                                print("case.segment." + index + ".hex", hex(Files.readAllBytes(files.get(index))));
                            } catch (IOException exception) {
                                throw new UncheckedIOException(exception);
                            }
                        }
                    }

                    private static String hex(byte[] bytes) {
                        StringBuilder text = new StringBuilder(bytes.length * 2);
                        for (byte value : bytes) {
                            text.append(Character.forDigit((value >>> 4) & 0xF, 16));
                            text.append(Character.forDigit(value & 0xF, 16));
                        }
                        return text.toString();
                    }

                    private static String operations(SeamTrace trace) {
                        List<String> entries = new ArrayList<>();
                        for (int index = 0; index < trace.size(); index++) {
                            entries.add(trace.kind(index) + ":" + stable(trace.artifactName(index)));
                        }
                        return String.join(",", entries);
                    }

                    /**
                     * Replaces the random nonces of the publication artifacts, so
                     * the retained evidence stays byte-for-byte reproducible.
                     */
                    private static String stable(String name) {
                        return name.replaceAll("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", "nonce");
                    }

                    private static void observeRecovery() {
                        try (Database database = open()) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("case.recovered.snapshot", read.snapshotTransactionId().value());
                                print("case.recovered.classes", read.schemas().classes().size());
                            }
                            Oid expected = rememberedOid();
                            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                                transaction.schemas().register(personDefinition());
                                print("case.recovered.nextTransaction", transaction.id().value());
                                if (expected == null) {
                                    print("case.recovered.object", "unknown");
                                } else {
                                    try {
                                        transaction.get(expected, Person.class);
                                        print("case.recovered.object", "visible");
                                    } catch (OzimdbException failure) {
                                        print("case.recovered.object", "absent");
                                    }
                                }
                                print("case.recovered.nextOid", transaction.persist(new Person("Probe", 1)).value());
                                transaction.rollback();
                            }
                        } catch (OzimdbException failure) {
                            print("case.recovered.error", failure.code().name());
                        }
                        print("case.recovered.lock", Files.exists(directory.resolve(LOCK)));
                    }

                    private static String artifacts() {
                        List<String> names = new ArrayList<>();
                        try (Stream<Path> entries = Files.walk(directory)) {
                            for (Path path : entries.filter(Files::isRegularFile).sorted().toList()) {
                                names.add(stable(directory.relativize(path).toString().replace('\\\\', '/')));
                            }
                        } catch (IOException exception) {
                            throw new UncheckedIOException(exception);
                        }
                        return String.join(",", names);
                    }

                    private static void rememberOid(Oid oid) {
                        try {
                            Files.writeString(workspace.resolve("expected-oid.txt"), Long.toString(oid.value()));
                        } catch (IOException exception) {
                            throw new UncheckedIOException(exception);
                        }
                    }

                    private static Oid rememberedOid() {
                        Path file = workspace.resolve("expected-oid.txt");
                        if (!Files.exists(file)) {
                            return null;
                        }
                        try {
                            return Oid.of(Long.parseLong(Files.readString(file).trim()));
                        } catch (IOException | NumberFormatException exception) {
                            return null;
                        }
                    }

                    private static Database open() {
                        DatabaseBuilder builder = Database.builder(directory);
                        if (mode == IntegrityMode.NONE) {
                            return builder.open();
                        }
                        IntegrityConfig.Builder integrity = IntegrityConfig.builder().mode(mode);
                        if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                            SigningKey signing = new SigningKey(KEY_ID, keyPair.getPrivate(), keyPair.getPublic());
                            VerificationKey verification = new VerificationKey(KEY_ID, keyPair.getPublic());
                            integrity = integrity.signer(() -> signing).verifier(() -> List.of(verification));
                        }
                        return builder.integrity(integrity.build()).open();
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

                    private static KeyPair loadOrCreateKeyPair(Path file) throws Exception {
                        Path publicFile = file.resolveSibling("signing.pub");
                        if (Files.exists(file) && Files.exists(publicFile)) {
                            KeyFactory factory = KeyFactory.getInstance("Ed25519");
                            PrivateKey privateKey = factory.generatePrivate(new PKCS8EncodedKeySpec(
                                    Base64.getDecoder().decode(Files.readString(file).trim())));
                            PublicKey publicKey = factory.generatePublic(new X509EncodedKeySpec(
                                    Base64.getDecoder().decode(Files.readString(publicFile).trim())));
                            return new KeyPair(publicKey, privateKey);
                        }
                        KeyPairGenerator generator = KeyPairGenerator.getInstance("Ed25519");
                        KeyPair pair = generator.generateKeyPair();
                        Files.writeString(file, Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()));
                        Files.writeString(publicFile, Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()));
                        return pair;
                    }

                    private static void print(String key, Object value) {
                        System.out.println(key + "=" + value);
                    }
                }
                """;
    }

    static Map<String, String> sources() {
        return Map.of(
                "org/ozimdb/test/crash/Person.java", personClass(),
                "org/ozimdb/test/crash/CrashMain.java", mainClass());
    }
}
