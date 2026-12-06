package org.ozim.db.examples.model;

/**
 * A mutable POJO model that supports a persisted cycle.
 *
 * <p>A supported cycle must contain a POJO shell with no persisted final field,
 * because hydration reconstructs a POJO through its no-argument constructor
 * followed by field writes.</p>
 */
public final class Node {

    private String label;
    private Node next;

    /** Creates an empty node for hydration. */
    public Node() {
    }

    /**
     * Creates a node with a label.
     *
     * @param label the node label
     */
    public Node(String label) {
        this.label = label;
    }

    /**
     * Returns the node label.
     *
     * @return the label
     */
    public String label() {
        return label;
    }

    /**
     * Sets the node label.
     *
     * @param label the new label
     */
    public void setLabel(String label) {
        this.label = label;
    }

    /**
     * Returns the next node.
     *
     * @return the next node, or {@code null}
     */
    public Node next() {
        return next;
    }

    /**
     * Sets the next node.
     *
     * @param next the new next node
     */
    public void setNext(Node next) {
        this.next = next;
    }
}
