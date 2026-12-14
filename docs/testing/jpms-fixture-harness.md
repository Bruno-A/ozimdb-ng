# JPMS Fixture Harness

Status: normative technique, verified on OpenJDK 17.0.21.1 (2026-12-06).
Owner: the Foundation JPMS acceptance tests under
`src/acceptanceTest/java/org/ozimdb/jpms`.

The acceptance suite runs on the class path, because it reaches package-private
members with `setAccessible` and shares packages with the API. Real module-path
behaviour is therefore proven in child JVMs, not in the suite's own process.

## The engine provider needs a module path

No module ships a `META-INF/services` descriptor for `EngineProvider`, so the
service is resolved by the module system alone. A **class-path consumer cannot
open a database**: `ServiceLoader` finds no provider and the open fails with
`INVALID_CONFIGURATION`. Every consumer of the public API therefore runs on a
real module path — the acceptance fixtures, the class-path application
fixtures, and the JMH benchmarks alike. The benchmark task puts the project
jars on the module path and keeps only the benchmark classes and JMH itself on
the class path.

The same module path also carries the **qualified exports**: a class-path
consumer reads an unqualified exported package, but a package that is
qualified-exported to the engine and to test support — the durable-storage seam
among them — stays invisible to it and fails with `IllegalAccessError`.

## Running one fixture outside the suite

The fixture sources are inline text blocks inside the acceptance suite, so a
scenario can otherwise only be reached through a JUnit run. The `runFixture`
task compiles one inline fixture and runs it in a child JVM on the real module
path, which is the fast way to exercise a scenario while building it:

```bash
./gradlew runFixture -Pfixture=crash -Pargs="NONE tx-begin-force-before run"
```

The fixture names are `checkpoint`, `creation`, `crash`, `graphintegrity`, `graphschema`, `hydration`,
`lease`, `recovery`, `swmr`, and `tracer`. The workspace directory becomes the fixture's
first argument, exactly as in a test — and for the fixtures whose first argument
is a database directory (`checkpoint`, `creation`, `graphintegrity`, `graphschema`, `hydration`, `lease`,
`recovery`, `swmr`, `tracer`), the first argument is `<workspace>/database`,
which does not exist
yet, because open creates the database directory (see the directory contract
below). The crash fixture is the exception: it takes the workspace root and
creates its own case directories under it. The task clears the workspace
before every run. The
task prints the fixture's `key=value` output and fails on a nonzero exit code
or a missing `scenario.ok=true` marker. Compiler errors in a fixture scenario
name the generated copy under `build/fixture-run/fixture/classes-sources/<fixture>/…`,
not the inline text block: open that file to locate the reported line, then
edit the matching method in the suite's `*FixtureSources` class.

## Technique

