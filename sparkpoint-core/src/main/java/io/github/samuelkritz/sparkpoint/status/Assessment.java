package io.github.samuelkritz.sparkpoint.status;

import java.util.List;
import java.util.Objects;

/**
 * Everything known about how one node is doing: the reasons it is not clear, and the data that was
 * missing when it was assessed.
 *
 * <p>The status is worked out from the reasons rather than stored beside them, so the two can never
 * disagree.
 *
 * @param reasons     why the node is not clear, in the order the rules produced them; empty if it is
 * @param missingData what the rules needed and did not have; empty if every rule could run
 */
public record Assessment(List<Reason> reasons, List<MissingData> missingData) {

    public Assessment {
        reasons = List.copyOf(Objects.requireNonNull(reasons, "reasons"));
        missingData = List.copyOf(Objects.requireNonNull(missingData, "missingData"));
    }

    /** The most severe status among the reasons, or {@link Status#CLEAR} if there are none. */
    public Status status() {
        Status worst = Status.CLEAR;
        for (Reason reason : reasons) {
            worst = Status.mostSevere(worst, reason.status());
        }
        return worst;
    }

    /** Whether every rule had the data it needed. */
    public boolean isComplete() {
        return missingData.isEmpty();
    }
}
