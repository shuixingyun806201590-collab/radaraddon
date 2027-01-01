package com.yourname.radaraddon.client;

import com.yourname.radaraddon.sfx.hit.*;
import net.minecraft.client.Minecraft;
import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * SFX-HIT-1 client playback (render thread): each event picks its layer and gain from the camera distance
 * ({@link HitSfxRules}), is delayed by the distance (17 blocks/tick) and played positioned but without vanilla attenuation
 * (the falloff is in the gain). {@link HitSfxClientGate} caps it. With the switch off, events whose old sound the server no
 * longer plays get it back ({@link HitSfxFallback}); CBC's own sounds come back because the mute needs the switch.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class HitSfxClient {
    static final HitSfxClientGate GATE = new HitSfxClientGate();
    static final boolean LOG = Boolean.getBoolean("radaraddon.hitsfx.log");
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("radaraddon");
    private static final RandomSource RANDOM = RandomSource.create();
    private static int vfxFailures;

    private HitSfxClient() {}

    /** Packet entry (SafeClientDispatch). */
    public static void receive(HitSfxBatchPacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || p == null) return;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        long now = mc.level.getGameTime();
        for (HitSfxEvent e : p.events) {
            // VFX-HIT-1: the visuals, whatever the sound switches say; a failure there must not cost this batch its sounds
            // (review 8.1-4): logged with its stack (first five, then every 200th), never silently dropped
            try {
                if (e.origin != HitSfxEvent.ORIGIN_AUDIO) HitVfxClient.spawn(mc, e);
            } catch (RuntimeException ex) {
                if (vfxFailures++ < 5 || vfxFailures % 200 == 0) LOGGER.error("[HITSFX] hit visuals failed ({} so far) for {} {}", vfxFailures, e.kind, e.material, ex);
            }
            // The infantry contact packet owns its sound budget. Keep this batch's visuals and flybys.
            if (e.origin == HitSfxEvent.ORIGIN_SOLDIER && !e.kind.flyby()) continue;
            // switched off (or flybys off for a flyby event): the old sound this event replaced, if any
            if (!HitSfxClientConfig.enabled() || (e.kind.flyby() && !HitSfxClientConfig.flyby())) {
                HitSfxFallbackSound f = HitSfxFallback.of(e.origin, e.kind);
                if (f != null) playFallback(mc, f, e);
                continue;
            }
            if (HitSfxRules.armor(e.domain)) {
                armor(e.domain, e.kind, e.caliber, new Vec3(e.x, e.y, e.z), e.count());
                continue;
            }
            double d = cam.distanceTo(new Vec3(e.x, e.y, e.z));
            HitSfxLayer layer = HitSfxRules.layer(e.kind, e.caliber, d);
            int delay = e.kind.flyby() ? 0 : HitSfxRules.delayTicks(d);
            if (layer == HitSfxLayer.NONE || !GATE.allowPlay(e.kind, e.x, e.y, e.z, now + delay)) continue;   // R4: counted at the start tick
            play(mc, HitSfxRules.eventName(e.kind, e.caliber, e.material, layer), e.kind, e.caliber, d, e.count(), e.x, e.y, e.z, delay);
        }
    }

    /** One arrival gate and one positioned playback path across all three contact packet types. */
    public static void armor(int domain, HitSfxKind kind, HitSfxCaliber caliber, Vec3 point, int count) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !HitSfxClientConfig.enabled()) return;
        double distance = mc.gameRenderer.getMainCamera().getPosition().distanceTo(point);
        HitSfxLayer layer = HitSfxRules.layer(kind, caliber, distance);
        if (layer == HitSfxLayer.NONE) return;
        int delay = HitSfxRules.delayTicks(distance);
        if (!GATE.allowArmor(domain, kind, point.x, point.y, point.z, mc.level.getGameTime() + delay)) return;
        play(mc, HitSfxRules.armorEvent(domain, kind, caliber, layer), kind, caliber, distance, count, point.x, point.y, point.z, delay);
    }

    static void play(Minecraft mc, String name, HitSfxKind kind, HitSfxCaliber caliber, double distance, int count,
                     double x, double y, double z, int delay) {
        SoundEvent ev = HitSfxSounds.get(name);
        if (ev == null) return;
        float gain = (name.startsWith("armor_hit_") ? HitSfxRules.armorGain(caliber, distance, count)
                : HitSfxRules.gain(kind, caliber, distance, count)) * HitSfxClientConfig.volume();
        if (gain <= 0.01f) return;
        float pitch = 0.97f + RANDOM.nextFloat() * 0.06f;
        SoundSource src = kind.flyby() ? SoundSource.NEUTRAL : SoundSource.BLOCKS;
        SimpleSoundInstance s = new SimpleSoundInstance(ev.getLocation(), src, gain, pitch, RANDOM, false, 0, SoundInstance.Attenuation.NONE, x, y, z, false);
        if (kind.flyby()) com.yourname.radaraddon.audio.BattleAcoustics.pass(new net.minecraft.world.phys.Vec3(x,y,z),
                gain,kind==HitSfxKind.FLYBY_SUPER,caliber==HitSfxCaliber.LARGE);
        long frames = kind.flyby() ? 0 : com.yourname.radaraddon.audio.RadarPcmMixer.delayFrames(distance);
        if (!com.yourname.radaraddon.audio.RadarAudioClient.playFrames(s, frames, kind.flyby())) {
            if (delay > 0) mc.getSoundManager().playDelayed(s, delay);
            else mc.getSoundManager().play(s);
        }
        if (LOG) LOGGER.info("[HITSFX] client play {} gain={} dist={} delay={}", name, String.format("%.2f", gain), String.format("%.1f", distance), delay);
    }

    public static void turret(Vec3 point, boolean gl, boolean hit) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        double d = mc.gameRenderer.getMainCamera().getPosition().distanceTo(point);
        if (d >= 256) return;
        float gain = (float)((1 - d / 256) / (1 + d / 80));
        if (hit) {
            if (gl && d < 20) ClientRecoilHandler.triggerScreenShake(.33f * (1 - (float)d / 20), -3);
            if (HitSfxClientConfig.enabled()) turretLayer(mc, (gl ? ModSounds.DUAL_GL_HIT : ModSounds.DUAL_MG_HIT).get(),
                    point, d, gain * HitSfxClientConfig.volume() * (gl ? .95f : .46f));
            return;
        }
        SoundEvent shot = gl
                ? (d < 38 ? ModSounds.DUAL_GL_NEAR : d < 105 ? ModSounds.DUAL_GL_MID : ModSounds.DUAL_GL_FAR).get()
                : (d < 38 ? ModSounds.DUAL_MG_NEAR : d < 105 ? ModSounds.DUAL_MG_MID : ModSounds.DUAL_MG_FAR).get();
        turretLayer(mc, shot, point, d, gain * (gl ? .94f : .78f));
        if (d < 28) turretLayer(mc, (gl ? ModSounds.DUAL_GL_ACTION : ModSounds.DUAL_MG_ACTION).get(),
                point, d, .33f * (1 - (float)d / 28));
    }

    private static void turretLayer(Minecraft mc, SoundEvent sound, Vec3 point, double d, float gain) {
        if (gain < .01f) return;
        SimpleSoundInstance s = new SimpleSoundInstance(sound.getLocation(), SoundSource.BLOCKS, gain, 1, RANDOM,
                false, 0, SoundInstance.Attenuation.NONE, point.x, point.y, point.z, false);
        long frames = com.yourname.radaraddon.audio.RadarPcmMixer.delayFrames(d);
        if (!com.yourname.radaraddon.audio.RadarAudioClient.playFrames(s, frames, false)) {
            int ticks = HitSfxRules.delayTicks(d);
            if (ticks > 0) mc.getSoundManager().playDelayed(s, ticks);
            else mc.getSoundManager().play(s);
        }
    }

    private static void playFallback(Minecraft mc, HitSfxFallbackSound f, HitSfxEvent e) {
        SoundEvent ev = BuiltInRegistries.SOUND_EVENT.get(new ResourceLocation(f.id));
        if (ev == null || mc.level == null) return;
        float pitch = f.pitch * (0.9f + RANDOM.nextFloat() * 0.2f);
        mc.level.playLocalSound(e.x, e.y, e.z, ev, e.kind.flyby() ? SoundSource.HOSTILE : SoundSource.HOSTILE, f.volume, pitch, false);
        if (LOG) LOGGER.info("[HITSFX] client fallback {} for {}", f.id, e.kind);
    }

    /** Mixin entry (MixinBlockHitEffectSfxMute / MixinBackupHitEffectSfxMute): inside playBlockHitEffect for one of our rounds? */
    public static boolean muteCbcHitSoundInContext() {
        if (!HitSfxMuteContext.replaced()) return false;   // lava / honey / molten metal: we report only water, keep CBC's sound
        return muteFor(HitSfxMuteContext.namespace());
    }

    /** StrafeImpactFx (M1) and the mixins: mute CBC's hit sound for a round of this namespace? */
    public static boolean muteFor(String namespace) {
        boolean m = HitSfxMute.cbcHitSound(HitSfxClientConfig.enabled(), HitSfxClientConfig.replaceCbc(), namespace);
        if (m && LOG) LOGGER.info("[HITSFX] client muted CBC hit sound ns={}", namespace);
        return m;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        GATE.clear();
        HitSfxMuteContext.exit();
    }
}
