package com.yourname.radaraddon.client.hmd;

/**
 * WSO 任务条点击行。必须独立顶层类，禁止 {@code WsoStrikePainter$Row}。
 */
public record WsoStrikeRow(byte id, int x0, int y0, int x1, int y1) {
}
