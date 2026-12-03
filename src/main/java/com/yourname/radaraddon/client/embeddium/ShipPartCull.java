package com.yourname.radaraddon.client.embeddium;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.client.vsr.ShipRenderHealConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Matrix4f;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;

/** Only the two measured ControlCraft renderers. Unknown bounds/virtual worlds/shadows fail open. */
public final class ShipPartCull {
    private static final Matrix4f CLIP = new Matrix4f(); // render thread only; includes the current render pass
    private static final ConcurrentHashMap<Class<?>, Method[]> FLAP_METHODS = new ConcurrentHashMap<>();
    private static final Method[] UNAVAILABLE = new Method[0];
    private static boolean warned;
    private static long considered, rejected;
    private ShipPartCull() {}

    public static boolean shouldSkip(BlockEntity be, PoseStack pose) {
        if (be == null || pose == null || !ShipRenderHealConfig.shipPartCullingEnabled()) return false;
        String name = be.getClass().getName();
        boolean jet = name.equals("com.verr1.controlcraft.content.blocks.jet.JetRudderBlockEntity");
        boolean flap = name.equals("com.verr1.controlcraft.content.blocks.flap.CompactFlapBlockEntity");
        if (!jet && !flap) return false;
        if (be.getLevel() == null || be.getLevel() != Minecraft.getInstance().level || ShaderPipelineCompat.shadowPass()) return false;
        try {
            // CC 2.25.6 jet flame length <= 6.8 blocks; radius 10 also contains the rotated nozzle.
            double radius = 10;
            if (flap) {
                Method[] access = FLAP_METHODS.computeIfAbsent(be.getClass(), ShipPartCull::flapMethods);
                if (access.length != 2) return false;
                double width = ((Number) access[0].invoke(be)).doubleValue();
                double offset = ((Number) access[1].invoke(be)).doubleValue();
                // Enclose material/custom width, animated rotation/tilt and displaced hinge.
                radius = 4 + Math.abs(width) + Math.abs(offset);
            }
            if (!Double.isFinite(radius) || radius > 100000) return false;
            CLIP.set(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
            considered++;
            boolean skip = PartClipBounds.outside(CLIP, (float) radius);
            if (skip) rejected++;
            return skip;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            warn(failure);
            return false;
        }
    }

    private static Method[] flapMethods(Class<?> type) {
        try { return new Method[]{type.getMethod("clientFlapWidth"), type.getMethod("clientRenderOffset")}; }
        catch (ReflectiveOperationException failure) { warn(failure); return UNAVAILABLE; }
    }
    private static void warn(Throwable failure) {
        if (!warned) { warned = true; RadarAddonLog.warn("[SHIPFPS] part bounds unavailable; retaining original rendering", failure); }
    }
    /** Cumulative render-thread diagnostics for controlled performance captures. */
    public static long consideredCount() { return considered; }
    public static long rejectedCount() { return rejected; }
}
