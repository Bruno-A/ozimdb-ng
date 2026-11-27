package org.ozim.db.api.index;

/**
 * Transactional runtime index-definition operations.
 *
 * <p>A write transaction binds definitions to its schema snapshot. Definitions and drops become
 * durable only when that transaction commits.</p>
 */
public interface IndexRegistry {

    /**
     * Defines an index in the current write transaction.
     *
     * @param definition the non-null definition
     * @return the structural index identity
     */
    IndexId define(IndexDefinition definition);

    /**
     * Drops an index in the current write transaction.
     *
     * @param indexId the non-null index identity
     */
    void drop(IndexId indexId);
}
