package org.ozimdb.buildsupport;

/** Eagerly loads tool classes before the root clean task can remove buildSrc's output directory. */
final class BuildSupportTools {

    static {
        load(JsonSupport.class);
        load(JsonSupport.Parser.class);
        load(ApiManifest.class);
        load(ModuleManifest.class);
        load(ApiCompatibility.class);
        load(ApiCompatibility.Result.class);
        load(QualifiedEvidence.class);
        load(QualifiedEvidence.Result.class);
    }

    private BuildSupportTools() {
    }

    static void ensureLoaded() {
        // The static initializer performs the loading.
    }

    private static void load(Class<?> type) {
        try {
            Class.forName(type.getName(), true, type.getClassLoader());
        } catch (ClassNotFoundException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }
}
