import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.nio.file.Path
import java.util.Properties
import org.gradle.api.artifacts.dsl.LockMode
import org.gradle.process.JavaForkOptions
import org.ozimdb.buildsupport.CheckApiCompatibility
import org.ozimdb.buildsupport.RunJmhBenchmark
import org.ozimdb.buildsupport.UpdateApiBaseline
import org.ozimdb.buildsupport.VerifyAcceptanceEvidence
import org.ozimdb.buildsupport.VerifyAcceptanceInputs
import org.ozimdb.buildsupport.VerifyAcceptanceTestPatterns
import org.ozimdb.buildsupport.VerifyQualifiedEvidence
import org.ozimdb.buildsupport.WriteApiManifest
import org.ozimdb.buildsupport.WriteEnvironmentManifest
import org.ozimdb.buildsupport.WriteJsonFile
import org.ozimdb.buildsupport.WriteBenchmarkFullEvidence
import org.ozimdb.buildsupport.WriteModuleManifest

plugins {
    java
}

repositories {
    mavenCentral()
}

allprojects {
    group = "org.ozimdb"
    version = "0.1.0-SNAPSHOT"

    dependencyLocking {
        lockAllConfigurations()
        lockMode.set(LockMode.STRICT)
    }
}

subprojects {
    apply(plugin = "java-library")

    repositories {
        mavenCentral()
    }

    extensions.configure<JavaPluginExtension> {
        toolchain {
            languageVersion = JavaLanguageVersion.of(17)
        }
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(17)
    }

    tasks.withType<Jar>().configureEach {
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }
}

extensions.configure<JavaPluginExtension> {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(17)
}

val junitVersion = providers.gradleProperty("junitVersion").get()
val jmhVersion = providers.gradleProperty("jmhVersion").get()

// The test, fixture, and benchmark source sets carry no shipped API, so every
// compiler warning in them is a defect the gate can refuse. The production
// modules keep their own warning profile, because the qualified exports make
// javac report module-path warnings there.
val strictLint = listOf("-Xlint:all", "-Werror")

val acceptanceTest = sourceSets.create("acceptanceTest")

val buildSupportToolSources = rootProject.file("buildSrc/src/main/java/org/ozimdb/buildsupport")
val stagedBuildSupportToolSources = layout.buildDirectory.dir("generated/buildSupportToolSources")
val stageBuildSupportToolSources = tasks.register<Sync>("stageBuildSupportToolSources") {
    group = "verification"
    description = "Stages JDK-only manifest tool sources for black-box acceptance tests."
    from(
        buildSupportToolSources.resolve("ApiManifest.java"),
        buildSupportToolSources.resolve("ApiCompatibility.java"),
        buildSupportToolSources.resolve("ModuleManifest.java"),
        buildSupportToolSources.resolve("JsonSupport.java"),
        buildSupportToolSources.resolve("QualifiedEvidence.java"),
    )
    into(stagedBuildSupportToolSources)
}
acceptanceTest.java.srcDir(stagedBuildSupportToolSources)
tasks.named<JavaCompile>("compileAcceptanceTestJava") {
    dependsOn(stageBuildSupportToolSources)
    modularity.inferModulePath.set(false)
    options.compilerArgs.addAll(strictLint)
}

configurations.named("acceptanceTestImplementation") {
    extendsFrom(configurations.named("testImplementation").get())
}
configurations.named("acceptanceTestRuntimeOnly") {
    extendsFrom(configurations.named("testRuntimeOnly").get())
}

dependencies {
    add("acceptanceTestImplementation", platform("org.junit:junit-bom:$junitVersion"))
    add("acceptanceTestImplementation", "org.junit.jupiter:junit-jupiter")
    add("acceptanceTestImplementation", project(":ozimdb-api"))
    add("acceptanceTestImplementation", project(":ozimdb-test-support"))
    add("acceptanceTestRuntimeOnly", "org.junit.platform:junit-platform-launcher")
}

// The version-1 mutation-log acceptance fixture. It is a real named module
// that takes the name `ozimdb.internal.engine`, so it reads the production
// storage and crypto packages qualified-exported to the engine exactly as the
// real engine will.
val logFixture = sourceSets.create("logFixture")

dependencies {
    add("logFixtureImplementation", project(":ozimdb-api"))
    add("logFixtureImplementation", project(":ozimdb-internal-schema"))
    add("logFixtureImplementation", project(":ozimdb-internal-storage"))
    add("logFixtureImplementation", project(":ozimdb-internal-crypto"))
    add("logFixtureImplementation", project(":ozimdb-test-support"))
}

tasks.named<JavaCompile>("compileLogFixtureJava") {
    modularity.inferModulePath.set(true)
    options.compilerArgs.addAll(strictLint)
}

