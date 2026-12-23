package com.yourname.radaraddon.campaign;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Iterator;
import java.util.TreeMap;
import java.util.List;
import java.util.Map;
import com.verr1.taov.unstable.data.schematic.AISchematic;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3d;


/** World-local compiled aircraft. Only non-air cells are visited on a pristine
 * single-block hull. Registry states are immutable, device NBT is copied per spawn.
 * No ship, world or source schematic reference is held by this cache value. */
final class AircraftLayout {
    private final TreeMap<Integer,AirframeCell> cells = new TreeMap<>();
    private final long originalId;
    private final BlockPos origin;
    private final Method paste, glue;
    int minX, minY, minZ, maxX, maxY, maxZ;
    private boolean replacesCenter;

    private static Object read(AISchematic source, String name) throws ReflectiveOperationException {
        Field f = AISchematic.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(source);
    }

    private AircraftLayout(AISchematic source) throws ReflectiveOperationException {
        originalId = (Long)read(source,"oldShipId");
        origin = (BlockPos)read(source,"oldShipChunkCenter");
        ClassLoader loader = AISchematic.class.getClassLoader();
        Class<?> copy = Class.forName("net.spaceeye.valkyrien_ship_schematics.interfaces.ICopyableBlock",false,loader);
        paste = copy.getMethod("onPaste",ServerLevel.class,BlockPos.class,BlockState.class,Map.class,Map.class,CompoundTag.class);
        glue = AISchematic.class.getDeclaredMethod("repairSuperGlue",ServerLevel.class,Class.forName("org.joml.primitives.AABBic",false,loader),BlockPos.class);
        glue.setAccessible(true);
    }

    /** Retained only until the last page. No scan, flatten or sort at handoff. */
    static final class Compiler {
        final AircraftLayout result;
        private final Object palette;
        private final List<?> tags;
        private final Method stateOf, pid, tagId;
        private final Iterator<? extends Map.Entry<?,?>> pages;
        private Iterator<? extends Map.Entry<?,?>> entries;
        private BlockPos chunk;

        Compiler(AISchematic source) throws ReflectiveOperationException {
            result = new AircraftLayout(source);
            Object blocks = read(source,"blockData");
            palette = read(source,"offsetPalette");
            tags = (List<?>)read(source,"savedBeTags");
            stateOf = palette.getClass().getMethod("fromId",int.class);
            Class<?> item = Class.forName("net.spaceeye.valkyrien_ship_schematics.containers.v1.BlockItem",false,AISchematic.class.getClassLoader());
            pid = item.getMethod("getPaletteId");
            tagId = item.getMethod("getExtraDataId");
            Map<?,?> grid = (Map<?,?>)blocks.getClass().getMethod("getBlocks").invoke(blocks);
            pages = grid.entrySet().iterator();
        }

        boolean step() throws ReflectiveOperationException {
            if (entries==null || !entries.hasNext()) {
                if (!pages.hasNext()) {
                    if (result.size()<2) throw new IllegalArgumentException("empty aircraft");
                    return true;
                }
                var page = pages.next();
                chunk = (BlockPos)page.getKey();
                if (chunk.getY()!=0 || chunk.getX() < -5 || chunk.getX()>4 || chunk.getZ() < -5 || chunk.getZ()>4)
                    throw new IllegalArgumentException("unsupported aircraft page "+chunk);
                entries = ((Map<?,?>)page.getValue()).entrySet().iterator();
                return false;
            }
            var entry = entries.next();
            BlockPos local = (BlockPos)entry.getKey();
            Object saved = entry.getValue();
            BlockState state = (BlockState)stateOf.invoke(palette,pid.invoke(saved));
            if (state.isAir()) return false;
            if ((local.getX() & ~15)!=0 || (local.getZ() & ~15)!=0 || local.getY() < -80 || local.getY()>80)
                throw new IllegalArgumentException("invalid local aircraft cell "+local);
            int x = chunk.getX()*16 + local.getX(), y = local.getY(), z = chunk.getZ()*16 + local.getZ();
            int tag = (Integer)tagId.invoke(saved);
            CompoundTag template = tag < 0 ? null : (CompoundTag)tags.get(tag);
            result.add(x,y,z,state,template);
            return false;
        }
    }

