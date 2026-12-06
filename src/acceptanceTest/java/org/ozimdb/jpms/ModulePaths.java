package org.ozimdb.jpms;

import java.io.File;
import java.nio.file.Path;
import java.util.List;

/**
 * The module-path and class-path helpers of the modular acceptance fixtures.
 */
public final class ModulePaths {

    private ModulePaths() {
    }

    /**
     * Joins paths with the platform path separator.
     *
     * @param paths the paths to join
     * @return the joined path string
     */
    public static String join(List<Path> paths) {
        return paths.stream()
                .map(Path::toString)
                .reduce((left, right) -> left + File.pathSeparator + right)
                .orElse("");
    }
}
