package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the real-engine creation fixture.
 *
 * <p>The fixture application is a plain class-path consumer of the public API
 * and the test-support façade. It never names a production seam type: the
 * recorder and fault driver are installed through that façade, so the child JVM
 * exercises the real engine exactly as an application does.</p>
 */
final class CreationFixtureSources {

    private CreationFixtureSources() {
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.creation;

                import java.nio.file.Files;
                import java.nio.file.Path;
                import java.security.KeyFactory;
                import java.security.KeyPair;
                import java.security.PrivateKey;
                import java.security.PublicKey;
                import java.security.spec.PKCS8EncodedKeySpec;
                import java.time.Duration;
                import java.util.ArrayList;
                import java.util.HashMap;
                import java.util.List;
                import java.util.Map;
                import java.util.concurrent.CountDownLatch;
                import java.util.concurrent.ExecutorService;
                import java.util.concurrent.Executors;
                import java.util.concurrent.Future;
                import java.util.stream.Stream;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.integrity.IntegrityConfig;
                import org.ozim.db.api.integrity.IntegrityMode;
                import org.ozim.db.api.integrity.KeyId;
                import org.ozim.db.api.integrity.SigningKey;
                import org.ozim.db.api.integrity.VerificationKey;
                import org.ozim.db.test.support.fault.FaultEvent;
                import org.ozim.db.test.support.fault.FaultPlan;
                import org.ozim.db.test.support.fault.FaultRecord;
                import org.ozim.db.test.support.fault.FaultRecorder;
                import org.ozim.db.test.support.fault.InjectionMode;
                import org.ozim.db.test.support.storage.EngineSeamInjection;
                import org.ozim.db.test.support.storage.SeamTrace;

                public final class CreationMain {

                    private CreationMain() {
                    }

                    public static void main(String[] args) throws Exception {
                        Path directory = Path.of(args[0]);
                        Map<String, String> options = new HashMap<>();
                        for (int index = 1; index < args.length; index++) {
                            int equals = args[index].indexOf('=');
                            if (equals > 0) {
                                options.put(args[index].substring(0, equals), args[index].substring(equals + 1));
                            }
                        }
                        IntegrityMode mode = IntegrityMode.valueOf(options.getOrDefault("mode", "NONE"));
                        long leaseMillis = Long.parseLong(options.getOrDefault("leaseMillis", "10000"));
                        KeyPair keyPair = null;
                        if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                            keyPair = signingKeyPair();
                            print("signed.publicKey", hex(keyPair.getPublic().getEncoded()));
                        }

                        SeamTrace trace = null;
                        FaultRecorder faultRecorder = null;
                        String fault = options.get("fault");
                        if (fault != null) {
                            FaultPlan plan = FaultPlan.none();
                            for (String injection : fault.split(",")) {
                                String[] parts = injection.split(":");
                                plan = plan.with(FaultEvent.valueOf(parts[0]), InjectionMode.valueOf(parts[1]));
                                if (parts.length > 2) {
                                    plan = plan.withPartialByteCount(Long.parseLong(parts[2]));
                                }
                            }
                            faultRecorder = new FaultRecorder();
                            EngineSeamInjection.fault(plan, faultRecorder);
                        } else if ("true".equals(options.get("watch"))) {
                            trace = EngineSeamInjection.record();
                        }

                        DatabaseBuilder builder = Database.builder(directory).leaseTimeout(Duration.ofMillis(leaseMillis));
                        builder = withIntegrity(builder, mode, keyPair);
                        Database database = null;
                        try {
                            database = builder.open();
                            print("outcome", "opened");
                            try {
                                database.session();
                                print("session.outcome", "opened");
                            } catch (OzimdbException exception) {
                                print("session.outcome", exception.code());
                            } catch (UnsupportedOperationException exception) {
                                print("session.outcome", "unsupported");
                            }
                        } catch (RuntimeException failure) {
                            print("outcome", "failed");
                            print("exception.type", failure.getClass().getSimpleName());
                            if (failure instanceof OzimdbException ozimdb) {
                                print("exception.code", ozimdb.code());
                                print("exception.operation", ozimdb.operation());
                            }
                            print("exception.message", failure.getMessage());
                        }

                        if (database != null && "true".equals(options.get("secondOpen"))) {
                            try (Database second = configuredBuilder(directory, leaseMillis, mode, keyPair).open()) {
                                print("second.outcome", "opened");
                            } catch (OzimdbException exception) {
                                print("second.outcome", exception.code());
                            }
                        }

                        if (database != null) {
                            String close = options.getOrDefault("close", "normal");
                            if ("concurrent".equals(close)) {
                                concurrentClose(database, Integer.parseInt(options.getOrDefault("closeCallers", "4")));
                            } else if ("retry".equals(close)) {
                                try {
                                    database.close();
                                    print("close.first", "closed");
                                } catch (OzimdbException exception) {
                                    print("close.first", exception.code());
                                }
                                try {
                                    database.close();
                                    print("close.retry", "closed");
                                } catch (OzimdbException exception) {
                                    print("close.retry", exception.code());
                                }
                            } else {
                                try {
                                    database.close();
                                    print("close.outcome", "closed");
                                } catch (OzimdbException exception) {
                                    print("close.outcome", exception.code());
                                }
                                try {
                                    database.close();
                                    print("close.second", "closed");
                                } catch (OzimdbException exception) {
                                    print("close.second", exception.code());
                                }
                                try {
                                    database.session();
                                    print("session.afterClose", "opened");
                                } catch (OzimdbException exception) {
                                    print("session.afterClose", exception.code());
                                } catch (UnsupportedOperationException exception) {
                                    print("session.afterClose", "unsupported");
                                }
                            }
                        }

                        if ("true".equals(options.get("reopen"))) {
                            try (Database again = configuredBuilder(directory, leaseMillis, mode, keyPair).open()) {
                                print("reopen.outcome", "opened");
                            } catch (OzimdbException exception) {
                                print("reopen.outcome", exception.code());
                            }
                        }

                        if (trace != null) {
                            printTrace(directory, trace);
                        }
                        if (faultRecorder != null) {
                            printFaults(faultRecorder);
                        }
                        printFiles(directory);
                        if (EngineSeamInjection.isInstalled()) {
                            EngineSeamInjection.clear();
                        }
                        print("scenario.ok", "true");
                    }

                    private static DatabaseBuilder configuredBuilder(
                            Path directory, long leaseMillis, IntegrityMode mode, KeyPair keyPair) {
                        DatabaseBuilder builder = Database.builder(directory).leaseTimeout(Duration.ofMillis(leaseMillis));
                        return withIntegrity(builder, mode, keyPair);
                    }

                    private static DatabaseBuilder withIntegrity(
                            DatabaseBuilder builder, IntegrityMode mode, KeyPair keyPair) {
                        if (mode == IntegrityMode.NONE) {
                            return builder;
                        }
                        IntegrityConfig.Builder integrity = IntegrityConfig.builder().mode(mode);
                        if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                            KeyId keyId = KeyId.of("fixture-key");
                            SigningKey signing = new SigningKey(keyId, keyPair.getPrivate(), keyPair.getPublic());
                            VerificationKey verification = new VerificationKey(keyId, keyPair.getPublic());
                            integrity = integrity.signer(() -> signing).verifier(() -> List.of(verification));
                        }
                        return builder.integrity(integrity.build());
                    }

