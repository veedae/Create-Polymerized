package dev.veeda.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * JSON as plain Java values (LinkedHashMap, List, String, Boolean, Long for integers, Double for decimals), written
 * byte-for-byte like Python's json.dumps so regenerated files match the committed ones. Integer and decimal numbers
 * stay distinct, as they do in Python.
 */
public final class PyJson {
    private PyJson() {}

    public static Object parse(String text) {
        return convert(JsonParser.parseString(text));
    }

    private static Object convert(JsonElement element) {
        if (element.isJsonNull()) return null;
        if (element instanceof JsonObject object) {
            Map<String, Object> map = new LinkedHashMap<>();
            for (var entry : object.entrySet()) map.put(entry.getKey(), convert(entry.getValue()));
            return map;
        }
        if (element instanceof JsonArray array) {
            List<Object> list = new ArrayList<>();
            for (JsonElement value : array) list.add(convert(value));
            return list;
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        if (primitive.isBoolean()) return primitive.getAsBoolean();
        if (primitive.isString()) return primitive.getAsString();
        String number = primitive.getAsNumber().toString();
        if (number.contains(".") || number.contains("e") || number.contains("E")) return Double.parseDouble(number);
        return Long.parseLong(number);
    }

    /** json.dumps(value, separators=(',', ':')). */
    public static String compact(Object value) {
        return compact(value, false);
    }

    /** json.dumps(value, separators=(',', ':'), sort_keys=sortKeys). */
    public static String compact(Object value, boolean sortKeys) {
        StringBuilder out = new StringBuilder();
        write(out, value, -1, 0, sortKeys);
        return out.toString();
    }

    /** json.dumps(value, indent=2). */
    public static String indented(Object value) {
        StringBuilder out = new StringBuilder();
        write(out, value, 2, 0, false);
        return out.toString();
    }

    @SuppressWarnings("unchecked")
    private static void write(StringBuilder out, Object value, int indent, int depth, boolean sortKeys) {
        if (value == null) out.append("null");
        else if (value instanceof Boolean b) out.append(b ? "true" : "false");
        else if (value instanceof String s) string(out, s);
        else if (value instanceof Double d) out.append(repr(d));
        else if (value instanceof Float f) out.append(repr(f.doubleValue()));
        else if (value instanceof Number n) out.append(n.longValue());
        else if (value instanceof Map<?, ?> raw) {
            Map<String, Object> map = (Map<String, Object>) raw;
            if (sortKeys) map = new TreeMap<>(map);
            if (map.isEmpty()) {
                out.append("{}");
                return;
            }
            out.append('{');
            boolean first = true;
            for (var entry : map.entrySet()) {
                if (!first) out.append(indent < 0 ? "," : ",");
                first = false;
                newline(out, indent, depth + 1);
                string(out, entry.getKey());
                out.append(indent < 0 ? ":" : ": ");
                write(out, entry.getValue(), indent, depth + 1, sortKeys);
            }
            newline(out, indent, depth);
            out.append('}');
        } else if (value instanceof List<?> list) {
            if (list.isEmpty()) {
                out.append("[]");
                return;
            }
            out.append('[');
            boolean first = true;
            for (Object item : list) {
                if (!first) out.append(',');
                first = false;
                newline(out, indent, depth + 1);
                write(out, item, indent, depth + 1, sortKeys);
            }
            newline(out, indent, depth);
            out.append(']');
        } else throw new IllegalArgumentException("Not JSON: " + value.getClass());
    }

    private static void newline(StringBuilder out, int indent, int depth) {
        if (indent < 0) return;
        out.append('\n');
        out.append(" ".repeat(indent * depth));
    }

    /** ensure_ascii=True string escaping. */
    private static void string(StringBuilder out, String s) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                default -> {
                    if (c < 0x20 || c > 0x7e) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        out.append('"');
    }

    /** Python repr(float): shortest round-trip digits, scientific below 1e-4 and from 1e16. */
    public static String repr(double d) {
        if (Double.isNaN(d)) return "NaN";
        if (Double.isInfinite(d)) return d > 0 ? "Infinity" : "-Infinity";
        if (d == 0) return (1 / d < 0) ? "-0.0" : "0.0";
        BigDecimal exact = new BigDecimal(Double.toString(d)).stripTrailingZeros();
        String digits = exact.unscaledValue().abs().toString();
        int exponent = digits.length() - 1 - exact.scale();
        String sign = d < 0 ? "-" : "";
        if (exponent >= -4 && exponent < 16) {
            String plain = exact.abs().toPlainString();
            if (!plain.contains(".")) plain += ".0";
            return sign + plain;
        }
        String mantissa = digits.length() == 1 ? digits : digits.charAt(0) + "." + digits.substring(1);
        String exp = String.format("%02d", Math.abs(exponent));
        return sign + mantissa + "e" + (exponent < 0 ? "-" : "+") + exp;
    }

    /** Python's float/int distinction for computed numbers: whole values from integer arithmetic stay integers. */
    public static Object num(double value, boolean isFloat) {
        return isFloat ? (Object) value : (Object) (long) value;
    }
}
