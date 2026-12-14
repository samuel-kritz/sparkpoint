package io.github.samuelkritz.sparkpoint.status;

import io.github.samuelkritz.sparkpoint.observation.Observation;
import java.util.Objects;

/**
 * A rule found an observation that crosses one of its thresholds at a node.
 *
 * @param rule      the name of the rule, as the user sees it
 * @param status    {@link Status#WATCH} for a lower threshold, {@link Status#DISRUPTED} for an upper one
 * @param evidence  the detection or reading that crossed it
 * @param measured  the value the rule measured, for example the distance to the fire
 * @param threshold the limit that value crossed
 * @param unit      the unit of both {@code measured} and {@code threshold}
 */
public record ThresholdCrossed(
        String rule, Status status, Observation evidence, double measured, double threshold, Unit unit)
        implements Reason {

    /** What {@code measured} and {@code threshold} are counted in. */
    public enum Unit {
        KILOMETRES,
        AQI
    }

    public ThresholdCrossed {
        Objects.requireNonNull(rule, "rule");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(evidence, "evidence");
        Objects.requireNonNull(unit, "unit");
        if (rule.isBlank()) {
            throw new IllegalArgumentException("a reason must name its rule");
        }
        // Rules on a node only ever raise WATCH or DISRUPTED; DELAYED comes from upstream nodes.
        if (status != Status.WATCH && status != Status.DISRUPTED) {
            throw new IllegalArgumentException("a crossed threshold means WATCH or DISRUPTED, not " + status);
        }
        requireFinite("measured", measured);
        requireFinite("threshold", threshold);
    }

    private static void requireFinite(String name, double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(name + " must be a real number, but was " + value);
        }
    }
}
