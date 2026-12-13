package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the real-engine SWMR fixture.
 *
 * <p>The fixture is a plain class-path consumer of the public API. It pins read
 * snapshots, stages private write overlays, drives concurrent readers and
 * serialized writers, and probes thread confinement from foreign threads.</p>
 */
final class SwmrFixtureSources {

    private SwmrFixtureSources() {
    }

    static String personClass() {
        return """
                package org.ozimdb.test.swmr;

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

    static String addressClass() {
        return """
                package org.ozimdb.test.swmr;

                public final class Address {

                    private String city;

                    public Address() {
                    }

                    public Address(String city) {
                        this.city = city;
                    }

                    public String getCity() {
                        return city;
                    }

                    public void setCity(String city) {
                        this.city = city;
                    }
                }
                """;
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.swmr;

                import java.lang.reflect.Field;
                import java.nio.file.Path;
                import java.security.KeyPair;
                import org.ozimdb.test.key.FixtureSigningKey;
                import java.time.Duration;
                import java.util.ArrayList;
                import java.util.HashMap;
                import java.util.List;
                import java.util.Map;
                import java.util.concurrent.Callable;
                import java.util.concurrent.CountDownLatch;
                import java.util.concurrent.ExecutorService;
                import java.util.concurrent.Executors;
                import java.util.concurrent.Future;
                import java.util.concurrent.TimeUnit;
                import java.util.concurrent.atomic.AtomicBoolean;
                import java.util.concurrent.atomic.AtomicInteger;
                import java.util.concurrent.atomic.AtomicLong;
                import java.util.concurrent.atomic.AtomicReference;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.ReadTransaction;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.index.IndexRegistry;
                import org.ozim.db.api.integrity.IntegrityConfig;
                import org.ozim.db.api.integrity.IntegrityMode;
                import org.ozim.db.api.integrity.KeyId;
                import org.ozim.db.api.integrity.SigningKey;
                import org.ozim.db.api.integrity.VerificationKey;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.api.schema.SchemaRegistry;

                public final class SwmrMain {

                    private static final long COMMIT_TIMEOUT_SECONDS = 60;

                    private static Path directory;
                    private static final Map<String, String> options = new HashMap<>();
                    private static IntegrityMode mode = IntegrityMode.NONE;
                    private static KeyPair keyPair;

                    private SwmrMain() {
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
                        }
                        String scenario = options.getOrDefault("scenario", "snapshot");
                        try {
                            switch (scenario) {
                                case "snapshot" -> snapshot();
                                case "overlay" -> overlay();
                                case "readers" -> readers();
                                case "writers" -> writers();
                                case "confinement" -> confinement();
                                default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
                            }
                            print("scenario.ok", "true");
                        } catch (RuntimeException failure) {
                            print("scenario.ok", "false");
                            print("scenario.failure", failure);
                            throw failure;
                        }
                    }

                    private static void snapshot() {
                        Oid[] left = new Oid[1];
                        Oid[] right = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                left[0] = tx.persist(new Person("A0", 0));
                                right[0] = tx.persist(new Person("B0", 0));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction reader = session.read()) {
                                String pinned = reader.snapshotTransactionId().toString();
                                print("snapshot.pinned", pinned);
                                print("snapshot.a.before", describe(reader.get(left[0], Person.class)));
                                print("snapshot.b.before", describe(reader.get(right[0], Person.class)));
                                for (int generation = 1; generation <= 3; generation++) {
                                    try (Session writer = database.session(); WriteTransaction tx = writer.write()) {
                                        tx.schemas().register(personDefinition());
                                        tx.update(left[0], new Person("A" + generation, generation));
                                        tx.update(right[0], new Person("B" + generation, generation));
                                        tx.commit();
                                    }
                                    print("snapshot.mid" + generation + ".pinned",
                                            reader.snapshotTransactionId());
                                    print("snapshot.mid" + generation + ".a",
                                            describe(reader.get(left[0], Person.class)));
                                    print("snapshot.mid" + generation + ".b",
                                            describe(reader.get(right[0], Person.class)));
                                    print("snapshot.mid" + generation + ".catalog",
                                            reader.schemas().classes().size());
                                }
                                print("snapshot.after.a", describe(reader.get(left[0], Person.class)));
                                print("snapshot.after.b", describe(reader.get(right[0], Person.class)));
                            }
                            try (Session session = database.session()) {
                                ReadTransaction closed = session.read();
                                print("snapshot.closed.before",
                                        describe(closed.get(left[0], Person.class)));
                                closed.close();
                                expect("snapshot.closed.get", () -> closed.get(left[0], Person.class));
                            }
                            try (Session session = database.session(); ReadTransaction fresh = session.read()) {
                                print("snapshot.fresh.tx", fresh.snapshotTransactionId());
                                print("snapshot.fresh.a", describe(fresh.get(left[0], Person.class)));
                                print("snapshot.fresh.b", describe(fresh.get(right[0], Person.class)));
                            }
                        }
                    }

                    private static void overlay() {
                        Oid[] left = new Oid[1];
                        Oid[] right = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                left[0] = tx.persist(new Person("A", 0));
                                right[0] = tx.persist(new Person("B", 0));
                                tx.commit();
                            }
                            try (Session writerSession = database.session();
                                    Session observerSession = database.session();
                                    WriteTransaction writer = writerSession.write()) {
                                writer.update(left[0], new Person("A-staged", 10));
                                print("overlay.writer.a", describe(writer.get(left[0], Person.class)));
                                print("overlay.writer.b", describe(writer.get(right[0], Person.class)));
                                Oid staged = writer.persist(new Person("C-staged", 30));
                                print("overlay.writer.c", describe(writer.get(staged, Person.class)));
                                writer.delete(right[0]);
                                expect("overlay.writer.b.deleted", () -> writer.get(right[0], Person.class));
                                writer.schemas().register(addressDefinition());
                                Oid address = writer.persist(new Address("Staged"));
                                print("overlay.writer.address", writer.get(address, Address.class).getCity());
                                try (ReadTransaction observer = observerSession.read()) {
                                    print("overlay.reader.a", describe(observer.get(left[0], Person.class)));
                                    print("overlay.reader.b", describe(observer.get(right[0], Person.class)));
                                    print("overlay.reader.classes", observer.schemas().classes().size());
                                    expect("overlay.reader.c", () -> observer.get(staged, Person.class));
                                }
                                writer.rollback();
                                try (ReadTransaction observer = observerSession.read()) {
                                    print("overlay.after.a", describe(observer.get(left[0], Person.class)));
                                    print("overlay.after.b", describe(observer.get(right[0], Person.class)));
                                    print("overlay.after.classes", observer.schemas().classes().size());
                                }
                            }
                        }
                    }

                    private static void readers() throws Exception {
                        int generations = 30;
                        Oid[] left = new Oid[1];
                        Oid[] right = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                left[0] = tx.persist(new Person("A0", 0));
                                right[0] = tx.persist(new Person("B0", 0));
                                tx.commit();
                            }
                            AtomicReference<String> mixed = new AtomicReference<>("none");
                            AtomicInteger reads = new AtomicInteger();
                            AtomicBoolean done = new AtomicBoolean();
                            CountDownLatch start = new CountDownLatch(1);
                            ExecutorService pool = Executors.newFixedThreadPool(5);
                            List<Future<?>> readers = new ArrayList<>();
                            for (int index = 0; index < 4; index++) {
                                readers.add(pool.submit(() -> {
                                    start.await();
                                    do {
                                        try (Session session = database.session();
                                                ReadTransaction reader = session.read()) {
                                            Person first = reader.get(left[0], Person.class);
                                            Person second = reader.get(right[0], Person.class);
                                            if (first.getAge() != second.getAge()) {
                                                mixed.set(first.getAge() + "!=" + second.getAge());
                                            }
                                            reads.incrementAndGet();
                                        } catch (OzimdbException failure) {
                                            mixed.set(failure.code().name());
                                        }
                                    } while (!done.get());
                                    return null;
                                }));
                            }
                            Future<Integer> writer = pool.submit(() -> {
                                start.await();
                                int committed = 0;
                                try {
                                    for (int generation = 1; generation <= generations; generation++) {
                                        try (Session session = database.session();
                                                WriteTransaction tx = session.write()) {
                                            tx.schemas().register(personDefinition());
                                            tx.update(left[0], new Person("A" + generation, generation));
                                            tx.update(right[0], new Person("B" + generation, generation));
                                            tx.commit();
                                            committed++;
                                        }
                                    }
                                } finally {
                                    done.set(true);
                                }
                                return committed;
                            });
                            try (Session session = database.session(); ReadTransaction pinned = session.read()) {
                                start.countDown();
                                int committed = writer.get(COMMIT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                                for (Future<?> reader : readers) {
                                    reader.get(COMMIT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                                }
                                print("readers.committed", committed);
                                print("readers.reads", reads.get());
                                print("readers.mixed", mixed.get());
                                print("readers.pinned.tx", pinned.snapshotTransactionId());
                                print("readers.pinned.a", describe(pinned.get(left[0], Person.class)));
                            } finally {
                                pool.shutdownNow();
                            }
                            try (Session session = database.session(); ReadTransaction fresh = session.read()) {
                                print("readers.fresh.tx", fresh.snapshotTransactionId());
                                print("readers.fresh.a", describe(fresh.get(left[0], Person.class)));
                            }
                        }
                    }

                    private static void writers() throws Exception {
                        timeoutWriter();
                        fairWriters();
                        reentrantWriter();
                    }

                    private static void timeoutWriter() throws Exception {
                        AtomicReference<String> code = new AtomicReference<>("none");
                        AtomicLong elapsed = new AtomicLong();
                        try (Database database = open(400L)) {
                            try (Session holder = database.session()) {
                                WriteTransaction held = holder.write();
                                Thread waiter = new Thread(() -> {
                                    try (Session session = database.session()) {
                                        long begin = System.nanoTime();
                                        try {
                                            WriteTransaction tx = session.write();
                                            tx.rollback();
                                        } catch (OzimdbException failure) {
                                            code.set(failure.code().name());
                                        }
                                        elapsed.set((System.nanoTime() - begin) / 1_000_000L);
                                    }
                                }, "writer-timeout");
                                waiter.start();
                                waiter.join();
                                print("writers.timeout.code", code.get());
                                print("writers.timeout.elapsedMs", elapsed.get());
                                held.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                print("writers.timeout.recovered", tx.persist(new Person("Recovered", 1)));
                                tx.commit();
                            }
                        }
                    }

                    private static void fairWriters() throws Exception {
                        try (Database database = open(5000L)) {
                            try (Session holder = database.session()) {
                                WriteTransaction held = holder.write();
                                AtomicInteger sequence = new AtomicInteger();
                                AtomicInteger first = new AtomicInteger();
                                AtomicInteger second = new AtomicInteger();
                                CountDownLatch queuedFirst = new CountDownLatch(1);
                                CountDownLatch queuedSecond = new CountDownLatch(1);
                                Thread firstWaiter =
                                        waiter(database, "writer-first", queuedFirst, sequence, first);
                                Thread secondWaiter =
                                        waiter(database, "writer-second", queuedSecond, sequence, second);
                                firstWaiter.start();
                                queuedFirst.await(10, TimeUnit.SECONDS);
                                awaitQueued(firstWaiter);
                                secondWaiter.start();
                                queuedSecond.await(10, TimeUnit.SECONDS);
                                awaitQueued(secondWaiter);
                                held.rollback();
                                firstWaiter.join(30_000L);
                                secondWaiter.join(30_000L);
                                print("writers.fair.first", first.get());
                                print("writers.fair.second", second.get());
                            }
                            try (Session session = database.session(); ReadTransaction reader = session.read()) {
                                print("writers.fair.catalog", reader.schemas().classes().size());
                            }
                        }
                    }

                    private static Thread waiter(
                            Database database,
                            String name,
                            CountDownLatch queued,
                            AtomicInteger sequence,
                            AtomicInteger order) {
                        return new Thread(() -> {
                            try (Session session = database.session()) {
                                queued.countDown();
                                WriteTransaction tx = session.write();
                                order.set(sequence.incrementAndGet());
                                tx.rollback();
                            } catch (OzimdbException failure) {
                                print(name.replace("-", ".") + ".code", failure.code().name());
                            }
                        }, name);
                    }

                    private static void awaitQueued(Thread waiter) throws InterruptedException {
                        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                        while (waiter.getState() != Thread.State.WAITING
                                && waiter.getState() != Thread.State.TIMED_WAITING) {
                            if (System.nanoTime() > deadline) {
                                throw new IllegalStateException(
                                        "The writer thread " + waiter.getName() + " never queued");
                            }
                            Thread.sleep(1L);
                        }
                    }

                    private static void reentrantWriter() {
                        try (Database database = open(30_000L)) {
                            try (Session session = database.session()) {
                                WriteTransaction tx = session.write();
                                long begin = System.nanoTime();
                                expectState("writers.reentrant.code", () -> session.write());
                                print("writers.reentrant.elapsedMs",
                                        (System.nanoTime() - begin) / 1_000_000L);
                                tx.schemas().register(personDefinition());
                                Oid oid = tx.persist(new Person("Reentrant", 7));
                                tx.commit();
                                try (ReadTransaction reader = session.read()) {
                                    print("writers.reentrant.catalog", reader.schemas().classes().size());
                                    print("writers.reentrant.name", reader.get(oid, Person.class).getName());
                                }
                            }
                        }
                    }

                    private static void confinement() throws Exception {
                        Oid[] oid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session()) {
                                WriteTransaction tx = session.write();
                                tx.schemas().register(personDefinition());
                                oid[0] = tx.persist(new Person("Owner", 1));
                                SchemaRegistry schemaRegistry = tx.schemas();
                                IndexRegistry indexRegistry = tx.indexes();
                                print("confinement.write.id", confined(() -> tx.id()));
                                print("confinement.write.get", confined(() -> tx.get(oid[0], Person.class)));
                                print("confinement.write.query", confined(() -> tx.query(Person.class)));
                                print("confinement.write.persist",
                                        confined(() -> tx.persist(new Person("Foreign", 2))));
                                print("confinement.write.update", confined(() -> {
                                    tx.update(oid[0], new Person("Foreign", 3));
                                    return null;
                                }));
                                print("confinement.write.delete", confined(() -> {
                                    tx.delete(oid[0]);
                                    return null;
                                }));
                                print("confinement.write.schemas", confined(() -> tx.schemas()));
                                print("confinement.write.schemaRegistry",
                                        confined(() -> schemaRegistry.register(personDefinition())));
                                print("confinement.write.indexes", confined(() -> tx.indexes()));
                                print("confinement.write.indexRegistry",
                                        confined(() -> indexRegistry.define(null)));
                                print("confinement.write.commit", confined(() -> {
                                    tx.commit();
                                    return null;
                                }));
                                print("confinement.write.rollback", confined(() -> {
                                    tx.rollback();
                                    return null;
                                }));
                                print("confinement.write.close", confined(() -> {
                                    tx.close();
                                    return null;
                                }));
                                print("confinement.session.read", confined(() -> session.read()));
                                print("confinement.session.close", confined(() -> {
                                    session.close();
                                    return null;
                                }));
                                tx.commit();
                                try (ReadTransaction owned = session.read()) {
                                    print("confinement.session.stillOpen",
                                            describe(owned.get(oid[0], Person.class)));
                                }
                            }
                            try (Session session = database.session();
                                    ReadTransaction reader = session.read()) {
                                print("confinement.read.snapshot",
                                        confined(() -> reader.snapshotTransactionId()));
                                print("confinement.read.get",
                                        confined(() -> reader.get(oid[0], Person.class)));
                                print("confinement.read.query", confined(() -> reader.query(Person.class)));
                                print("confinement.read.schemas", confined(() -> reader.schemas()));
                                print("confinement.read.indexes", confined(() -> reader.indexes()));
                                print("confinement.read.close", confined(() -> {
                                    reader.close();
                                    return null;
                                }));
                                print("confinement.read.owner", describe(reader.get(oid[0], Person.class)));
                            }
                            try (Session session = database.session()) {
                                print("confinement.session.write", confined(() -> session.write()));
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                print("confinement.final.name", tx.get(oid[0], Person.class).getName());
                                tx.rollback();
                            }
                        }
                    }

                    private static String confined(Callable<?> action) {
                        ExecutorService foreign = Executors.newSingleThreadExecutor();
                        try {
                            return foreign.submit(() -> {
                                try {
                                    action.call();
                                    return "none";
                                } catch (OzimdbException failure) {
                                    return failure.code().name();
                                } catch (Exception failure) {
                                    return "error:" + failure.getClass().getSimpleName();
                                }
                            }).get(30, TimeUnit.SECONDS);
                        } catch (Exception failure) {
                            return "error:" + failure.getClass().getSimpleName();
                        } finally {
                            foreign.shutdownNow();
                        }
                    }

                    private static void expect(String key, Runnable action) {
                        try {
                            action.run();
                            print(key, "none");
                        } catch (OzimdbException failure) {
                            print(key, failure.code().name());
                        }
                    }

                    private static void expectState(String key, Runnable action) {
                        try {
                            action.run();
                            print(key, "none");
                        } catch (IllegalStateException expected) {
                            print(key, "IllegalStateException");
                        }
                    }

                    private static Database open() {
                        return open(3000L);
                    }

                    private static Database open(long writerTimeoutMillis) {
                        DatabaseBuilder builder = Database.builder(directory)
                                .writerTimeout(Duration.ofMillis(writerTimeoutMillis));
                        if (mode != IntegrityMode.NONE) {
                            IntegrityConfig.Builder integrity = IntegrityConfig.builder().mode(mode);
                            if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                                KeyId keyId = KeyId.of("swmr-key");
                                SigningKey signing = new SigningKey(keyId, keyPair.getPrivate(), keyPair.getPublic());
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

                    private static SchemaDefinition addressDefinition() {
                        return SchemaDefinition.builder(Address.class)
                                .field(field(Address.class, "city"), Address::getCity)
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

                    private static void print(String key, Object value) {
                        System.out.println(key + "=" + value);
                    }
                }
                """;
    }

    static Map<String, String> sources() {
        return Map.of(
                SigningKeySource.FILE, SigningKeySource.content(),
                "org/ozimdb/test/swmr/Person.java", personClass(),
                "org/ozimdb/test/swmr/Address.java", addressClass(),
                "org/ozimdb/test/swmr/SwmrMain.java", mainClass());
    }
}