                    private static void concurrentClose(Database database, int callers) throws Exception {
                        ExecutorService pool = Executors.newFixedThreadPool(callers);
                        List<String> outcomes = new ArrayList<>();
                        try {
                            CountDownLatch start = new CountDownLatch(1);
                            List<Future<String>> futures = new ArrayList<>();
                            for (int index = 0; index < callers; index++) {
                                futures.add(pool.submit(() -> {
                                    start.await();
                                    try {
                                        database.close();
                                        return "closed";
                                    } catch (OzimdbException exception) {
                                        return exception.code().name();
                                    }
                                }));
                            }
                            start.countDown();
                            for (Future<String> future : futures) {
                                try {
                                    outcomes.add(future.get());
                                } catch (java.util.concurrent.ExecutionException exception) {
                                    outcomes.add("error:" + exception.getCause());
                                }
                            }
                        } finally {
                            pool.shutdownNow();
                        }
                        print("close.concurrent.count", outcomes.size());
                        print("close.concurrent.outcomes", String.join(",", outcomes));
                    }

                    private static void printTrace(Path directory, SeamTrace trace) {
                        print("op.count", trace.size());
                        for (int index = 0; index < trace.size(); index++) {
                            print("op." + index + ".kind", trace.kind(index));
                            Path artifact = Path.of(trace.artifact(index));
                            String relative = directory.relativize(artifact).toString().replace('\\\\', '/');
                            print("op." + index + ".artifact", relative.isEmpty() ? "." : relative);
                            print("op." + index + ".offset", trace.offset(index));
                        }
                    }

