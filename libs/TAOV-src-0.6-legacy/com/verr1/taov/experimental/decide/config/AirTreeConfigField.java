package com.verr1.taov.experimental.decide.config;

public record AirTreeConfigField(String key, String nodePath, String fieldName, String typeName, Object defaultValue, String description, double min, double max) {
}
