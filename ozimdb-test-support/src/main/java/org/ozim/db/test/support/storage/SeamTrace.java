package org.ozim.db.test.support.storage;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The observable trace of the durable-storage operations one engine open
 * performed.
 *
 * <p>It exists so a fixture module that cannot read the production seam package
 * can still assert the ordering: the fixture asks {@link EngineSeamInjection}
 * for a trace, opens the database, and reads the recorded kinds and artifacts
 * without ever naming a seam type.</p>
 */
public final class SeamTrace {

    private final AtomicReference<RecordingDurableStorage> recorder;

    SeamTrace(AtomicReference<RecordingDurableStorage> recorder) {
        this.recorder = recorder;
    }

    /**
     * Tells whether the trace is attached to an engine open.
     *
     * @return {@code true} once the engine built its seam
     */
    public boolean isAttached() {
        return recorder.get() != null;
    }

    /**
     * Returns the recorded operation count.
     *
     * @return the operation count
     * @throws IllegalStateException when the trace has not been attached to an open yet
     */
    public int size() {
        return operations().size();
    }

    /**
     * Returns one operation kind name.
     *
     * @param index the operation index
     * @return the kind name, for example {@code WRITE} or {@code ATOMIC_MOVE}
     */
    public String kind(int index) {
        return operations().get(index).kind().name();
    }

    /**
     * Returns one operation artifact file name.
     *
     * @param index the operation index
     * @return the file name
     */
    public String artifactName(int index) {
        return operations().get(index).artifactName();
    }

    /**
     * Returns one operation artifact path.
     *
     * @param index the operation index
     * @return the absolute artifact path text
     */
    public String artifact(int index) {
        return operations().get(index).artifact().toString();
    }

    /**
     * Returns one operation offset.
     *
     * @param index the operation index
     * @return the offset, or {@code null} when the operation has none
     */
    public Long offset(int index) {
        return operations().get(index).offset();
    }

    /**
     * Returns the ordered kind names.
     *
     * @return the immutable kind list
     */
    public List<String> kinds() {
        return operations().stream().map(operation -> operation.kind().name()).toList();
    }

    /** Pauses the next matching durable operation before it takes effect. */
    public void pauseNext(String kind, String artifactFragment) {
        recorder().pauseNext(RecordingDurableStorage.Kind.valueOf(kind), artifactFragment);
    }

    /** Waits until the armed operation is paused. */
    public void awaitPaused() throws InterruptedException {
        recorder().awaitPaused();
    }

    /** Releases the paused durable operation. */
    public void resumePaused() {
        recorder().resumePaused();
    }

    /** Fails matching operations before they take effect. */
    public void failBeforeNext(String kind, String artifactFragment, int occurrences) {
        recorder().failBeforeNext(RecordingDurableStorage.Kind.valueOf(kind), artifactFragment, occurrences);
    }

    /** Fails matching operations after they take effect. */
    public void failAfterNext(String kind, String artifactFragment, int occurrences) {
        recorder().failAfterNext(RecordingDurableStorage.Kind.valueOf(kind), artifactFragment, occurrences);
    }

    private RecordingDurableStorage recorder() {
        RecordingDurableStorage recording = recorder.get();
        if (recording == null) {
            throw new IllegalStateException("The seam trace is not attached to an engine open yet");
        }
        return recording;
    }

    private List<RecordingDurableStorage.Operation> operations() {
        return recorder().operations();
    }
}
