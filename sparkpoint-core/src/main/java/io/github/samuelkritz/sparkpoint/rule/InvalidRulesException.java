package io.github.samuelkritz.sparkpoint.rule;

import java.util.List;

/**
 * Thrown when a rules file cannot be used. Carries every problem found, not just the first, so a
 * user can fix the file in one pass.
 */
public final class InvalidRulesException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    // Exceptions are Serializable, but List is not guaranteed to be. SparkPoint never serializes
    // exceptions, and the full text of every problem is in the message, so nothing is lost.
    private final transient List<String> problems;

    InvalidRulesException(List<String> problems) {
        super("invalid rules file (" + problems.size() + (problems.size() == 1 ? " problem" : " problems") + "): "
                + String.join("; ", problems));
        this.problems = List.copyOf(problems);
    }

    /** Every problem found: shape problems in file order, impossible thresholds in rule order. */
    public List<String> problems() {
        return problems;
    }
}
