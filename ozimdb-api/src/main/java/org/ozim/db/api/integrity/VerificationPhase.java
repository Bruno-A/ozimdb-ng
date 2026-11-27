package org.ozim.db.api.integrity;

/**
 * Ordered verification phase in which an issue was observed.
 */
public enum VerificationPhase {
    CONFIGURATION,
    MANIFEST,
    CHECKPOINT,
    SEGMENT,
    RECORD,
    COMMIT,
    CHAIN,
    KEY
}
