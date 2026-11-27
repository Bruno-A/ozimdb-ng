package org.ozim.db.api.index;

/**
 * The supported index shapes.
 *
 * <p>This enum is additive within OZimDB 1.x; callers must not assume exhaustive switches remain
 * exhaustive.</p>
 */
public enum IndexKind {
    SINGLE_FIELD,
    COMPOSITE,
    FULL_TEXT
}
