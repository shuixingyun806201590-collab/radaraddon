package com.verr1.taov.experimental_ai.config;

public record AirTreeConfigField(
   String key, String nodePath, String fieldName, String typeName, Object defaultValue, String description, int importance, double min, double max
) {
}
