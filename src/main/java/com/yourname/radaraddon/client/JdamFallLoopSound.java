package com.yourname.radaraddon.client;

import com.yourname.radaraddon.bread.BombWhistleTier;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Each listener plays at most one voice of each kind per bomb, across native/virtual transitions. */
@OnlyIn(Dist.CLIENT)
public final class JdamFallLoopSound {
    static final int RELEASE_TICKS = 40;
    private static final Map<UUID, BombWhistleMix> LIVE = new HashMap<>();
    private static Vec3 lastListener;
    private static long listenerTick;
    private static final Map<UUID, Long> ENDED = new LinkedHashMap<>();
    private final UUID key;
    private final boolean incoming;
    private final BombWhistleTier tier;
    private double pitch;
    private Vec3 position;
    private float gain;

    JdamFallLoopSound(UUID key, boolean incoming, BombWhistleTier tier) {
        this.tier = tier;
        this.key = key;
        this.incoming = incoming;
    }

    void move(Vec3 p, float volume, double pitch) {
        this.pitch = pitch;
        boolean first = position == null;
        position = p;
        gain = volume;
        FlightSoundPlayback.whistle(key, incoming, p, volume, first, pitch, tier);
    }
    void fadeUnavailable() { if (position != null) move(position, gain * .65f, pitch); }
    void end() { BombWhistleOutput.stop(key, incoming); }

    static void release(UUID id, long ship, Vec3 mount, BombWhistleTier tier) {
        if (id==null || tier==null || ship==0 || mount==null || !Double.isFinite(mount.x+mount.y+mount.z)
                || !MunitionDisplay.ensureWorld() || MunitionDisplay.finished(id) || ENDED.containsKey(id)) return;
        var mix = state(id,tier);
        if (mix!=null && mix.release==null)
            mix.release=new BombWhistleRelease(ship,mount,MunitionFrameClock.clientTick());
    }

    public static void ensure(Entity bomb) {
        if (bomb!=null && !MunitionDisplay.tracked(bomb.getUUID())) ensure(bomb,false);
    }
    static void ensureLogical(Entity bomb) { ensure(bomb,true); }
    private static void ensure(Entity bomb, boolean logical) {
        if (bomb==null || bomb.level()!=Minecraft.getInstance().level || !bomb.isAlive()
                || MunitionDisplay.finished(bomb.getUUID()) || ENDED.containsKey(bomb.getUUID())) return;
        BombWhistleMix state=state(bomb.getUUID(),BombWhistleTier.of(bomb));
        if (state==null) return;
        state.source=bomb;
        state.logical=logical;
    }

    /** Only known whistle-capable echo types call this; velocity is in blocks per game tick. */
    static void echo(UUID id,Vec3 position,Vec3 velocity,BombWhistleTier tier) {
        if (!MunitionDisplay.ensureWorld() || MunitionDisplay.finished(id) || ENDED.containsKey(id)
                || position==null || velocity==null || !Double.isFinite(position.x+position.y+position.z+velocity.x+velocity.y+velocity.z)) return;
        BombWhistleMix mix=state(id,tier);
        if (mix!=null) {
            mix.echoPosition=position;
            mix.echoVelocity=velocity;
            mix.echoTick=MunitionFrameClock.clientTick();
        }
    }
    static void echoEnded(UUID id) {
        BombWhistleMix mix=LIVE.get(id);
        if (mix!=null) mix.echoPosition=null;
    }
    private static BombWhistleMix state(UUID id,BombWhistleTier tier) {
        if (tier==null) return null;
        BombWhistleMix mix=LIVE.get(id);
        if (mix==null && LIVE.size()<256) {
            mix=new BombWhistleMix(id,tier);
            LIVE.put(id,mix);
        }
        return mix;
    }
    static void tickAll() {
        long now=MunitionFrameClock.clientTick();
        if (!ENDED.isEmpty()) ENDED.values().removeIf(t -> now-t>200);
        if (LIVE.isEmpty()) { lastListener=null; return; }
        Minecraft mc=Minecraft.getInstance();
        Vec3 listener=mc.gameRenderer.getMainCamera().getPosition();
        Vec3 listenerVelocity=Vec3.ZERO;
        if (lastListener!=null && now>listenerTick && now-listenerTick<=3) {
            Vec3 v=listener.subtract(lastListener).scale(20.0/(now-listenerTick));
            if (v.lengthSqr()<400*400) listenerVelocity=v;
        }
        listenerTick=now;
        lastListener=listener;
        var it=LIVE.values().iterator();
        while (it.hasNext()) {
            BombWhistleMix mix=it.next();
            if (!mix.update(mc,listener,listenerVelocity,now)) { mix.end(); it.remove(); }
        }
    }
    /** Interest removal ends the approach. A live release voice already has its independent aircraft anchor. */
    static void detach(UUID id) {
        BombWhistleMix mix=LIVE.get(id);
        if (mix!=null && !mix.detach(MunitionFrameClock.clientTick())) { mix.end(); LIVE.remove(id); }
    }
    static void rememberTerminal(UUID id) {
        if (ENDED.size()>=512 && !ENDED.containsKey(id)) ENDED.remove(ENDED.keySet().iterator().next());
        ENDED.put(id,MunitionFrameClock.clientTick());
    }
    static void terminalIfBound(UUID id) {
        if (LIVE.containsKey(id)) {
            rememberTerminal(id);
            finish(id);
        }
    }
    static void stopForEntity(Entity e) { if (e!=null) stopBound(e); }
    static void stopLogical(Entity e) { if (e!=null) stopBound(e); }
    private static void stopBound(Entity e) {
        BombWhistleMix state=LIVE.get(e.getUUID());
        if (state!=null && state.source==e) finish(e.getUUID());
    }
    static void finish(UUID id) {
        BombWhistleMix mix=LIVE.remove(id);
        if (mix!=null) mix.end();
    }
    static void clear() {
        LIVE.values().forEach(BombWhistleMix::end);
        BombWhistleOutput.clear();
        LIVE.clear(); ENDED.clear(); lastListener=null;
    }
}
