package org.ozim.db.api.config;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * An immutable declaration of the named-module packages OZimDB may open later.
 *
 * <p>Constructing or copying this policy performs no {@code Module.addOpens} call.
 * Unnamed modules require no opening and are accepted as a no-op.</p>
 */
public final class ModuleOpeningPolicy {
    private final Map<Module, Set<String>> openingsByModule;

    private ModuleOpeningPolicy(Map<Module, Set<String>> openingsByModule) {
        Map<Module, Set<String>> copy = new LinkedHashMap<>();
        openingsByModule.forEach((module, packages) ->
                copy.put(module, Collections.unmodifiableSet(new LinkedHashSet<>(packages))));
        this.openingsByModule = Collections.unmodifiableMap(copy);
    }

    /**
     * Creates an empty immutable builder.
     *
     * @return a new policy builder
     */
    public static Builder builder() {
        return new Builder(Map.of());
    }

    /**
     * An immutable builder of qualified module-opening declarations.
     */
    public static final class Builder {
        private final Map<Module, Set<String>> openingsByModule;

        private Builder(Map<Module, Set<String>> openingsByModule) {
            Map<Module, Set<String>> copy = new LinkedHashMap<>();
            openingsByModule.forEach((module, packages) ->
                    copy.put(module, Collections.unmodifiableSet(new LinkedHashSet<>(packages))));
            this.openingsByModule = Collections.unmodifiableMap(copy);
        }

        /**
         * Declares one package for opening to {@code ozimdb.api} at the operation
         * that needs deep reflective access.
         *
         * @param module the declaring module
         * @param packageName a syntactically valid Java package name
         * @return a new immutable builder
         * @throws IllegalArgumentException if either argument is null or the package
         *         name is invalid
         */
        public Builder open(Module module, String packageName) {
            if (module == null) {
                throw new IllegalArgumentException("Module cannot be null");
            }
            validatePackageName(packageName);
            if (!module.isNamed()) {
                return new Builder(openingsByModule);
            }

            Map<Module, Set<String>> copy = new LinkedHashMap<>();
            openingsByModule.forEach((entryModule, packages) ->
                    copy.put(entryModule, new LinkedHashSet<>(packages)));
            copy.computeIfAbsent(module, ignored -> new LinkedHashSet<>()).add(packageName);
            return new Builder(copy);
        }

        /**
         * Builds a defensively copied immutable policy.
         *
         * @return the immutable policy
         */
        public ModuleOpeningPolicy build() {
            return new ModuleOpeningPolicy(openingsByModule);
        }

        private static void validatePackageName(String packageName) {
            if (packageName == null || packageName.isEmpty()) {
                throw new IllegalArgumentException("Package name cannot be null or empty");
            }

            for (String segment : packageName.split("\\.", -1)) {
                if (segment.isEmpty()
                        || !Character.isJavaIdentifierStart(segment.codePointAt(0))
                        || !segment.codePoints().skip(1).allMatch(Character::isJavaIdentifierPart)
                        || isKeyword(segment)) {
                    throw new IllegalArgumentException("Invalid Java package name: " + packageName);
                }
            }
        }

        private static boolean isKeyword(String value) {
            return switch (value) {
                case "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class",
                        "const", "continue", "default", "do", "double", "else", "enum", "extends", "final",
                        "finally", "float", "for", "goto", "if", "implements", "import", "instanceof", "int",
                        "interface", "long", "native", "new", "package", "private", "protected", "public",
                        "return", "short", "static", "strictfp", "super", "switch", "synchronized", "this",
                        "throw", "throws", "transient", "try", "void", "volatile", "while", "_", "true",
                        "false", "null" -> true;
                default -> false;
            };
        }
    }
}
