package io.github.samuelkritz.sparkpoint.rule;

import io.github.samuelkritz.sparkpoint.chain.Node;
import io.github.samuelkritz.sparkpoint.status.Assessment;

/** A rule about a single place in the chain. */
public interface NodeRule {

    /** The rule's name as the user sees it, used in every reason and gap it reports. */
    String name();

    /**
     * Judges one node against the observations. The result holds at most this rule's reasons and
     * missing data; combining rules is the caller's job.
     */
    Assessment evaluate(Node node, Observations observations);
}