project(":ozimdb-internal-schema") {
    dependencies {
        implementation(project(":ozimdb-api"))
    }
}

project(":ozimdb-internal-storage") {
    dependencies {
        implementation(project(":ozimdb-api"))
    }
}

project(":ozimdb-internal-query") {
    dependencies {
        implementation(project(":ozimdb-api"))
    }
}

project(":ozimdb-internal-history") {
    dependencies {
        implementation(project(":ozimdb-api"))
    }
}

project(":ozimdb-internal-crypto") {
    dependencies {
        implementation(project(":ozimdb-api"))
    }
}

project(":ozimdb-internal-engine") {
    dependencies {
        implementation(project(":ozimdb-api"))
        implementation(project(":ozimdb-internal-schema"))
        implementation(project(":ozimdb-internal-storage"))
        implementation(project(":ozimdb-internal-query"))
        implementation(project(":ozimdb-internal-history"))
        implementation(project(":ozimdb-internal-crypto"))
    }
}

project(":ozimdb-test-support") {
    dependencies {
        implementation(project(":ozimdb-api"))
        // The fault driver's public constructor exposes the production seam type,
        // so a consumer compiling against it must resolve that type.
        add("api", project(":ozimdb-internal-storage"))
    }
}

project(":ozimdb") {
    dependencies {
        add("api", project(":ozimdb-api"))
        add("implementation", project(":ozimdb-internal-engine"))
    }
}

project(":ozimdb-cli") {
    dependencies {
        implementation(project(":ozimdb"))
    }
}

project(":ozimdb-examples") {
    dependencies {
        implementation(project(":ozimdb"))
    }
}

val benchmarksProject = project(":ozimdb-benchmarks")
val benchmarkSourceSets = benchmarksProject.extensions.getByType<SourceSetContainer>()
val benchmarkSourceSet = benchmarkSourceSets.create("benchmark")
benchmarkSourceSet.compileClasspath += benchmarkSourceSets.named("main").get().output
benchmarkSourceSet.runtimeClasspath += benchmarkSourceSets.named("main").get().output
benchmarksProject.configurations.named("benchmarkImplementation") {
    extendsFrom(benchmarksProject.configurations.named("implementation").get())
}
benchmarksProject.configurations.named("benchmarkRuntimeOnly") {
    extendsFrom(benchmarksProject.configurations.named("runtimeOnly").get())
}
benchmarksProject.dependencies {
    add("benchmarkImplementation", project(":ozimdb"))
    // The deterministic checkpoint trigger and the durable-storage seam are the
    // narrow benchmark controls the benchmark decision allows.
    add("benchmarkImplementation", project(":ozimdb-test-support"))
    add("benchmarkImplementation", "org.openjdk.jmh:jmh-core:$jmhVersion")
    add("benchmarkAnnotationProcessor", "org.openjdk.jmh:jmh-generator-annprocess:$jmhVersion")
}
benchmarksProject.tasks.named<JavaCompile>("compileBenchmarkJava") {
    options.compilerArgs.addAll(strictLint)
}

val moduleProjects = mapOf(
    "ozimdb-api" to "ozimdb.api",
    "ozimdb-internal-schema" to "ozimdb.internal.schema",
    "ozimdb-internal-storage" to "ozimdb.internal.storage",
    "ozimdb-internal-query" to "ozimdb.internal.query",
    "ozimdb-internal-history" to "ozimdb.internal.history",
    "ozimdb-internal-crypto" to "ozimdb.internal.crypto",
    "ozimdb-internal-engine" to "ozimdb.internal.engine",
    "ozimdb" to "ozimdb",
    "ozimdb-cli" to "ozimdb.cli",
    "ozimdb-test-support" to "ozimdb.test.support",
    "ozimdb-examples" to "ozimdb.examples",
)

val evidenceDirectory = layout.buildDirectory.dir("evidence")
val environmentManifestFile = evidenceDirectory.map { it.file("environment.json") }
val buildModelFile = evidenceDirectory.map { it.file("build-model.json") }
val apiManifestFile = evidenceDirectory.map { it.file("api-manifest.json") }
val moduleManifestFile = evidenceDirectory.map { it.file("module-manifest.json") }
val apiCompatibilityFile = evidenceDirectory.map { it.file("api-compatibility.json") }
val apiBaselineFile = rootProject.layout.projectDirectory.file("gradle/api/ozimdb-api-baseline.json")
val compileToolchain = javaToolchains.compilerFor {
    languageVersion = JavaLanguageVersion.of(17)
}
val buildJavaLauncher = javaToolchains.launcherFor {
    languageVersion = JavaLanguageVersion.of(17)
}
val wrapperProperties = Properties().apply {
    rootProject.file("gradle/wrapper/gradle-wrapper.properties").inputStream().use(::load)
}
val gradleWrapperVersion = wrapperProperties.getProperty("distributionUrl")
    .substringAfter("gradle-")
    .substringBefore("-bin.zip")
