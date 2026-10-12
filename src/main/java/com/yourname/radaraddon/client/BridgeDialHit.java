package com.yourname.radaraddon.client;

/** 舵轮/车钟盘面命中。必须独立顶层类，禁止 {@code BridgeControlDragClient$HitOnDial}。 */
public record BridgeDialHit(double localX, double localY, float angleDeg) {}
