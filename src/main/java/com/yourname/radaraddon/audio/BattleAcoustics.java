package com.yourname.radaraddon.audio;

import com.yourname.radaraddon.client.HitSfxClientConfig;
import com.yourname.radaraddon.cannon.CannonSoundRules;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.MissileChaseCamController;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import static com.yourname.radaraddon.audio.RadarPcmMixer.*;

/** Client-thread listener, short reflections and bounded ambient beds. No asset IO on this thread. */
public final class BattleAcoustics {
    private BattleAcoustics() {}

    private enum Room {
        OPEN_SKY("tail_open",60), URBAN("tail_urban",26), FOREST("tail_forest",43),
        INDOOR("tail_indoor",15), COCKPIT("tail_indoor",19);
        final String tail;
        final int millis;
        Room(String tail,int millis) { this.tail=tail; this.millis=millis; }
    }

    private static final RandomSource RANDOM = RandomSource.create();
    private static final Vec3[] RAYS = {new Vec3(0,6,0),new Vec3(10,1,0),new Vec3(-10,1,0),
            new Vec3(0,1,10),new Vec3(0,1,-10),new Vec3(6,4,6),new Vec3(-6,4,-6)};
    private static final Bed[] BEDS = new Bed[4];
    private static Room room = Room.OPEN_SKY;
    private static int sample, flybyCooldown, crossfireCooldown;
    private static int available=48;
    private static double activity, lastSpeed, strain;
    private static long lastCombat;

    static void clear() {
        for (int i=0; i<BEDS.length; i++) BEDS[i]=null;
        sample=flybyCooldown=crossfireCooldown=0;
        available=48;
        lastCombat=0;
        room=Room.OPEN_SKY;
        activity=lastSpeed=strain=0;
    }

    static void route(Handle h,String id,Group group,double d,boolean relative,boolean pass) {
        // Moving ignition and shutdown clips are FrameSounds too. Let the weapon and alert
        // buses duck propulsion without evicting a nearby loop or restarting its sample.
        if (group==Group.LOOP && (id.startsWith("flight_jet_") || id.startsWith("flight_prop_") || id.startsWith("dive_whistle_")
                || id.startsWith("flight_rotor_") || id.equals("helirotor") || id.equals("helinear") || id.equals("helifar"))) {
            h.route(Bus.AMBIENT_BED,d<40 ? 1 : 2,false);
            return;
        }
        boolean blast = id.startsWith("cannon_mix.blast.") || id.startsWith("cannon_mix.internal.")
                || id.startsWith("cannon_mix.airburst.") || id.contains("explode") || id.startsWith("chain.boom_")
                || id.startsWith("chain.airburst_") && !id.endsWith("debris");
        boolean bed = id.startsWith("chain.combat_") || id.startsWith("chain.wind_")
                || id.equals("chain.airframe") || id.equals("chain.cockpit");
        boolean tail = id.startsWith("chain.tail_") || id.startsWith("chain.debris_") || id.equals("chain.airburst_debris")
                || id.endsWith("_end") || id.equals("chain.thunder_far");
        boolean hit = id.startsWith("hit_") || id.startsWith("flyby_") || id.startsWith("cannon_mix.kinetic.")
                || pass || id.equals("chain.crack") || id.equals("chain.whiz");
        Bus bus = bed ? Bus.AMBIENT_BED : tail ? Bus.TAIL_REVERB :
                blast || hit ? Bus.EXPLOSION_IMPACT : d>160 ? Bus.TAIL_REVERB : Bus.WEAPON_CORE;
        boolean pressure = blast && d<18 && !id.contains(".light.") && !id.startsWith("chain.")
                && !id.equals("cannon_mix.blast.127") && !id.equals("cannon_mix.blast.20");
        int priority = group==Group.ALERT || pressure ? 0 : bed ? 3 : tail ? 2 :
                hit ? 1 : relative || d<8 ? 0 : d<40 ? 1 : 2;
        h.route(bus,priority,pressure);
    }

    static double cutoff(Group group,boolean relative,String id) {
        if (group==Group.ALERT || id.equals("chain.mechanism")) return 20000;
        if (relative && id.equals("dive_whistle_cockpit_loop")) return 20000; // already low-passed
        if (room==Room.COCKPIT) return relative && id.contains(".cab") ? 1500 : 1050;
        return room==Room.INDOOR && !relative ? 1350 : 20000;
    }