val requestedTasks = gradle.startParameter.taskRequests.flatMap { it.args }
val toolchainMetadata = compileToolchain.get().metadata

val writeEnvironmentManifest = tasks.register<WriteEnvironmentManifest>("writeEnvironmentManifest") {
    group = "verification"
    description = "Writes the machine-readable environment manifest for acceptance evidence."

    projectName.set(rootProject.name)
    projectVersion.set(rootProject.version.toString())
    gradleVersion.set(gradle.gradleVersion)
    wrapperVersion.set(gradleWrapperVersion)
    targetRelease.set(17)
    compileToolchainVersion.set(toolchainMetadata.languageVersion.toString())
    compileToolchainVendor.set(toolchainMetadata.vendor.uppercase())
    javaExecutable.set(buildJavaLauncher.get().executablePath.asFile.absolutePath)
    runtimeJavaVersion.set(System.getProperty("java.version"))
    runtimeJavaVendor.set(System.getProperty("java.vendor"))
    osName.set(System.getProperty("os.name"))
    osArch.set(System.getProperty("os.arch"))
    this.taskRequests.set(requestedTasks)
    repositoryDirectory.set(rootProject.layout.projectDirectory)
    outputFile.set(environmentManifestFile)
}

val apiJarTask = project(":ozimdb-api").tasks.named<Jar>("jar")
val writeApiManifest = tasks.register<WriteApiManifest>("writeApiManifest") {
    group = "verification"
    description = "Writes the deterministic public API manifest from the ozimdb-api jar."

    dependsOn(apiJarTask)
    apiJar.set(apiJarTask.flatMap { it.archiveFile })
    outputFile.set(apiManifestFile)
}

val moduleJarTasks = moduleProjects.keys.map { project(":$it").tasks.named<Jar>("jar") }
val benchmarkModulePath = moduleProjects.keys
    .map { project(":$it").tasks.named<Jar>("jar").get().archiveFile.get().asFile.absolutePath }

// The artifacts the acceptance suites prove: the module jars they run on the
// real module path, the mutation-log fixture they drive as a named module, and
// the benchmark classes they read. They reach the suites as paths, so the
// acceptance task has to declare them as inputs to re-run when they change.
val acceptanceArtifacts = files(
    moduleJarTasks.map { it.flatMap { jar -> jar.archiveFile } },
    logFixture.java.destinationDirectory,
    benchmarkSourceSet.output.classesDirs,
)
val writeModuleManifest = tasks.register<WriteModuleManifest>("writeModuleManifest") {
    group = "verification"
    description = "Writes deterministic ModuleDescriptor evidence for all eleven named modules."

    dependsOn(moduleJarTasks)
    moduleJars.from(moduleJarTasks.map { it.flatMap { jar -> jar.archiveFile } })
    outputFile.set(moduleManifestFile)
}

val checkApiCompatibility = tasks.register<CheckApiCompatibility>("checkApiCompatibility") {
    group = "verification"
    description = "Checks the public API manifest for additive compatibility with the approved baseline."

    dependsOn(writeApiManifest)
    baselineFile.set(apiBaselineFile)
    currentApiManifest.set(apiManifestFile)
    reportFile.set(apiCompatibilityFile)
}

val updateApiBaseline = tasks.register<UpdateApiBaseline>("updateApiBaseline") {
    group = "verification"
    description = "Explicitly replaces the approved API baseline; not wired into acceptance."

    dependsOn(writeApiManifest)
    currentApiManifest.set(apiManifestFile)
    baselineFile.set(apiBaselineFile)
}

data class BenchmarkProfile(
    val mode: String,
    val forks: Int,
    val warmupIterations: Int,
    val measurementIterations: Int,
    val iterationTime: String,
    val warmupTime: String,
    val gcProfiling: Boolean = false,
    // JMH 1.37 hardcodes its 99.9% confidence interval in Result (no CLI,
    // annotation, or Options setting exists); decision 13's 99.7% is a
    // recorded deviation, so manifests record the interval JMH actually used.
    val confidenceIntervalPercent: Double = 99.9,
)

