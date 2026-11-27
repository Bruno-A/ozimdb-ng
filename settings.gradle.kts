import org.gradle.api.artifacts.verification.DependencyVerificationMode

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "ozimdb"

gradle.startParameter.dependencyVerificationMode = DependencyVerificationMode.STRICT
gradle.startParameter.isBuildCacheEnabled = false

include(
    "ozimdb-api",
    "ozimdb-internal-engine",
    "ozimdb-internal-schema",
    "ozimdb-internal-storage",
    "ozimdb-internal-query",
    "ozimdb-internal-history",
    "ozimdb-internal-crypto",
    "ozimdb",
    "ozimdb-cli",
    "ozimdb-test-support",
    "ozimdb-examples",
    "ozimdb-benchmarks",
)
