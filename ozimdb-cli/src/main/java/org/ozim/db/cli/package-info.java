/**
 * The {@code ozimdb} command-line entry point.
 *
 * <p>Scope: {@code verify}, {@code export}, and {@code restore} over the
 * shared offline Java API, with deterministic reports on stdout, single-line
 * diagnostics on stderr, and the contracted exit codes 0-4. Compatibility:
 * the command grammar, report shapes, and exit-code mapping are the CLI
 * compatibility contract; the module is an application entry point, not a
 * library. Null policy: arguments are validated before any file is touched
 * and a null element is a usage error made by the launcher contract, never
 * silently accepted. Threading: the entry point is single-threaded.
 * Lifecycle: each invocation opens, operates, and closes one offline facade;
 * no state survives the process. Extension: none at runtime; key material
 * arrives only through the explicit PEM options and failures fail closed.</p>
 */
package org.ozim.db.cli;