fun registerBenchmarkRun(
    name: String,
    profile: BenchmarkProfile,
    outputBase: String,
    selectors: List<String>,
    integrityModes: List<String>,
    requireCleanTree: Boolean = false,
): TaskProvider<RunJmhBenchmark> {
    val resultPath = evidenceDirectory.get().file("benchmark-$outputBase.json").asFile
    val rawOutputPath = evidenceDirectory.get().file("benchmark-$outputBase.txt").asFile

    return tasks.register<RunJmhBenchmark>(name) {
        group = "benchmark"
        description = "Runs the JMH ${profile.mode} benchmark workload."

        dependsOn(":ozimdb-benchmarks:benchmarkClasses", writeEnvironmentManifest, moduleJarTasks)
        // The project modules stay on the real module path, so the engine
        // provider is resolved by the module system exactly as an application
        // resolves it. Only the benchmark classes and JMH itself are on the
        // class path. See docs/testing/jpms-fixture-harness.md.
        classpath = benchmarkSourceSet.runtimeClasspath.minus(files(benchmarkModulePath))
        jvmArgs("--module-path", benchmarkModulePath.joinToString(File.pathSeparator))
        jvmArgs("--add-modules", "ALL-MODULE-PATH")
        javaLauncher.set(buildJavaLauncher)
        mainClass.set("org.openjdk.jmh.Main")
        val jmhArguments = mutableListOf(
            "-f", profile.forks.toString(),
            "-wi", profile.warmupIterations.toString(),
            "-i", profile.measurementIterations.toString(),
            "-r", profile.iterationTime,
            "-w", profile.warmupTime,
            "-foe", "true",
        )
        if (profile.gcProfiling) {
            jmhArguments.addAll(listOf("-prof", "gc"))
        }
        if (integrityModes.isNotEmpty()) {
            // JMH executes the parameter values in the order given here, and
            // benchmarks that declare no such parameter are unaffected.
            jmhArguments.addAll(listOf("-p", "integrityMode=" + integrityModes.joinToString(",")))
        }
        jmhArguments.addAll(listOf("-rf", "json", "-rff", resultPath.absolutePath))
        jmhArguments.addAll(selectors)
        args(jmhArguments)

        resultFile.set(resultPath)
        rawOutputFile.set(rawOutputPath)

        if (requireCleanTree) {
            // Frozen baseline runs fail fast on a dirty tree (retro 2026-12-16,
            // ticket 30: two runs executed for ~1.5 h before their manifests
            // revealed gitDirty). The environment manifest is a dependency of
            // this task, so its gitDirty flag is current when doFirst runs.
            val capturedEnvironment = environmentManifestFile.get().asFile
            doFirst {
                val environment = JsonSlurper().parse(capturedEnvironment) as Map<*, *>
                if (environment["gitDirty"] == true) {
                    throw GradleException(
                        "benchmarkFull requires a clean working tree at the baseline revision; " +
                            "commit or stash changes before launching a frozen run"
                    )
                }
            }
        }
    }
}

val benchmarkSmokeProfile = BenchmarkProfile(
    mode = "smoke",
    forks = 1,
    warmupIterations = 1,
    measurementIterations = 1,
    iterationTime = "1s",
    warmupTime = "1s",
)
val benchmarkFullProfile = BenchmarkProfile(
    mode = "full",
    forks = 3,
    warmupIterations = 5,
    measurementIterations = 10,
    iterationTime = "1s",
    warmupTime = "1s",
    gcProfiling = true,
)
// Harness version 2 (ticket 30): benchmarks declare an integrityMode JMH
// parameter, the Smoke run pins it to NONE, and the Full bundle executes as
// three ordered parts per baseline run so scenario and Integrity Mode order
// vary between the three retained runs as decisions 13/14 require. JMH
// itself sorts benchmarks alphabetically within one invocation, so the
// variation is achieved by rotating which family group executes in which
// part (and in which order the mode parameter values are passed).
val benchmarkHarnessVersion = "2"
val benchmarkFixtureIdentity = "deterministic-indexed-benchmark-fixtures-v1"
val benchmarkIntegrityModes = listOf("NONE", "HASH_CHAIN", "SIGNED_HASH_CHAIN")
val benchmarkRunIndex = providers.gradleProperty("benchmarkRun").orElse("1").get().toIntOrNull()
    ?.takeIf { it in 1..3 }
    ?: throw GradleException("benchmarkFull needs -PbenchmarkRun=1, 2 or 3 (the baseline run index)")

fun <T> List<T>.rotatedBy(offset: Int): List<T> = drop(offset) + take(offset)

val benchmarkRunModeOrder = benchmarkIntegrityModes.rotatedBy(benchmarkRunIndex - 1)
val benchmarkFullGroups = listOf(
    listOf(
        "org.ozimdb.benchmarks.BuildSkeletonBenchmark",
        "org.ozimdb.benchmarks.CheckpointBenchmark",
        "org.ozimdb.benchmarks.CrashTailRecoveryBenchmark",
        "org.ozimdb.benchmarks.GraphWriteBenchmark",
    ),
    listOf(
        "org.ozimdb.benchmarks.OfflineHistoryBenchmark",
        "org.ozimdb.benchmarks.QueryIndexBenchmark",
        "org.ozimdb.benchmarks.RecoveryBenchmark",
    ),
    listOf(
        "org.ozimdb.benchmarks.SchemaEvolutionBenchmark",
        "org.ozimdb.benchmarks.StorageBenchmark",
        "org.ozimdb.benchmarks.TransactionBenchmark",
    ),
).rotatedBy(benchmarkRunIndex - 1)