    static void update(Minecraft mc) {
        available=48;
        if (mc.player==null) return;
        var cam=mc.gameRenderer.getMainCamera();
        Vec3 eye=cam.getPosition();
        if (!Double.isFinite(eye.lengthSqr())) return;
        Object ship=mc.player.isPassenger() ? VsPhysics.seatedShip(mc.player) : null;
        boolean cab = ship!=null && !MissileChaseCamController.isActive()
                && (FlightPhotoView.selected() || LaserPodClientController.isActive()
                || mc.getCameraEntity()==mc.player && mc.options.getCameraType().isFirstPerson());
        if (flybyCooldown>0) flybyCooldown--;
        if (cab) room=Room.COCKPIT;
        else if (room==Room.COCKPIT || sample%6==0) room=environment(mc,eye);
        if (sample++%6==0 && flybyCooldown==0) aircraft(mc,eye,ship);
        if (mc.level.getGameTime()-lastCombat>12) activity=Math.max(0,activity*.974-.002);
        double speed=ship==null ? 0 : VsPhysics.linearVelocity(ship).length();
        if (!Double.isFinite(speed)) speed=0;
        double wind=Math.min(1,Math.max(0,(speed-12)/95))*(.68+.32*Math.min(1,Math.max(0,(eye.y-64)/160)));
        if (crossfireCooldown>0) crossfireCooldown--;
        if (activity>.045 && crossfireCooldown<=0) {
            double angle=RANDOM.nextDouble()*2*Math.PI;
            String bed=activity>.45 && RANDOM.nextBoolean() ? "combat_heavy" :
                    RANDOM.nextBoolean() ? "combat_small" : "combat_far";
            // Sporadic distant reports have gaps. Never tile a single report as a loop.
            layer(bed,eye.add(Math.cos(angle)*165,6,Math.sin(angle)*165),.115*activity,0,false);
            crossfireCooldown=22+RANDOM.nextInt(70);
        }
        bed(0,"wind_buffet",wind>.58 ? .12*(wind-.58) : 0);
        bed(1,"wind_high",.16*wind);
        strain=ship==null ? 0 : Math.min(1,Math.max(.86*strain,Math.abs(speed-lastSpeed)/8));
        lastSpeed=speed;
        bed(2,"airframe",.095*wind*strain);
        bed(3,"cockpit",cab ? .16*wind : 0);
    }

    private static Room environment(Minecraft mc,Vec3 eye) {
        int near=0,leaves=0,walls=0;
        boolean roof=false;
        for (Vec3 ray:RAYS) {
            var hit=WorldShipRayClip.clipWorldBlock(mc.level,eye,eye.add(ray));
            if (hit==null) continue;
            if (mc.level.getBlockState(hit.getBlockPos()).is(BlockTags.LEAVES)) leaves++;
            else {
                walls++;
                if (ray==RAYS[0]) roof=true;
                if (hit.getLocation().distanceToSqr(eye)<25) near++;
            }
        }
        return roof && near>=3 ? Room.INDOOR : leaves>=2 ? Room.FOREST :
                walls>=3 ? Room.URBAN : Room.OPEN_SKY;
    }

    private static void aircraft(Minecraft mc,Vec3 eye,Object own) {
        Vec3 listener=own==null ? mc.player.getDeltaMovement().scale(20) : VsPhysics.linearVelocity(own);
        int checked=0;
        for (Object plane:VsPhysics.rayShips(mc.level,eye.add(-64,-48,-64),eye.add(64,64,64))) {
            if (++checked>24) break;
            if (plane==own || own!=null && VsPhysics.shipId(plane)==VsPhysics.shipId(own)) continue;
            Vec3 at=VsPhysics.worldPos(plane);
            if (at==null || !(at.distanceToSqr(eye)<64*64) || at.y<eye.y-6) continue;
            Vec3 v=VsPhysics.linearVelocity(plane).subtract(listener);
            double speed=v.length();
            if (!(speed>32) || !Double.isFinite(speed)) continue;
            Vec3 delta=eye.subtract(at);
            double time=delta.dot(v)/(speed*speed);
            if (time<0 || time>.65 || delta.subtract(v.scale(time)).lengthSqr()>42*42) continue;
            layer(speed>76 ? "jet_pass" : "prop_pass",at,.57,0,false);
            if (delta.lengthSqr()<24*24) layer("shock",at,.32,0,false);
            flybyCooldown=48;
            break;
        }
    }

    private static void bed(int slot,String event,double target) {
        Bed b=BEDS[slot];
        if (b==null || b.isStopped() || !RadarAudioClient.active(b)) {
            BEDS[slot]=null;
            if (target<.002) return;
            BEDS[slot]=b=new Bed(event);
            RadarAudioClient.play(b,0,false);
        }
        b.target=(float)target;
    }

    private static final class Bed extends AbstractTickableSoundInstance {
        float target;

