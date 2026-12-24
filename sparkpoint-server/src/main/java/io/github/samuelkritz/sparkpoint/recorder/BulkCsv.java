package io.github.samuelkritz.sparkpoint.recorder;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Reads a bulk CSV file by column name, since the columns differ between products and over time. Values
 * may be quoted, as AirNow's are, and a quoted value may contain commas.
 */
final class BulkCsv {

    /** One line's values, looked up by column name. */
    static final class Row {

        private final List<String> header;
        private final List<String> values;

        private Row(List<String> header, List<String> values) {
            this.header = header;
            this.values = values;
        }

        String get(String column) {
            return values.get(header.indexOf(column));
        }

        double number(String column) {
            try {
                return Double.parseDouble(get(column));
            } catch (NumberFormatException notANumber) {
                throw new IllegalArgumentException(column + " must be a number, but was \"" + get(column) + "\"");
            }
        }
    }

    private BulkCsv() {}

    /**
     * Gives every row to {@code use}. A missing file, one without rows or the columns needed, a line with
     * the wrong number of values, and a row that {@code use} rejects with an
     * {@link IllegalArgumentException} are added to {@code problems}, with the file and line.
     *
     * @throws UncheckedIOException if the file cannot be read
     */
    static void read(Path file, List<String> columns, List<String> problems, Consumer<Row> use) {
        if (!Files.isRegularFile(file)) {
            problems.add(file + ": no such file");
            return;
        }
        try (BufferedReader lines = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String first = lines.readLine();
            List<String> header = first == null ? List.of() : split(first);
            List<String> missing = columns.stream().filter(column -> !header.contains(column)).toList();
            if (!missing.isEmpty()) {
                problems.add(file + " line 1: the header has no " + String.join(", ", missing));
                return;
            }
            int number = 1;
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                number++;
                List<String> values = split(line);
                if (values.size() != header.size()) {
                    problems.add(file + " line " + number + ": expected " + header.size() + " values, but found "
                            + values.size());
                    continue;
                }
                try {
                    use.accept(new Row(header, values));
                } catch (IllegalArgumentException bad) {
                    problems.add(file + " line " + number + ": " + bad.getMessage());
                }
            }
            if (number == 1) {
                problems.add(file + ": has a header but no rows");
            }
        } catch (IOException e) {
            throw new UncheckedIOException(file + ": " + e, e);
        }
    }

    private static List<String> split(String line) {
        List<String> values = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                quoted = !quoted;
            } else if (c == ',' && !quoted) {
                values.add(value.toString());
                value.setLength(0);
            } else {
                value.append(c);
            }
        }
        values.add(value.toString());
        return values;
    }
}
