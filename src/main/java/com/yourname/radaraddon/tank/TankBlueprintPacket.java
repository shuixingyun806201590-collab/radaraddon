package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.turret.TurretFrames;
import net.minecraft.core.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.network.NetworkEvent;
import java.util.*;
import java.util.function.Supplier;

/** Sent on station changes. Shipyard coordinates never enter the mesh. */
public record TankBlueprintPacket(int token,long station,Map<String,long[]> groups) {
    private static long cell(BlockPos offset,net.minecraft.world.level.block.state.BlockState state){
        return ((long)Block.getId(state)<<32)|((long)(offset.getX()&1023)<<20)|((offset.getY()&1023)<<10)|(offset.getZ()&1023);
    }
    static TankBlueprintPacket make(int token,long station,TankTopology rig){
        var data=new LinkedHashMap<String,List<Long>>();
        var offsets=new java.util.HashMap<Long,Integer>();
        var ring=rig.ring;
        if(ring!=null){
            for(var g:ring.groups()){
                var list=new ArrayList<Long>();
                data.put("g/"+g.name,list);
                for(var p:g.cells) {
                    var at=ring.groupOrigin().offset(p);
                    if(ring.isLive(at) && rig.level.hasChunkAt(at)) list.add(cell(p,rig.level.getBlockState(at)));
                }
                var child=g.child();
                if(child!=null && child.getContraption()!=null)
                    child.getContraption().getBlocks().forEach((p,b)->list.add(cell(p,b.state())));
            }
            for(var gun:ring.mountedCannonsView()){
                var e=gun.entity();
                if(e==null || e.getContraption()==null)continue;
                var list=data.computeIfAbsent(TurretWeaponCatalog.key(ring,gun),ignore->new ArrayList<>());
                e.getContraption().getBlocks().forEach((p,b)->{
                    long value=cell(ring.groupCell(gun).offset(p),b.state());
                    list.add(value);
                    if(e.getContraption() instanceof com.yourname.radaraddon.cannon.MountedAircraftCannonContraption ac)
                        offsets.put(value,ac.shiftPacked());
                });
            }
            for(var be:rig.secondaries)if(TurretFrames.ringAt(rig.level,be.getBlockPos())==ring && ring.groupAt(be.getBlockPos())==null)
                data.computeIfAbsent(be instanceof com.yourname.radaraddon.rcws.RcwsStationBlockEntity?"rcws":"hmg",ignore->new ArrayList<>())
                    .add(cell(be.getBlockPos().subtract(ring.getBlockPos()),be.getBlockState()));
            if(rig.gun!=null && ring.groupAt(rig.mount.getBlockPos())==null)data.put("main_gun_"+rig.gun.caliber(),List.of(cell(BlockPos.ZERO,rig.mount.getBlockState())));
        }else if(rig.standalone!=null){
            var be=rig.standalone;
            var e=CannonScopeAim.contraptionOf(be);
            if(e!=null && e.getContraption()!=null){
                var list=new ArrayList<Long>();
                data.put("mount",list);
                e.getContraption().getBlocks().forEach((p,b)->{
                    long value=cell(p,b.state());
                    list.add(value);
                    if(e.getContraption() instanceof com.yourname.radaraddon.cannon.MountedAircraftCannonContraption ac)
                        offsets.put(value,ac.shiftPacked());
                });
            }else data.put("*",List.of(cell(BlockPos.ZERO,be.getBlockState())));
        }
        var packed=new LinkedHashMap<String,long[]>();
        int left=4096;
        for(var entry:data.entrySet()){
            if(left<=0 || packed.size()>=32)break;
            Direction facing=ring==null?Direction.NORTH:ring.ringFacing();
            if(ring!=null){
                for(var g:ring.groups())if(entry.getKey().equals("g/"+g.name))facing=g.facing;
                for(var rc:ring.mountedCannonsView())if(rc.entity()!=null && entry.getKey().equals(TurretWeaponCatalog.key(ring,rc))){
                    facing=rc.entity().getInitialOrientation();break;
                }
            }else if(rig.standalone!=null && CannonScopeAim.contraptionOf(rig.standalone)!=null)
                facing=CannonScopeAim.contraptionOf(rig.standalone).getInitialOrientation();
            // A negative word after a cell carries its optional sub-block shift. State IDs are nonnegative.
            long[] sorted=entry.getValue().stream().distinct().sorted().flatMapToLong(value->{
                int packedShift=offsets.getOrDefault(value,0);
                return packedShift==0 ? java.util.stream.LongStream.of(value)
                        : java.util.stream.LongStream.of(value,Long.MIN_VALUE | Integer.toUnsignedLong(packedShift));
            }).limit(Math.min(768,left)).toArray();
            if(sorted.length>0)sorted[0]|=(long)(facing.get2DDataValue()&3)<<30;
            packed.put(entry.getKey(),sorted);
            left-=sorted.length;
        }
        return new TankBlueprintPacket(token,station,packed);
    }
    static void encode(TankBlueprintPacket p,FriendlyByteBuf b){
        b.writeInt(p.token).writeLong(p.station).writeByte(p.groups.size());
        p.groups.forEach((name,data)->b.writeUtf(name,32).writeLongArray(data));
    }
    static TankBlueprintPacket decode(FriendlyByteBuf b){
        int token=b.readInt();
        long pos=b.readLong();
        int size=b.readUnsignedByte(),left=4096;
        if(size>32)throw new IllegalArgumentException("groups");
        var entries=new LinkedHashMap<String,long[]>();
        for(int i=0;i<size;i++){
            String key=b.readUtf(32);
            long[] cells=b.readLongArray(null,Math.min(768,left));
            left-=cells.length;
            entries.put(key,cells);
        }
        return new TankBlueprintPacket(token,pos,entries);
    }
    static void handle(TankBlueprintPacket p,Supplier<NetworkEvent.Context> context){
        var ctx=context.get();
        ctx.enqueueWork(()->com.yourname.radaraddon.tank.client.TankSeatClient.layout(p));
        ctx.setPacketHandled(true);
    }
}