val benchmarkSmokeRun = registerBenchmarkRun(
    "benchmarkSmokeRun",
    benchmarkSmokeProfile,
    "smoke",
    listOf("org.ozimdb.benchmarks"),
    listOf("NONE"),
)
val benchmarkFullPartRuns = benchmarkFullGroups.mapIndexed { index, selectors ->
    registerBenchmarkRun(
        "benchmarkFullRunPart${index + 1}",
        benchmarkFullProfile,
        "full-run$benchmarkRunIndex-part${index + 1}",
        selectors,
        benchmarkRunModeOrder,
        requireCleanTree = true,
    )
}
benchmarkFullPartRuns.forEachIndexed { index, part ->
    part.configure {
        // A baseline run must execute even when invoked twice on the same
        // revision; an up-to-date skip would retain stale raw output.
        outputs.upToDateWhen { false }
        if (index > 0) {
            dependsOn(benchmarkFullPartRuns[index - 1])
        }
    }
}
val benchmarkFullRun = tasks.register("benchmarkFullRun") {
    group = "benchmark"
    description = "Runs the ordered parts of Full baseline run $benchmarkRunIndex."
    dependsOn(benchmarkFullPartRuns)
}

fun benchmarkEvidence(profile: BenchmarkProfile): Map<String, Any> = linkedMapOf(
    "schemaVersion" to 1,
    "mode" to profile.mode,
    "status" to "executed",
    "harnessVersion" to benchmarkHarnessVersion,
    "fixtureSeed" to benchmarkFixtureIdentity,
    "forks" to profile.forks,
    "warmupIterations" to profile.warmupIterations,
    "measurementIterations" to profile.measurementIterations,
    "gcProfiling" to profile.gcProfiling,
    "jmhConfidenceIntervalPercent" to profile.confidenceIntervalPercent,
    "results" to "build/evidence/benchmark-${profile.mode}.json",
    "rawOutput" to "build/evidence/benchmark-${profile.mode}.txt",
)

val benchmarkSmokeEvidence = benchmarkEvidence(benchmarkSmokeProfile)

val writeBenchmarkSmokeEvidence = tasks.register<WriteJsonFile>("writeBenchmarkSmokeEvidence") {
    group = "benchmark"
    dependsOn(benchmarkSmokeRun)
    json.set(JsonOutput.toJson(benchmarkSmokeEvidence) + "\n")
    outputFile.set(evidenceDirectory.map { it.file("benchmark-smoke-evidence.json") })
}
val writeBenchmarkFullEvidence = tasks.register<WriteBenchmarkFullEvidence>("writeBenchmarkFullEvidence") {
    group = "benchmark"
    dependsOn(benchmarkFullRun)
    runIndex.set(benchmarkRunIndex)
    harnessVersion.set(benchmarkHarnessVersion)
    fixtureIdentity.set(benchmarkFixtureIdentity)
    forks.set(benchmarkFullProfile.forks)
    warmupIterations.set(benchmarkFullProfile.warmupIterations)
    measurementIterations.set(benchmarkFullProfile.measurementIterations)
    gcProfiling.set(benchmarkFullProfile.gcProfiling)
    confidenceIntervalPercent.set(benchmarkFullProfile.confidenceIntervalPercent)
    integrityModeOrder.set(benchmarkRunModeOrder.joinToString(","))
    scenarioGroups.set(benchmarkFullGroups.joinToString(";") { group -> group.joinToString(",") })
    environmentManifest.set(environmentManifestFile)
    resultFiles.set(benchmarkFullPartRuns.map { it.get().resultFile.get() })
    rawOutputFiles.set(benchmarkFullPartRuns.map { it.get().rawOutputFile.get() })
    outputFile.set(evidenceDirectory.map { it.file("benchmark-full-evidence-run$benchmarkRunIndex.json") })
    environmentSnapshotFile.set(evidenceDirectory.map { it.file("benchmark-full-run$benchmarkRunIndex-environment.json") })
}

val benchmarkSmoke = tasks.register("benchmarkSmoke") {
    group = "benchmark"
    description = "Runs the PR benchmark smoke workload and retains its evidence."
    dependsOn(benchmarkSmokeRun, writeBenchmarkSmokeEvidence)
}
val benchmarkFull = tasks.register("benchmarkFull") {
    group = "benchmark"
    description = "Runs one Full baseline run (-PbenchmarkRun=1, 2 or 3) and retains raw evidence per part."
    dependsOn(benchmarkFullRun, writeBenchmarkFullEvidence)
}

