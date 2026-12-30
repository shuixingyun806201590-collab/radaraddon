package com.yourname.radaraddon.eventveh;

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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import static com.yourname.radaraddon.eventveh.EventLoadout.bad;

/** Palette-backed original geometry, plus a separate list of the payloads actually taken on sortie. */
final class EventHull {
    final long id;
    final long[] positions;
    private final int[] states;
    private final List<BlockState> palette = new ArrayList<>();
    private final CompoundTag devices, issued;
    private final int[] mounts;
    private final long[] chunks;

    EventHull(CompoundTag t) {
        id=t.getLong("ship");
        positions=t.getLongArray("positions");
        states=t.getIntArray("states");
        mounts=t.getIntArray("mounts");
        for (Tag state : t.getList("palette",Tag.TAG_COMPOUND))
            palette.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(),(CompoundTag)state));
        devices=t.getCompound("devices");
        issued=t.getCompound("issued");
        if (positions.length==0 || states.length!=positions.length) throw bad("载具快照损坏");
        var keys=new java.util.HashSet<Long>();
        for (long packed:positions) {
            var p=BlockPos.of(packed);
            keys.add(ChunkPos.asLong(p.getX()>>4,p.getZ()>>4));
        }
        chunks=keys.stream().mapToLong(Long::longValue).toArray();
    }

    /** Use only the admitted cells. A delayed scan of the live ship could turn damage into the repair template. */
    static CompoundTag capture(ServerLevel level,long id,Object ship,Map<BlockPos,BlockState> cells,EventFleetPlacement pose) {
        var bounds=VsPhysics.localBounds(ship);
        if (bounds==null || cells.isEmpty() || !(ship instanceof org.valkyrienskies.core.api.ships.Ship loaded))
            throw bad("船坞坐标未就绪");
        var transform=loaded.getTransform().getShipToWorld();
        var low=new org.joml.Vector3d(Double.POSITIVE_INFINITY);
        var high=new org.joml.Vector3d(Double.NEGATIVE_INFINITY);
        var from=new org.joml.Vector3d();
        var to=new org.joml.Vector3d();
        int minX=Integer.MAX_VALUE, minY=minX, minZ=minX;
        for (var p:cells.keySet()) {
            minX=Math.min(minX,p.getX());
            minY=Math.min(minY,p.getY());
            minZ=Math.min(minZ,p.getZ());
        }
        var offset=BlockPos.containing(bounds.minX,bounds.minY,bounds.minZ).offset(-minX,-minY,-minZ);
        var pos=new LongArrayList(cells.size());
        var states=new IntArrayList(cells.size());
        var mounts=new IntArrayList();
        var palette=new ListTag();
        var device=new CompoundTag();
        var ids=new IdentityHashMap<BlockState,Integer>();
        var stations=new IdentityHashMap<BlockState,Boolean>();
        var chunks=new java.util.HashSet<Long>();
        for (var cell:cells.entrySet()) {
            int i=pos.size();
            var p=cell.getKey().offset(offset);
            int cx=p.getX()>>4,cz=p.getZ()>>4;
            if (chunks.add(ChunkPos.asLong(cx,cz)) && (!VsPhysics.inChunkClaim(ship,cx,cz)
                    || !level.isLoaded(p) || VsPhysics.shipId(VsPhysics.shipAt(level,p))!=id))
                throw bad("船坞区块未就绪或归属不匹配");
            var state=cell.getValue();
            EventLoadout.verify(level,p,state);
            transform.transformAab(p.getX(),p.getY(),p.getZ(),p.getX()+1,p.getY()+1,p.getZ()+1,from,to);
            low.min(from);
            high.max(to);
            if (state.hasBlockEntity()) {
                var local=level.getBlockEntity(p);
                var clean=EventLoadout.cleanBlock(local.saveWithoutMetadata(),state);
                if (!clean.isEmpty()) device.put(Integer.toString(i),clean);
            }
            if (stations.computeIfAbsent(state,EventLoadout::mount)) mounts.add(i);
            pos.add(p.asLong());
            states.add(ids.computeIfAbsent(state,s->{
                palette.add(NbtUtils.writeBlockState(s));
                return palette.size()-1;
            }).intValue());
        }
        pose.include(new net.minecraft.world.phys.AABB(low.x,low.y,low.z,high.x,high.y,high.z));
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

    private boolean validMount(ServerLevel level,BlockPos p,int index,boolean allowMissing) {
        if (!level.isLoaded(p) || VsPhysics.shipId(VsPhysics.shipAt(level,p))!=id) return false;
        var actual=level.getBlockState(p);
        if (actual.isAir()) return allowMissing && level.getBlockEntity(p)==null;
        var original=palette.get(states[index]);
        if (!EventLoadout.mount(actual) || !EventLoadout.empty(actual).is(original.getBlock())) return false;
        if (!actual.hasBlockEntity()) return true;
        var be=level.getBlockEntity(p);
        return be!=null && !be.isRemoved() && be.getType().isValid(actual);
    }

    boolean check(ServerLevel level,Object ship,boolean allowMissing) {
        for (long key:chunks) {
            int x=ChunkPos.getX(key), z=ChunkPos.getZ(key);
            if (!VsPhysics.inChunkClaim(ship,x,z) || level.getChunkSource().getChunkNow(x,z)==null) return false;
        }
        for (int i:mounts) if (!validMount(level,BlockPos.of(positions[i]),i,allowMissing)) return false;
        return true;
    }

    void departure(ServerLevel level,List<ItemStack> kit) {
        for (int i:mounts) {
            var p=BlockPos.of(positions[i]);
            var load=new CompoundTag();
            if (validMount(level,p,i,false)) EventRearm.record(level,p,kit,load);
            issued.put(Integer.toString(i),load);
        }
    }

    void manifest(Map<BlockPos,CompoundTag> result) {
        for (int i:mounts) {
            var p=BlockPos.of(positions[i]);
            if (result.put(p,issued.getCompound(Integer.toString(i)))!=null) throw bad("挂点重复");
        }
    }

    boolean repair(ServerLevel level,Object ship,int index) {
        BlockPos p=BlockPos.of(positions[index]);
        if (!VsPhysics.inChunkClaim(ship,p.getX()>>4,p.getZ()>>4) || !level.isLoaded(p)) return false;
        var state=palette.get(states[index]);
        if (level.getBlockState(p).isAir()) {
            if (level.getBlockEntity(p)!=null) return false;
            int flags=Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
            if (!level.setBlock(p,state,flags)) return false;
            try {
                if (state.hasBlockEntity()) {
                    var be=level.getBlockEntity(p);
                    if (be==null) throw bad("新装设备尚未就绪");
                    String key=Integer.toString(index);
                    var source=devices.contains(key) ? devices.getCompound(key) : be.saveWithoutMetadata();
                    be.load(EventLoadout.cleanBlock(source,state));
                    be.setChanged();
                    level.sendBlockUpdated(p,state,state,Block.UPDATE_CLIENTS);
                }
                EventLoadout.verify(level,p,state);
            } catch (RuntimeException | LinkageError e) {
                if (level.getBlockState(p).is(state.getBlock())) {
                    level.removeBlockEntity(p);
                    level.setBlock(p,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),flags);
                }
                throw e;
            }
        }
        WeaponDestructionService.blockChanged(level,p);
        return true;
    }
}
