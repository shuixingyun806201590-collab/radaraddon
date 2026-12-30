package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.cannon.AaLauncherAmmo;
import com.yourname.radaraddon.bread.cannon.RocketpodOps;
import com.yourname.radaraddon.cannon.AircraftCannonBlock;
import com.yourname.radaraddon.cannon.AircraftCannonBlockEntity;
import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.vs2.VsPhysics;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

/** Palette-backed original geometry, plus a separate list of the payloads actually taken on sortie. */
final class EventHull {
    final long id;
    final long[] positions;
    private final int[] states;
    private final List<BlockState> palette = new ArrayList<>();
    private final CompoundTag devices, issued;
    private final int[] mounts;

    EventHull(CompoundTag t) {
        id=t.getLong("ship");
        positions=t.getLongArray("positions");
        states=t.getIntArray("states");
        mounts=t.getIntArray("mounts");
        for (Tag state : t.getList("palette",Tag.TAG_COMPOUND))
            palette.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(),(CompoundTag)state));
        devices=t.getCompound("devices");
        issued=t.getCompound("issued");
    }

    static CompoundTag capture(ServerLevel level,long id,Object ship) {
        var pos = new LongArrayList();
        var states = new IntArrayList();
        var mounts = new IntArrayList();
        var palette = new ListTag();
        var device = new CompoundTag();
        var ids = new IdentityHashMap<BlockState,Integer>();
        var stations = new IdentityHashMap<BlockState,Boolean>();
        for (long key : VsPhysics.activeChunks(ship)) {
            int cx=ChunkPos.getX(key), cz=ChunkPos.getZ(key);
            var chunk=level.getChunkSource().getChunkNow(cx,cz);
            if (chunk==null || !VsPhysics.inChunkClaim(ship,cx,cz)) return null;
            for (int section=0; section<chunk.getSectionsCount(); section++) {
                var slice=chunk.getSection(section);
                if (slice.hasOnlyAir()) continue;
                int sy=chunk.getSectionYFromSectionIndex(section)<<4;
                for (int y=0;y<16;y++) for (int z=0;z<16;z++) for (int x=0;x<16;x++) {
                    var state=slice.getBlockState(x,y,z);
                    if (state.isAir()) continue;
                    int i=pos.size();
                    BlockPos p=new BlockPos((cx<<4)+x,sy+y,(cz<<4)+z);
                    BlockEntity be=state.hasBlockEntity()?chunk.getBlockEntities().get(p):null;
                    if (be!=null) {
                        var clean=EventLoadout.clean(be.saveWithoutMetadata());
                        if (!clean.isEmpty()) device.put(Integer.toString(i),clean);
                    }
                    if (state.getBlock() instanceof AircraftCannonBlock ||
                            stations.computeIfAbsent(state,s->LaserPodRackScan.kindOf(s)>=0)) mounts.add(i);
                    pos.add(p.asLong());
                    states.add(ids.computeIfAbsent(state,s->{
                        palette.add(NbtUtils.writeBlockState(EventLoadout.empty(s)));
                        return palette.size()-1;
                    }).intValue());
                }
            }
        }
        if (pos.isEmpty()) return null;
        CompoundTag result=new CompoundTag();
        result.putLong("ship",id);
        result.putLongArray("positions",pos.toLongArray());
        result.putIntArray("states",states.toIntArray());
        result.putIntArray("mounts",mounts.toIntArray());
        result.put("palette",palette);
        result.put("devices",device);
        result.put("issued",new CompoundTag());
        return result;
    }

    void departure(ServerLevel level) {
        for (int i : mounts) {
            BlockPos p=BlockPos.of(positions[i]);
            var chunk=level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
            if (chunk==null) continue;
            var be=chunk.getBlockEntities().get(p);
            var state=chunk.getBlockState(p);
            var load=new CompoundTag();
            if (be instanceof AircraftCannonBlockEntity gun && gun.rounds()>0) {
                load.putByteArray("belt",gun.saveWithoutMetadata().getByteArray("belt"));
            } else if (be!=null && RocketpodOps.isMedium(state.getBlock())) {
                load.putInt("rockets",Math.min(RocketpodOps.MEDIUM_FULL,RocketpodOps.mediumAmmo(be)));
            } else if (be!=null && AaLauncherAmmo.ammoCount(be)>0) {
                load.put("aa",be.getPersistentData().getList(AaLauncherAmmo.KINDS_KEY,Tag.TAG_BYTE).copy());
            } else if (LaserPodRackScan.slotLoaded(state)) {
                load.put("rack",NbtUtils.writeBlockState(state));
            }
            issued.put(Integer.toString(i),load);
        }
    }

    boolean repair(ServerLevel level,Object ship,int index,List<ItemStack> kit) {
        BlockPos p=BlockPos.of(positions[index]);
        if (!VsPhysics.inChunkClaim(ship,p.getX()>>4,p.getZ()>>4)) return false;
        var chunk=level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
        if (chunk==null) return false;
        var state=palette.get(states[index]);
        var present=chunk.getBlockState(p);
        String key=Integer.toString(index);
        var load=issued.getCompound(key);
        boolean lost=present.isAir() || present.canBeReplaced() && present!=state;
        boolean rearm=false;
        if (load.contains("rack") && (lost || EventLoadout.empty(present).is(state.getBlock()))) {
            var taken=NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(),load.getCompound("rack"));
            var approved=EventLoadout.refill(state,taken,kit);
            if (approved!=state) { state=approved; rearm=true; }
        }
        if (lost || rearm && state!=present) {
            if (!level.setBlock(p,state,2|16|32)) return false;
            var restored=state.hasBlockEntity()?level.getBlockEntity(p):null;
            if (restored!=null && devices.contains(key)) {
                restored.load(devices.getCompound(key).copy());
                restored.setChanged();
            }
        }
        WeaponDestructionService.blockChanged(level,p);
        if (load.isEmpty()) return true;
        var be=chunk.getBlockEntities().get(p);
        if (be==null) return true;
        if (be instanceof AircraftCannonBlockEntity gun && load.contains("belt")) {
            EventLoadout.refillGun(gun,load.getByteArray("belt"),kit);
        } else if (load.contains("rockets") && RocketpodOps.isMedium(be.getBlockState().getBlock())) {
            for (var item : kit) {
                int remaining=load.getInt("rockets")-RocketpodOps.mediumAmmo(be);
                while (remaining-- > 0 && RocketpodOps.tryInsertMedium(be,item,false)) {}
            }
        } else if (load.contains("aa") && be.getBlockState().is(state.getBlock())) {
            var rounds=load.getList("aa",Tag.TAG_BYTE);
            for (int i=AaLauncherAmmo.ammoCount(be); i<rounds.size(); i++) {
                int type=rounds.get(i) instanceof net.minecraft.nbt.ByteTag b ? b.getAsByte() : 0;
                if (type!=0 && kit.stream().anyMatch(item -> AaLauncherAmmo.variantOf(item)==type))
                    AaLauncherAmmo.pushLoad(be,type);
            }
            be.setChanged();
        }
        level.sendBlockUpdated(p,present,be.getBlockState(),3);
        return true;
    }
}
