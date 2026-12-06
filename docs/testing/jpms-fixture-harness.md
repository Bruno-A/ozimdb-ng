# JPMS Fixture Harness

Status: normative technique, verified on OpenJDK 17.0.21.1 (2026-12-06).
Owner: the Foundation JPMS acceptance tests under
`src/acceptanceTest/java/org/ozimdb/jpms`.

The acceptance suite runs on the class path, because it reaches package-private
members with `setAccessible` and shares packages with the API. Real module-path
behaviour is therefore proven in child JVMs, not in the suite's own process.

## Technique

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
