package org.ozim.db.api.config;

/**
 * Stable reasons a durability profile cannot publish on the current platform.
 */
public enum DurabilityUnsupportedReason {
    /**
     * The current Windows environment cannot provide strict directory sync.
     */
    WINDOWS_DIRECTORY_SYNC_UNAVAILABLE
}
