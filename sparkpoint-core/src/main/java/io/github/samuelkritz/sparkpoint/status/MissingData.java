package io.github.samuelkritz.sparkpoint.status;

import java.util.Objects;

/**
 * A rule could not run at a node because data it needs was not there, for example no air monitor
 * nearby. Missing data never changes a node's status; it is shown beside it, so that a node nobody
 * can see into is never presented as plainly clear.
 *
 * @param rule the name of the rule that needed the data
 * @param what what was missing, in words the user can act on
 */
public record MissingData(String rule, String what) {

    public MissingData {
        Objects.requireNonNull(rule, "rule");
        Objects.requireNonNull(what, "what");
        if (rule.isBlank()) {
            throw new IllegalArgumentException("missing data must name the rule that needed it");
        }
        if (what.isBlank()) {
            throw new IllegalArgumentException("missing data must say what is missing");
        }
    }
}