        Bed(String event) {
            super(SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon","chain."+event)),
                    SoundSource.AMBIENT,RANDOM);
            relative=true;
            looping=true;
            attenuation=Attenuation.NONE;
            volume=.001f;
        }

        @Override public void tick() {
            volume+=(target-volume)*(target>volume ? .075f : .14f);
            if (volume<.001 && target<.001) stop();
        }
    }

    private static void layer(String event,Vec3 at,double gain,long frames,boolean inside) {
        if (!(gain>.002) || !Double.isFinite(gain) || !Double.isFinite(at.lengthSqr()) || available<=0) return;
        available--;
        var s=new SimpleSoundInstance(new ResourceLocation("radaraddon","chain."+event),SoundSource.BLOCKS,
                (float)Math.min(1,gain),.97f+.06f*RANDOM.nextFloat(),RANDOM,false,0,SoundInstance.Attenuation.NONE,
                inside ? 0 : at.x,inside ? 0 : at.y,inside ? 0 : at.z,inside);
        RadarAudioClient.playFrames(s,frames,false);
    }

    private static void battle(double strength) {
        var level=Minecraft.getInstance().level;
        if (level==null) return;
        lastCombat=level.getGameTime();
        activity=Math.min(1,activity+strength);
    }

    public static void fire(Vec3 at,double meters,boolean inside,double gain,long frames,boolean repeat) {
        if (!HitSfxClientConfig.independentAudio()) return;
        battle(.13);
        if (!repeat && (inside || meters<15))
            layer("mechanism",at,gain*(inside ? .41 : .28*(1-meters/15)),0,inside);
        if (!repeat) {
            layer(room.tail,at,gain*(inside ? .14 : .33),frames+RATE*room.millis/1000L,inside);
            if (!inside && meters>400) layer("thunder_far",at,gain*Math.sqrt(.91*CannonSoundRules.distant(meters)),frames,false);
        }
    }

    public static void pass(Vec3 at,double gain,boolean supersonic,boolean heavy) {
        if (!HitSfxClientConfig.independentAudio()) return;
        if (supersonic) layer("crack",at,gain*.78,0,false);
        layer("whiz",at,gain*.52,0,false);
        if (heavy) layer("pass_shell",at,gain*.42,RATE*39/1000,false);
    }

    public static void incoming(Vec3 at,double gain) {
        if (HitSfxClientConfig.independentAudio()) layer("incoming_bomb",at,.29*gain,0,false);
    }

    public static void missile(Vec3 at,boolean pass) {
        if (!HitSfxClientConfig.independentAudio() || at==null) return;
        double d=at.distanceTo(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        if (!(d<450)) return;
        double gain=.67/(1+d/65);
        if (pass) layer("missile_pass",at,gain,0,false);
        else {
            battle(.17);
            layer("missile_launch",at,gain,delayFrames(d),false);
            layer(room.tail,at,gain*.25,delayFrames(d)+RATE*room.millis/1000L,false);
        }
    }

    /** The charge-specific recording supplies the attack. Keep delayed rolls out of the light banks. */
    public static void heavyTail(Vec3 at,double distance,double gain,long frames) {
        if (!HitSfxClientConfig.independentAudio()) return;
        battle(.31);
        layer(room.tail,at,gain*.31,frames+RATE*room.millis/1000L,false);
        layer("boom_far",at,gain*(.24+.35*Math.min(1,distance/500)),frames+RATE/6,false);
        if (distance<120) layer("debris_stone",at,gain*.22,frames+RATE/3,false);
    }

    public static void explosion(Vec3 at,double distance,double gain,long frames,boolean air,boolean internal) {
        if (!HitSfxClientConfig.independentAudio()) return;
        battle(.31);
        String zone=distance<40 ? "near" : distance<160 ? "mid" : "far";
        layer((air ? "airburst_" : "boom_")+zone,at,gain*(internal ? .38 : .67),frames+RATE/100,false);
        layer(room.tail,at,gain*.41,frames+RATE*room.millis/1000L,false);
        if (air && distance<60) layer("airburst_debris",at,gain*.22,frames,false);
        if (air && distance>=160) layer("boom_far",at,gain*.22,frames+RATE/20,false);
        for (int i=0; i<2; i++) {
            var point=at.add(RANDOM.nextGaussian()*3,0,RANDOM.nextGaussian()*3);
            String debris=air ? "debris_air" : internal ? "debris_metal" : i==0 ? "debris_stone" : "debris_earth";
            layer(debris,point,gain*(air ? .23 : .31)*(1+.25*RANDOM.nextDouble()),frames+RATE*(300+i*450+RANDOM.nextInt(451))/1000L,false);
        }
    }
}