                    private static void printFaults(FaultRecorder recorder) {
                        print("fault.count", recorder.records().size());
                        for (int index = 0; index < recorder.records().size(); index++) {
                            FaultRecord record = recorder.records().get(index);
                            print("fault." + index + ".event", record.event());
                            print("fault." + index + ".mode", record.mode());
                        }
                    }

                    private static void printFiles(Path directory) throws Exception {
                        print("directory.exists", Files.isDirectory(directory));
                        print("directory.entries", names(directory));
                        print("parent.entries", directory.getParent() == null ? "" : names(directory.getParent()));
                        print("mutations.entries", names(directory.resolve("mutations")));
                        print("checkpoints.entries", names(directory.resolve("checkpoints")));
                        Path lock = directory.resolve("LOCK");
                        print("lock.exists", Files.isRegularFile(lock));
                        if (Files.isRegularFile(lock)) {
                            print("lock.hex", hex(Files.readAllBytes(lock)));
                        }
                        Path manifest = directory.resolve("MANIFEST");
                        print("manifest.exists", Files.isRegularFile(manifest));
                        if (Files.isRegularFile(manifest)) {
                            print("manifest.hex", hex(Files.readAllBytes(manifest)));
                        }
                        Path checkpoints = directory.resolve("checkpoints");
                        if (Files.isDirectory(checkpoints)) {
                            try (Stream<Path> entries = Files.list(checkpoints)) {
                                for (Path entry : entries.sorted().toList()) {
                                    String name = entry.getFileName().toString();
                                    if (name.startsWith("checkpoint-") && name.endsWith(".bin")) {
                                        print("checkpoint." + name + ".hex", hex(Files.readAllBytes(entry)));
                                    }
                                }
                            }
                        }
                    }

                    private static String names(Path directory) throws Exception {
                        if (!Files.isDirectory(directory)) {
                            return "";
                        }
                        try (Stream<Path> entries = Files.list(directory)) {
                            List<String> names = new ArrayList<>();
                            for (Path entry : entries.toList()) {
                                names.add(entry.getFileName().toString());
                            }
                            names.sort(String::compareTo);
                            return String.join(",", names);
                        }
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
                                new java.security.spec.X509EncodedKeySpec(publicKeyBytes()));
                        return new KeyPair(publicKey, privateKey);
                    }

                    private static byte[] publicKeyBytes() {
                        return unhex(
                                "302a300506032b6570032100"
                                        + "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a");
                    }

                    private static byte[] unhex(String text) {
                        byte[] bytes = new byte[text.length() / 2];
                        for (int index = 0; index < bytes.length; index++) {
                            bytes[index] = (byte) Integer.parseInt(text.substring(index * 2, index * 2 + 2), 16);
                        }
                        return bytes;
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
        return Map.of("org/ozimdb/test/creation/CreationMain.java", mainClass());
    }
}
