package com.yourname.radaraddon.campaign;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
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
    private final List<AirframeCell> cells = new ArrayList<>();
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

    AircraftLayout(AISchematic source) throws ReflectiveOperationException {
        Object blocks = read(source,"blockData");
        Object palette = read(source,"offsetPalette");
        List<?> tags = (List<?>)read(source,"savedBeTags");
        originalId = (Long)read(source,"oldShipId");
        origin = (BlockPos)read(source,"oldShipChunkCenter");
        Method stateOf = palette.getClass().getMethod("fromId",int.class);
        ClassLoader loader = AISchematic.class.getClassLoader();
        Class<?> item = Class.forName("net.spaceeye.valkyrien_ship_schematics.containers.v1.BlockItem",false,loader);
        Method pid = item.getMethod("getPaletteId"), tagId = item.getMethod("getExtraDataId");
        Class<?> copy = Class.forName("net.spaceeye.valkyrien_ship_schematics.interfaces.ICopyableBlock",false,loader);
        paste = copy.getMethod("onPaste",ServerLevel.class,BlockPos.class,BlockState.class,Map.class,Map.class,CompoundTag.class);
        glue = AISchematic.class.getDeclaredMethod("repairSuperGlue",ServerLevel.class,Class.forName("org.joml.primitives.AABBic",false,loader),BlockPos.class);
        glue.setAccessible(true);
        Map<?,?> grid = (Map<?,?>)blocks.getClass().getMethod("getBlocks").invoke(blocks);
        for (var page : grid.entrySet()) {
            BlockPos chunk = (BlockPos)page.getKey();
            if (chunk.getY()!=0 || chunk.getX() < -5 || chunk.getX()>4 || chunk.getZ() < -5 || chunk.getZ()>4)
                throw new IllegalArgumentException("unsupported aircraft page "+chunk);
            for (var entry : ((Map<?,?>)page.getValue()).entrySet()) {
                BlockPos local = (BlockPos)entry.getKey();
                Object saved = entry.getValue();
                BlockState state = (BlockState)stateOf.invoke(palette,pid.invoke(saved));
                if (state.isAir()) continue;
                if ((local.getX() & ~15)!=0 || (local.getZ() & ~15)!=0 || local.getY() < -80 || local.getY()>80)
                    throw new IllegalArgumentException("invalid local aircraft cell "+local);
                int x = chunk.getX()*16 + local.getX(), y = local.getY(), z = chunk.getZ()*16 + local.getZ();
                int tag = (Integer)tagId.invoke(saved);
                CompoundTag template = tag < 0 ? null : (CompoundTag)tags.get(tag);
                cells.add(new AirframeCell(x,y,z,state,template,copy.isInstance(state.getBlock())));
                replacesCenter |= (x|y|z)==0;
                minX=Math.min(minX,x); maxX=Math.max(maxX,x);
                minY=Math.min(minY,y); maxY=Math.max(maxY,y);
                minZ=Math.min(minZ,z); maxZ=Math.max(maxZ,z);
            }
        }
        if (cells.size() < 2 || cells.size() > 32768) throw new IllegalArgumentException("invalid aircraft size "+cells.size());
        // Stable page-local order. Devices read their saved data only after the last block exists.
        cells.sort(java.util.Comparator.comparingInt(AirframeCell::x)
            .thenComparingInt(AirframeCell::y).thenComparingInt(AirframeCell::z));
    }

    int size() { return cells.size(); }

    private static Vector3d midpoint(BlockPos p) {
        return new Vector3d(p.getX()+.5, p.getY()+.5, p.getZ()+.5);
    }

    void install(ServerLevel level, AISchematic source, Object before, BlockPos center, long id)
            throws ReflectiveOperationException {
        var ids = Map.of(originalId,id);
        var transforms = Map.of(originalId,new kotlin.Pair<>(midpoint(origin),midpoint(center)));
        var entities = new ArrayList<BlockEntity>();
        var data = new ArrayList<CompoundTag>();
        for (AirframeCell cell : cells) {
            BlockPos pos = center.offset(cell.x(),cell.y(),cell.z());
            BlockState old = level.getBlockState(pos);
            if (old != cell.state()) {
                if (!old.isAir()) level.setBlock(pos,Blocks.AIR.defaultBlockState(),34);
                if (!level.setBlock(pos,cell.state(),34) && level.getBlockState(pos)!=cell.state())
                    throw new IllegalStateException("could not place airframe at "+pos);
            }
            CompoundTag tag = cell.nbt()==null ? null : cell.nbt().copy();
            if (cell.copyable()) {
                if (tag==null) tag=new CompoundTag();
                paste.invoke(cell.state().getBlock(),level,pos,cell.state(),ids,transforms,tag);
            }
            if (cell.state().hasBlockEntity()) {
                BlockEntity be = level.getBlockEntity(pos);
                if (be == null) throw new IllegalStateException("missing aircraft device at "+pos);
                entities.add(be);
                data.add(tag==null ? new CompoundTag() : tag);
            }
        }
        if (!replacesCenter) level.setBlock(center,Blocks.AIR.defaultBlockState(),34);
        for (int i=0;i<entities.size();i++) entities.get(i).load(data.get(i));
        glue.invoke(source,level,before,center);
    }
}

record AirframeCell(int x, int y, int z, BlockState state, CompoundTag nbt, boolean copyable) {}
