package io.github.samuelkritz.sparkpoint.source;

import io.github.samuelkritz.sparkpoint.observation.Observation;
import java.util.List;
import java.util.Objects;

/**
 * What a data source answers when asked for observations: either it fetched them, or it could not.
 *
 * <p>The two must never be confused. {@link Fetched} with no observations means the source looked
 * and saw nothing, which can make a node clear. {@link Unavailable} means nobody looked, which the
 * rules report as missing data.
 *
 * @param <T> the kind of observation asked for
 */
public sealed interface SourceResult<T extends Observation> {

    /**
     * The source answered.
     *
     * @param observations what it reported, in any order; empty if it saw nothing
     */
    record Fetched<T extends Observation>(List<T> observations) implements SourceResult<T> {

        public Fetched {
            observations = List.copyOf(Objects.requireNonNull(observations, "observations"));
        }
    }

    /**
     * The source could not answer: it was down, refused the request, or (for a recording) was asked
     * about an area or time it does not cover.
     *
     * @param reason why, in words the user can act on
     */
    record Unavailable<T extends Observation>(String reason) implements SourceResult<T> {

        public Unavailable {
            Objects.requireNonNull(reason, "reason");
            if (reason.isBlank()) {
                throw new IllegalArgumentException("an unavailable result must say why");
            }
        }
    }
}
