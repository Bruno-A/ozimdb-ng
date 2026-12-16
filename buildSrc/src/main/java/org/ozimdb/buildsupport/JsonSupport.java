package org.ozimdb.buildsupport;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Minimal JSON support kept in the JDK so manifest tools do not need another parser dependency. */
final class JsonSupport {

    private JsonSupport() {
    }

    static Map<String, Object> readObject(Path path) throws IOException {
        Object value = parse(Files.readString(path, StandardCharsets.UTF_8));
        if (!(value instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("Expected a JSON object in " + path);
        }
        return object(map, "JSON document");
    }

    static List<Object> readArray(Path path) throws IOException {
        Object value = parse(Files.readString(path, StandardCharsets.UTF_8));
        if (!(value instanceof List<?> list)) {
            throw new IllegalArgumentException("Expected a JSON array in " + path);
        }
        @SuppressWarnings("unchecked")
        List<Object> result = (List<Object>) list;
        return result;
    }

    static void writeFile(Path path, Object value) throws IOException {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(path, write(value) + "\n", StandardCharsets.UTF_8);
    }

    static String write(Object value) {
        StringBuilder output = new StringBuilder();
        append(output, value);
        return output.toString();
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> object(Object value, String description) {
        if (!(value instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException(description + " must be a JSON object");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        map.forEach((key, item) -> {
            if (!(key instanceof String name)) {
                throw new IllegalArgumentException(description + " contains a non-string key");
            }
            result.put(name, item);
        });
        return result;
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> objectList(Object value, String description) {
        if (!(value instanceof List<?> list)) {
            throw new IllegalArgumentException(description + " must be a JSON array");
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object item : list) {
            result.add(object(item, description + " entry"));
        }
        return result;
    }

    static List<String> stringList(Object value, String description) {
        if (!(value instanceof List<?> list)) {
            throw new IllegalArgumentException(description + " must be a JSON array");
        }
        List<String> result = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof String string)) {
                throw new IllegalArgumentException(description + " contains a non-string value");
            }
            result.add(string);
        }
        return result;
    }

    static String string(Object value, String description) {
        if (!(value instanceof String string)) {
            throw new IllegalArgumentException(description + " must be a string");
        }
        return string;
    }

    static boolean bool(Object value, String description) {
        if (!(value instanceof Boolean bool)) {
            throw new IllegalArgumentException(description + " must be a boolean");
        }
        return bool;
    }

    static int integer(Object value, String description) {
        if (!(value instanceof Number number)
                || number instanceof BigDecimal decimal && decimal.stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException(description + " must be an integer");
        }
        int result = number.intValue();
        if (number.longValue() != result) {
            throw new IllegalArgumentException(description + " is outside the supported integer range");
        }
        return result;
    }

    private static void append(StringBuilder output, Object value) {
        if (value == null) {
            output.append("null");
        } else if (value instanceof String string) {
            appendString(output, string);
        } else if (value instanceof Boolean bool) {
            output.append(bool);
        } else if (value instanceof Number number) {
            output.append(number);
        } else if (value instanceof Map<?, ?> map) {
            Map<String, Object> sorted = new TreeMap<>();
            map.forEach((key, item) -> {
                if (!(key instanceof String name)) {
                    throw new IllegalArgumentException("JSON object keys must be strings");
                }
                sorted.put(name, item);
            });
            output.append('{');
            boolean first = true;
            for (Map.Entry<String, Object> entry : sorted.entrySet()) {
                if (!first) {
                    output.append(',');
                }
                first = false;
                appendString(output, entry.getKey());
                output.append(':');
                append(output, entry.getValue());
            }
            output.append('}');
        } else if (value instanceof Collection<?> collection) {
            output.append('[');
            boolean first = true;
            for (Object item : collection) {
                if (!first) {
                    output.append(',');
                }
                first = false;
                append(output, item);
            }
            output.append(']');
        } else {
            throw new IllegalArgumentException("Unsupported JSON value: " + value.getClass().getName());
        }
    }

    private static void appendString(StringBuilder output, String value) {
        output.append('"');
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '"' -> output.append("\\\"");
                case '\\' -> output.append("\\\\");
                case '\b' -> output.append("\\b");
                case '\f' -> output.append("\\f");
                case '\n' -> output.append("\\n");
                case '\r' -> output.append("\\r");
                case '\t' -> output.append("\\t");
                default -> {
                    if (character < 0x20) {
                        output.append(String.format("\\u%04x", (int) character));
                    } else {
                        output.append(character);
                    }
                }
            }
        }
        output.append('"');
    }

