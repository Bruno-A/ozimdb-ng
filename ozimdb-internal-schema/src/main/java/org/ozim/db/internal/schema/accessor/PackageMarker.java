package org.ozim.db.internal.schema.accessor;

/**
 * The public anchor of the accessor-normalization package.
 *
 * <p>The engine names this type to identify the module that owns deep reflective
 * access. The API delegates {@code Module.addOpens} to that module, so the
 * anchor is the single place where the reflective target is resolved.</p>
 */
public final class PackageMarker {

    private PackageMarker() {
    }
}
