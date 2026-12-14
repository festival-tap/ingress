package com.festival.tap.ingress.http;

import com.festivaltap.contract.dto.ApiCreateDispenserRequest;
import com.festivaltap.contract.dto.ApiDispenser;
import com.festivaltap.contract.dto.ApiErrorResponse;
import com.festivaltap.contract.dto.ApiSpendingResponse;
import com.festivaltap.contract.dto.ApiStatusChangeRequest;
import com.festivaltap.contract.dto.ApiUsageLine;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Zero-reflection JSON parser and serializer for {@code com.festivaltap.contract.dto} records.
 */
public final class JsonCodec {

    private JsonCodec() {
    }

    public static String escape(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder(value.length() + 16);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    public static Map<String, Object> parseObject(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            throw new IllegalArgumentException("Request body must not be empty");
        }
        Parser parser = new Parser(rawJson);
        Object parsed = parser.parseValue();
        parser.skipWhitespace();
        if (!parser.isAtEnd()) {
            throw new IllegalArgumentException("Unexpected trailing JSON tokens");
        }
        if (!(parsed instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("Expected top-level JSON object");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            result.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return result;
    }

    public static ApiCreateDispenserRequest parseCreateRequest(String rawJson) {
        Map<String, Object> obj = parseObject(rawJson);
        Double flowVolume = requiredDouble(obj, "flow_volume");
        return new ApiCreateDispenserRequest(flowVolume);
    }

    public static ApiStatusChangeRequest parseStatusChangeRequest(String rawJson) {
        Map<String, Object> obj = parseObject(rawJson);
        String status = requiredString(obj, "status");
        String updatedAtRaw = requiredString(obj, "updated_at");
        OffsetDateTime updatedAt = OffsetDateTime.parse(updatedAtRaw);
        return new ApiStatusChangeRequest(status, updatedAt);
    }

    public static String requiredString(Map<String, Object> obj, String field) {
        Object val = obj.get(field);
        if (!(val instanceof String str) || str.isBlank()) {
            throw new IllegalArgumentException("Missing or blank required string field: " + field);
        }
        return str;
    }

    public static Double requiredDouble(Map<String, Object> obj, String field) {
        Double val = optionalDouble(obj, field);
        if (val == null) {
            throw new IllegalArgumentException("Missing required numeric field: " + field);
        }
        return val;
    }

    public static Double optionalDouble(Map<String, Object> obj, String field) {
        Object val = obj.get(field);
        if (val == null) {
            return null;
        }
        if (val instanceof BigDecimal bd) {
            return bd.doubleValue();
        }
        if (val instanceof Number n) {
            return n.doubleValue();
        }
        if (val instanceof String s && !s.isBlank()) {
            return Double.parseDouble(s);
        }
        throw new IllegalArgumentException("Invalid numeric field: " + field);
    }

    public static String toJson(ApiDispenser dto) {
        return "{"
                + "\"id\":" + escape(dto.id())
                + ",\"flow_volume\":" + formatDouble(dto.flowVolume())
                + ",\"status\":" + escape(dto.status())
                + ",\"created_at\":" + formatOffsetDateTime(dto.createdAt())
                + ",\"updated_at\":" + formatOffsetDateTime(dto.updatedAt())
                + ",\"total_spent\":" + formatDouble(dto.totalSpent())
                + "}";
    }

    public static String toJsonArray(List<ApiDispenser> dtos) {
        StringBuilder sb = new StringBuilder("[");
        if (dtos != null) {
            for (int i = 0; i < dtos.size(); i++) {
                if (i > 0) {
                    sb.append(',');
                }
                sb.append(toJson(dtos.get(i)));
            }
        }
        sb.append(']');
        return sb.toString();
    }

    public static String toJson(ApiUsageLine line) {
        return "{"
                + "\"opened_at\":" + formatOffsetDateTime(line.openedAt())
                + ",\"closed_at\":" + formatOffsetDateTime(line.closedAt())
                + ",\"flow_volume\":" + formatDouble(line.flowVolume())
                + ",\"total_spent\":" + formatDouble(line.totalSpent())
                // US-09 Calculation Fields
                + ",\"volume_dispensed\":" + formatDouble(line.volumeDispensed())
                + ",\"beer_price\":" + formatDouble(line.beerPrice())
                + ",\"total_price\":" + formatDouble(line.totalPrice())
                + "}";
    }

    public static String toJson(ApiSpendingResponse response) {
        StringBuilder linesJson = new StringBuilder("[");
        List<ApiUsageLine> usages = response.usages();
        if (usages != null) {
            for (int i = 0; i < usages.size(); i++) {
                if (i > 0) {
                    linesJson.append(',');
                }
                linesJson.append(toJson(usages.get(i)));
            }
        }
        linesJson.append(']');

        return "{"
                + "\"amount\":" + formatDouble(response.amount())
                + ",\"usages\":" + linesJson
                + "}";
    }

    public static String toJson(ApiErrorResponse error) {
        return "{"
                + "\"error\":" + escape(error.error())
                + ",\"message\":" + escape(error.message())
                + ",\"statusCode\":" + (error.statusCode() == null ? "null" : error.statusCode())
                + ",\"timestamp\":" + formatOffsetDateTime(error.timestamp())
                + "}";
    }

    private static String formatDouble(Double value) {
        if (value == null) {
            return "null";
        }
        return Double.isNaN(value) || Double.isInfinite(value) ? "null" : Double.toString(value);
    }

    private static String formatOffsetDateTime(OffsetDateTime odt) {
        if (odt == null) {
            return "null";
        }
        return escape(odt.withOffsetSameInstant(ZoneOffset.UTC).toString());
    }

    private static final class Parser {
        private final String input;
        private int pos;

        private Parser(String input) {
            this.input = input;
        }

        private boolean isAtEnd() {
            return pos >= input.length();
        }

        private void skipWhitespace() {
            while (!isAtEnd() && Character.isWhitespace(input.charAt(pos))) {
                pos++;
            }
        }

        private Object parseValue() {
            skipWhitespace();
            if (isAtEnd()) {
                throw new IllegalArgumentException("Unexpected end of JSON input");
            }
            char c = input.charAt(pos);
            return switch (c) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> parseString();
                case 't' -> parseLiteral("true", Boolean.TRUE);
                case 'f' -> parseLiteral("false", Boolean.FALSE);
                case 'n' -> parseLiteral("null", null);
                default -> {
                    if (c == '-' || Character.isDigit(c)) {
                        yield parseNumber();
                    }
                    throw new IllegalArgumentException("Unexpected character '" + c + "' at position " + pos);
                }
            };
        }

        private Map<String, Object> parseObject() {
            expect('{');
            Map<String, Object> map = new LinkedHashMap<>();
            skipWhitespace();
            if (peek('}')) {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                String key = parseString();
                skipWhitespace();
                expect(':');
                Object value = parseValue();
                map.put(key, value);
                skipWhitespace();
                if (peek('}')) {
                    pos++;
                    break;
                }
                expect(',');
            }
            return map;
        }

        private List<Object> parseArray() {
            expect('[');
            ArrayList<Object> list = new ArrayList<>();
            skipWhitespace();
            if (peek(']')) {
                pos++;
                return list;
            }
            while (true) {
                list.add(parseValue());
                skipWhitespace();
                if (peek(']')) {
                    pos++;
                    break;
                }
                expect(',');
            }
            return list;
        }

        private String parseString() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (!isAtEnd()) {
                char c = input.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    if (isAtEnd()) {
                        throw new IllegalArgumentException("Unterminated escape sequence in JSON string");
                    }
                    char esc = input.charAt(pos++);
                    switch (esc) {
                        case '"' -> sb.append('"');
                        case '\\' -> sb.append('\\');
                        case '/' -> sb.append('/');
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            if (pos + 4 > input.length()) {
                                throw new IllegalArgumentException("Invalid unicode escape in JSON string");
                            }
                            String hex = input.substring(pos, pos + 4);
                            sb.append((char) Integer.parseInt(hex, 16));
                            pos += 4;
                        }
                        default -> throw new IllegalArgumentException("Invalid escape character: \\" + esc);
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("Unterminated JSON string");
        }

        private BigDecimal parseNumber() {
            int start = pos;
            if (input.charAt(pos) == '-') {
                pos++;
            }
            while (!isAtEnd() && Character.isDigit(input.charAt(pos))) {
                pos++;
            }
            if (!isAtEnd() && input.charAt(pos) == '.') {
                pos++;
                while (!isAtEnd() && Character.isDigit(input.charAt(pos))) {
                    pos++;
                }
            }
            if (!isAtEnd() && (input.charAt(pos) == 'e' || input.charAt(pos) == 'E')) {
                pos++;
                if (!isAtEnd() && (input.charAt(pos) == '+' || input.charAt(pos) == '-')) {
                    pos++;
                }
                while (!isAtEnd() && Character.isDigit(input.charAt(pos))) {
                    pos++;
                }
            }
            return new BigDecimal(input.substring(start, pos));
        }

        private Object parseLiteral(String literal, Object value) {
            if (!input.startsWith(literal, pos)) {
                throw new IllegalArgumentException("Expected literal '" + literal + "' at position " + pos);
            }
            pos += literal.length();
            return value;
        }

        private boolean peek(char expected) {
            return !isAtEnd() && input.charAt(pos) == expected;
        }

        private void expect(char expected) {
            if (isAtEnd() || input.charAt(pos) != expected) {
                throw new IllegalArgumentException("Expected '" + expected + "' at position " + pos);
            }
            pos++;
        }
    }
}