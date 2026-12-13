package org.ozimdb.storage;

import java.util.Map;

/** Inline sources of the public-API checkpoint fixture. */
final class CheckpointFixtureSources {

    private CheckpointFixtureSources() {
    }

    static String personClass() {
        return """
                package org.ozimdb.test.checkpoint;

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
                package org.ozimdb.test.checkpoint;

                import java.lang.reflect.Field;
                import java.nio.file.Files;
                import java.nio.file.Path;
                import java.security.KeyPair;
                import org.ozimdb.test.key.FixtureSigningKey;
                import java.util.HashMap;
                import java.util.List;
                import java.util.Map;
                import java.util.concurrent.ExecutorService;
                import java.util.concurrent.Executors;
                import java.util.concurrent.Future;
                import java.util.stream.Stream;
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
                import org.ozim.db.test.support.storage.CheckpointControl;
                import org.ozim.db.test.support.storage.EngineCheckpointControl;
                import org.ozim.db.test.support.storage.EngineSeamInjection;
                import org.ozim.db.test.support.storage.SeamTrace;

                public final class CheckpointMain {

                    private static Path directory;
                    private static IntegrityMode mode;
                    private static KeyPair keyPair;
                    private static final Map<String, String> options = new HashMap<>();

                    private CheckpointMain() {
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
                        if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                            keyPair = FixtureSigningKey.pair();
                            print("signed.publicKey", hex(keyPair.getPublic().getEncoded()));
                        }
                        SeamTrace trace = "true".equals(options.get("watch"))
                                ? EngineSeamInjection.record()
                                : null;
                        try (CheckpointControl checkpoints = EngineCheckpointControl.install(
                                Long.parseLong(options.getOrDefault("cadence", "1000")))) {
                            switch (options.getOrDefault("scenario", "capture")) {
                                case "capture" -> captureAndReplay(checkpoints);
                                case "coalesce" -> coalesce(checkpoints, trace);
                                case "order" -> order(checkpoints, trace);
                                case "retry" -> retry(checkpoints, trace);
                                case "conflict" -> conflict(checkpoints);
                                case "double-failure" -> doubleFailure(checkpoints, trace);
                                case "ambiguous" -> ambiguous(checkpoints, trace);
                                case "capture-wait" -> captureWaitsForTerminal(checkpoints);
                                case "automatic-close" -> automaticClose(checkpoints, trace);
                                case "gap" -> generationGap(checkpoints);
                                case "overflow" -> sequenceOverflow(checkpoints);
                                default -> throw new IllegalArgumentException("Unknown checkpoint scenario");
                            }
                        } finally {
                            if (EngineSeamInjection.isInstalled()) {
                                EngineSeamInjection.clear();
                            }
                        }
                        print("scenario.ok", "true");
                    }

                    private static void captureAndReplay(CheckpointControl checkpoints) throws Exception {
                        Oid person;
                        Oid other;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                person = tx.persist(new Person("A0", 0));
                                other = tx.persist(new Person("B0", 0));
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.rollback();
                            }
                            try (Session session = database.session(); ReadTransaction pinned = session.read()) {
                                print("pinned.before", describe(pinned.get(person, Person.class)));
                                checkpoints.requestAndAwait();
                                printArtifacts();
                                try (Session writer = database.session(); WriteTransaction tx = writer.write()) {
                                    tx.update(person, new Person("A1", 1));
                                    tx.commit();
                                }
                                print("pinned.after", describe(pinned.get(person, Person.class)));
                                print("pinned.snapshot", pinned.snapshotTransactionId());
                            }
                            try (Session session = database.session(); ReadTransaction fresh = session.read()) {
                                print("fresh.after", describe(fresh.get(person, Person.class)));
                                print("fresh.snapshot", fresh.snapshotTransactionId());
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("reopen.snapshot", read.snapshotTransactionId());
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                print("reopen.person", describe(tx.get(person, Person.class)));
                                print("reopen.other", describe(tx.get(other, Person.class)));
                                tx.rollback();
                            }
                        }
                    }

                    private static void coalesce(CheckpointControl checkpoints, SeamTrace trace) throws Exception {
                        ExecutorService requester = Executors.newSingleThreadExecutor();
                        try (Database database = open()) {
                            Oid person;
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                person = tx.persist(new Person("A0", 0));
                                tx.commit();
                            }
                            trace.pauseNext("FORCE", ".checkpoint-0000000000000002.bin.tmp-");
                            Future<?> first = requester.submit(checkpoints::request);
                            trace.awaitPaused();
                            for (int generation = 1; generation <= 3; generation++) {
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.update(person, new Person("A" + generation, generation));
                                    tx.commit();
                                }
                            }
                            print("coalesce.committedDuringIo", "A3|3");
                            checkpoints.request();
                            checkpoints.request();
                            trace.resumePaused();
                            first.get();
                            checkpoints.await();
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("coalesce.fresh", describe(read.get(person, Person.class)));
                            }
                            printArtifacts();
                        } finally {
                            requester.shutdownNow();
                        }
                    }

                    private static void order(CheckpointControl checkpoints, SeamTrace trace) throws Exception {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                tx.persist(new Person("A0", 0));
                                tx.commit();
                            }
                            checkpoints.requestAndAwait();
                            printArtifacts();
                            printOperations(trace);
                        }
                    }

                    private static void retry(CheckpointControl checkpoints, SeamTrace trace) throws Exception {
                        try (Database database = open()) {
                            Oid person;
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                person = tx.persist(new Person("A0", 0));
                                tx.commit();
                            }
                            trace.failBeforeNext("ATOMIC_MOVE", "MANIFEST", 1);
                            checkpoints.requestAndAwait();
                            printArtifacts();
                            printOperations(trace);
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.update(person, new Person("A1", 1));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("retry.fresh", describe(read.get(person, Person.class)));
                            }
                        }
                    }

                    private static void conflict(CheckpointControl checkpoints) throws Exception {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                tx.persist(new Person("A0", 0));
                                tx.commit();
                            }
                            Path conflict = directory.resolve("checkpoints")
                                    .resolve("checkpoint-0000000000000002.bin");
                            Files.write(conflict, new byte[] {1, 2, 3, 4});
                            try {
                                checkpoints.requestAndAwait();
                                print("conflict.code", "none");
                            } catch (OzimdbException exception) {
                                print("conflict.code", exception.code());
                            }
                            print("conflict.bytes", hex(Files.readAllBytes(conflict)));
                            print("conflict.manifest", hex(Files.readAllBytes(directory.resolve("MANIFEST"))));
                            try {
                                database.session().close();
                                print("conflict.session", "opened");
                            } catch (OzimdbException exception) {
                                print("conflict.session", exception.code());
                            }
                        }
                    }

                    private static void doubleFailure(CheckpointControl checkpoints, SeamTrace trace) throws Exception {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                tx.persist(new Person("A0", 0));
                                tx.commit();
                            }
                            trace.failBeforeNext("ATOMIC_MOVE", "MANIFEST", 2);
                            try {
                                checkpoints.requestAndAwait();
                                print("doubleFailure.firstCode", "none");
                            } catch (OzimdbException exception) {
                                print("doubleFailure.firstCode", exception.code());
                            }
                            print("doubleFailure.oldManifest", hex(Files.readAllBytes(directory.resolve("MANIFEST"))));
                            try {
                                database.session().close();
                                print("doubleFailure.session", "opened");
                            } catch (OzimdbException exception) {
                                print("doubleFailure.session", exception.code());
                            }
                            checkpoints.requestAndAwait();
                            printArtifacts();
                            printOperations(trace);
                        }
                    }

                    private static void ambiguous(CheckpointControl checkpoints, SeamTrace trace) throws Exception {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                tx.persist(new Person("A0", 0));
                                tx.commit();
                            }
                            trace.failAfterNext("ATOMIC_MOVE", "checkpoint-0000000000000002.bin", 1);
                            try {
                                checkpoints.requestAndAwait();
                                print("ambiguous.code", "none");
                            } catch (OzimdbException exception) {
                                print("ambiguous.code", exception.code());
                            }
                            try {
                                database.session().close();
                                print("ambiguous.session", "opened");
                            } catch (OzimdbException exception) {
                                print("ambiguous.session", exception.code());
                            }
                            printArtifacts();
                            printOperations(trace);
                        }
                    }

                    private static void captureWaitsForTerminal(CheckpointControl checkpoints) throws Exception {
                        ExecutorService requester = Executors.newSingleThreadExecutor();
                        try (Database database = open()) {
                            Oid person;
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                person = tx.persist(new Person("A0", 0));
                                tx.commit();
                            }
                            Session session = database.session();
                            WriteTransaction active = session.write();
                            active.update(person, new Person("staged", 99));
                            Future<?> requested = requester.submit(checkpoints::requestAndAwait);
                            Thread.sleep(100);
                            print("captureWait.beforeTerminal", Files.exists(directory.resolve("checkpoints")
                                    .resolve("checkpoint-0000000000000002.bin")));
                            active.rollback();
                            active.close();
                            session.close();
                            requested.get();
                            try (Session reader = database.session(); ReadTransaction read = reader.read()) {
                                print("captureWait.fresh", describe(read.get(person, Person.class)));
                            }
                            printArtifacts();
                        } finally {
                            requester.shutdownNow();
                        }
                    }

                    private static void automaticClose(CheckpointControl checkpoints, SeamTrace trace) throws Exception {
                        Database database = open();
                        ExecutorService closer = Executors.newSingleThreadExecutor();
                        try {
                            Oid person;
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                person = tx.persist(new Person("A0", 0));
                                tx.commit();
                            }
                            trace.pauseNext("FORCE", ".checkpoint-0000000000000002.bin.tmp-");
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.update(person, new Person("A1", 1));
                                tx.commit();
                            }
                            trace.awaitPaused();
                            Future<?> closed = closer.submit(database::close);
                            Thread.sleep(100);
                            print("automaticClose.doneBeforeRelease", closed.isDone());
                            trace.resumePaused();
                            closed.get();
                            print("automaticClose.joined", "true");
                            printArtifacts();
                        } finally {
                            closer.shutdownNow();
                            database.close();
                        }
                    }

                    private static void generationGap(CheckpointControl checkpoints) throws Exception {
                        try (Database database = open();
                                Session session = database.session(); WriteTransaction tx = session.write()) {
                            tx.schemas().register(personDefinition());
                            tx.persist(new Person("A0", 0));
                            tx.commit();
                        }
                        Files.write(directory.resolve("checkpoints")
                                .resolve("checkpoint-0000000000000007.bin"), new byte[] {7});
                        try (Database database = open()) {
                            checkpoints.requestAndAwait();
                            printArtifacts();
                        }
                    }

                    private static void sequenceOverflow(CheckpointControl checkpoints) throws Exception {
                        try (Database database = open();
                                Session session = database.session(); WriteTransaction tx = session.write()) {
                            tx.schemas().register(personDefinition());
                            tx.persist(new Person("A0", 0));
                            tx.commit();
                        }
                        Files.write(directory.resolve("checkpoints")
                                .resolve("checkpoint-9999999999999999.bin"), new byte[] {9});
                        try (Database database = open()) {
                            try {
                                checkpoints.requestAndAwait();
                                print("overflow.code", "none");
                            } catch (OzimdbException exception) {
                                print("overflow.code", exception.code());
                            }
                            try {
                                database.session().close();
                                print("overflow.session", "opened");
                            } catch (OzimdbException exception) {
                                print("overflow.session", exception.code());
                            }
                            printArtifacts();
                        }
                    }

                    private static Database open() {
                        DatabaseBuilder builder = Database.builder(directory);
                        if (mode != IntegrityMode.NONE) {
                            IntegrityConfig.Builder integrity = IntegrityConfig.builder().mode(mode);
                            if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                                KeyId keyId = KeyId.of("fixture-key");
                                SigningKey signing = new SigningKey(
                                        keyId, keyPair.getPrivate(), keyPair.getPublic());
                                VerificationKey verification = new VerificationKey(keyId, keyPair.getPublic());
                                integrity = integrity.signer(() -> signing).verifier(() -> List.of(verification));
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

                    private static String describe(Person person) {
                        return person.getName() + "|" + person.getAge();
                    }

                    private static void printArtifacts() throws Exception {
                        print("manifest.hex", hex(Files.readAllBytes(directory.resolve("MANIFEST"))));
                        Path checkpoints = directory.resolve("checkpoints");
                        try (Stream<Path> entries = Files.list(checkpoints)) {
                            var generations = entries
                                    .filter(entry -> entry.getFileName().toString().startsWith("checkpoint-"))
                                    .sorted()
                                    .toList();
                            print("checkpoint.count", generations.size());
                            for (Path generation : generations) {
                                String name = generation.getFileName().toString();
                                String sequence = name.substring(11, name.length() - 4);
                                print("checkpoint." + Long.parseLong(sequence) + ".hex",
                                        hex(Files.readAllBytes(generation)));
                            }
                        }
                        try (Stream<Path> entries = Files.list(directory)) {
                            var temporaries = entries
                                    .filter(entry -> entry.getFileName().toString().startsWith(".MANIFEST.tmp-"))
                                    .sorted()
                                    .toList();
                            print("manifest.temporary.count", temporaries.size());
                            for (int index = 0; index < temporaries.size(); index++) {
                                print("manifest.temporary." + index + ".hex",
                                        hex(Files.readAllBytes(temporaries.get(index))));
                            }
                        }
                    }

                    private static void printOperations(SeamTrace trace) {
                        print("op.count", trace.size());
                        for (int index = 0; index < trace.size(); index++) {
                            print("op." + index + ".kind", trace.kind(index));
                            Path artifact = Path.of(trace.artifact(index));
                            String relative = directory.relativize(artifact).toString().replace('\\\\', '/');
                            print("op." + index + ".artifact", relative.isEmpty() ? "." : relative);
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

    static Map<String, String> sources() {
        return Map.of(
                SigningKeySource.FILE, SigningKeySource.content(),
                "org/ozimdb/test/checkpoint/CheckpointMain.java", mainClass(),
                "org/ozimdb/test/checkpoint/Person.java", personClass());
    }
}
