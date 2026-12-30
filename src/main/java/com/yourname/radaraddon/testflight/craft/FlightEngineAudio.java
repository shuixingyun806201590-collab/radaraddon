package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.network.SafeClientDispatch;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

/** One sound centre per aircraft, shared by the pilot and nearby listeners. No global ship cache. */
public record FlightEngineAudio(ResourceLocation dimension, long ship, Vec3 anchor, int kind,
                                boolean on, int phase, float throttle, int edge) {
    public static final int JET=0, PROP=1, ROTOR=2;
    public static final int HOLD=0, START=1, STOP=2, RELEASE=3;

    // A newly attached pilot at cruise and listeners crossing the audible boundary skip ignition.
    static int edge(boolean previous, boolean on, int phase, boolean release) {
        if (release) return RELEASE;
        if (previous==on) return HOLD;
        if (!on) return STOP;
        return phase>=PropellerEngine.DURATION ? HOLD : START;
    }

    private static Vec3 centre(Airframe plane, int kind) {
        double x=0,y=0,z=0;
        int n=0;
        if (kind==ROTOR) {
            for (var rotor : plane.rig.rotors) {
                if (rotor.isRemoved() || rotor.kind().isTail()) continue;
                var p=rotor.getBlockPos();
                x+=p.getX(); y+=p.getY(); z+=p.getZ(); n++;
            }
        } else {
            for (var part : plane.parts) {
                if (part.kind!=kind || part.be.isRemoved() || !part.aligned(plane.forward)) continue;
                var p=part.be.getBlockPos();
                x+=p.getX(); y+=p.getY(); z+=p.getZ(); n++;
            }
        }
        return n==0 ? plane.centre : new Vec3(x/n+.5,y/n+.5,z/n+.5);
    }

    static void sync(CraftLease s, boolean release) {
        boolean on=s.engine.on();
        int phase=s.engine.phase();
        long tick=s.origin.getGameTime();
        int edge=edge(s.audioOn,on,phase,release);
        if (release && !s.audioLive) return;
        if (edge==HOLD && (s.audioTick==tick || !s.audioLive && !on)) return;
        var plane=s.plane;
        int kind=plane.rig!=null ? ROTOR : plane.hasPropeller ? PROP : JET;
        Vec3 local=centre(plane,kind);
        var world=VsPhysics.pointToWorld(s.ship,local,false);
        if (world==null || !Double.isFinite(world.lengthSqr())) return;
        s.audioTick=tick;
        s.audioOn=on;
        s.audioLive=!release && (on || phase>0);
        var event=new FlightEngineAudio(s.origin.dimension().location(),s.shipId,local,kind,on,
                phase,(float)FlightLaw.clamp(s.throttle,0,1),edge);
        for (var player : s.origin.players()) {
            if (!player.getUUID().equals(s.player)) {
                var eye=VsPhysics.viewerPosition(player);
                if (eye==null || eye.distanceToSqr(world)>120*120) continue;
            }
            if (CraftNetwork.canReceive(player))
                CraftNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->player),event);
        }
    }

    static void encode(FlightEngineAudio p, FriendlyByteBuf b) {
        b.writeResourceLocation(p.dimension);
        b.writeVarLong(p.ship);
        b.writeDouble(p.anchor.x); b.writeDouble(p.anchor.y); b.writeDouble(p.anchor.z);
        b.writeByte(p.kind | p.edge<<2 | (p.on ? 16 : 0));
        b.writeVarInt(p.phase); b.writeByte(Math.round(p.throttle*255));
    }

    static FlightEngineAudio decode(FriendlyByteBuf b) {
        var dim=b.readResourceLocation();
        long ship=b.readVarLong();
        Vec3 anchor=new Vec3(b.readDouble(),b.readDouble(),b.readDouble());
        int flags=b.readUnsignedByte();
        return new FlightEngineAudio(dim,ship,anchor,flags&3,(flags&16)!=0,
                b.readVarInt(),b.readUnsignedByte()/255f,(flags>>2)&3);
    }

    static void handle(FlightEngineAudio packet,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        ctx.enqueueWork(()->SafeClientDispatch.run("com.yourname.radaraddon.client.FlightEngineSounds",
                "receive",FlightEngineAudio.class,packet));
        ctx.setPacketHandled(true);
    }
}
