package org.ozim.db.api.index;

import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.LifecycleException;
import org.ozim.db.api.exception.TransactionException;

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
     * @throws UnsupportedOperationException until the Query/Index milestone implements index definitions
     * @throws TransactionException with {@link ErrorCode#TRANSACTION_POISONED}
     *         after an ambiguous durable outcome; close and reopen the database
     *         to reconcile it
     * @throws LifecycleException with {@link ErrorCode#TRANSACTION_CLOSED} after the
     *         owning write transaction closed, or with
     *         {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION} when called from a
     *         thread other than the one that started it
     */
    IndexId define(IndexDefinition definition);

    /**
     * Drops an index in the current write transaction.
     *
     * @param indexId the non-null index identity
     * @throws UnsupportedOperationException until the Query/Index milestone implements index definitions
     * @throws TransactionException with {@link ErrorCode#TRANSACTION_POISONED}
     *         after an ambiguous durable outcome; close and reopen the database
     *         to reconcile it
     * @throws LifecycleException with {@link ErrorCode#TRANSACTION_CLOSED} after the
     *         owning write transaction closed, or with
     *         {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION} when called from a
     *         thread other than the one that started it
     */
    void drop(IndexId indexId);
}
