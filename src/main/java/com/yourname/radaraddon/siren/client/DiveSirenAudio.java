package com.yourname.radaraddon.siren.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.siren.DiveSirenState;
import com.yourname.radaraddon.vs2.VsPhysics;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A packet describes one whole ship, even when none of its chunks are visible. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID, value=Dist.CLIENT)
public final class DiveSirenAudio {
    private static final DiveSirenAudio LIVE = new DiveSirenAudio();
    static final int LIMIT = 8, TIMEOUT = 12, RANGE = 960;
    final Long2ObjectOpenHashMap<DiveSirenAudioSource> sources = new Long2ObjectOpenHashMap<>(LIMIT);
    private ClientLevel world;
    private long carrierId;

    private boolean listening(Minecraft mc) {
        if (world != mc.level) {
            clear();
            world = mc.level;
        }
        if (world != null && mc.player != null && !mc.isPaused() && !(mc.screen instanceof PauseScreen))
            return true;
        if (!sources.isEmpty()) clear();
        return false;
    }

    public static void receive(DiveSirenState packet) {
        var mc = Minecraft.getInstance();
        if (!LIVE.listening(mc) || !mc.level.dimension().location().equals(packet.dimension())) return;
        LIVE.accept(packet, mc.gameRenderer.getMainCamera().getPosition(), LIVE.carrierId);
    }

    void accept(DiveSirenState p, Vec3 ear, long own) {
        double distance = p.pos().distanceToSqr(ear);
        if (!(p.spool() > 0 && p.volumeScale() > 0 && distance <= RANGE*RANGE)
                || !Float.isFinite(p.volumeScale()) || !Float.isFinite(p.spool()) || !Double.isFinite(p.vel().lengthSqr())) {
            var stopped = sources.remove(p.shipId());
            if (stopped != null) stopped.stop();
            return;
        }
        var source = sources.get(p.shipId());
        if (source != null) {
            source.packet = p;
            source.age = 0;
            return;
        }
        if (sources.size() >= LIMIT) {
            // A new nearby source can replace a distant one, but never the listener's own ship.
            DiveSirenAudioSource victim = null;
            double farthest = p.shipId() == own ? -1 : distance;
            for (var other : sources.values()) {
                if (other.packet.shipId() == own) continue;
                double d = other.pos.distanceToSqr(ear);
                if (d > farthest) { farthest = d; victim = other; }
            }
            if (victim == null) return;
            sources.remove(victim.packet.shipId());
            victim.stop();
        }
        sources.put(p.shipId(), new DiveSirenAudioSource(p));
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (!LIVE.listening(mc) || LIVE.sources.isEmpty()) return;
        var carrier = VsPhysics.clientCarrier(mc.player);
        Vec3 velocity = carrier != null ? VsPhysics.linearVelocity(carrier) : mc.player.getDeltaMovement().scale(20);
        LIVE.carrierId = carrier == null ? 0 : carrier.getId();
        LIVE.advance(mc.gameRenderer.getMainCamera().getPosition(), velocity, LIVE.carrierId);
        for (var source : LIVE.sources.values()) source.play();
    }

    void advance(Vec3 ear, Vec3 velocity, long own) {
        for (var it = sources.values().iterator(); it.hasNext();) {
            var source = it.next();
            if (!source.advance(ear, velocity, own)) {
                source.stop();
                it.remove();
            }
        }
    }

    void clear() {
        for (var source : sources.values()) source.stop();
        sources.clear();
        carrierId = 0;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        LIVE.clear();
        LIVE.world = null;
    }
}
