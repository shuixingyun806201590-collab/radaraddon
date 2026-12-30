package com.yourname.radaraddon.siren;

import com.yourname.radaraddon.vs2.VsPhysics;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import org.valkyrienskies.core.api.ships.LoadedShip;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon")
public final class DiveSirenBroadcast {
    // Server thread only. At most 512 active ships per dimension. A missed source tick retires the group.
    private static final Map<ServerLevel, Long2ObjectOpenHashMap<DiveSirenBroadcast>> ACTIVE = new IdentityHashMap<>();
    private static final int LIMIT = 512;
    private final DiveSirenGroup group = new DiveSirenGroup();
    private final Set<ServerPlayer> listeners = new HashSet<>();
    private LoadedShip ship;
    private Vec3 velocity;
    private int waitTicks;

    static void submit(ServerLevel level, LoadedShip ship, BlockPos pos, Vec3 velocity, float spool, float volume) {
        var ships = ACTIVE.computeIfAbsent(level, ignored -> new Long2ObjectOpenHashMap<>());
        long id = ship.getId();
        var source = ships.get(id);
        if (source == null) {
            if (ships.size() >= LIMIT) return;
            source = new DiveSirenBroadcast();
            ships.put(id, source);
        }
        source.ship = ship;
        source.velocity = velocity;
        source.group.add(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, spool, volume);
    }

    @SubscribeEvent
    public static void flush(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        var ships = ACTIVE.get(level);
        if (ships == null) return;
        var it = ships.long2ObjectEntrySet().fastIterator();
        while (it.hasNext()) {
            var entry = it.next();
            var source = entry.getValue();
            if (source.group.count == 0) {
                source.stop(level, entry.getLongKey());
                it.remove();
            } else {
                if (source.waitTicks-- <= 0) {
                    source.publish(level, entry.getLongKey());
                    source.waitTicks = 2;
                }
                source.group.clear();
                source.ship = null;
            }
        }
        if (ships.isEmpty()) ACTIVE.remove(level);
    }

    private void publish(ServerLevel level, long id) {
        int n = group.count;
        Vec3 at = VsPhysics.deviceWorldPoint(ship, group.x / n, group.y / n, group.z / n);
        if (!Double.isFinite(at.lengthSqr()) || !Double.isFinite(velocity.lengthSqr())) {
            stop(level, id);
            return;
        }
        var packet = new DiveSirenState(level.dimension().location(), id, at, velocity, group.spool, group.gain());
        // Only the previous audience is retained, for at most three ticks and never beyond unload.
        listeners.removeIf(p -> p.isRemoved() || p.level() != level);
        for (var player : level.players()) {
            if (VsPhysics.viewerPosition(player).distanceToSqr(at) <= 960 * 960) {
                listeners.add(player);
                DiveSirenNetwork.send(player, packet);
            } else if (listeners.remove(player)) DiveSirenNetwork.send(player, end(level, id));
        }
    }

    private static DiveSirenState end(ServerLevel level, long id) {
        return new DiveSirenState(level.dimension().location(), id, Vec3.ZERO, Vec3.ZERO, 0, 0);
    }

    private void stop(ServerLevel level, long id) {
        var packet = end(level, id);
        for (var player : listeners) DiveSirenNetwork.send(player, packet);
        listeners.clear();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) ACTIVE.remove(level);
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        ACTIVE.clear();
    }
}
