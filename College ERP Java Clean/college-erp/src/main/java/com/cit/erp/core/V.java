package com.cit.erp.core;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Value helpers. The request payloads are loosely typed JSON maps, and the original
 * JavaScript code relied on JavaScript's coercion rules ({@code Number(x)},
 * {@code String(x || '')}, truthiness). These helpers keep the same behaviour.
 */
public final class V {
    private V() {}

    private static final DateTimeFormatter ISO_MILLIS =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

    /** Same text as JavaScript's {@code new Date().toISOString()}. */
    public static String now() {
        return ISO_MILLIS.format(Instant.now());
    }

    /** JavaScript truthiness. */
    public static boolean truthy(Object v) {
        if (v == null) return false;
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            return d != 0 && !Double.isNaN(d);
        }
        if (v instanceof CharSequence) return v.toString().length() > 0;
        return true;
    }

    /** JavaScript {@code String(v)} for a non-null value (numbers print without a trailing .0). */
    public static String text(Object v) {
        if (v == null) return "";
        if (v instanceof Number) {
            if (v instanceof Double || v instanceof Float) return fmtNum(((Number) v).doubleValue());
            return v.toString();
        }
        return v.toString();
    }

    /** {@code String(v || '')}. */
    public static String s(Object v) {
        return truthy(v) ? text(v) : "";
    }

    /** {@code String(v || fallback)}. */
    public static String s(Object v, String fallback) {
        return truthy(v) ? text(v) : fallback;
    }

    /** {@code String(v || '').trim()}. */
    public static String trim(Object v) {
        return s(v).trim();
    }

    /** JavaScript {@code Number(v)}; missing values give NaN. */
    public static double num(Object v) {
        if (v == null) return Double.NaN;
        if (v instanceof Number) return ((Number) v).doubleValue();
        if (v instanceof Boolean) return ((Boolean) v) ? 1 : 0;
        String t = v.toString().trim();
        if (t.isEmpty()) return 0;
        try {
            return Double.parseDouble(t);
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** {@code Number(v) || 0} as a whole number (what the id checks like {@code !batchId} need). */
    public static long l(Object v) {
        double d = num(v);
        return Double.isNaN(d) ? 0 : (long) d;
    }

    /** A value ready to bind to SQL: whole numbers as Long, others as Double, NaN as NULL. */
    public static Object n(Object v) {
        double d = num(v);
        if (Double.isNaN(d)) return null;
        if (d == Math.rint(d) && Math.abs(d) < 9e15) return (long) d;
        return d;
    }

    /** Prints a number like JavaScript does: 80.0 becomes "80". */
    public static String fmtNum(double d) {
        if (d == Math.rint(d) && Math.abs(d) < 1e15) return Long.toString((long) d);
        return Double.toString(d);
    }

    /** Reads {@code map.get(key)} from an untyped payload; a null map gives null. */
    public static Object get(Map<String, ?> map, String key) {
        return map == null ? null : map.get(key);
    }

    /** {@code payload[key] ?? fallback}. */
    public static Object coalesce(Map<String, ?> map, String key, Object fallback) {
        Object v = get(map, key);
        return v == null ? fallback : v;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> list(Object v) {
        return v instanceof List ? (List<Object>) v : new ArrayList<>();
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Object v) {
        return v instanceof Map ? (Map<String, Object>) v : new LinkedHashMap<>();
    }

    /** "Machine Learning, Deep Learning" becomes a list. Trims, collapses spaces, drops case-only duplicates. */
    public static List<String> splitSubjects(Object text) {
        Map<String, String> seen = new LinkedHashMap<>();
        for (String part : V.s(text).split(",")) {
            String item = part.trim().replaceAll("\\s+", " ");
            if (item.isEmpty()) continue;
            seen.putIfAbsent(item.toUpperCase(), item);
        }
        return new ArrayList<>(seen.values());
    }
}