// The acceptance suite and the fixture runner resolve the project modules the
// same way, so the mapping lives in one place.
fun moduleSystemProperties(task: JavaForkOptions) {
    task.systemProperty("ozimdb.javaExecutable", buildJavaLauncher.get().executablePath.asFile.absolutePath)
    moduleProjects.forEach { (projectName, moduleName) ->
        val artifact = project(":$projectName").tasks.named<Jar>("jar").get().archiveFile.get().asFile
        task.systemProperty("ozimdb.module.$projectName", artifact.absolutePath)
        task.systemProperty("ozimdb.moduleName.$projectName", moduleName)
    }
}

// Parsed at configuration time into a plain list so the guardrail doFirst
// below captures no script object (configuration-cache safe).
val acceptanceTestPatterns: List<String> = run {
    val cliArgs = gradle.startParameter.taskRequests.flatMap { it.args }
    val parsed = mutableListOf<String>()
    var i = 0
    while (i < cliArgs.size) {
        val arg = cliArgs[i]
        when {
            arg == "--tests" && i + 1 < cliArgs.size -> {
                parsed.add(cliArgs[i + 1])
                i += 2
            }
            arg.startsWith("--tests=") -> {
                parsed.add(arg.removePrefix("--tests="))
                i++
            }
            else -> i++
        }
    }
    parsed
}

val acceptanceTestTask = tasks.register<Test>("acceptanceTest") {
    description = "Runs black-box acceptance checks against the built module artifacts."
    group = "verification"

    testClassesDirs = acceptanceTest.output.classesDirs
    classpath = acceptanceTest.runtimeClasspath
    useJUnitPlatform()

    dependsOn(moduleJarTasks)
    dependsOn(":ozimdb-benchmarks:benchmarkClasses")
    dependsOn(":logFixtureClasses")
    dependsOn(writeEnvironmentManifest, writeApiManifest, writeModuleManifest, checkApiCompatibility)
    // Every artifact the suites prove reaches them as a path the task hands to
    // a child JVM, so each one is an input of the gate: a change to a module
    // jar, to the mutation-log fixture, or to the benchmark classes re-runs the
    // suites that prove it. Without the declaration the task stays up to date
    // and reports success without running a single test.
    inputs.files(acceptanceArtifacts).withPropertyName("acceptanceArtifacts")
    systemProperty("ozimdb.evidenceDirectory", evidenceDirectory.get().asFile.absolutePath)
    systemProperty("ozimdb.repositoryDirectory", rootProject.projectDir.absolutePath)
    systemProperty("ozimdb.benchmarkClassesDirectory", benchmarkSourceSet.output.classesDirs.singleFile.absolutePath)
    systemProperty(
        "ozimdb.logFixtureClasses",
        logFixture.java.destinationDirectory.get().asFile.absolutePath,
    )
    moduleSystemProperties(this)

}

// The check that keeps the acceptance gate honest: every artifact the task
// hands to a child JVM must be one of its declared inputs. A new artifact that
// reaches a suite without being declared is a false green waiting to happen.
val acceptanceArtifactProperties =
    listOf("ozimdb.logFixtureClasses", "ozimdb.benchmarkClassesDirectory")
val verifyAcceptanceInputs = tasks.register<VerifyAcceptanceInputs>("verifyAcceptanceInputs") {
    group = "verification"
    description = "Checks that every artifact the acceptance task proves is one of its inputs."

    declaredInputs.from(acceptanceTestTask.map { it.inputs.files })
    handedOverArtifacts.set(acceptanceTestTask.map { task ->
        task.systemProperties
            .filterKeys { key -> key.startsWith("ozimdb.module.") || key in acceptanceArtifactProperties }
            .mapValues { (_, value) -> Path.of(value.toString()).toAbsolutePath().toString() }
    })
}

// Retro 2026-12-15 (#1): a --tests pattern matching no compiled test class
// must fail before any suite runs, not pass silently when another pattern
// matched (the ticket-16 lesson: fully-qualified name from the file path,
// proven in build/test-results/acceptanceTest).
val verifyAcceptanceTestPatterns = tasks.register<VerifyAcceptanceTestPatterns>("verifyAcceptanceTestPatterns") {
    group = "verification"
    description = "Fails when a --tests pattern matches no compiled acceptance class."

    patterns.set(acceptanceTestPatterns)
    testClasses.from(acceptanceTest.output.classesDirs)
    dependsOn(":compileAcceptanceTestJava")
}

acceptanceTestTask.configure {
    dependsOn(verifyAcceptanceTestPatterns)
}

