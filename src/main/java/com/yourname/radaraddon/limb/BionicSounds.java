package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.RegistryObject;

/** Spatial cues in world coordinates. The glide has a single moving sound source per hull. */
public final class BionicSounds {
    private static BionicCue cue(String name,int range,float gain) {
        String path="bionic."+name;
        return new BionicCue(StalkerSounds.SOUNDS.register(path,()->SoundEvent.createFixedRangeEvent(
                new ResourceLocation("radaraddon",path),range)),gain);
    }
    private static final Map<String,BionicCue> CUES=Map.of(
            "signal_horn",cue("s50.signal_horn",152,.95f),
            "hydraulic_charge",cue("s50.hydraulic_charge",80,.77f),
            "leap_roar",cue("s50.leap_roar",144,1f),
            "glide_loop",cue("s50.glide_loop",128,.85f),
            "land_impact",cue("s50.land_impact",136,1f),
            "servo_step",cue("s50.servo_step",48,.56f),
            "beacon_ping",cue("herder.beacon_ping",48,.68f),
            "respirator_hiss",cue("ashwalker.respirator_hiss",18,.46f));

    private BionicSounds() {}
    static void register() { /* initialize before the sound registry event */ }

    public static void play(ServerLevel level,Vec3 at,String key) {
        BionicCue cue=CUES.get(key);
        if (cue==null || at==null || !Double.isFinite(at.lengthSqr())) return;
        float pitch="servo_step".equals(key) ? .72f+level.getRandom().nextFloat()*.045f : 1;
        level.playSound(null,at.x,at.y,at.z,cue.sound().get(),SoundSource.HOSTILE,cue.gain(),pitch);
    }

    static void warning(ServerLevel level,Object ship,Vec3 core) {
        if ((level.getGameTime()&1)!=0) return;
        // The core sits three cells behind the nose gun. Project the beacons onto the external brow.
        for (int side:new int[]{-1,1}) {
            Vec3 p=VsPhysics.pointToWorld(ship,core.add(-3.58,.94,side*1.33),false);
            if (p==null || !Double.isFinite(p.lengthSqr())) continue;
            for (var player:level.players()) if (player.distanceToSqr(p)<152*152)
                level.sendParticles(player,DustParticleOptions.REDSTONE,true,p.x,p.y,p.z,6,.12,.1,.1,0);
        }
    }

    static void glide(ServerLevel level,Vec3 at,long id,boolean active) {
        if (at==null || id<=0 || !Double.isFinite(at.lengthSqr()) || active && level.getGameTime()%4!=0) return;
        for (var p:level.players()) if (p.distanceToSqr(at)<144*144)
            LimbDriveNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new BionicGlide(id,at,active));
    }

    static SoundEvent wind() { return CUES.get("glide_loop").sound().get(); }
    static float gain() { return CUES.get("glide_loop").gain(); }

    static void network() {
        LimbDriveNetwork.CHANNEL.registerMessage(7,BionicGlide.class,BionicGlide::write,BionicGlide::read,BionicGlide::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

}

record BionicCue(RegistryObject<SoundEvent> sound,float gain) {}

record BionicGlide(long id,Vec3 point,boolean active) {
    void write(FriendlyByteBuf b) {
        b.writeLong(id).writeDouble(point.x).writeDouble(point.y).writeDouble(point.z).writeBoolean(active);
    }
    static BionicGlide read(FriendlyByteBuf b) {
        return new BionicGlide(b.readLong(),new Vec3(b.readDouble(),b.readDouble(),b.readDouble()),b.readBoolean());
    }
    void handle(Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c=ctx.get();
        if (id>0 && Double.isFinite(point.lengthSqr()))
            c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->BionicWind.update(this)));
        c.setPacketHandled(true);
    }
}
