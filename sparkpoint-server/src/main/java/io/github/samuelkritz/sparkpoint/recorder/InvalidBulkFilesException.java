package io.github.samuelkritz.sparkpoint.recorder;

import java.util.List;

/**
 * Thrown when a recording cannot be made from the bulk files given. Carries every problem found, not
 * just the first, so they can be fixed in one pass.
 */
public final class InvalidBulkFilesException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    // Exceptions are Serializable, but List is not guaranteed to be. SparkPoint never serializes
    // exceptions, and the full text of every problem is in the message, so nothing is lost.
    private final transient List<String> problems;

    InvalidBulkFilesException(List<String> problems) {
        super("invalid bulk files (" + problems.size() + (problems.size() == 1 ? " problem" : " problems") + "): "
                + String.join("; ", problems));
        this.problems = List.copyOf(problems);
    }

    /** Every problem found, each starting with the file it is in. */
    public List<String> problems() {
        return problems;
    }
}
