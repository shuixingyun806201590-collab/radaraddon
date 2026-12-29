package com.yourname.radaraddon.server;

import com.yourname.radaraddon.blueprint.CopycatMaterialNbt;
import com.yourname.radaraddon.vessel.VesselCells;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;

final class VesselPalette {
    private VesselPalette() {}
    static boolean family(String ns,String path) {
        return ns.equals("copycats") || ns.equals("copyfoxies") || path.contains("copycat") || path.contains("copyfox");
    }
    static BlockState paint(BlockState base,CompoundTag tag) {
        if (tag==null) return base;
        var primary=CopycatMaterialNbt.primaryOf(CopycatMaterialNbt.parse(tag));
        return primary==null || primary.isAir() ? base : primary;
    }
    static int rgb(BlockState state,BlockPos pos) {
        var color=state.getMapColor(EmptyBlockGetter.INSTANCE,pos);
        if (color==null || color==MapColor.NONE) return 0x989fa6;
        int c=color.col & VesselCells.MASK;
        int l=((c>>16)*3+((c>>8)&255)*4+(c&255))/8;
        return l>=44 ? c : c+((44-l)/2)*0x010101;
    }
    static int shape(BlockState state,String name,boolean family) {
        boolean slab=name.contains("slab"), slope=name.contains("slope");
        if (!family && !slab && !slope && !name.contains("panel") && !name.contains("layer")) return 0;
        var shape=state.getShape(EmptyBlockGetter.INSTANCE,BlockPos.ZERO);
        if (shape.isEmpty()) return 0;
        AABB box=shape.bounds();
        int axis=1;
        double size=box.getYsize();
        if (box.getXsize()<size) { axis=0; size=box.getXsize(); }
        if (box.getZsize()<size) { axis=2; size=box.getZsize(); }
        if (size>.81 && !slope) return 0;
        double mid=box.getCenter().get(Direction.Axis.values()[axis]);
        int side=mid>.5 || (slope && state.hasProperty(BlockStateProperties.HALF)
                && state.getValue(BlockStateProperties.HALF)==net.minecraft.world.level.block.state.properties.Half.TOP) ? 1 : 0;
        return 1+6*axis+3*side+(size<.32 ? 0 : size<.625 || slope ? 1 : 2);
    }
    static boolean detail(String ns,String p) {
        return ns.contains("createbigcannons") || ns.startsWith("taov") || p.contains("cannon")
                || p.contains("turret") || p.contains("barrel") || p.contains("wing") || p.contains("rudder")
                || p.contains("radar") || p.contains("antenna") || p.contains("shaft") || p.contains("gear")
                || p.contains("gun") || p.contains("pipe") || p.contains("rod") || p.contains("propeller");
    }
    // High nibble encodes the exhaust face as 1 + 2*axis + side.
    static int exhaust(BlockState state,String name) {
        if (name.contains("telegraph") || name.contains("gauge") || name.contains("controller")) return 0;
        if (!(name.contains("thruster") || name.contains("engine") || name.contains("nozzle")
                || name.contains("afterburner") || name.contains("propulsor"))) return 0;
        var facing=state.hasProperty(BlockStateProperties.FACING) ? state.getValue(BlockStateProperties.FACING)
                : state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? state.getValue(BlockStateProperties.HORIZONTAL_FACING) : Direction.NORTH;
        Direction out=facing.getOpposite();
        return 1+2*out.getAxis().ordinal()+(out.getAxisDirection()==Direction.AxisDirection.POSITIVE ? 1 : 0);
    }
}
