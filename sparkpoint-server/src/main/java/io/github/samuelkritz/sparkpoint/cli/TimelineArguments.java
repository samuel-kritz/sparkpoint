package io.github.samuelkritz.sparkpoint.cli;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * What the user asked {@code timeline} to do.
 *
 * @param chain  the supply-chain file
 * @param rules  the rules file
 * @param replay the recording folder
 * @param from   the time of the first step
 * @param to     the time no step goes past
 * @param every  the time between two steps
 */
record TimelineArguments(Path chain, Path rules, Path replay, Instant from, Instant to, Duration every) {

    /** Reads the words after {@code timeline}. */
    static TimelineArguments parse(List<String> args) throws UsageException {
        Options options = Options.read(args, List.of("--rules", "--replay", "--from", "--to", "--every"));
        TimelineArguments arguments = new TimelineArguments(
                options.fileOutsideOptions("the supply-chain file"), options.path("--rules"), options.path("--replay"),
                options.time("--from"), options.time("--to"), options.interval("--every"));
        if (arguments.to.isBefore(arguments.from)) {
            throw new UsageException("--to cannot be before --from");
        }
        return arguments;
    }
}
