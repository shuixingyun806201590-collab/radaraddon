package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.audio.RadarAudioClient;
import com.yourname.radaraddon.audio.RadarPcmMixer;
import com.yourname.radaraddon.campaign.client.CampaignKillHud;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.network.HitMarkerPacket;
import java.util.ArrayDeque;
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
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class HitMarkerHud {
    private static final HitMarkerState STATE = new HitMarkerState();
    private static final RandomSource RANDOM = RandomSource.create();
    private static final float DIAGONAL = (float)Math.sqrt(.5);
    private static final ArrayDeque<SimpleSoundInstance> FALLBACK = new ArrayDeque<>();
    private static long fallbackDue;
    private static ClientLevel world;

    private HitMarkerHud() {}

    private static void world(ClientLevel level) {
        if (level == world) return;
        STATE.clear();
        FALLBACK.clear();
        fallbackDue = 0;
        world = level;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        world(null);
    }

    public static void receive(byte kind, String unitName) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        var event = switch (kind) {
            case HitMarkerPacket.HIT -> ModSounds.HITMARKER_HIT;
            case HitMarkerPacket.VEHICLE_HIT -> ModSounds.HITMARKER_VEHICLE;
            case HitMarkerPacket.VEHICLE_AIR_HIT -> ModSounds.HITMARKER_VEHICLE_AIR;
            case HitMarkerPacket.KILL -> ModSounds.HITMARKER_KILL;
            case HitMarkerPacket.HEADSHOT_KILL -> ModSounds.HITMARKER_HEADSHOT_KILL;
            case HitMarkerPacket.FRIENDLY_HIT -> ModSounds.HITMARKER_FRIENDLY_HIT;
            case HitMarkerPacket.FRIENDLY_KILL -> ModSounds.HITMARKER_FRIENDLY_KILL;
            default -> null;
        };
        if (event == null) return;
        world(mc.level);
        com.yourname.radaraddon.weather.client.WonderAtmosphereClient.combat();
        long now = Util.getMillis();
        if (kind == HitMarkerPacket.FRIENDLY_KILL) CampaignKillHud.friendly(unitName);
        if (HitSfxClientConfig.hitMarkerEnabled()) STATE.show(kind, now);
        if (!HitSfxClientConfig.hitMarkerAudioEnabled()) return;
        float volume = HitSfxClientConfig.hitMarkerVolume();
        if (!(volume > 0) || !STATE.allowSound(kind, now)) return;
        boolean kill = HitMarkerState.enemyKill(kind);
        long delay = kill ? STATE.scheduleKill(now) : 0;
        if (delay < 0) return;
        float pitch = switch (kind) {
            case HitMarkerPacket.KILL, HitMarkerPacket.HEADSHOT_KILL -> STATE.killPitch();
            case HitMarkerPacket.FRIENDLY_HIT, HitMarkerPacket.FRIENDLY_KILL -> 1f;
            default -> .97f + RANDOM.nextFloat() * .06f;
        };
        var sound = new SimpleSoundInstance(event.get().getLocation(), SoundSource.MASTER,
                kill ? volume * 1.1f : volume, pitch, RANDOM, false, 0,
                SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        if (RadarAudioClient.playFrames(sound, Math.round(delay * RadarPcmMixer.RATE / 1000.0), false)) return;
        if (kill && (!FALLBACK.isEmpty() || now < fallbackDue)) {
            if (FALLBACK.size() < HitMarkerState.MAX_PENDING) FALLBACK.addLast(sound);
            return;
        }
        if (kill) fallbackDue = now + HitMarkerState.SPACING_MS;
        mc.getSoundManager().play(sound);
    }

    // The built-in sound queue only accepts whole ticks. Do not batch overdue notes on a slow frame.
    @SubscribeEvent public static void fallback(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || FALLBACK.isEmpty()) return;
        var mc = Minecraft.getInstance();
        world(mc.level);
        if (mc.player == null || mc.isPaused() || !HitSfxClientConfig.hitMarkerAudioEnabled()
                || HitSfxClientConfig.independentAudio() || HitSfxClientConfig.hitMarkerVolume() <= 0) {
            FALLBACK.clear();
            return;
        }
        long now = Util.getMillis();
        if (!FALLBACK.isEmpty() && now >= fallbackDue) {
            mc.getSoundManager().play(FALLBACK.removeFirst());
            fallbackDue = now + HitMarkerState.SPACING_MS;
        }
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
        float inner = (kill ? 3.5f : 3f) * scale, outer = (kill ? 8.5f : 6.5f) * scale;
        float half = kill ? .55f : .42f;
        int color = STATE.color();
        var pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(g.guiWidth() / 2f, g.guiHeight() / 2f, 600);
            var matrix = pose.last().pose();
            var buffer = GuiShaderSafeMesh.quads(g);
            for (int i = 0; i < 4; i++) {
                float dx = (i & 1) == 0 ? DIAGONAL : -DIAGONAL;
                float dy = (i & 2) == 0 ? DIAGONAL : -DIAGONAL;
                stroke(buffer, matrix, dx, dy, inner-.45f, outer+.45f, half+.45f, 0, alpha * .5f);
                stroke(buffer, matrix, dx, dy, inner, outer, half, color, alpha);
            }
        } finally {
            pose.popPose();
        }
        g.flush();
    }

    private static void stroke(VertexConsumer buffer, Matrix4f matrix, float dx, float dy,
                               float inner, float outer, float half, int rgb, float alpha) {
        float nx = -dy * half, ny = dx * half;
        GuiShaderSafeMesh.quad(buffer, matrix,
                dx*inner+nx, dy*inner+ny, dx*outer+nx, dy*outer+ny,
                dx*outer-nx, dy*outer-ny, dx*inner-nx, dy*inner-ny,
                (rgb >> 16) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, alpha);
    }
}
