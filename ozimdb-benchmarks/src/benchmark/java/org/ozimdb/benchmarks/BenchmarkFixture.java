package org.ozimdb.benchmarks;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;
import org.ozim.db.api.Database;
import org.ozim.db.api.DatabaseBuilder;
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
     * Opens a database in the given directory.
     *
     * @param directory the database directory
     * @return the open database
     */
    static Database open(Path directory) {
        return Database.builder(directory).open();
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
