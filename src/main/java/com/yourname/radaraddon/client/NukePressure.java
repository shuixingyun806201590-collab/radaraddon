package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.munitions.WeaponSpectacle;
import com.yourname.radaraddon.network.NukeSpectaclePacket;
import com.yourname.radaraddon.network.ScreenShakePacket;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** One additive arrival per received NUKE event. The original burst owns its own clock and audio. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID, value=Dist.CLIENT)
public final class NukePressure {
    private static final boolean TRACE = Boolean.getBoolean("radaraddon.testNukePressure");
    private static final NukePressure[] ACTIVE = new NukePressure[32];
    private static int count;
    private final ClientLevel world;
    private final long start;
    private final NukeSpectaclePacket packet;
    private final double distance;

    private NukePressure(ClientLevel level, NukeSpectaclePacket packet, double distance) {
        this.world = level;
        this.start = level.getGameTime();
        this.packet = packet;
        this.distance = distance;
    }

    static void afterSpectacle(NukeSpectaclePacket msg) {
        if (msg == null || msg.kind != WeaponSpectacle.NUKE) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        double metres = Math.sqrt(VsPhysics.viewerPosition(mc.player).distanceToSqr(msg.x, msg.y, msg.z));
        if (!(metres <= WeaponSpectacle.rangeOf(msg.kind))) return;
        if (count == ACTIVE.length) System.arraycopy(ACTIVE, 1, ACTIVE, 0, --count);
        ACTIVE[count++] = new NukePressure(mc.level, msg, metres);
        if (TRACE) RadarAddonMod.LOGGER.info("[NukePressure] scheduled metres={} delay={} tick={}",
                metres, FalloutAcoustics.delay(metres), mc.level.getGameTime());
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (count == 0 || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        int live = 0;
        for (int i=0; i<count; i++) {
            NukePressure wave = ACTIVE[i];
            if (mc.level != wave.world || mc.player == null) continue;
            long age = wave.world.getGameTime() - wave.start;
            if (age < 0) continue;
            if (mc.isPaused() || age < FalloutAcoustics.delay(wave.distance)) ACTIVE[live++] = wave;
            else wave.arrive(mc, age);
        }
        java.util.Arrays.fill(ACTIVE, live, count, null);
        count = live;
    }

    private void arrive(Minecraft mc, long age) {
        float force = FalloutAcoustics.force(distance);
        // Same camera-only packet path as ground impacts, without a second network round trip.
        ClientPacketHooks.screenShake(new ScreenShakePacket(force, -(12 + Math.round(4 * force))));
        if (packet.playAudio) {
            var eye = mc.gameRenderer.getMainCamera().getPosition();
            double dx = packet.x - eye.x, dy = packet.y - eye.y, dz = packet.z - eye.z;
            double scale = 6 / Math.max(.01, Math.sqrt(dx*dx + dy*dy + dz*dz));
            // Mono world-space source. The manual distance envelope must not be attenuated twice.
            mc.getSoundManager().play(new SimpleSoundInstance(ModSounds.FALLOUT_PRESSURE.get().getLocation(),
                    SoundSource.BLOCKS, .12f + .177f * force, 1, SoundInstance.createUnseededRandom(),
                    false, 0, SoundInstance.Attenuation.NONE, eye.x+scale*dx, eye.y+scale*dy, eye.z+scale*dz, false));
        }
        if (TRACE) RadarAddonMod.LOGGER.info("[NukePressure] arrived age={} force={} audio={}", age, force, packet.playAudio);
    }
}