// The fixture runner compiles one inline fixture and runs it in a child JVM on
// the real module path, outside the test suite. The fixture sources live inside
// the acceptance suite as inline text blocks, so this is the fast way to
// exercise one scenario while building it.
val runFixture = tasks.register<JavaExec>("runFixture") {
    group = "verification"
    description = "Runs one acceptance fixture scenario: -Pfixture=name -Pargs=arguments."

    dependsOn(":compileAcceptanceTestJava", moduleJarTasks)
    classpath = acceptanceTest.runtimeClasspath
    mainClass.set("org.ozimdb.storage.FixtureLauncher")
    moduleSystemProperties(this)

    val fixtureProperties = providers
    val fixtureDirectory = layout.buildDirectory.dir("fixture-run")
    doFirst {
        val fixture = fixtureProperties.gradleProperty("fixture").orNull
        if (fixture.isNullOrBlank()) {
            throw GradleException("runFixture needs -Pfixture=<name>")
        }
        val arguments = fixtureProperties.gradleProperty("args").orElse("").get()
            .split(" ")
            .filter { it.isNotBlank() }
        val directory = fixtureDirectory.get().asFile
        directory.deleteRecursively()
        setArgs(listOf(fixture, directory.absolutePath) + arguments)
    }
}

val collectAcceptanceEvidence = tasks.register<Copy>("collectAcceptanceEvidence") {
    group = "verification"
    description = "Copies machine-readable acceptance test results into the evidence directory."

    dependsOn(acceptanceTestTask)
    from(layout.buildDirectory.dir("test-results/acceptanceTest")) {
        into("test-results")
    }
    from(layout.buildDirectory.dir("reports/tests/acceptanceTest")) {
        into("test-report-html")
    }
    into(evidenceDirectory)
}

val verifyAcceptanceEvidence = tasks.register<VerifyAcceptanceEvidence>("verifyAcceptanceEvidence") {
    group = "verification"
    description = "Verifies that acceptance results and environment evidence were retained."

    dependsOn(
        collectAcceptanceEvidence,
        benchmarkSmoke,
        writeApiManifest,
        writeModuleManifest,
        checkApiCompatibility,
    )
    environmentManifest.set(environmentManifestFile)
    buildModel.set(buildModelFile)
    apiManifest.set(apiManifestFile)
    moduleManifest.set(moduleManifestFile)
    apiCompatibility.set(apiCompatibilityFile)
    benchmarkEvidence.set(evidenceDirectory.map { it.file("benchmark-smoke-evidence.json") })
    benchmarkResults.set(evidenceDirectory.map { it.file("benchmark-smoke.json") })
    benchmarkRawOutput.set(evidenceDirectory.map { it.file("benchmark-smoke.txt") })
    crashMatrixLedger.set(evidenceDirectory.map { it.file("crash-matrix-ledger.json") })
    testResultsDirectory.set(evidenceDirectory.map { it.dir("test-results") })
}

val acceptanceSummary = linkedMapOf<String, Any>(
    "schemaVersion" to 1,
    "status" to "passed",
    "taskRequests" to requestedTasks,
    "evidence" to listOf(
        "build/evidence/environment.json",
        "build/evidence/build-model.json",
        "build/evidence/api-manifest.json",
        "build/evidence/module-manifest.json",
        "build/evidence/api-compatibility.json",
        "build/evidence/test-results",
        "build/evidence/crash-matrix-ledger.json",
        "build/evidence/benchmark-smoke-evidence.json",
        "build/evidence/benchmark-smoke.txt",
    ),
)
val writeAcceptanceSummary = tasks.register<WriteJsonFile>("writeAcceptanceSummary") {
    group = "verification"
    dependsOn(acceptanceTestTask, collectAcceptanceEvidence, benchmarkSmoke, verifyAcceptanceEvidence)
    json.set(JsonOutput.toJson(acceptanceSummary) + "\n")
    outputFile.set(evidenceDirectory.map { it.file("acceptance.json") })
}

val acceptance = tasks.register("acceptance") {
    group = "verification"
    description = "Runs the complete clean-build acceptance gate, including benchmark smoke."
    dependsOn(
        acceptanceTestTask,
        benchmarkSmoke,
        collectAcceptanceEvidence,
        verifyAcceptanceEvidence,
        verifyAcceptanceInputs,
        writeAcceptanceSummary,
        writeApiManifest,
        writeModuleManifest,
        checkApiCompatibility,
    )
}

