package com.yourname.radaraddon.client.vsr;

/**
 * VSR-1 outcome of one ship heal: sections marked dirty, chunks whose missing render sections were recreated,
 * non-empty sections still queued without a build job (Embeddium only), sections scanned.
 */
public record ShipRenderHealResult(int sections, int recreatedChunks, int pending, int scanned) {}
