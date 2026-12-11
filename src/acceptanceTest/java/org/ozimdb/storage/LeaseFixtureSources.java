package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the subprocess Directory Lease fixture.
 *
 * <p>The fixture is a plain class-path consumer of the public API. It can hold
 * the lease while the parent observes it, it can attempt an acquisition that
 * must be excluded, and it can interrupt an acquisition that is waiting for the
 * lease. Every command takes the Integrity Mode under test as a
 * {@code mode=} option and opens the database in that mode, signing with the
 * shared fixed fixture key in signed mode, so a later process that opens the
 * same directory verifies the genesis the holder signed.</p>
 */
final class LeaseFixtureSources {

    private LeaseFixtureSources() {
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.lease;

                import java.nio.file.Path;
                import java.security.KeyPair;
                import java.time.Duration;
                import java.util.HashMap;
                import java.util.List;
                import java.util.Map;
                import java.util.concurrent.atomic.AtomicReference;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.integrity.IntegrityConfig;
                import org.ozim.db.api.integrity.IntegrityMode;
                import org.ozim.db.api.integrity.KeyId;
                import org.ozim.db.api.integrity.SigningKey;
                import org.ozim.db.api.integrity.VerificationKey;
                import org.ozimdb.test.key.FixtureSigningKey;

                public final class LeaseMain {

                    private LeaseMain() {
                    }

                    public static void main(String[] args) throws Exception {
                        Path directory = Path.of(args[0]);
                        String command = args[1];
                        Map<String, String> options = new HashMap<>();
                        for (int index = 3; index < args.length; index++) {
                            int equals = args[index].indexOf('=');
                            if (equals > 0) {
                                options.put(args[index].substring(0, equals), args[index].substring(equals + 1));
                            }
                        }
                        IntegrityMode mode = IntegrityMode.valueOf(options.getOrDefault("mode", "NONE"));
                        print("mode", mode.name());
                        KeyPair keyPair = mode == IntegrityMode.SIGNED_HASH_CHAIN ? FixtureSigningKey.pair() : null;
                        try {
                            switch (command) {
                                case "hold" -> hold(directory, Long.parseLong(args[2]), mode, keyPair);
                                case "open" -> open(directory, Long.parseLong(args[2]), mode, keyPair);
                                case "interrupt" -> interrupt(directory, Long.parseLong(args[2]), mode, keyPair);
                                default -> throw new IllegalArgumentException("Unknown lease command " + command);
                            }
                            print("scenario.ok", "true");
                        } catch (RuntimeException | Error failure) {
                            print("scenario.ok", "false");
                            print("failure", failure.toString());
                            throw failure;
                        }
                    }

                    private static void hold(
                            Path directory, long holdMillis, IntegrityMode mode, KeyPair keyPair) {
                        try (Database database = builder(directory, null, mode, keyPair).open()) {
                            print("held", "true");
                            Thread.sleep(holdMillis);
                            database.close();
                            print("closed", "true");
                        } catch (OzimdbException failure) {
                            print("held", "false");
                            print("code", failure.code().name());
                        } catch (InterruptedException exception) {
                            Thread.currentThread().interrupt();
                        }
                    }

                    private static void open(
                            Path directory, long leaseMillis, IntegrityMode mode, KeyPair keyPair) {
                        try (Database database = builder(directory, leaseMillis, mode, keyPair).open()) {
                            print("outcome", "opened");
                            print("lock", java.nio.file.Files.exists(directory.resolve("LOCK")) ? "retained" : "absent");
                        } catch (OzimdbException failure) {
                            print("outcome", "failed");
                            print("code", failure.code().name());
                        }
                    }

                    private static void interrupt(
                            Path directory, long leaseMillis, IntegrityMode mode, KeyPair keyPair) throws Exception {
                        DatabaseBuilder builder = builder(directory, leaseMillis, mode, keyPair);
                        AtomicReference<Throwable> failure = new AtomicReference<>();
                        Thread worker = new Thread(() -> {
                            try (Database database = builder.open()) {
                                print("outcome", "opened");
                            } catch (RuntimeException exception) {
                                failure.set(exception);
                            }
                        }, "lease-waiter");
                        worker.start();
                        Thread.sleep(200);
                        worker.interrupt();
                        worker.join(30000);
                        Throwable thrown = failure.get();
                        if (thrown instanceof OzimdbException ozimdb) {
                            print("outcome", "failed");
                            print("code", ozimdb.code().name());
                        } else {
                            print("outcome", "none");
                        }
                    }

                    private static DatabaseBuilder builder(
                            Path directory, Long leaseMillis, IntegrityMode mode, KeyPair keyPair) {
                        DatabaseBuilder builder = Database.builder(directory);
                        if (leaseMillis != null) {
                            builder = builder.leaseTimeout(Duration.ofMillis(leaseMillis));
                        }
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

                    private static void print(String key, Object value) {
                        System.out.println(key + "=" + value);
                    }
                }
                """;
    }

    static Map<String, String> sources() {
        return Map.of(
                SigningKeySource.FILE, SigningKeySource.content(),
                "org/ozimdb/test/lease/LeaseMain.java", mainClass());
    }
}
