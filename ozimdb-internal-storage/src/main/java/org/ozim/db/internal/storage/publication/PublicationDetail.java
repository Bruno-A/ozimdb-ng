package org.ozim.db.internal.storage.publication;

/**
 * The location of a checkpoint or Manifest failure.
 *
 * <p>Every component is nullable because a failure may be detected before the
 * artifact or sequence is known.</p>
 *
 * @param artifact the database-relative artifact name
 * @param byteOffset the absolute byte offset of the defect
 * @param checkpointSequence the checkpoint generation sequence
 * @param expected the expected value in canonical text
 * @param actual the actual value in canonical text
 */
public record PublicationDetail(
        String artifact, Long byteOffset, Long checkpointSequence, String expected, String actual) {
}
