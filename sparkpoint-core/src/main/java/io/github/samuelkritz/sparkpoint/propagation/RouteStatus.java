package io.github.samuelkritz.sparkpoint.propagation;

import io.github.samuelkritz.sparkpoint.chain.Route;
import io.github.samuelkritz.sparkpoint.status.Assessment;
import io.github.samuelkritz.sparkpoint.status.Status;
import java.util.Objects;

/**
 * How one route is doing, from the route rules alone. A disrupted route delays the node at its end.
 *
 * @param route      the route
 * @param assessment every route rule's reasons and missing data
 */
public record RouteStatus(Route route, Assessment assessment) {

    public RouteStatus {
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(assessment, "assessment");
    }

    public Status status() {
        return assessment.status();
    }
}
