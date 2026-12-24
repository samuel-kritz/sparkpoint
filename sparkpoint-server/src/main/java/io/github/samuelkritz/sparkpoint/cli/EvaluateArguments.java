package io.github.samuelkritz.sparkpoint.cli;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * What the user asked {@code evaluate} to do.
 *
 * @param chain  the supply-chain file
 * @param rules  the rules file
 * @param replay the recording folder
 * @param at     the time to evaluate the chain at
 */
record EvaluateArguments(Path chain, Path rules, Path replay, Instant at) {

    static final String USAGE = """
            usage: evaluate <chain.xml> --rules <rules.xml> --replay <recording folder> --at <time>
                   <time> is in UTC, such as 2024-07-25T19:00:00Z""";

    private static final List<String> OPTIONS = List.of("--rules", "--replay", "--at");

    /** The arguments do not make a command. The message says what is wrong, for the user. */
    static final class UsageException extends Exception {

        private static final long serialVersionUID = 1L;

        UsageException(String problem) {
            super(problem);
        }
    }

    /** Reads the whole command line, whose first word must be {@code evaluate}; options may be in any order. */
    static EvaluateArguments parse(List<String> args) throws UsageException {
        if (args.isEmpty()) {
            throw new UsageException("no command given");
        }
        Iterator<String> words = args.iterator();
        String command = words.next();
        if (!command.equals("evaluate")) {
            throw new UsageException("unknown command \"" + command + "\"");
        }

        String chain = null;
        Map<String, String> options = new HashMap<>();
        while (words.hasNext()) {
            String word = words.next();
            if (OPTIONS.contains(word)) {
                String value = words.hasNext() ? words.next() : null;
                if (value == null || value.startsWith("--")) {
                    throw new UsageException(word + " needs a value");
                }
                if (options.put(word, value) != null) {
                    throw new UsageException(word + " is given twice");
                }
            } else if (word.startsWith("--")) {
                throw new UsageException("unknown option \"" + word + "\"");
            } else if (chain != null) {
                throw new UsageException("unexpected argument \"" + word + "\"");
            } else {
                chain = word;
            }
        }

        if (chain == null) {
            throw new UsageException("the supply-chain file is missing");
        }
        for (String option : OPTIONS) {
            if (!options.containsKey(option)) {
                throw new UsageException(option + " is missing");
            }
        }
        return new EvaluateArguments(
                path(chain), path(options.get("--rules")), path(options.get("--replay")), time(options.get("--at")));
    }

    private static Path path(String value) throws UsageException {
        try {
            return Path.of(value);
        } catch (InvalidPathException notAPath) {
            throw new UsageException("\"" + value + "\" is not a usable file name");
        }
    }

    private static Instant time(String value) throws UsageException {
        try {
            if (value.endsWith("Z")) {
                return Instant.parse(value);
            }
        } catch (DateTimeParseException notATime) {
            // Reported below, the same as a time that is not in UTC.
        }
        throw new UsageException("--at must be a UTC time such as 2024-07-25T19:00:00Z, but was \"" + value + "\"");
    }
}
