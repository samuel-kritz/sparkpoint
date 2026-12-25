package io.github.samuelkritz.sparkpoint.cli;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The words after a command: options with a value, such as {@code --at <time>}, in any order, and at
 * most one word that belongs to no option.
 */
final class Options {

    private final Map<String, List<String>> values = new HashMap<>();
    private String word;

    private Options() {}

    /** @param known every option the command has, starting with {@code --} */
    static Options read(List<String> args, List<String> known) throws UsageException {
        Options options = new Options();
        Iterator<String> words = args.iterator();
        while (words.hasNext()) {
            String next = words.next();
            if (known.contains(next)) {
                String value = words.hasNext() ? words.next() : null;
                if (value == null || value.startsWith("--")) {
                    throw new UsageException(next + " needs a value");
                }
                options.values.computeIfAbsent(next, option -> new ArrayList<>()).add(value);
            } else if (next.startsWith("--")) {
                throw new UsageException("unknown option \"" + next + "\"");
            } else if (options.word != null) {
                throw new UsageException("unexpected argument \"" + next + "\"");
            } else {
                options.word = next;
            }
        }
        return options;
    }

    /** The file named by the word that belongs to no option. */
    Path fileOutsideOptions(String what) throws UsageException {
        if (word == null) {
            throw new UsageException(what + " is missing");
        }
        return pathOf(word);
    }

    void requireNoFileOutsideOptions() throws UsageException {
        if (word != null) {
            throw new UsageException("unexpected argument \"" + word + "\"");
        }
    }

    String only(String option) throws UsageException {
        List<String> given = all(option);
        if (given.size() > 1) {
            throw new UsageException(option + " is given twice");
        }
        return given.getFirst();
    }

    /** Every value given for an option that can be repeated, in order; at least one. */
    List<String> all(String option) throws UsageException {
        if (!values.containsKey(option)) {
            throw new UsageException(option + " is missing");
        }
        return values.get(option);
    }

    Optional<Path> pathIfGiven(String option) throws UsageException {
        return values.containsKey(option) ? Optional.of(path(option)) : Optional.empty();
    }

    Path path(String option) throws UsageException {
        return pathOf(only(option));
    }

    Instant time(String option) throws UsageException {
        String value = only(option);
        try {
            if (value.endsWith("Z")) {
                return Instant.parse(value);
            }
        } catch (DateTimeParseException notATime) {
            // Reported below, the same as a time that is not in UTC.
        }
        throw new UsageException(option + " must be a UTC time such as 2024-07-25T19:00:00Z, but was \"" + value + "\"");
    }

    /** A length of time in whole hours or minutes, such as {@code 3h} or {@code 30m}. */
    Duration interval(String option) throws UsageException {
        String value = only(option);
        // Five digits are more than ten years of hours, and far too few to overflow.
        if (value.matches("[0-9]{1,5}[hm]")) {
            long number = Long.parseLong(value.substring(0, value.length() - 1));
            Duration interval = value.endsWith("h") ? Duration.ofHours(number) : Duration.ofMinutes(number);
            if (interval.isPositive()) {
                return interval;
            }
        }
        throw new UsageException(option + " must be whole hours or minutes such as 3h or 30m, but was \"" + value + "\"");
    }

    static Path pathOf(String value) throws UsageException {
        try {
            return Path.of(value);
        } catch (InvalidPathException notAPath) {
            throw new UsageException("\"" + value + "\" is not a usable file name");
        }
    }
}