    private static Object parse(String text) {
        Parser parser = new Parser(text);
        Object value = parser.value();
        parser.whitespace();
        if (parser.position != text.length()) {
            throw parser.error("Unexpected trailing content");
        }
        return value;
    }

    static final class Parser {
        private final String text;
        private int position;

        private Parser(String text) {
            this.text = text;
        }

        private Object value() {
            whitespace();
            if (position >= text.length()) {
                throw error("Expected a value");
            }
            return switch (text.charAt(position)) {
                case '{' -> object();
                case '[' -> array();
                case '"' -> string();
                case 't' -> literal("true", Boolean.TRUE);
                case 'f' -> literal("false", Boolean.FALSE);
                case 'n' -> literal("null", null);
                default -> number();
            };
        }

        private Map<String, Object> object() {
            expect('{');
            Map<String, Object> result = new LinkedHashMap<>();
            whitespace();
            if (take('}')) {
                return result;
            }
            while (true) {
                whitespace();
                String key = string();
                if (result.containsKey(key)) {
                    throw error("Duplicate object key " + key);
                }
                whitespace();
                expect(':');
                result.put(key, value());
                whitespace();
                if (take('}')) {
                    return result;
                }
                expect(',');
            }
        }

        private List<Object> array() {
            expect('[');
            List<Object> result = new ArrayList<>();
            whitespace();
            if (take(']')) {
                return result;
            }
            while (true) {
                result.add(value());
                whitespace();
                if (take(']')) {
                    return result;
                }
                expect(',');
            }
        }

        private String string() {
            expect('"');
            StringBuilder result = new StringBuilder();
            while (position < text.length()) {
                char character = text.charAt(position++);
                if (character == '"') {
                    return result.toString();
                }
                if (character < 0x20) {
                    throw error("Unescaped control character in string");
                }
                if (character != '\\') {
                    result.append(character);
                    continue;
                }
                if (position >= text.length()) {
                    throw error("Incomplete string escape");
                }
                char escape = text.charAt(position++);
                switch (escape) {
                    case '"', '\\', '/' -> result.append(escape);
                    case 'b' -> result.append('\b');
                    case 'f' -> result.append('\f');
                    case 'n' -> result.append('\n');
                    case 'r' -> result.append('\r');
                    case 't' -> result.append('\t');
                    case 'u' -> {
                        if (position + 4 > text.length()) {
                            throw error("Incomplete Unicode escape");
                        }
                        String digits = text.substring(position, position + 4);
                        try {
                            result.append((char) Integer.parseInt(digits, 16));
                        } catch (NumberFormatException exception) {
                            throw error("Invalid Unicode escape");
                        }
                        position += 4;
                    }
                    default -> throw error("Invalid string escape");
                }
            }
            throw error("Unterminated string");
        }

        private Number number() {
            int start = position;
            take('-');
            if (take('0')) {
                // A leading zero is complete unless a fraction or exponent follows.
            } else {
                if (position >= text.length() || text.charAt(position) < '1' || text.charAt(position) > '9') {
                    throw error("Invalid number");
                }
                while (position < text.length() && Character.isDigit(text.charAt(position))) {
                    position++;
                }
            }
            boolean decimal = false;
            if (take('.')) {
                decimal = true;
                int digits = position;
                while (position < text.length() && Character.isDigit(text.charAt(position))) {
                    position++;
                }
                if (digits == position) {
                    throw error("Invalid number fraction");
                }
            }
            if (take('e') || take('E')) {
                decimal = true;
                if (!take('+')) {
                    take('-');
                }
                int digits = position;
                while (position < text.length() && Character.isDigit(text.charAt(position))) {
                    position++;
                }
                if (digits == position) {
                    throw error("Invalid number exponent");
                }
            }
            String number = text.substring(start, position);
            try {
                return decimal ? new BigDecimal(number) : Long.valueOf(number);
            } catch (NumberFormatException exception) {
                throw error("Invalid number");
            }
        }

        private Object literal(String literal, Object value) {
            if (!text.startsWith(literal, position)) {
                throw error("Invalid literal");
            }
            position += literal.length();
            return value;
        }

        private void whitespace() {
            while (position < text.length()) {
                char character = text.charAt(position);
                if (character != ' ' && character != '\n' && character != '\r' && character != '\t') {
                    break;
                }
                position++;
            }
        }

        private boolean take(char expected) {
            if (position < text.length() && text.charAt(position) == expected) {
                position++;
                return true;
            }
            return false;
        }

        private void expect(char expected) {
            if (!take(expected)) {
                throw error("Expected '" + expected + "'");
            }
        }

        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + " at JSON offset " + position);
        }
    }
}