val qualifiedTrialsDirectory = rootProject.layout.projectDirectory.dir("qualified-evidence/trials")
val verifyQualifiedEvidence = tasks.register<VerifyQualifiedEvidence>("verifyQualifiedEvidence") {
    group = "verification"
    description = "Verifies qualified real-platform trial evidence against the pinned profile; fails while any gap remains."
    dependsOn(acceptance)
    profileFile.set(rootProject.layout.projectDirectory.file("docs/testing/qualified-profile.json"))
    trialsDirectory.set(qualifiedTrialsDirectory)
    environmentManifest.set(environmentManifestFile)
    testResultsDirectory.set(evidenceDirectory.map { it.dir("test-results") })
    evidenceFile.set(evidenceDirectory.map { it.file("qualified-acceptance.json") })
    unsupportedPlatformsFile.set(evidenceDirectory.map { it.file("unsupported-platforms.json") })
}

val qualifiedAcceptance = tasks.register("qualifiedAcceptance") {
    group = "verification"
    description = "Runs acceptance and verifies qualified-platform evidence; fails until every applicable cell is qualified."
    dependsOn(acceptance, verifyQualifiedEvidence)
}

fun directDependencies(taskName: String): List<String> {
    val task = tasks.named(taskName).get()
    return task.taskDependencies.getDependencies(task)
        .map { it.path }
        .distinct()
        .sorted()
}

val benchmarkJmhDependencies = benchmarksProject.configurations.named("benchmarkImplementation").get().dependencies
    .filter { it.group == "org.openjdk.jmh" }
    .map { "${it.group}:${it.name}" }
    .sorted()
val apiJmhDependencies = project(":ozimdb-api").configurations.named("runtimeClasspath").get().dependencies
    .filter { it.group == "org.openjdk.jmh" }
    .map { "${it.group}:${it.name}" }
    .sorted()
val buildModel = linkedMapOf<String, Any>(
    "schemaVersion" to 1,
    "buildCacheEnabled" to gradle.startParameter.isBuildCacheEnabled,
    "dependencyVerificationMode" to gradle.startParameter.dependencyVerificationMode.name,
    "dependencyLockingMode" to dependencyLocking.lockMode.get().name,
    "tasks" to listOf(
        ":acceptance",
        ":qualifiedAcceptance",
        ":benchmarkFull",
        ":benchmarkSmoke",
        ":acceptanceTest",
        ":collectAcceptanceEvidence",
        ":writeAcceptanceSummary",
        ":writeBuildModel",
        ":writeEnvironmentManifest",
        ":verifyQualifiedEvidence",
        ":verifyAcceptanceEvidence",
        ":stageBuildSupportToolSources",
        ":writeApiManifest",
        ":writeModuleManifest",
        ":checkApiCompatibility",
        ":updateApiBaseline",
    ).sorted(),
    "acceptanceDependencies" to directDependencies("acceptance"),
    "acceptanceTestDependencies" to (directDependencies("acceptanceTest") + ":writeBuildModel").distinct().sorted(),
    "verifyAcceptanceEvidenceDependencies" to directDependencies("verifyAcceptanceEvidence"),
    "apiCompatibilityDependencies" to directDependencies("checkApiCompatibility"),
    "qualifiedAcceptanceDependencies" to directDependencies("qualifiedAcceptance"),
    "benchmarkFullDependencies" to directDependencies("benchmarkFull"),
    "benchmarkSmokeDependencies" to directDependencies("benchmarkSmoke"),
    "sourceSets" to listOf("main", "test", "acceptanceTest", "benchmark"),
    "benchmarkSmokeForks" to benchmarkSmokeProfile.forks,
    "benchmarkSmokeWarmupIterations" to benchmarkSmokeProfile.warmupIterations,
    "benchmarkSmokeMeasurementIterations" to benchmarkSmokeProfile.measurementIterations,
    "benchmarkFullForks" to benchmarkFullProfile.forks,
    "benchmarkFullWarmupIterations" to benchmarkFullProfile.warmupIterations,
    "benchmarkFullMeasurementIterations" to benchmarkFullProfile.measurementIterations,
    "benchmarkFullGcProfiling" to benchmarkFullProfile.gcProfiling,
    "benchmarkConfidenceIntervalPercent" to benchmarkFullProfile.confidenceIntervalPercent,
    "benchmarkHarnessVersion" to benchmarkHarnessVersion,
    "benchmarkFullParts" to benchmarkFullPartRuns.size,
    "benchmarkJmhDependencies" to benchmarkJmhDependencies,
    "apiJmhDependencies" to apiJmhDependencies,
)
val writeBuildModel = tasks.register<WriteJsonFile>("writeBuildModel") {
    group = "verification"
    description = "Writes the machine-readable build task and source-set model."
    json.set(JsonOutput.toJson(buildModel) + "\n")
    outputFile.set(buildModelFile)
}

acceptanceTestTask.configure {
    dependsOn(writeBuildModel)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

tasks.named<Delete>("clean") {
    dependsOn(subprojects.map { "${it.path}:clean" })
    delete(rootProject.file("buildSrc/build"))
}
