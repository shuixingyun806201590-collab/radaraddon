package com.yourname.radaraddon.compat.cbcms;

/**
 * CBCMS dual 膛内弹种。必须独立顶层类，禁止 {@code CbcMsDualCannonProbe$DualShell}。
 */
public record CbcMsDualShell(String name, double vel, double gravity, double drag, boolean quadratic, int lifetime) {
}
