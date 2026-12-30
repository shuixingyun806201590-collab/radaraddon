package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.audio.RadarAudioClient;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.network.HitMarkerPacket;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class HitMarkerHud {
    private static final HitMarkerState STATE = new HitMarkerState();
    private static final RandomSource RANDOM = RandomSource.create();
    private static final float DIAGONAL = (float)Math.sqrt(.5);
    private static ClientLevel world;

    private HitMarkerHud() {}

    private static void world(ClientLevel level) {
        if (level == world) return;
        STATE.clear();
        world = level;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        world(null);
    }

    public static void receive(byte kind) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        boolean kill = kind == HitMarkerPacket.KILL;
        if (!kill && kind != HitMarkerPacket.HIT && kind != HitMarkerPacket.VEHICLE_HIT) return;
        world(mc.level);
        long now = Util.getMillis();
        if (HitSfxClientConfig.hitMarkerEnabled()) STATE.show(kill, now);
        if (!HitSfxClientConfig.hitMarkerAudioEnabled()) return;
        float volume = HitSfxClientConfig.hitMarkerVolume();
        if (!(volume > 0) || !STATE.allowSound(kill, now)) return;
        var event = kill ? ModSounds.HITMARKER_KILL
                : kind == HitMarkerPacket.VEHICLE_HIT ? ModSounds.HITMARKER_VEHICLE : ModSounds.HITMARKER_HIT;
        float pitch = kill ? 1f : .97f + RANDOM.nextFloat() * .06f;
        var sound = new SimpleSoundInstance(event.get().getLocation(), SoundSource.MASTER,
                kill ? volume * 1.1f : volume, pitch, RANDOM, false, 0,
                SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        if (!RadarAudioClient.play(sound, 0, false)) mc.getSoundManager().play(sound);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void draw(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        world(mc.level);
        long now = Util.getMillis();
        if (!STATE.active(now) || mc.player == null || mc.options.hideGui || mc.screen != null
                || !HitSfxClientConfig.hitMarkerEnabled()) return;
        var g = event.getGuiGraphics();
        boolean kill = STATE.kill();
        float scale = STATE.scale(now), alpha = STATE.alpha(now);
        float inner = (kill ? 4.5f : 4f) * scale, outer = (kill ? 12.5f : 9.5f) * scale;
        float half = (kill ? 1f : .75f) * scale;
        float gb = kill ? 46f / 255 : 1f;
        var pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(g.guiWidth() / 2f, g.guiHeight() / 2f, 600);
            var matrix = pose.last().pose();
            var buffer = GuiShaderSafeMesh.quads(g);
            for (int i = 0; i < 4; i++) {
                float dx = (i & 1) == 0 ? DIAGONAL : -DIAGONAL;
                float dy = (i & 2) == 0 ? DIAGONAL : -DIAGONAL;
                stroke(buffer, matrix, dx, dy, inner-1, outer+1, half+1, 0, 0, alpha * .65f);
                stroke(buffer, matrix, dx, dy, inner, outer, half, 1, gb, alpha);
            }
        } finally {
            pose.popPose();
        }
        g.flush();
    }

    private static void stroke(VertexConsumer buffer, Matrix4f matrix, float dx, float dy,
                               float inner, float outer, float half, float r, float gb, float alpha) {
        float nx = -dy * half, ny = dx * half;
        GuiShaderSafeMesh.quad(buffer, matrix,
                dx*inner+nx, dy*inner+ny, dx*outer+nx, dy*outer+ny,
                dx*outer-nx, dy*outer-ny, dx*inner-nx, dy*inner-ny, r, gb, gb, alpha);
    }
}
