package org.ozim.db.internal.engine;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;

/**
 * The in-process fair lock that excludes a second owner inside one JVM.
 *
 * <p>One fair {@link Semaphore} with a single permit is retained per normalized
 * database path while it has holders or waiters, so a timed-out waiter never
 * leaks an entry. A semaphore, unlike a {@link java.util.concurrent.locks.ReentrantLock},
 * can be released from a different thread, which the close contract requires:
 * any of several concurrent close callers may be the one that proves the release.
 * The lock is released last, after the OS Directory Lease is proven released.</p>
 */
final class FairDirectoryLocks {

    private static final Map<Path, Entry> LOCKS = new HashMap<>();

    private FairDirectoryLocks() {
    }

    /**
     * Retains the entry of a path, incrementing its reference count.
     *
     * @param key the normalized database path
     * @return the retained entry
     */
    static Entry retain(Path key) {
        synchronized (LOCKS) {
            Entry entry = LOCKS.computeIfAbsent(key, ignored -> new Entry());
            entry.references++;
            return entry;
        }
    }

    /**
     * Drops one reference of a path and removes the entry at zero.
     *
     * @param key the normalized database path
     */
    static void discard(Path key) {
        synchronized (LOCKS) {
            Entry entry = LOCKS.get(key);
            if (entry == null) {
                return;
            }
            entry.references--;
            if (entry.references == 0) {
                LOCKS.remove(key);
            }
        }
    }

    /**
     * One retained fair lock.
     */
    static final class Entry {

        private final Semaphore permit = new Semaphore(1, true);
        private int references;

        private Entry() {
        }

        Semaphore permit() {
            return permit;
        }
    }
}
