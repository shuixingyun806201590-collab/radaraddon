package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.RackDropVisualPacket;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.LinkedHashMap;
import java.util.UUID;

/** Draw only the short release in the carrier frame. A UUID survives native-to-virtual transfer. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class RackDropVisual {
    private static final LinkedHashMap<UUID, RackDropVisual> ACTIVE = new LinkedHashMap<>();
    private static ClientLevel world;
    private static long clientTick;
    private final RackDropVisualPacket shot;
    private final long received;
    private final long receivedFrame;
    private Vec3 firstPosition, railOffset;
    private double offsetLength;
    private long lastSample;
    private RackDropVisual(RackDropVisualPacket shot, long received) {
        this.shot = shot;
        this.received = received;
        this.receivedFrame = MunitionFrameClock.receiptNanos();
    }

    public static void receive(RackDropVisualPacket packet) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(packet.dimension())) return;
        if (world != level) { ACTIVE.clear(); world=level; }
        if (ACTIVE.containsKey(packet.id())) return;
        JdamFallLoopSound.release(packet.id(), packet.ship(), packet.mount(), packet.whistleTier());
        if (ACTIVE.size() >= 128) ACTIVE.remove(ACTIVE.keySet().iterator().next());
        ACTIVE.put(packet.id(), new RackDropVisual(packet, clientTick));
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || Minecraft.getInstance().isPaused()) return;
        ++clientTick;
        if (ACTIVE.isEmpty()) return;
        var level=Minecraft.getInstance().level;
        if (level != world) { ACTIVE.clear(); world=null; return; }
        long now=clientTick;
        ACTIVE.values().removeIf(v -> now < v.received || (v.firstPosition == null
                ? now - v.received >= 8 : now - v.lastSample >= 8 || v.offsetLength == 0));
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { ACTIVE.clear(); world=null; }

    public static Vec3 position(UUID id, float partial, double x,double y,double z) {
        if (ACTIVE.isEmpty() || world != Minecraft.getInstance().level) return null;
        var state=ACTIVE.get(id);
        if (state==null) return null;
        Vec3 raw = new Vec3(x, y, z);
        if (state.firstPosition == null) {
            double age = Math.max(0L, MunitionFrameClock.frameNanos() - state.receivedFrame)
                    * 2e-8 * MunitionFrameClock.rate();
            if (age >= 8) return null;
            var shot = state.shot;
            var ship = VsPhysics.loadedShipById(world, shot.ship());
            var rail = VsPhysics.pointToWorld(ship, shot.mount(), true);
            if (rail == null) return null;
            state.firstPosition = raw;
            state.railOffset = rail.add(shot.relative().scale(age)).subtract(raw);
            state.offsetLength = state.railOffset.length();
        }
        state.lastSample = clientTick;
        if (state.offsetLength == 0) return null;
        // Retire the initial screen-space discrepancy in world coordinates. Spending at most
        // half the model's travel on correction cannot reverse a forward step, even if the
        // aircraft brakes or turns and the client delivers several frames in one tick.
        double remaining = state.offsetLength - 0.5 * raw.distanceTo(state.firstPosition);
        if (remaining <= 0) {
            state.offsetLength = 0;
            return null;
        }
        return raw.add(state.railOffset.scale(remaining / state.offsetLength));
    }
    public static boolean has(Entity e) {
        return !ACTIVE.isEmpty() && e.level()==world && ACTIVE.containsKey(e.getUUID());
    }
}
