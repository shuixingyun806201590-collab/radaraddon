package com.yourname.radaraddon.pbk;
import com.yourname.radaraddon.bread.block.GlidebombrackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
/** Glide rack subtype retains pod classification, facing, coordinate setter and CBC family support. */
public final class PbkRackBlock extends GlidebombrackBlock {
    public PbkBombEntity createRound(net.minecraft.server.level.ServerLevel level) {
        var type = this == PbkContent.JSOW_RACK ? PbkContent.JSOW_ENTITY : PbkContent.BOMB_ENTITY;
        return new PbkBombEntity(type, level);
    }

    @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new PbkRackBlockEntity(p,s);}
    @Override public void neighborChanged(BlockState s,Level l,BlockPos p,Block b,BlockPos from,boolean moving){
        if(!l.isClientSide && l.getBestNeighborSignal(p)>0)PbkRackLaunch.fire(l,p);
    }
}
