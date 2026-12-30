package com.yourname.radaraddon.cannon.client;

import com.yourname.radaraddon.audio.RadarAudioClient;
import com.yourname.radaraddon.audio.RadarPcmMixer;
import com.yourname.radaraddon.audio.BattleAcoustics;
import com.yourname.radaraddon.cannon.CannonImpact;
import com.yourname.radaraddon.cannon.BlastProfile;
import com.yourname.radaraddon.client.ClientPacketHooks;
import com.yourname.radaraddon.network.ScreenShakePacket;
import com.yourname.radaraddon.cannon.seat.CannonAudioPacket;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.MissileChaseCamController;
import com.yourname.radaraddon.client.HitSfxClientConfig;
import com.yourname.radaraddon.sfx.hit.*;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import com.yourname.radaraddon.vs2.ShipAnchor;
import com.yourname.radaraddon.vs2.VsPhysics;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import static com.yourname.radaraddon.cannon.CannonSoundRules.*;
import static com.yourname.radaraddon.cannon.seat.CannonAudioPacket.*;

/** Camera-local selection. No client chunk or block entity is required to hear a distant battery. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class CannonAudioClient {
    private static final int MAX_PENDING = 512, MAX_SOURCES = 24;
    private static final ArrayList<CannonAudioClient> queue = new ArrayList<>();
    private static final Long2ObjectOpenHashMap<CannonAudioClient> active = new Long2ObjectOpenHashMap<>();
    private static final RandomSource RANDOM = RandomSource.create();
    private static final boolean LOG = Boolean.getBoolean("radaraddon.cannon.audio.log");
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("radaraddon");
    private static final HitSfxClientGate CONTACTS = new HitSfxClientGate(), BLASTS = new HitSfxClientGate(), FIRES = new HitSfxClientGate();
    private static ClientLevel world;
    private static long clock, rider;
    private static final ResourceLocation MOTOR = new ResourceLocation("radaraddon","cannon_mix.turret_servo");
    // Four-tick mechanical accents stop on their own, including when a ship disappears.
    private static final java.util.WeakHashMap<com.yourname.radaraddon.cannon.BellyTurretCannonBlockEntity,Long>
            motors = new java.util.WeakHashMap<>();

    static void servo(com.yourname.radaraddon.cannon.BellyTurretCannonBlockEntity gun) {
        var mc=Minecraft.getInstance();
        if (mc.level==null || gun.getLevel()!=mc.level) return;
        long now=mc.level.getGameTime();
        if (motors.getOrDefault(gun,-1L)>now) return;
        var ship=VsPhysics.shipAt(mc.level,gun.getBlockPos());
        var source=Vec3.atCenterOf(gun.getBlockPos());
        if (ship!=null) source=VsPhysics.pointToWorld(ship,source,true);
        if (source==null) return;
        double d=mc.gameRenderer.getMainCamera().getPosition().distanceTo(source);
        if (!(d<24)) return;
        if (motors.size()>=64 && !motors.containsKey(gun)) {
            motors.values().removeIf(until->until<=now);
            if (motors.size()>=64) return;
        }
        motors.put(gun,now+4);
        var sound=new SimpleSoundInstance(MOTOR,SoundSource.BLOCKS,(float)(.085*(1-d/24)),1,RANDOM,
                false,0,SoundInstance.Attenuation.NONE,source.x,source.y,source.z,false);
        if (!RadarAudioClient.playFrames(sound,Math.round(d / 343 * RadarPcmMixer.RATE),false)) mc.getSoundManager().play(sound);
    }
    private static int budget;
    private CannonAudioPacket packet;
    private long due, propagation;
    private CannonFiringLoop[] loops;

    private CannonAudioClient(CannonAudioPacket packet, long due) {
        this.packet = packet;
        this.due = due;
    }

    private static void reset(ClientLevel next) {
        for (var source : active.values()) if (source.loops != null)
            for (var loop : source.loops) if (loop != null) loop.discard();
        queue.clear();
        motors.clear();
        CONTACTS.clear();
        BLASTS.clear();
        FIRES.clear();
        active.clear();
        world = next;
        clock = rider = 0;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { reset(null); }

    private static long cockpit(Minecraft mc) {
        if (mc.player == null || !mc.player.isPassenger() || MissileChaseCamController.isActive()) return 0;
        boolean optics = FlightPhotoView.selected() || LaserPodClientController.isActive();
        if (!optics && (!mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity() != mc.player)) return 0;
        return VsPhysics.shipId(VsPhysics.seatedShip(mc.player));
    }

    public static void receive(CannonAudioPacket packet) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !packet.dimension().equals(mc.level.dimension().location())) return;
        if (world != mc.level) reset(mc.level);
        if (queue.size() >= MAX_PENDING && (packet.action() != STOP || !reserveStop())) return;
        var p = packet.point();
        var eye = mc.gameRenderer.getMainCamera().getPosition();
        double d = eye.distanceTo(new Vec3(p.wx, p.wy, p.wz));
        boolean pass = packet.action() == PASS_SUB || packet.action() == PASS_SUPER;
        if (!Double.isFinite(d)) return;
        boolean direct = pass || p.onShip() && p.shipId == cockpit(mc);
        boolean pcm = HitSfxClientConfig.independentAudio();
        boolean turret = packet.gun()==com.yourname.radaraddon.cannon.AircraftCannonProfile.BELLY_30;
        long frames = direct ? 0 : turret ? Math.round(d / 343 * RadarPcmMixer.RATE) : RadarPcmMixer.delayFrames(d);
        // Keep the continuous bed's start/stop envelope in source order. Its final partial tick,
        // and the entire one-shot propagation time, are scheduled on the sample clock.
        boolean movingBed = packet.gun().rapid() && packet.action() <= STOP;
        long ticks = pcm ? (movingBed ? frames/(RadarPcmMixer.RATE/20) : 0)
                : direct ? 0 : Math.min(38,HitSfxRules.delayTicks(d));
        long arrival = clock + ticks;
        // A rapidly approaching aircraft's STOP must never precede its last pulse.
        if (packet.gun().rapid() && packet.action() <= STOP) for (int i = queue.size()-1; i >= 0; --i) {
            var pending = queue.get(i);
            if (pending.packet.source() == packet.source()) {
                arrival = Math.max(arrival, pending.due);
                break;
            }
        }
        var event = new CannonAudioClient(packet,arrival);
        event.propagation = pcm ? frames-ticks*(RadarPcmMixer.RATE/20) : 0;
        queue.add(event);
    }

    /** Keep STOP in source order. A burst of distant impacts must not strand a running bed. */
    private static boolean reserveStop() {
        int victim = -1;
        long latest = Long.MIN_VALUE;
        for (int i = queue.size()-1; i >= 0; --i) {
            var pending = queue.get(i);
            int action = pending.packet.action();
            if (action >= BLAST) {
                victim = i;
                break;
            }
            if (action != STOP && pending.due > latest) {
                victim = i;
                latest = pending.due;
            }
        }
        if (victim < 0) return false;
        queue.remove(victim);
        return true;
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (world != mc.level) reset(mc.level);
        if (mc.level == null || mc.isPaused()) return;
        if (queue.isEmpty() && active.isEmpty()) { clock++; return; }
        rider = cockpit(mc);
        int shots = 0;
        for (var cue : queue)
            if (cue.due <= clock && cue.packet.action() == FIRE && !cue.packet.gun().rapid()) shots++;
        budget = 32;
        int keep = 0;
        for (int i = 0; i < queue.size(); i++) {
            var cue = queue.get(i);
            if (cue.due <= clock) cue.accept(mc, groupGain(shots + active.size()));
            else queue.set(keep++, cue);
        }
        if (keep < queue.size()) queue.subList(keep, queue.size()).clear();
        float trim = groupGain(active.size() + shots);
        for (var it = active.values().iterator(); it.hasNext();) {
            var source = it.next();
            if (source.due <= clock) {
                source.finish(mc, trim);
                it.remove();
            } else if (source.loops != null) source.mix(mc, "_loop", trim);
        }
        clock++;
    }

    private void accept(Minecraft mc, float trim) {
        int cue = packet.action();
        long key = packet.source();
        if (cue >= BLAST) {
            impact(mc, cue);
            return;
        }
        if (cue == LOAD || cue == EMPTY) {
            int mm = Math.max(20, packet.gun().caliberMm);
            mechanical(mc, cue == LOAD ? "cannon_mix.load." + mm : "aircraft_cannon_" + mm + "mm_bolt", .80f);
            return;
        }
        if (cue==FIRE && HitSfxClientConfig.independentAudio()) {
            var p=packet.point();
            boolean cab=cabin(p.shipId,rider,true);
            Vec3 source=cab ? ShipAnchor.resolve(mc.level,p) : new Vec3(p.wx,p.wy,p.wz);
            double d=mc.gameRenderer.getMainCamera().getPosition().distanceTo(source);
            var old=active.get(key);
            BattleAcoustics.fire(source,d,cab,gain(packet.gun(),cab,d)*trim,propagation,
                    old!=null && old.loops!=null);
        }
        if (!packet.gun().rapid()) {
            if (cue == FIRE) {
                mix(mc, "", trim);
                if (packet.gun()==com.yourname.radaraddon.cannon.AircraftCannonProfile.BELLY_30) {
                    propagation+=RadarPcmMixer.RATE*48/1000;
                    mechanical(mc,"cannon_mix.turret_case",.105f*trim);
                }
            }
            return;
        }
        var previous = active.get(key);
        if (cue == STOP) {
            if (previous != null) {
                active.remove(key);
                previous.finish(mc, trim);
            }
            return;
        }
        if (previous != null && (previous.packet.gun() != packet.gun()
                || previous.packet.point().shipId != packet.point().shipId || cue == SPIN)) {
            previous.finish(mc, trim);
            active.remove(key);
            previous = null;
        }
        if (previous == null) {
            if (active.size() >= MAX_SOURCES) return;
            active.put(key, this);
            previous = this;
        }
        previous.packet = packet;
        previous.propagation = propagation;
        previous.due = clock + TIMEOUT;
        if (cue == SPIN) {
            mechanical(mc, "cannon_mix." + bank(packet.gun()) + ".spin", .68f * trim);
        } else if (previous.loops == null) {
            previous.loops = new CannonFiringLoop[4];
            mix(mc, "_start", .9f * trim);
        }
    }

    private void finish(Minecraft mc, float trim) {
        if (loops != null) {
            for (var loop : loops) if (loop != null) loop.release();
            mix(mc, "_end", .82f * trim);
        }
        if (packet.gun().spinUp > 0)
            mechanical(mc, "cannon_mix." + bank(packet.gun()) + ".coast", .52f * trim);
    }

    private void impact(Minecraft mc, int cue) {
        var p = packet.point();
        Vec3 point = new Vec3(p.wx, p.wy, p.wz);
        double d = mc.gameRenderer.getMainCamera().getPosition().distanceTo(point);
        int mm = packet.gun().caliberMm;
        boolean explosion = cue == BLAST || cue == INTERNAL || cue == AIRBURST;
        var fx = BlastProfile.of(mm);
        // Only direct contact on a nearby hull can give a kinetic tap. VT uses its own
        // synchronized wave in CannonEffects, so its audio never dispatches a second one.
        if (cue == BLAST || cue == INTERNAL) {
            double gain = fx.pulse(d);
            if (p.onShip() && p.shipId == rider) gain *= .10;
            if (gain>0) ClientPacketHooks.screenShake(new ScreenShakePacket(
                    (float)(gain*(cue==BLAST ? 1 : .58)), fx.shakeTicks), (int)Math.min(3,propagation/(RadarPcmMixer.RATE/20)));
        } else if (p.onShip() && cue>=IMPACT && cue<=SKIP && d<4) {
            ClientPacketHooks.screenShake(new ScreenShakePacket((float)(.12*(1-d/4)),1),0);
        }
        if (!HitSfxClientConfig.enabled() || budget <= 8) return;
        var kind = CannonImpact.kind(cue);
        boolean pass = kind.flyby();
        if (pass && !HitSfxClientConfig.flyby()) return;
        var caliber = CannonImpact.caliber(mm);
        boolean lightImpact=fx==BlastProfile.LIGHT && !pass;
        if ((explosion || lightImpact) && !(d<fx.reach)) return;
        // Per-bore samples have their own range. The legacy surface bank ends at 320 m for 40 mm.
        var layer = cue==BLAST ? HitSfxLayer.NEAR : HitSfxRules.layer(kind,caliber,d);
        if (layer == HitSfxLayer.NONE || pass && !CONTACTS.firstFlyby((int)packet.source())) return;
        var gate = cue == IGNITE ? FIRES : explosion ? BLASTS : CONTACTS;
        if (!gate.allowPlay(kind,p.wx,p.wy,p.wz,clock)) return;
        String name = CannonImpact.event(cue, mm, layer);
        if (!explosion && cue != IGNITE) {
            var sound = HitSfxSounds.get(name);
            if (sound == null) return;
            name = sound.getLocation().getPath();
        }
        float strength = pass ? .72f : cue == IGNITE ? .12f : .50f;
        float volume = HitSfxClientConfig.volume() * (explosion ? fx.volume(d) : lightImpact
                ? fx.volume(d)*(cue==IGNITE ? .76f : .48f) : strength * HitSfxRules.gain(kind, caliber, d, 1));
        if (cue==IGNITE && !lightImpact) volume *= Math.max(0,1-d/40);
        float pitch = (cue==INTERNAL ? .90f : 1f) * (.97f + RANDOM.nextFloat() * .06f);
        if (pass) BattleAcoustics.pass(point,volume,cue==PASS_SUPER,mm>=40);
        if ((cue==AIRBURST || cue==INTERNAL) && !lightImpact)
            BattleAcoustics.explosion(point,d,volume,propagation,cue==AIRBURST,cue==INTERNAL);
        if (cue==BLAST && fx==BlastProfile.COMPACT) pitch=Math.max(1f,pitch);
        play(mc, name, false, point, volume, pitch);
    }

    private void mechanical(Minecraft mc, String name, float gain) {
        Vec3 point = ShipAnchor.resolve(mc.level, packet.point());
        boolean cab = cabin(packet.point().shipId, rider, true);
        double distance = mc.gameRenderer.getMainCamera().getPosition().distanceTo(point);
        float falloff = cab ? 1 : (float)Math.max(0, 1 - distance / MECHANICAL_RANGE);
        play(mc, name, cab, point, gain * falloff, .98f + RANDOM.nextFloat() * .04f);
    }

    private void mix(Minecraft mc, String part, float trim) {
        boolean bed = part.equals("_loop");
        var p = packet.point();
        boolean cab = cabin(p.shipId, rider, true);
        // The delayed one-shot travelled from the muzzle at emission, even if the plane has moved.
        Vec3 point = bed || cab ? ShipAnchor.resolve(mc.level, p) : new Vec3(p.wx, p.wy, p.wz);
        double distance = mc.gameRenderer.getMainCamera().getPosition().distanceTo(point);
        float level = gain(packet.gun(), cab, distance) * trim;
        float pitch = bed ? 1 : .98f + RANDOM.nextFloat() * .04f;
        for (int zone = CAB; zone <= FAR; zone++) {
            float volume = level * weight(zone, cab, distance);
            if (zone==FAR && !cab && HitSfxClientConfig.independentAudio())
                volume *= (float)Math.sqrt(1-.91*distant(distance));
            if (!bed) {
                if (volume > .005f) play(mc, event(packet.gun(), zone, part), cab, point, volume, pitch);
                continue;
            }
            var loop = loops[zone];
            if (volume <= .005f) {
                if (loop != null) loop.release();
                loops[zone] = null;
            } else if (loop == null || loop.isStopped()) {
                if (budget <= 0) continue;
                var id = new ResourceLocation("radaraddon", event(packet.gun(), zone, part));
                var sound = BuiltInRegistries.SOUND_EVENT.get(id);
                if (sound == null) continue;
                loops[zone] = new CannonFiringLoop(sound, p, cab, volume);
                submit(mc, loops[zone]);
            } else loop.update(p, volume);
        }
    }

    private void play(Minecraft mc, String name, boolean cab, Vec3 point, float gain, float pitch) {
        if (gain <= .005f || budget <= 0) return;
        submit(mc, new SimpleSoundInstance(new ResourceLocation("radaraddon", name), SoundSource.BLOCKS,
                gain, pitch, RANDOM, false, 0, SoundInstance.Attenuation.NONE,
                cab ? 0 : point.x, cab ? 0 : point.y, cab ? 0 : point.z, cab));
    }

    private void submit(Minecraft mc, SoundInstance sound) {
        budget--;
        boolean independent = RadarAudioClient.playFrames(sound, propagation, false);
        if (!independent) mc.getSoundManager().play(sound);
        if (LOG) LOGGER.info("[CANNON_AUDIO] {} independent={}", sound.getLocation(), independent);
    }
}
