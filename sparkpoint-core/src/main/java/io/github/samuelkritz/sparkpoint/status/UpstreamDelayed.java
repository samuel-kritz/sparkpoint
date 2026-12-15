package io.github.samuelkritz.sparkpoint.status;

import io.github.samuelkritz.sparkpoint.chain.Route;
import java.util.Objects;

/**
 * Goods reach a node late because of a problem upstream: the node an inbound route starts from is
 * disrupted or delayed, or the route itself is disrupted. Always {@link Status#DELAYED}.
 *
 * <p>The delay is the time to re-ship from the furthest problem upstream along this route: the
 * hours each route on the way adds if cut off ({@link Route#delayIfCutOffHours()}), added up. It is
 * a lower bound for planning, not a prediction of when the problem ends.
 *
 * @param route      the inbound route the problem arrives by
 * @param cause      what is wrong on that route
 * @param delayHours the estimated delay through this route; zero or more
 */
public record UpstreamDelayed(Route route, Cause cause, double delayHours) implements Reason {

    /** What is wrong on the inbound route. */
    public enum Cause {
        /** The node the route starts from is disrupted. */
        UPSTREAM_DISRUPTED,
        /** The node the route starts from is itself delayed by something further upstream. */
        UPSTREAM_DELAYED,
        /** The route itself is disrupted, for example by a fire beside it. */
        ROUTE_DISRUPTED
    }

    public UpstreamDelayed {
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(cause, "cause");
        // Negated so that NaN, which fails every comparison, is rejected too.
        if (!(delayHours >= 0.0 && delayHours < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("a delay must be zero or more hours, but was " + delayHours);
        }
    }

    @Override
    public Status status() {
        return Status.DELAYED;
    }
}
