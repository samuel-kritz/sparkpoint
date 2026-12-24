package io.github.samuelkritz.sparkpoint.cli;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

/**
 * What the user asked {@code evaluate} to do.
 *
 * @param chain  the supply-chain file
 * @param rules  the rules file
 * @param replay the recording folder
 * @param at     the time to evaluate the chain at
 */
record EvaluateArguments(Path chain, Path rules, Path replay, Instant at) {

    /** Reads the words after {@code evaluate}. */
    static EvaluateArguments parse(List<String> args) throws UsageException {
        Options options = Options.read(args, List.of("--rules", "--replay", "--at"));
        return new EvaluateArguments(
                options.fileOutsideOptions("the supply-chain file"), options.path("--rules"), options.path("--replay"), options.time("--at"));
    }
}
