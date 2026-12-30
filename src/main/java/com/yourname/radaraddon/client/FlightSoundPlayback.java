package com.yourname.radaraddon.client;

import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.components.SubtitleOverlay;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import java.lang.reflect.Field;
import java.util.UUID;

/** Client-thread listener position, game volume controls and vanilla accessibility captions. */
final class FlightSoundPlayback {
    private static Field subtitleOverlay;
    private static boolean subtitleUnavailable;
    private FlightSoundPlayback() {}

    static void whistle(UUID id, boolean incoming, Vec3 position, float volume, boolean first,
                        double pitch, com.yourname.radaraddon.bread.BombWhistleTier tier) {
        Minecraft mc = Minecraft.getInstance();
        double gain = level(mc, SoundSource.WEATHER) * volume;
        if (!HitSfxClientConfig.independentAudio()) {
            BombWhistleOutput.stop(id, incoming);
            if (first) vanilla(mc, incoming ? ModSounds.JDAM_INCOMING.get() : ModSounds.JDAM_FALL.get(),
                    SoundSource.WEATHER, position, volume);
            return;
        }
        BombWhistleOutput.publish(id, incoming, gain, pan(mc, position), pitch, tier);
        if (first && gain > 0 && mc.options.showSubtitles().get()) {
            caption(mc, incoming ? ModSounds.JDAM_INCOMING.get() : ModSounds.JDAM_FALL.get(),
                    SoundSource.WEATHER, position);
        }
    }

    static void boom(byte band, Vec3 position, float volume, SoundSource category) {
        Minecraft mc = Minecraft.getInstance();
        double gain = level(mc, category) * volume;
        if (gain <= 0) return;
        if (!HitSfxClientConfig.independentAudio()) {
            vanilla(mc, band == 0 ? ModSounds.SONIC_BOOM_NEAR.get()
                    : band == 1 ? ModSounds.SONIC_BOOM_MID.get() : ModSounds.SONIC_BOOM_FAR.get(), category, position, volume);
            return;
        }
        BombWhistleOutput.oneShotBoom(band, gain, pan(mc, position));
        if (mc.options.showSubtitles().get()) {
            SoundEvent event = band == 0 ? ModSounds.SONIC_BOOM_NEAR.get()
                    : band == 1 ? ModSounds.SONIC_BOOM_MID.get() : ModSounds.SONIC_BOOM_FAR.get();
            caption(mc, event, category, position);
        }
    }

    private static void vanilla(Minecraft mc, SoundEvent event, SoundSource source, Vec3 at, float volume) {
        mc.getSoundManager().play(new SimpleSoundInstance(event.getLocation(), source, volume, 1,
                SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, at.x, at.y, at.z, false));
    }

    private static double level(Minecraft mc, SoundSource category) {
        return mc.options.getSoundSourceVolume(SoundSource.MASTER) * mc.options.getSoundSourceVolume(category);
    }

    private static double pan(Minecraft mc, Vec3 position) {
        var camera = mc.gameRenderer.getMainCamera();
        Vec3 listener = camera.getPosition();
        double dx = position.x - listener.x, dy = position.y - listener.y, dz = position.z - listener.z;
        var left = camera.getLeftVector();
        double distance = Math.max(1, Math.sqrt(dx*dx + dy*dy + dz*dz));
        return Math.max(-1, Math.min(1, -(dx*left.x() + dy*left.y() + dz*left.z()) / distance));
    }

    private static void caption(Minecraft mc, SoundEvent event, SoundSource category, Vec3 position) {
        if (subtitleUnavailable) return;
        var subtitle = mc.getSoundManager().getSoundEvent(event.getLocation());
        if (subtitle == null) return;
        var sound = new SimpleSoundInstance(event, category, 1, 1, SoundInstance.createUnseededRandom(),
                position.x, position.y, position.z);
        try {
            // Forge translates the SRG field in development as well as in the production client.
            if (subtitleOverlay == null) subtitleOverlay = ObfuscationReflectionHelper.findField(Gui.class, "f_92996_");
            ((SubtitleOverlay)subtitleOverlay.get(mc.gui)).onPlaySound(sound, subtitle);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            subtitleUnavailable = true;
            RadarAddonMod.LOGGER.warn("Unable to display flight sound subtitles", ex);
        }
    }
}
