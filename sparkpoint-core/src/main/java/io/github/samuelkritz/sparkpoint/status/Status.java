package io.github.samuelkritz.sparkpoint.status;

/**
 * How badly a node is affected, from least to most severe. The declaration order is the severity
 * order, so do not reorder these.
 */
public enum Status {
    /** Nothing found that affects the node. */
    CLEAR,
    /** A lower threshold was crossed, for example a fire inside the watch radius. Does not spread downstream. */
    WATCH,
    /** Something upstream is disrupted or delayed, so goods will arrive late. */
    DELAYED,
    /** An upper threshold was crossed at the node itself. */
    DISRUPTED;

    /** Whether this status is strictly worse than {@code other}. */
    public boolean isMoreSevereThan(Status other) {
        return compareTo(other) > 0;
    }

    /** The worse of two statuses. */
    public static Status mostSevere(Status first, Status second) {
        return second.isMoreSevereThan(first) ? second : first;
    }
}
