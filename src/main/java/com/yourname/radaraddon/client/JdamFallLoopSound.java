package com.yourname.radaraddon.client;

import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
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
public final class JdamFallLoopSound extends AbstractTickableSoundInstance {
    static final int RELEASE_TICKS = 40;
    private static final Map<UUID, BombWhistleMix> LIVE = new HashMap<>();
    private static final Map<UUID, BombWhistleRelease> RELEASES = new LinkedHashMap<>();
    private static final Map<UUID, Long> ENDED = new LinkedHashMap<>();
    private final UUID key;
    private final boolean incoming;

    JdamFallLoopSound(UUID key, boolean incoming) {
        super(incoming ? ModSounds.JDAM_INCOMING.get() : ModSounds.JDAM_FALL.get(),
                SoundSource.WEATHER, SoundInstance.createUnseededRandom());
        this.key = key;
        this.incoming = incoming;
        looping = true;
        attenuation = Attenuation.NONE;
        relative = false;
        pitch = 1;
    }

    void move(Vec3 p, float gain) { x=p.x; y=p.y; z=p.z; volume=gain; }
    void fadeUnavailable() { volume *= .65f; }
    void end() { stop(); Minecraft.getInstance().getSoundManager().stop(this); }

    // Both voices update at client tick END, outside SoundEngine's tickable-sound iteration.
    @Override public void tick() {}

    static void release(UUID id, long ship, Vec3 mount) {
        if (id==null || ship==0 || mount==null || !Double.isFinite(mount.x+mount.y+mount.z)
                || !MunitionDisplay.ensureWorld() || MunitionDisplay.finished(id) || ENDED.containsKey(id) || RELEASES.containsKey(id)) return;
        BombWhistleMix mix=LIVE.get(id);
        if (mix!=null && mix.release!=null) return;
        var mark=new BombWhistleRelease(ship,mount,MunitionFrameClock.clientTick());
        if (mix!=null) mix.release=mark;
        else {
            if (RELEASES.size()>=128) RELEASES.remove(RELEASES.keySet().iterator().next());
            RELEASES.put(id,mark);
        }
    }

    public static void ensure(Entity bomb) {
        if (bomb!=null && !MunitionDisplay.tracked(bomb.getUUID())) ensure(bomb,false);
    }
    static void ensureLogical(Entity bomb) { ensure(bomb,true); }
    private static void ensure(Entity bomb, boolean logical) {
        if (bomb==null || bomb.level()!=Minecraft.getInstance().level || !bomb.isAlive()
                || MunitionDisplay.finished(bomb.getUUID()) || ENDED.containsKey(bomb.getUUID())) return;
        BombWhistleMix state=state(bomb.getUUID());
        if (state==null) return;
        state.source=bomb;
        state.logical=logical;
    }

    /** Only known whistle-capable echo types call this; velocity is in blocks per game tick. */
    static void echo(UUID id,Vec3 position,Vec3 velocity) {
        if (!MunitionDisplay.ensureWorld() || MunitionDisplay.finished(id) || ENDED.containsKey(id)
                || position==null || velocity==null || !Double.isFinite(position.x+position.y+position.z+velocity.x+velocity.y+velocity.z)) return;
        BombWhistleMix mix=state(id);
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
    private static BombWhistleMix state(UUID id) {
        BombWhistleMix mix=LIVE.get(id);
        if (mix==null && LIVE.size()<256) {
            mix=new BombWhistleMix(id);
            mix.release=RELEASES.remove(id);
            LIVE.put(id,mix);
        }
        return mix;
    }
    static void tickAll() {
        long now=MunitionFrameClock.clientTick();
        if (!ENDED.isEmpty()) ENDED.values().removeIf(t -> now-t>200);
        if (!RELEASES.isEmpty()) RELEASES.values().removeIf(r -> now<r.tick() || now-r.tick()>=RELEASE_TICKS);
        if (LIVE.isEmpty()) return;
        Minecraft mc=Minecraft.getInstance();
        Vec3 listener=mc.gameRenderer.getMainCamera().getPosition();
        var it=LIVE.values().iterator();
        while (it.hasNext()) {
            BombWhistleMix mix=it.next();
            if (!mix.update(mc,listener,now)) { mix.end(); it.remove(); }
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
        if (LIVE.containsKey(id) || RELEASES.containsKey(id)) {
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
        RELEASES.remove(id);
        BombWhistleMix mix=LIVE.remove(id);
        if (mix!=null) mix.end();
    }
    static void clear() {
        LIVE.values().forEach(BombWhistleMix::end);
        LIVE.clear(); RELEASES.clear(); ENDED.clear();
    }
}
