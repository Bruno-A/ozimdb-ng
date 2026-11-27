package org.ozim.db.api.query;

/**
 * An immutable explicit sort key.
 *
 * @param <T> the model type
 */
public final class Sort<T> {

    /** Sort direction. */
    public enum Direction {
        ASC,
        DESC
    }

    private final FieldRef<T, ?> field;
    private final Direction direction;

    Sort(FieldRef<T, ?> field, Direction direction) {
        if (field == null || direction == null) {
            throw new IllegalArgumentException("Sort field and direction cannot be null");
        }
        this.field = field;
        this.direction = direction;
    }

    /**
     * Returns the unbound field reference for this key.
     *
     * @return the field reference
     */
    public FieldRef<T, ?> field() {
        return field;
    }

    /**
     * Returns the sort direction.
     *
     * @return the direction
     */
    public Direction direction() {
        return direction;
    }
}
