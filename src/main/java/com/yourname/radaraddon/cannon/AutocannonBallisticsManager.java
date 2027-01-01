package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Owned exclusively by the server thread. Neither projectiles nor level references are persisted. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class AutocannonBallisticsManager implements CannonFlight.Space {
    static final int LIMIT = 4096;
    private static final IdentityHashMap<ServerLevel,AutocannonBallisticsManager> LEVELS = new IdentityHashMap<>();
    private final ServerLevel level;
    private int sequence;
    final java.util.Map<Long, AiCannonBridge> aircraft = new java.util.HashMap<>();
    private final ArrayList<AutocannonShot> shots = new ArrayList<>(128);

    private static final CannonFarSurface.Budget BUDGET = new CannonFarSurface.Budget();
    private final CannonFarSurface terrain;

    AutocannonBallisticsManager(ServerLevel level) {
        this.level=level;
        terrain=level==null ? null : new CannonFarSurface(level,BUDGET);
    }

    static AutocannonBallisticsManager forLevel(ServerLevel level) {
        return LEVELS.computeIfAbsent(level,AutocannonBallisticsManager::new);
    }

    /** For validation only. The hot path never copies the active set. */
    public static List<AutocannonShot> active(ServerLevel level) {
        var manager=LEVELS.get(level);
        return manager==null ? List.of() : List.copyOf(manager.shots);
    }

    AutocannonShot launch(Vec3 at, Vec3 velocity, long shipId, UUID owner, AircraftCannonProfile profile,
                          CannonAmmo ammo, boolean tracer) {
        if (shots.size()>=LIMIT || !profile.accepts(ammo) || !Double.isFinite(at.lengthSqr())
                || !(velocity.lengthSqr()>0 && velocity.lengthSqr()<=1024*1024)) return null;
        if (++sequence<=0) sequence=1;
        var shot = new AutocannonShot(sequence,level,at,velocity,shipId,owner,profile,ammo,tracer);
        shots.add(shot);
        return shot;
    }

    @Override public boolean loaded(int x, int z) {
        return level.getChunkSource().getChunkNow(x,z)!=null;
    }

    @Override public boolean sweep(AutocannonShot shot,Vec3 start,Vec3 end) {
        return shot.sweep(level,start,end);
    }

    @Override public boolean far(AutocannonShot shot, Vec3 start, Vec3 end) {
        return shot.far(level,terrain,start,end);
    }

    int advance(CannonFlight.Space space, int bottom) {
        // Constant-time removal. A shot launched by a callback waits for the next tick.
        for (int i=shots.size()-1;i>=0;i--) {
            var shot=shots.get(i);
            shot.advance(space,level,bottom);
            if (shot.isRemoved()) {
                int tail=shots.size()-1;
                if (i!=tail) shots.set(i,shots.get(tail));
                shots.remove(tail);
            }
        }
        return shots.size();
    }

    @SubscribeEvent public static void begin(TickEvent.ServerTickEvent event) {
        if (event.phase==TickEvent.Phase.START) BUDGET.beginTick();
    }

    private static void release(ServerLevel server) {
        var manager=LEVELS.remove(server);
        if (manager!=null) manager.terrain.detach();
    }

    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || !(event.level instanceof ServerLevel server)) return;
        var manager=LEVELS.get(server);
        if (manager==null) return;
        long now=server.getGameTime();
        if (now%40==0) manager.aircraft.values().removeIf(gun -> gun.expired(now));
        if (manager.shots.isEmpty()) return;
        if (!VsPhysics.isLiveLevel(server)) { release(server); return; }
        manager.advance(manager,server.getMinBuildHeight());
    }

    @SubscribeEvent public static void forget(net.minecraftforge.event.level.ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel server && server.getServer().isSameThread()) {
            var manager=LEVELS.get(server);
            if (manager!=null) {
                var chunk=event.getChunk().getPos();
                manager.terrain.invalidate(chunk.x,chunk.z);
            }
        }
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel server) release(server);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        for (var manager:LEVELS.values()) manager.terrain.detach();
        LEVELS.clear();
        BUDGET.close();
    }
}
