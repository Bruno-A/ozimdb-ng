package org.ozim.db.api.history;

import java.time.Instant;
import org.ozim.db.api.TransactionId;

/**
 * Closed selector for one committed point in database history.
 *
 * <p>Resolution is performed by a later History/Audit milestone. Transaction zero
 * selects genesis; a timestamp selects the greatest commit at or before the
 * requested instant.</p>
 */
public sealed interface HistoryTarget permits HistoryTarget.AtTransaction, HistoryTarget.AtOrBefore {
    /**
     * Selects an exact committed transaction, including genesis.
     *
     * @param transactionId a non-null transaction identity
     * @return a transaction target
     * @throws IllegalArgumentException if {@code transactionId} is null
     */
    static HistoryTarget atTransaction(TransactionId transactionId) {
        return new AtTransaction(transactionId);
    }

    /**
     * Selects the latest commit at or before an instant.
     *
     * @param instant a non-null instant
     * @return a timestamp target
     * @throws IllegalArgumentException if {@code instant} is null
     */
    static HistoryTarget atOrBefore(Instant instant) {
        return new AtOrBefore(instant);
    }

    /**
     * Exact transaction selector.
     *
     * @param transactionId a non-null transaction identity
     */
    record AtTransaction(TransactionId transactionId) implements HistoryTarget {
        public AtTransaction {
            if (transactionId == null) {
                throw new IllegalArgumentException("History transaction cannot be null");
            }
        }
    }

    /**
     * Timestamp selector.
     *
     * @param instant a non-null instant
     */
    record AtOrBefore(Instant instant) implements HistoryTarget {
        public AtOrBefore {
            if (instant == null) {
                throw new IllegalArgumentException("History instant cannot be null");
            }
        }
    }
}
