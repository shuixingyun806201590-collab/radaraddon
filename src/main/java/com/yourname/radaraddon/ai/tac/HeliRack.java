package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.registries.ForgeRegistries;

final class HeliRack {
    final BlockPos pos;
    final int type, capacity;
    final Direction facing;
    final int side;
    int left;
    BlockState state;

    HeliRack(BlockPos pos, int type, Direction facing, int side) {
        this.pos=pos.immutable();
        this.type=type;
        this.facing=facing;
        this.side=side;
        capacity=switch(type) {
            case HeliPlanner.KIND_AGM -> 4;
            case HeliPlanner.KIND_RK -> 14;
            case HeliPlanner.KIND_AA, HeliPlanner.KIND_TV, HeliPlanner.KIND_KH -> 1;
            default -> 0;
        };
    }

    String item() {
        return switch(type) {
            case HeliPlanner.KIND_AGM -> "radaraddon:laser_guided_missile";
            case HeliPlanner.KIND_AA -> "radaraddon:closemissile_1";
            case HeliPlanner.KIND_TV -> "radaraddon:spike_nlos";
            case HeliPlanner.KIND_KH -> "radaraddon:kh38mt";
            default -> "radaraddon:rockets";
        };
    }

    boolean intact(ServerLevel l,long sid) {
        var chunk=l.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        return chunk!=null && state!=null && chunk.getBlockState(pos)==state &&
                VsPhysics.shipId(VsPhysics.shipAt(l,pos))==sid;
    }

    boolean show(ServerLevel l,int n) {
        String path=switch(type) {
            case HeliPlanner.KIND_AGM -> n==0?"mixedrack":"mixedracklasermissile_"+n;
            case HeliPlanner.KIND_RK -> n==14?"rocketpod":"rocketpod_"+(14-n);
            case HeliPlanner.KIND_AA -> n==0?"rack":"close_missile_1rack";
            case HeliPlanner.KIND_TV -> "spike_nlos_box";
            case HeliPlanner.KIND_KH -> "kh38mt_rack";
            default -> "rack";
        };
        var block=ForgeRegistries.BLOCKS.getValue(new ResourceLocation("radaraddon",path));
        if(block==null || block.defaultBlockState().isAir())return false;
        var next=block.defaultBlockState();
        if(next.hasProperty(BlockStateProperties.HORIZONTAL_FACING))
            next=next.setValue(BlockStateProperties.HORIZONTAL_FACING,facing);
        else if(next.hasProperty(BlockStateProperties.FACING))next=next.setValue(BlockStateProperties.FACING,facing);
        if(block instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock)
            next=next.setValue(com.yourname.radaraddon.fleet.FleetLauncherBlock.AMMO,n);
        if(l.getBlockState(pos)!=next && !l.setBlock(pos,next,2|16))return false;
        state=next;
        left=n;
        return true;
    }
}
