package io.github.samuelkritz.sparkpoint.cli;

import io.github.samuelkritz.sparkpoint.chain.Route;
import io.github.samuelkritz.sparkpoint.status.Assessment;
import io.github.samuelkritz.sparkpoint.status.MissingData;
import io.github.samuelkritz.sparkpoint.status.Reason;
import io.github.samuelkritz.sparkpoint.status.Status;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed;
import io.github.samuelkritz.sparkpoint.status.UpstreamDelayed;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Whether a node or route changed between two evaluations in a way the timeline shows: a reason, or
 * missing data, came or went. The status is worked out from the reasons, so it cannot change on its own.
 *
 * <p>Values that move while the same reasons hold are not a change: a distance, an air-quality index, a
 * delay, or the wording of why data is missing, which can name the time asked for.
 */
final class AssessmentChange {

    /** What is compared: a reason or missing data without the values that move from step to step. */
    private sealed interface Finding {

        record LevelCrossed(String rule, Status level) implements Finding {}

        record Upstream(Route route, UpstreamDelayed.Cause cause) implements Finding {}

        record Missing(String rule) implements Finding {}
    }

    private AssessmentChange() {}

    static boolean between(Assessment before, Assessment now) {
        return !findings(before).equals(findings(now));
    }

    private static Set<Finding> findings(Assessment assessment) {
        return Stream.concat(
                        assessment.reasons().stream().map(AssessmentChange::finding),
                        assessment.missingData().stream().map(MissingData::rule).map(Finding.Missing::new))
                .collect(Collectors.toSet());
    }

    private static Finding finding(Reason reason) {
        return switch (reason) {
            case ThresholdCrossed crossed -> new Finding.LevelCrossed(crossed.rule(), crossed.status());
            case UpstreamDelayed delayed -> new Finding.Upstream(delayed.route(), delayed.cause());
        };
    }
}
