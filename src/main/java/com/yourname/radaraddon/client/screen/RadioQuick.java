package com.yourname.radaraddon.client.screen;

/**
 * 电报快捷句。必须独立顶层类，禁止 {@code RadioTelegraphScreen$Quick}。
 */
public record RadioQuick(String label, String body, boolean urgent, boolean withCoords) {
}
