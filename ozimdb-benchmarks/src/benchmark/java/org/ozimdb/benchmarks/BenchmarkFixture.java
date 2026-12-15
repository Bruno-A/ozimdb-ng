package org.ozimdb.benchmarks;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.ozim.db.api.Database;
import org.ozim.db.api.DatabaseBuilder;
import org.ozim.db.api.history.OfflineOptions;
import org.ozim.db.api.integrity.IntegrityConfig;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.api.integrity.SigningKey;
import org.ozim.db.api.integrity.VerificationKey;
import org.ozim.db.api.schema.SchemaDefinition;

/**
 * The shared fixture of the Durable Core benchmark families.
 *
 * <p>The benchmark module is a non-shipping instrument. Every family that
 * measures a normal operation uses the public API and one shared scalar
 * fixture; only the checkpoint family uses the deterministic checkpoint control
 * of the test-support module, and only the storage family measures the
 * durable-storage seam itself, because that layer is the subject of the
 * family.</p>
 */
final class BenchmarkFixture {

    private BenchmarkFixture() {
    }

    /** The scalar domain object every family persists. */
    public static final class Person {

        private String name;
        private int age;
        private Long score;

        public Person() {
        }

        public Person(String name, int age, Long score) {
            this.name = name;
            this.age = age;
            this.score = score;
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

        public Long getScore() {
            return score;
        }

        public void setScore(Long score) {
            this.score = score;
        }
    }

    /**
     * Returns the schema definition of the shared fixture object.
     *
     * @return the immutable definition
     */
    static SchemaDefinition personDefinition() {
        return SchemaDefinition.builder(Person.class)
                .field(field(Person.class, "name"), Person::getName)
                .field(field(Person.class, "age"), Person::getAge)
                .field(field(Person.class, "score"), Person::getScore)
                .build();
    }

    /**
     * The identity of the deterministic indexed fixtures every family seeds.
     *
     * <p>The fixtures contain no random input: names, ages, and balances are
     * derived from the object index, so the run-to-run fixture identity is
     * this constant rather than a seed. Baseline manifests record it as the
     * fixture seed.</p>
     */
    static final String FIXTURE_IDENTITY = "deterministic-indexed-benchmark-fixtures-v1";

    private static final KeyId SIGNING_KEY_ID = KeyId.of("benchmark-signing-key");

    /**
     * Opens a database in the given directory under the given integrity mode.
     *
     * <p>{@code NONE} opens without an integrity configuration. A signed open
     * uses the one ephemeral Ed25519 key pair this fork generated in untimed
     * setup, so creations, reopens, and offline verification inside one
     * trial all agree on the signing key; key generation never enters a
     * measured invocation because the first (setup) open creates it.</p>
     *
     * @param directory the database directory
     * @param integrityMode the JMH integrity-mode parameter value
     * @return the open database
     */
    static Database open(Path directory, String integrityMode) {
        IntegrityMode mode = IntegrityMode.valueOf(integrityMode);
        DatabaseBuilder builder = Database.builder(directory);
        if (mode == IntegrityMode.NONE) {
            return builder.open();
        }
        IntegrityConfig.Builder integrity = IntegrityConfig.builder().mode(mode);
        if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
            integrity = integrity.signer(BenchmarkFixture::signingKey).verifier(BenchmarkFixture::verificationKeys);
        }
        return builder.integrity(integrity.build()).open();
    }

    /**
     * Returns the offline options that verify a database of the given mode.
     *
     * @param integrityMode the JMH integrity-mode parameter value
     * @return the offline options; signed sources carry the fork's trusted key
     */
    static OfflineOptions offlineOptions(String integrityMode) {
        if (IntegrityMode.valueOf(integrityMode) == IntegrityMode.SIGNED_HASH_CHAIN) {
            return OfflineOptions.builder().verificationKeys(BenchmarkFixture::verificationKeys).build();
        }
        return OfflineOptions.builder().build();
    }

    private static SigningKey signingKey() {
        KeyPair pair = SigningKeys.pair();
        return new SigningKey(SIGNING_KEY_ID, pair.getPrivate(), pair.getPublic());
    }

    private static List<VerificationKey> verificationKeys() {
        return List.of(new VerificationKey(SIGNING_KEY_ID, SigningKeys.pair().getPublic()));
    }

    /** Holds the one ephemeral signing key pair of this fork. */
    private static final class SigningKeys {

        private static final KeyPair PAIR = generate();

        private SigningKeys() {
        }

        private static KeyPair pair() {
            return PAIR;
        }

        private static KeyPair generate() {
            try {
                return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            } catch (NoSuchAlgorithmException exception) {
                throw new IllegalStateException("Ed25519 is required for signed benchmarks", exception);
            }
        }
    }

    /**
     * Creates a scratch directory for one trial.
     *
     * @param name the directory name
     * @return the created directory
     */
    static Path createDirectory(String name) {
        try {
            return Files.createTempDirectory("ozimdb-benchmark-" + name);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /**
     * Removes a scratch directory and everything below it.
     *
     * @param directory the directory to remove
     */
    static void delete(Path directory) {
        if (directory == null || !Files.exists(directory)) {
            return;
        }
        try (Stream<Path> entries = Files.walk(directory)) {
            for (Path path : entries.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static Field field(Class<?> owner, String name) {
        try {
            return owner.getDeclaredField(name);
        } catch (NoSuchFieldException exception) {
            throw new IllegalStateException("Missing benchmark field " + name, exception);
        }
    }
}
