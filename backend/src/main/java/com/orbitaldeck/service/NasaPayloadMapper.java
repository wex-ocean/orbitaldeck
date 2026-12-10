package com.orbitaldeck.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

final class NasaPayloadMapper {

    private NasaPayloadMapper() {
    }

    static String asString(Object value) {
        return value != null ? String.valueOf(value) : null;
    }

    static String asNonBlankString(Object value, String fallback) {
        String str = asString(value);
        return (str == null || str.isBlank()) ? fallback : str.trim();
    }

    static boolean asBoolean(Object value) {
        if (value instanceof Boolean b) {
            return b;
        }
        return value != null && Boolean.parseBoolean(String.valueOf(value));
    }

    static double asDouble(Object value) {
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        if (value == null) {
            return 0.0;
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return 0.0;
        }
    }

    static Double asNullableDouble(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    static Integer asNullableInt(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    static LocalDate asLocalDate(Object value) {
        String str = asString(value);
        if (str == null || str.isBlank()) {
            return null;
        }
        String datePart = str.length() >= 10 ? str.substring(0, 10) : str;
        try {
            return LocalDate.parse(datePart);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> asMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return Map.of();
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> asMapList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream()
                    .filter(Map.class::isInstance)
                    .map(item -> (Map<String, Object>) item)
                    .toList();
        }
        return List.of();
    }
}
