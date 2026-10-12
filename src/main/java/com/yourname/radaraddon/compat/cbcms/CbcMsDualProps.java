package com.yourname.radaraddon.compat.cbcms;

/**
 * CBCMS dual JSON 弹道分量。必须独立顶层类，禁止 {@code CbcMsDualCannonProbe$DualProps}。
 */
public record CbcMsDualProps(double vel, double gravity, double drag, boolean quadratic, int lifetime) {
}
