package com.yourname.radaraddon.client.hmd;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

/**
 * Render the *real* animated / glint-capable item model once per visible slot.
 * No texture-atlas imitation: an earlier FleetIconCache A/B regressed GPU time.
 *
 * Vanilla 1.20.1 GuiGraphics.renderItem already owns item lighting/depth and
 * flushes its item buffer. Repeating our own flat/3D lighting and depth state
 * outside it costs extra RenderSystem submissions on every HUD icon.
 * The original wrapper remains selectable for shader-pack compatibility A/B.
 */
final class StoresIconDraw {
    static final boolean LEGACY_STATE =
            Boolean.getBoolean("radaraddon.storesLegacyIconState");

    private StoresIconDraw() {}

    static void draw(GuiGraphics g, ItemStack stack, int x, int y, int size, boolean dim) {
        if (stack == null || stack.isEmpty()) return;
        long measured=com.yourname.radaraddon.debug.CombatPerfProbe.start();
        if(measured!=0) com.yourname.radaraddon.debug.CombatPerfProbe.count(com.yourname.radaraddon.debug.CombatPerfProbe.ICON_COUNT);
        try {
        // Preserve exact per-slot clipping, dynamic frame, vanilla renderer and
        // dim overlay. Only redundant *outer* state calls are eliminated.
        g.enableScissor(x, y, x + size, y + size);
        PoseStack pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(x, y, 150);
            float scale = size / 16f;
            pose.scale(scale, scale, 1f);
            if (LEGACY_STATE) {
                if (!ShaderPipelineCompat.packInUse()) Lighting.setupForFlatItems();
                RenderSystem.enableDepthTest();
            }
            g.renderItem(stack, 0, 0);
        } finally {
            pose.popPose();
            if (LEGACY_STATE) {
                if (!ShaderPipelineCompat.packInUse()) Lighting.setupFor3DItems();
                RenderSystem.disableDepthTest();
            }
            g.disableScissor();
        }
        if (dim) g.fill(x, y, x + size, y + size, 0x33020810);
        } finally {
            com.yourname.radaraddon.debug.CombatPerfProbe.end(com.yourname.radaraddon.debug.CombatPerfProbe.ICON_NS,measured);
        }
    }
}