    private void add(int x, int y, int z, BlockState state, CompoundTag template) {
        int key = ((x+80)<<16) | ((y+80)<<8) | (z+80);
        boolean copy = paste.getDeclaringClass().isInstance(state.getBlock());
        if (size()>=32768 || cells.put(key,new AirframeCell(x,y,z,state,template,copy))!=null)
            throw new IllegalArgumentException("oversize or duplicate aircraft cell");
        replacesCenter |= (x|y|z)==0;
        minX=Math.min(minX,x); maxX=Math.max(maxX,x);
        minY=Math.min(minY,y); maxY=Math.max(maxY,y);
        minZ=Math.min(minZ,z); maxZ=Math.max(maxZ,z);
    }

    /** One-shot per spawn. A mod's paste callback may modify its private tag. */
    static final class Batch {
        private final Iterator<AirframeCell> cursor;
        private Device first, last;
        private boolean ready, used;
        private long bytes;
        Batch(AircraftLayout layout) { cursor = layout.cells.values().iterator(); }
        boolean step() {
            if (!cursor.hasNext()) return ready = true;
            var cell = cursor.next();
            if (cell.copyable() || cell.state().hasBlockEntity()) {
                if (cell.nbt()!=null) bytes += cell.nbt().sizeInBytes();
                if (bytes > 4L*1024*1024) throw new IllegalArgumentException("device data exceeds staging budget");
                Device d = new Device(cell.nbt()==null ? new CompoundTag() : cell.nbt().copy());
                if (last==null) first=d;
                else last.next=d;
                last=d;
            }
            return false;
        }
    }

    private static final class Device {
        final CompoundTag tag;
        Device next;
        BlockEntity entity;
        Device(CompoundTag tag) { this.tag = tag; }
    }

    int size() { return cells.size(); }

    private static Vector3d midpoint(BlockPos p) {
        return new Vector3d(p.getX()+.5, p.getY()+.5, p.getZ()+.5);
    }

    void install(ServerLevel level, AISchematic source, Object before, BlockPos center, long id, Batch batch, AssemblyTrace trace)
            throws ReflectiveOperationException {
        var ids = Map.of(originalId,id);
        var transforms = Map.of(originalId,new kotlin.Pair<>(midpoint(origin),midpoint(center)));
        if (batch==null || !batch.ready || batch.used) throw new IllegalStateException("invalid device batch");
        batch.used=true;
        Device device=batch.first;
        for (AirframeCell cell : cells.values()) {
            long started=System.nanoTime();
            BlockPos pos = center.offset(cell.x(),cell.y(),cell.z());
            BlockState old = level.getBlockState(pos);
            if (old != cell.state()) {
                if (!old.isAir()) level.setBlock(pos,Blocks.AIR.defaultBlockState(),34);
                if (!level.setBlock(pos,cell.state(),34) && level.getBlockState(pos)!=cell.state())
                    throw new IllegalStateException("could not place airframe at "+pos);
            }
            trace.placed(started,cell.state().hasBlockEntity());
            if (!cell.copyable() && !cell.state().hasBlockEntity()) continue;
            if (cell.copyable()) paste.invoke(cell.state().getBlock(),level,pos,cell.state(),ids,transforms,device.tag);
            if (cell.state().hasBlockEntity()) {
                device.entity = level.getBlockEntity(pos);
                if (device.entity == null) throw new IllegalStateException("missing aircraft device at "+pos);
            }
            device=device.next;
        }
        if (!replacesCenter) level.setBlock(center,Blocks.AIR.defaultBlockState(),34);
        trace.placedAt = System.nanoTime();
        for (Device d=batch.first;d!=null;d=d.next) if (d.entity!=null) d.entity.load(d.tag);
        trace.loadedAt = System.nanoTime();
        glue.invoke(source,level,before,center);
    }
}

record AirframeCell(int x, int y, int z, BlockState state, CompoundTag nbt, boolean copyable) {}
