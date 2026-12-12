package com.yourname.radaraddon.eo.net;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import com.yourname.radaraddon.eo.*;
import com.yourname.radaraddon.network.SafeClientDispatch;

public final class EoStatePacket {
    public final BlockPos pos;
    public final UUID session;
    public final long ackSeq, tick, shipId;
    public final String trackState, weaponState, reason;
    public final boolean laser;
    public final int channel, seekerMode, laserCode, group;
    public final Vec3 aim;
    public final OpticalTargetRef target;
    public final List<UUID> sources;
    public final UUID selectedSource;
    /** Pod-designated GPS point for the next GPS round, or null. Since EO protocol 3. */
    public final Vec3 gps;
    /** Server verdict that the selected weapon would release now (same rule as the release itself). Since EO protocol 6. */
    public boolean fireReady;
    /** Requested illumination and immutable world point, distinct from the currently visible laser return. Protocol 10. */
    public boolean laserEnabled;
    public Vec3 laserHold;
    public EoStatePacket(BlockPos pos, UUID session, long seq, long tick, String track, boolean laser,
                         String weapon, String reason, Vec3 aim, OpticalTargetRef target,
                         int channel, int mode, int code, int group, UUID source, List<UUID> sources) {
        this(pos,session,seq,tick,track,laser,weapon,reason,aim,target,channel,mode,code,group,source,sources,null);
    }
    public EoStatePacket(BlockPos pos, UUID session, long seq, long tick, String track, boolean laser,
                         String weapon, String reason, Vec3 aim, OpticalTargetRef target,
                         int channel, int mode, int code, int group, UUID source, List<UUID> sources, Vec3 gps) {
        this.gps=gps;
        this.pos=pos;this.session=session;ackSeq=seq;this.tick=tick;trackState=track;this.laser=laser;
        weaponState=weapon;this.reason=reason;this.aim=aim;this.target=target;shipId=target==null?0:target.shipId();
        this.channel=channel;seekerMode=mode;laserCode=code;this.group=group;selectedSource=source;
        this.sources=List.copyOf(sources.subList(0,Math.min(32,sources.size())));
    }
    public static void encode(EoStatePacket p,FriendlyByteBuf b) {
        b.writeBlockPos(p.pos);b.writeUUID(p.session);b.writeLong(p.ackSeq);b.writeLong(p.tick);
        b.writeUtf(p.trackState,32);b.writeBoolean(p.laser);b.writeUtf(p.weaponState,64);b.writeUtf(p.reason,256);
        b.writeDouble(p.aim.x);b.writeDouble(p.aim.y);b.writeDouble(p.aim.z);b.writeNbt(OpticalTargetCodec.write(p.target));
        b.writeVarInt(p.channel);b.writeVarInt(p.seekerMode);b.writeVarInt(p.laserCode);b.writeVarInt(p.group);
        b.writeBoolean(p.selectedSource!=null);if(p.selectedSource!=null)b.writeUUID(p.selectedSource);
        b.writeVarInt(p.sources.size());for(UUID source:p.sources)b.writeUUID(source);
        b.writeBoolean(p.gps!=null);if(p.gps!=null){b.writeDouble(p.gps.x);b.writeDouble(p.gps.y);b.writeDouble(p.gps.z);}
        b.writeBoolean(p.fireReady);
        b.writeBoolean(p.laserEnabled);
        b.writeBoolean(p.laserHold!=null);
        if(p.laserHold!=null){b.writeDouble(p.laserHold.x);b.writeDouble(p.laserHold.y);b.writeDouble(p.laserHold.z);}
    }
    public static EoStatePacket decode(FriendlyByteBuf b) {
        BlockPos pos=b.readBlockPos();UUID session=b.readUUID();long seq=b.readLong(),tick=b.readLong();
        String track=b.readUtf(32);boolean laser=b.readBoolean();String weapon=b.readUtf(64),reason=b.readUtf(256);
        Vec3 aim=new Vec3(b.readDouble(),b.readDouble(),b.readDouble());OpticalTargetRef target=OpticalTargetCodec.read(b.readNbt());
        int channel=b.readVarInt(),mode=b.readVarInt(),code=b.readVarInt(),group=b.readVarInt();UUID source=b.readBoolean()?b.readUUID():null;
        int count=b.readVarInt();if(count<0||count>32)throw new IllegalArgumentException("EO source count");
        List<UUID> sources=new ArrayList<>(count);for(int i=0;i<count;i++)sources.add(b.readUUID());
        Vec3 gps=b.readBoolean()?new Vec3(b.readDouble(),b.readDouble(),b.readDouble()):null;
        EoStatePacket p=new EoStatePacket(pos,session,seq,tick,track,laser,weapon,reason,aim,target,channel,mode,code,group,source,sources,gps);
        p.fireReady=b.readBoolean();
        p.laserEnabled=b.readBoolean();
        if(b.readBoolean()){
            Vec3 held=new Vec3(b.readDouble(),b.readDouble(),b.readDouble());
            if(!OpticalTargetRef.finite(held))throw new IllegalArgumentException("nonfinite laser point");
            p.laserHold=held;
        }
        return p;
    }
    public static void handle(EoStatePacket p,Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.client.eo.EoClientSession","receive",EoStatePacket.class,p));
        ctx.get().setPacketHandled(true);
    }
}
