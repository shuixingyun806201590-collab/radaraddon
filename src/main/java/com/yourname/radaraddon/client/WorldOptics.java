package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.bombsight.NordenSightEffects;
import com.yourname.radaraddon.client.display.DesignatorFeedCapture;
import com.yourname.radaraddon.client.display.FcrBarrelFeedCapture;
import com.yourname.radaraddon.client.display.FixedFeedCapture;
import com.yourname.radaraddon.client.display.MissileChaseFeedCapture;
import com.yourname.radaraddon.client.display.PeriscopeFeedCapture;
import com.yourname.radaraddon.client.display.RcwsFeedCapture;
import com.yourname.radaraddon.client.display.WingmanEoFeedCapture;

public final class WorldOptics {
    private WorldOptics() {}

    /** GameRenderer.renderLevel RETURN: world colors have been composited, the screen and HUD have not. */
    public static void finishFrame(float partialTick) {
        if (ShaderPipelineCompat.shadowPass()) return;
        LaserPodFlirEffects.composite(partialTick);
        if (ShaderPipelineCompat.packInUse() && !RcwsFeedCapture.isCapturing() && !WingmanEoFeedCapture.isCapturing()
                && !PeriscopeFeedCapture.isCapturing() && !FcrBarrelFeedCapture.isCapturing()
                && !MissileChaseFeedCapture.isCapturing() && !DesignatorFeedCapture.isCapturing()) {
            MitlFpvEffects.render(partialTick);
            ModernCannonScopeNvEffects.render(partialTick);
            NordenSightEffects.render(partialTick);
        }
    }

    /** Outer GameRenderer.render, after outlining and vanilla camera effects, before the HUD depth clear. */
    public static void finishFeeds() {
        FixedFeedCapture.finishWorldFrame();
        PeriscopeFeedCapture.finishWorldFrame();
        if (WingmanEoFeedCapture.isCapturing() || RcwsFeedCapture.isCapturing()) {
            try (WorldRenderState ignored = new WorldRenderState(false)) {
                WingmanEoFeedCapture.finishWorldFrame();
                RcwsFeedCapture.finishWorldFrame();
            }
        }
    }
}
