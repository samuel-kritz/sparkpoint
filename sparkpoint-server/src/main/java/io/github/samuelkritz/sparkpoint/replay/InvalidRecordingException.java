package io.github.samuelkritz.sparkpoint.replay;

import java.util.List;

/**
 * Thrown when a recording folder cannot be used. Carries every problem found, not just the first, so
 * the folder can be fixed in one pass.
 */
public final class InvalidRecordingException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    // Exceptions are Serializable, but List is not guaranteed to be. SparkPoint never serializes
    // exceptions, and the full text of every problem is in the message, so nothing is lost.
    private final transient List<String> problems;

    InvalidRecordingException(List<String> problems) {
        super("invalid recording (" + problems.size() + (problems.size() == 1 ? " problem" : " problems") + "): "
                + String.join("; ", problems));
        this.problems = List.copyOf(problems);
    }

    /** Every problem found, each starting with the file it is in: the manifest, then each CSV file. */
    public List<String> problems() {
        return problems;
    }
}
