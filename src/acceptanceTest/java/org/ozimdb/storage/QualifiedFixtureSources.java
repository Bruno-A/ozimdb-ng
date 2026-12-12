package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the qualified-trial fixture.
 *
 * <p>The fixture is a plain class-path consumer of the public API. Its workload phase
 * installs the deterministic fault driver with a crash action that writes a marker and
 * parks the process at the planned durable boundary instead of throwing: the rig then
 * snapshots the machine at that boundary and never resumes the workload. Its recovery
 * phase reopens the database with no fault plan and reports the recovered state plus the
 * detected runtime/filesystem profile as {@code key=value} lines.</p>
 */
final class QualifiedFixtureSources {

    private QualifiedFixtureSources() {
    }

    static String personClass() {
        return """
                package org.ozimdb.test.qualified;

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
                package org.ozimdb.test.qualified;

                import java.io.IOException;
                import java.lang.management.ManagementFactory;
                import java.lang.reflect.Field;
                import java.nio.channels.FileChannel;
                import java.nio.file.Files;
                import java.nio.file.Path;
                import java.nio.file.StandardOpenOption;
                import java.security.KeyPair;
                import java.util.ArrayList;
                import java.util.List;
                import java.util.stream.Collectors;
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
                import org.ozim.db.test.support.fault.FaultEvent;
                import org.ozim.db.test.support.fault.FaultPlan;
                import org.ozim.db.test.support.fault.FaultRecorder;
                import org.ozim.db.test.support.fault.InjectionMode;
                import org.ozimdb.test.key.FixtureSigningKey;
                import org.ozim.db.test.support.storage.CheckpointControl;
                import org.ozim.db.test.support.storage.EngineCheckpointControl;
                import org.ozim.db.test.support.storage.EngineSeamInjection;

                public final class QualifiedMain {

                    private static final KeyId KEY_ID = KeyId.of("qualified-trial-key");
                    private static final String LOCK = "LOCK";

                    private static Path workspace;
                    private static Path directory;
                    private static IntegrityMode mode;
                    private static KeyPair keyPair;
                    private static CheckpointControl checkpoints;
                    private static boolean lateMode;
                    private static String planEventName;
                    private static String planArtifact;
                    private static int planOccurrence;
                    private static String planPartialMode;

                    private QualifiedMain() {
                    }

                    public static void main(String[] args) throws Exception {
                        workspace = Path.of(args[0]).toAbsolutePath();
                        mode = IntegrityMode.valueOf(args[1]);
                        String phase = args[2];
                        directory = workspace.resolve("db");
                        Files.createDirectories(workspace);
                        print("fixture.mode", mode.name());
                        System.out.flush();
                        if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                            keyPair = FixtureSigningKey.pair();
                        }
                        checkpoints = EngineCheckpointControl.install(1000);
                        try {
                            if ("recovery".equals(phase)) {
                                recover();
                                print("scenario.ok", "true");
                            } else {
                                workload(args);
                            }
                        } finally {
                            checkpoints.close();
                        }
                    }

                    private static void workload(String[] args) throws Exception {
                        String scenario = args[3];
                        planEventName = args[4];
                        planArtifact = args[5];
                        planOccurrence = Integer.parseInt(args[6]);
                        planPartialMode = args.length > 7 ? args[7] : "minusOne";
                        print("fixture.partialMode", planPartialMode);
                        System.out.flush();
                        lateMode = scenario.startsWith("late:");
                        if (lateMode) {
                            scenario = scenario.substring("late:".length());
                        } else if (!"NONE".equals(planEventName)) {
                            installPlan(planEventName, planArtifact, planOccurrence, planPartialMode);
                        }
                        try {
                            runScenario(scenario);
                        } finally {
                            if (EngineSeamInjection.isInstalled()) {
                                EngineSeamInjection.clear();
                            }
                        }
                        if ("NONE".equals(planEventName)) {
                            print("scenario.ok", "true");
                        } else {
                            print("boundary.notReached", scenario);
                            print("scenario.ok", "false");
                        }
                    }

                    private static void installPlan(String eventName, String artifact,
                            int occurrence, String partialMode) {
                        FaultEvent event = FaultEvent.valueOf(eventName);
                        FaultPlan plan = FaultPlan.at(event, InjectionMode.CRASH);
                        if (!"none".equals(artifact)) {
                            plan = plan.onArtifact(event, artifact, occurrence);
                        } else {
                            plan = plan.fromOccurrence(event, occurrence);
                        }
                        if (event == FaultEvent.AFTER_PARTIAL_WRITE
                                || event == FaultEvent.AFTER_PARTIAL_TRUNCATE) {
                            plan = "zero".equals(partialMode)
                                    ? plan.withPartialByteCount(0)
                                    : plan.withPartialLengthMinusOne();
                        }
                        EngineSeamInjection.fault(plan, new FaultRecorder(),
                                () -> parkAtBoundary(eventName));
                    }

                    private static void installLatePlan() {
                        installPlan(planEventName, planArtifact, planOccurrence, planPartialMode);
                    }

                    private static void parkAtBoundary(String event) {
                        try {
                            Path marker = workspace.resolve("boundary.marker");
                            Files.writeString(marker, event + "\\n");
                            try (FileChannel channel = FileChannel.open(marker, StandardOpenOption.WRITE)) {
                                channel.force(true);
                            }
                        } catch (IOException ignored) {
                            // The stdout line below is the second signal channel.
                        }
                        print("boundary.reached", event);
                        System.out.flush();
                        while (true) {
                            try {
                                Thread.sleep(60_000);
                            } catch (InterruptedException ignored) {
                                // Only machine power-off ends this park.
                            }
                        }
                    }

                    private static void runScenario(String scenario) throws Exception {
                        switch (scenario) {
                            case "create" -> {
                                try (Database database = open()) {
                                    print("case.open", "ok");
                                }
                            }
                            case "commit" -> commitTrial();
                            case "rollback" -> rollbackTrial();
                            case "empty" -> emptyTrial();
                            case "checkpoint" -> checkpointTrial();
                            case "setupSeed" -> setupSeed();
                            case "checkpointOnly" -> checkpointOnly();
                            case "rotate" -> rotateTrial();
                            case "rotateSpanning" -> rotateSpanningTrial();
                            case "reopen" -> {
                                try (Database database = open()) {
                                    print("case.open", "ok");
                                }
                            }
                            case "hold" -> holdLease();
                            default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
                        }
                    }

                    private static void seed(Session session) {
                        WriteTransaction seed = session.write();
                        seed.schemas().register(personDefinition());
                        rememberOid("seed", seed.persist(new Person("Seed", 1)));
                        seed.commit();
                    }

                    private static void seedAndTrial(Session session) {
                        seed(session);
                        WriteTransaction trial = session.write();
                        trial.schemas().register(personDefinition());
                        rememberOid("trial", trial.persist(new Person("Trial", 2)));
                        trial.commit();
                    }

                    private static void commitTrial() {
                        Database database = open();
                        Session session = database.session();
                        seedAndTrial(session);
                        session.close();
                        database.close();
                    }

                    private static void rollbackTrial() {
                        Database database = open();
                        Session session = database.session();
                        seed(session);
                        WriteTransaction trial = session.write();
                        trial.schemas().register(personDefinition());
                        rememberOid("trial", trial.persist(new Person("Trial", 2)));
                        trial.rollback();
                        session.close();
                        database.close();
                    }

                    private static void emptyTrial() {
                        Database database = open();
                        Session session = database.session();
                        seed(session);
                        WriteTransaction trial = session.write();
                        trial.commit();
                        session.close();
                        database.close();
                    }

                    private static void checkpointTrial() {
                        Database database = open();
                        Session session = database.session();
                        seedAndTrial(session);
                        if (lateMode) {
                            installLatePlan();
                        }
                        checkpoints.requestAndAwait();
                        session.close();
                        database.close();
                    }

                    private static void setupSeed() {
                        commitTrial();
                    }

                    private static void checkpointOnly() {
                        Database database = open();
                        checkpoints.requestAndAwait();
                        database.close();
                    }

                    private static void rotateTrial() {
                        Database database = open();
                        Session session = database.session();
                        WriteTransaction seed = session.write();
                        seed.schemas().register(personDefinition());
                        rememberOid("seed", seed.persist(new Person("Seed", 1)));
                        seed.commit();
                        Path segmentTwo = directory.resolve("mutations/segment-0000000000000002.log");
                        String filler = "x".repeat(200_000);
                        int commits = 0;
                        while (!Files.exists(segmentTwo) && commits < 2000) {
                            WriteTransaction transaction = session.write();
                            transaction.schemas().register(personDefinition());
                            transaction.persist(new Person(filler, commits));
                            transaction.commit();
                            commits++;
                        }
                        print("case.rotationCommits", commits);
                        WriteTransaction trial = session.write();
                        trial.schemas().register(personDefinition());
                        rememberOid("trial", trial.persist(new Person(filler, 9999)));
                        trial.commit();
                        session.close();
                        database.close();
                    }

                    private static void rotateSpanningTrial() {
                        Database database = open();
                        Session session = database.session();
                        WriteTransaction seed = session.write();
                        seed.schemas().register(personDefinition());
                        rememberOid("seed", seed.persist(new Person("Seed", 1)));
                        seed.commit();
                        Path segmentOne = directory.resolve("mutations/segment-0000000000000001.log");
                        String filler = "x".repeat(200_000);
                        int commits = 0;
                        while (commits < 2000) {
                            long size = 0;
                            try {
                                size = Files.exists(segmentOne) ? Files.size(segmentOne) : 0;
                            } catch (IOException exception) {
                                throw new IllegalStateException(exception);
                            }
                            if (size >= 66_800_000L) {
                                break;
                            }
                            WriteTransaction transaction = session.write();
                            transaction.schemas().register(personDefinition());
                            transaction.persist(new Person(filler, commits));
                            transaction.commit();
                            commits++;
                        }
                        print("case.rotationCommits", commits);
                        WriteTransaction trial = session.write();
                        trial.schemas().register(personDefinition());
                        rememberOid("trial", trial.persist(new Person(filler, 9001)));
                        trial.persist(new Person(filler, 9002));
                        trial.persist(new Person(filler, 9003));
                        trial.commit();
                        session.close();
                        database.close();
                    }

                    private static void holdLease() {
                        Database database = open();
                        Session session = database.session();
                        WriteTransaction seed = session.write();
                        seed.schemas().register(personDefinition());
                        rememberOid("seed", seed.persist(new Person("Seed", 1)));
                        seed.commit();
                        session.close();
                        parkAtBoundary("hold");
                    }

                    private static void recover() {
                        try (Database database = open()) {
                            print("recovered.open", "ok");
                            try (Session session = database.session();
                                    ReadTransaction read = session.read()) {
                                print("recovered.snapshot", read.snapshotTransactionId().value());
                            }
                            try (Session session = database.session();
                                    WriteTransaction transaction = session.write()) {
                                transaction.schemas().register(personDefinition());
                                print("recovered.seed", visibility(transaction, "seed"));
                                print("recovered.trial", visibility(transaction, "trial"));
                                transaction.rollback();
                            }
                        } catch (OzimdbException failure) {
                            print("recovered.open", "failure:" + failure.code().name());
                            print("recovered.seed", "absent");
                            print("recovered.trial", "absent");
                        }
                        print("recovered.lockRetained", Files.exists(directory.resolve(LOCK)));
                        print("recovered.artifacts", artifacts());
                        printProfile();
                    }

                    private static String visibility(WriteTransaction transaction, String which) {
                        Path file = workspace.resolve(which + "-oid.txt");
                        if (!Files.exists(file)) {
                            return "absent";
                        }
                        try {
                            Oid oid = Oid.of(Long.parseLong(Files.readString(file).trim()));
                            transaction.get(oid, Person.class);
                            return "visible";
                        } catch (OzimdbException failure) {
                            if (failure.code().name().equals("ENTITY_NOT_FOUND")) {
                                return "absent";
                            }
                            return "error:" + failure.code().name();
                        } catch (IOException exception) {
                            throw new IllegalStateException(exception);
                        }
                    }

                    private static void printProfile() {
                        print("profile.osName", System.getProperty("os.name", "unknown"));
                        print("profile.osArch", System.getProperty("os.arch", "unknown"));
                        print("profile.javaVersion", System.getProperty("java.version", "unknown"));
                        print("profile.javaVendor", System.getProperty("java.vendor", "unknown"));
                        print("profile.kernelVersion", System.getProperty("os.version", "unknown"));
                        print("profile.cpuModel", cpuModel());
                        String[] mount = mountFields();
                        print("profile.filesystemType", mount[0]);
                        print("profile.filesystemDevice", mount[1]);
                        print("profile.filesystemMountOptions", mount[2]);
                        print("profile.durabilityProfile", "strictLocal");
                        print("profile.jvmInputArguments",
                                String.join(";", ManagementFactory.getRuntimeMXBean().getInputArguments()));
                        print("profile.gcCollectors", ManagementFactory.getGarbageCollectorMXBeans().stream()
                                .map(bean -> bean.getName()).collect(Collectors.joining(";")));
                    }

                    private static String cpuModel() {
                        try {
                            Path cpuInfo = Path.of("/proc/cpuinfo");
                            if (Files.isRegularFile(cpuInfo)) {
                                for (String line : Files.readAllLines(cpuInfo)) {
                                    if (line.startsWith("model name")) {
                                        int colon = line.indexOf(':');
                                        if (colon >= 0 && !line.substring(colon + 1).strip().isBlank()) {
                                            return line.substring(colon + 1).strip();
                                        }
                                    }
                                }
                            }
                        } catch (IOException ignored) {
                            // Fall through to unknown; qualification fails closed on it.
                        }
                        return "unknown";
                    }

                    private static String[] mountFields() {
                        try {
                            Path mountInfo = Path.of("/proc/self/mountinfo");
                            if (Files.isRegularFile(mountInfo)) {
                                String target = directory.toAbsolutePath().toString();
                                String[] best = null;
                                int bestLength = -1;
                                for (String line : Files.readAllLines(mountInfo)) {
                                    String[] sides = line.split(" - ", 2);
                                    if (sides.length != 2) {
                                        continue;
                                    }
                                    String[] left = sides[0].split(" ");
                                    String[] right = sides[1].split(" ");
                                    if (left.length < 6 || right.length < 2) {
                                        continue;
                                    }
                                    String mountPoint = left[4].replace("\\\\040", " ");
                                    String prefix = mountPoint.endsWith("/") ? mountPoint : mountPoint + "/";
                                    if ((target + "/").startsWith(prefix) && mountPoint.length() > bestLength) {
                                        bestLength = mountPoint.length();
                                        String options = right.length > 2 ? left[5] + "," + right[2] : left[5];
                                        best = new String[] {right[0], right[1], options};
                                    }
                                }
                                if (best != null) {
                                    return best;
                                }
                            }
                        } catch (IOException ignored) {
                            // Fall through to unknown; qualification fails closed on it.
                        }
                        return new String[] {"unknown", "unknown", "unknown"};
                    }

                    private static String artifacts() {
                        if (!Files.isDirectory(directory)) {
                            return "none";
                        }
                        List<String> names = new ArrayList<>();
                        try (Stream<Path> entries = Files.walk(directory)) {
                            for (Path path : entries.filter(Files::isRegularFile).sorted().toList()) {
                                names.add(stable(directory.relativize(path).toString().replace('\\\\', '/')));
                            }
                        } catch (IOException exception) {
                            throw new IllegalStateException(exception);
                        }
                        return String.join(",", names);
                    }

                    private static String stable(String name) {
                        return name.replaceAll("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", "nonce");
                    }

                    private static void rememberOid(String which, Oid oid) {
                        writeForced(workspace.resolve(which + "-oid.txt"), Long.toString(oid.value()));
                    }

                    private static void writeForced(Path file, String content) {
                        try {
                            Files.writeString(file, content);
                            try (FileChannel channel = FileChannel.open(file, StandardOpenOption.WRITE)) {
                                channel.force(true);
                            }
                        } catch (IOException exception) {
                            throw new IllegalStateException(exception);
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

                    private static void print(String key, Object value) {
                        System.out.println(key + "=" + value);
                    }
                }
                """;
    }

    static Map<String, String> sources() {
        return Map.of(
                "org/ozimdb/test/qualified/Person.java", personClass(),
                "org/ozimdb/test/qualified/QualifiedMain.java", mainClass(),
                SigningKeySource.FILE, SigningKeySource.content());
    }
}
