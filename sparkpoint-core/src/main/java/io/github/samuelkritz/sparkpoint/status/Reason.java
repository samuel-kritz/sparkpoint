package io.github.samuelkritz.sparkpoint.status;

/**
 * Why a node is not {@link Status#CLEAR}. Every non-clear status carries at least one, so the user
 * can always see what caused it.
 */
public sealed interface Reason permits ThresholdCrossed, UpstreamDelayed {

    /** The status this reason on its own would give the node. */
    Status status();
}
