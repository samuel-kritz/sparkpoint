package io.github.samuelkritz.sparkpoint.propagation;

import java.util.Objects;
import java.util.OptionalDouble;

/**
 * How much of the chain is affected: the number of nodes at each status, and the longest delay.
 *
 * <p>Affected means goods are actually late or stopped: delayed or disrupted. A node on watch is
 * counted, but not as affected, in line with WATCH not spreading downstream.
 *
 * @param nodes             every node in the chain
 * @param disrupted         nodes that are disrupted
 * @param delayed           nodes that are delayed
 * @param watch             nodes on watch
 * @param clear             nodes that are clear
 * @param incomplete        nodes, at any status, where some rule lacked the data it needed
 * @param longestDelayHours the longest estimated delay at any node, or empty if nothing is delayed
 */
public record ChainImpact(
        int nodes, int disrupted, int delayed, int watch, int clear, int incomplete, OptionalDouble longestDelayHours) {

    public ChainImpact {
        Objects.requireNonNull(longestDelayHours, "longestDelayHours");
        if (disrupted + delayed + watch + clear != nodes) {
            throw new IllegalArgumentException("every node must be counted at exactly one status");
        }
    }

    /** The nodes whose goods are late or stopped. */
    public int affected() {
        return disrupted + delayed;
    }
}
