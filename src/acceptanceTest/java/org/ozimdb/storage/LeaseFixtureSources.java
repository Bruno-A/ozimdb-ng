package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the subprocess Directory Lease fixture.
 *
 * <p>The fixture is a plain class-path consumer of the public API. It can hold
 * the lease while the parent observes it, it can attempt an acquisition that
 * must be excluded, and it can interrupt an acquisition that is waiting for the
 * lease.</p>
 */
final class LeaseFixtureSources {

    private LeaseFixtureSources() {
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.lease;

                import java.nio.file.Path;
                import java.time.Duration;
                import java.util.concurrent.atomic.AtomicReference;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.exception.OzimdbException;

                public final class LeaseMain {

                    private LeaseMain() {
                    }

                    public static void main(String[] args) throws Exception {
                        Path directory = Path.of(args[0]);
                        String command = args[1];
                        try {
                            switch (command) {
                                case "hold" -> hold(directory, Long.parseLong(args[2]));
                                case "open" -> open(directory, Long.parseLong(args[2]));
                                case "interrupt" -> interrupt(directory, Long.parseLong(args[2]));
                                default -> throw new IllegalArgumentException("Unknown lease command " + command);
                            }
                            print("scenario.ok", "true");
                        } catch (RuntimeException | Error failure) {
                            print("scenario.ok", "false");
                            print("failure", failure.toString());
                            throw failure;
                        }
                    }

                    private static void hold(Path directory, long holdMillis) {
                        try (Database database = Database.builder(directory).open()) {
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

                    private static void open(Path directory, long leaseMillis) {
                        try (Database database = Database.builder(directory)
                                .leaseTimeout(Duration.ofMillis(leaseMillis))
                                .open()) {
                            print("outcome", "opened");
                            print("lock", java.nio.file.Files.exists(directory.resolve("LOCK")) ? "retained" : "absent");
                        } catch (OzimdbException failure) {
                            print("outcome", "failed");
                            print("code", failure.code().name());
                        }
                    }

                    private static void interrupt(Path directory, long leaseMillis) throws Exception {
                        DatabaseBuilder builder = Database.builder(directory)
                                .leaseTimeout(Duration.ofMillis(leaseMillis));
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

                    private static void print(String key, Object value) {
                        System.out.println(key + "=" + value);
                    }
                }
                """;
    }

    static Map<String, String> sources() {
        return Map.of("org/ozimdb/test/lease/LeaseMain.java", mainClass());
    }
}
