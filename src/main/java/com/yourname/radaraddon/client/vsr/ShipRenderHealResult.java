package com.yourname.radaraddon.client.vsr;

/**
 * VSR-1 outcome of one ship heal: sections marked dirty, chunks whose missing render sections were recreated,
 * non-empty sections still queued without a build job (Embeddium only), active chunks the client does not hold,
 * sections scanned.
 */
public record ShipRenderHealResult(int sections, int recreatedChunks, int pending, int missingChunks, int scanned) {}
