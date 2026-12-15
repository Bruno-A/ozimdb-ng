package org.ozim.db.api.index;

import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.LifecycleException;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.exception.TransactionException;

/**
 * Transactional runtime index-definition operations.
 *
 * <p>A write transaction binds definitions to its schema snapshot. Definitions and drops become
 * durable only when that transaction commits. A schema commit in the same transaction
 * automatically drops, whole, every index whose structural definition cannot remain valid
 * against the final target descriptor; valid definitions keep their Index IDs.</p>
 */
public interface IndexRegistry {

    /**
     * Defines an index in the current write transaction.
     *
     * <p>The definition binds eagerly against the transaction's staged schema generation: every
     * declared accessor must resolve to a persisted field, ordered kinds require
     * ordered-eligible persisted types with distinct fields, and full text requires a persisted
     * {@code STRING} field with a registered tokenizer. Duplicate logical definitions remain
     * independent under distinct Index IDs. The definition becomes durable only when the
     * transaction commits; a rollback discards it whole and its provisional Index ID may be
     * reused by a later transaction.</p>
     *
     * @param definition the non-null definition
     * @return the structural index identity
     * @throws IllegalArgumentException if {@code definition} is null
     * @throws SchemaException with {@link ErrorCode#INVALID_INDEX_DEFINITION} for an ineligible
     *         field type, a duplicate composite field, or an unregistered full-text tokenizer;
     *         with {@link ErrorCode#FIELD_NOT_PERSISTED} when an accessor does not resolve to a
     *         persisted field; with {@link ErrorCode#AMBIGUOUS_FIELD_BINDING},
     *         {@link ErrorCode#UNSUPPORTED_FIELD_ACCESSOR}, or
     *         {@link ErrorCode#MODULE_NOT_OPEN} for an accessor that cannot bind; with
     *         {@link ErrorCode#CLASS_NOT_REGISTERED} when the owning type is not registered; or
     *         with {@link ErrorCode#INDEX_ID_EXHAUSTED} when no Index ID remains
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
     * <p>The drop becomes durable only when the transaction commits. Dropping a definition
     * staged earlier in the same transaction emits no durable record and does not commit its
     * provisional Index ID.</p>
     *
     * @param indexId the non-null index identity
     * @throws IllegalArgumentException if {@code indexId} is null
     * @throws SchemaException with {@link ErrorCode#INVALID_INDEX_DEFINITION} when {@code indexId}
     *         does not identify a live index in this transaction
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