- Inline fixture sources are Java text blocks, and the outer block processes escapes: a nested `"""` ends the block, and a fixture string containing `\n` or `\"` needs the doubled form (`\\n`, `\\\"`) in the host file. Runtime-compiled variant sources inside a fixture `Main` (ticket 15's final-`Doc` rebind probe) dodge the issue with concatenated lines instead.

- Compile each fixture module at test time with
  `ToolProvider.getSystemJavaCompiler()`, `--release 17`, and
  `--module-path <the built jars>`. Fail loudly when no compiler is present: the
  gate forbids silent skips.
- Run every scenario as a child JVM:
  `<java17> --module-path <jars> --module <fixture>/<MainClass>`.
  The executable comes from the `ozimdb.javaExecutable` system property, which
  the build wires to the Java 17 toolchain launcher.
- Fixtures report through `key=value` lines on stdout. Assert properties, not
  whole transcripts, so a fixture may print more without breaking a test.
  Fixture stdout reaches the failure message only when the fixture crashes
  (exit-code dump): to debug a wrong property on a succeeding fixture, throw
  from the `Main` with the diagnostic in the message, or assert probe
  properties — ticket 16 lost several rounds to invisible property output.
- Simulate Windows with `-Dos.name="Windows 11"` on the child JVM. The runtime
  file system stays native, so "the directory was not created" remains a real
  assertion rather than a mock.

## Verified facts

These cost probe rounds to establish and are stable for Java 17.

- `ModuleLayer` is in `java.lang`, not `java.lang.module`.
- The static factories are
  `defineModules(Configuration, List<ModuleLayer>, Function<Module, ClassLoader>)`
  and `defineModulesWithOneLoader(Configuration, List<ModuleLayer>, ClassLoader)`.
  The two-argument forms are instance methods.
- `ModuleFinder.of(javaHome)` does not expose the system modules. Resolve against
  the boot layer, or resolve only modules whose parents need no finder.
- `ServiceLoader.load` throws `ServiceConfigurationError` ("module X does not
  declare `uses`") when the **calling** module lacks the `uses` directive. The
  use belongs to the module that calls the loader, not to the module that
  declares the service.
- `ServiceLoader` locates and instantiates providers declared in a
  **non-exported** package of a named module. The provider class must be public
  with a public no-argument constructor.
- Only a module named `ozimdb.internal.engine` can implement a type
  qualified-exported `to ozimdb.internal.engine`. A fixture may take that name in
  a child JVM, leaving the real jar off the module path, to stage zero, one, or
  several providers.
- `Module.addOpens(pkg, other)` succeeds when `pkg` is already open to the
  **caller's** module and throws `IllegalCallerException` otherwise. That is the
  mechanism behind API-mediated opening: check `isOpen(pkg, apiModule)` first and
  keep the exception as the safety net.
- `MethodHandles.privateLookupIn` inside the target's own module reaches
  package-private constructors and methods with no `opens` directive. That is how
  the API-internal bridge stays invisible to the public surface.
- Loading the same class twice through two `URLClassLoader`s needs a bootstrap
  (null) parent. A platform parent delegates module-visible names to the system
  loader, so both copies collapse into the module-path class and stop being
  distinct (verified by the ticket 13 loaders scenario; the model classes must
  have no dependencies beyond `java.base` under a bootstrap parent).
- A child-of-boot module layer recipe: resolve with
  `Configuration.resolveAndBind(finder, List.of(ModuleLayer.boot().configuration()), finder, roots)`,
  then `ModuleLayer.defineModulesWithOneLoader(configuration, List.of(ModuleLayer.boot()), loader)`
  — the static factory returns a `Controller`, so call `.layer()` on it. Two
  layers defined this way load distinct copies of the same binary name. The
  instance forms take module-name collections instead and do not accept a
  `Configuration`.

## Storage fixtures: taking the engine's module name

The version-1 mutation log is qualified-exported to `ozimdb.internal.engine`
only, so a test that must read it has to *be* the engine. The mutation-log
fixture does exactly that.

- `src/logFixture/java` is a real source set compiled with
  `modularity.inferModulePath`, and its descriptor declares
  `module ozimdb.internal.engine { requires ozimdb.api; requires
  ozimdb.internal.schema; requires ozimdb.internal.storage; requires
  ozimdb.internal.crypto; requires ozimdb.test.support; }`.
- The acceptance test passes the compiled fixture directory plus every project
  module except `ozimdb-internal-engine`, `ozimdb`, `ozimdb-cli`, and
  `ozimdb-examples` on `--module-path`, so exactly one module owns the name.
- The fixture reads the production seam, the version-1 log, the integrity
  primitives, the scalar schema and value codec, and the fault-driver vocabulary
  through those real qualified exports. It builds the log directly, because
  durable creation does not exist yet.
- The fixture prints raw `key=value` lines, including full segment hex. The
  acceptance tests decode those bytes and assert the storage contract itself, so
  no production codec is reused to produce an expected value.
- The fixture takes the Integrity Mode under test as its third argument and
  commits every fixture transaction with the extension that mode requires, so
  one scenario runs in `NONE`, `HASH_CHAIN`, and `SIGNED_HASH_CHAIN` and keeps
  the same outcome in each.
- Two small big-endian decoders exist on purpose: one in the fixture, which needs
  to read and patch frame lengths and CRCs to build corrupt artifacts, and one in
  the acceptance suite, which parses the printed hex. They run in different
  module layers and cannot share code without a test-only export, and neither is
  the production codec.

`ozimdb.logFixtureClasses` carries the compiled fixture directory from the build
to the test, next to the existing `ozimdb.module.*` artifact properties.

## Class-path application fixtures

A fixture **application** runs on the class path while the module under test
stays on the real module path:

```text
<java17> --module-path <the built jars> --add-modules ALL-MODULE-PATH \
         --class-path <the compiled fixture> <main class> <arguments>
```

Use this whenever the fixture's method signatures name a type from a package
qualified-exported to the engine or test-support, for example the durable-storage
seam or the test-support façade. A module-path main class in that position fails
with the misleading `Could not find or load main class ... in module ...`,
because the launcher resolves the class through the module and returns null when
a referenced type is not readable from the fixture's module. The class-path form
keeps the engine's single JPMS service resolution on the real module path while
the fixture itself reads the test-support façade. `CreationFixture` and
`CreationFixtureSources` under `src/acceptanceTest/java/org/ozimdb/storage` are
the reference.

An application fixture that exercises an integrity mode reads it from its
options as `mode=NONE`, `mode=HASH_CHAIN`, or `mode=SIGNED_HASH_CHAIN`, and the
suite that drives it gives every mode its own database directory: a database
created in one mode is not a database the next mode may open. A fixture that
reopens a directory it created earlier signs with a fixed key, because a later
open has to verify the genesis that key signed. Fixtures compile as separate
modules and cannot share a class through the test class path, so every fixture
that signs adds the shared `SigningKeySource` file and content to its
`sources()` map — one fixed key for all of them, which also keeps the retained
evidence byte-for-byte reproducible.

- **Directory contract for open.** Open *creates* the database directory
  itself, but its parent must already exist (creating the parent chain first
  is the caller's job), and a directory that already exists empty is
  `INVALID_DATABASE_DIRECTORY`, not a creation target. A suite that builds a
  per-mode directory therefore creates the mode's parent directory and passes
  the not-yet-existing `database` path under it.
- **Two-process fixtures loop manually.** `ApplicationFixtureModes` runs one
  fixture process per mode, so it cannot drive a case where two processes
  share one database directory (the subprocess lease layer: a holder and a
  contender, or a killed holder and its successor). Such a suite loops
  `IntegrityModes.ALL` itself, giving every mode its own directory and
  passing the same mode to every process that opens it — in signed mode the
  successor verifies the holder's genesis with the same fixed key.

## Fixture module names

A fixture may take a module name only when no module that fixture requires
requires that name back. `ozimdb.test.support` therefore must not require a
module whose name a fixture takes: the mutation-log fixture takes
`ozimdb.internal.engine` on its module path, so a test-support dependency on the
engine closes a module cycle (`cyclic dependence involving
ozimdb.test.support`). The test-side seam decoration registry lives in
`org.ozim.db.internal.storage.seam` for exactly that reason; the fixture-name
rule is recorded here rather than enforced by a build task because javac already
fails the cycle, only with a less useful message.

## Fixture failure policy

A fixture that exits nonzero, or that does not print `scenario.ok=true`, fails
the test with the captured child output. A fixture that does not finish within
`ozimdb.fixtureTimeoutSeconds` (default 120) is killed and fails the test; the
self-test is `ModulePathProcessAcceptanceTest`. There is no skip path.
