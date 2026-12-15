package io.github.samuelkritz.sparkpoint.chain;

import java.util.Objects;
import java.util.OptionalDouble;

/**
 * Goods flow from one node to another: {@code to} depends on {@code from}.
 *
 * <p>A route is identified by its two ends: a chain may not list the same two ends twice, whatever
 * times they are given.
 *
 * @param from         the upstream node
 * @param to           the downstream node
 * @param transitHours how long goods normally take on this route; zero or more
 * @param delayHours   the user's own estimate of how late goods at {@code to} will be if this route,
 *                     or the node it starts from, is cut off, used in place of the transit time; empty
 *                     to use the transit time
 */
public record Route(NodeId from, NodeId to, double transitHours, OptionalDouble delayHours) {

    public Route {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(delayHours, "delayHours");
        if (from.equals(to)) {
            throw new IllegalArgumentException("a route cannot lead from node '" + from + "' back to itself");
        }
        requireHours("transit time", transitHours, from, to);
        if (delayHours.isPresent()) {
            requireHours("delay estimate", delayHours.getAsDouble(), from, to);
        }
    }

    /** A route with no delay estimate of its own, so a cut-off costs its transit time. */
    public Route(NodeId from, NodeId to, double transitHours) {
        this(from, to, transitHours, OptionalDouble.empty());
    }

    /**
     * How many hours this route adds to the delay downstream when it, or the node it starts from, is
     * cut off: the user's estimate if there is one, otherwise the time to send a replacement along it.
     */
    public double delayIfCutOffHours() {
        return delayHours.orElse(transitHours);
    }

    @Override
    public String toString() {
        return from + " -> " + to;
    }

    private static void requireHours(String what, double hours, NodeId from, NodeId to) {
        // Negated so that NaN, which fails every comparison, is rejected too.
        if (!(hours >= 0.0 && hours < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException(
                    "the " + what + " of route " + from + " -> " + to + " must be zero or more hours, but was " + hours);
        }
    }
}
