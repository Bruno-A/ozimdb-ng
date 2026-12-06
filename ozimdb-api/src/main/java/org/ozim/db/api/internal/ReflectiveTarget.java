package org.ozim.db.api.internal;

/**
 * The internal contract through which an engine provider names the module that
 * performs deep reflective access.
 *
 * <p>The API delegates {@code Module.addOpens} to this module so that a model
 * package opened to {@code ozimdb.api} becomes reachable for the internal
 * schema module that owns hydration and accessor normalization. This is part of
 * the single engine bootstrap, not a second service: no {@code ServiceLoader}
 * lookup ever resolves this type.</p>
 *
 * <p>This type is not compatibility API. It is qualified-exported only to
 * {@code ozimdb.internal.engine}.</p>
 */
public interface ReflectiveTarget {

    /**
     * Returns the module that owns deep reflective access.
     *
     * @return the reflective target module, never {@code null}
     */
    Module reflectiveTargetModule();
}
