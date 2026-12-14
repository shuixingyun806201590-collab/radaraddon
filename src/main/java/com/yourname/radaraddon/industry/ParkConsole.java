package com.yourname.radaraddon.industry;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;

final class ParkConsole extends Block {
    ParkConsole() {
        super(Properties.of().strength(4,3600000).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK).lightLevel(s->7).noLootTable());
    }
    @Override public InteractionResult use(BlockState state,Level level,BlockPos pos,Player p,InteractionHand hand,BlockHitResult hit) {
        if(!Industry.ENABLED) return InteractionResult.PASS;
        if(p instanceof ServerPlayer player && Industry.valid(level)) {
            if(p.getUUID().equals(ParkData.get(player.serverLevel()).owners.get(pos.asLong()))) ParkOps.open(player);
            else Industry.hint(p,"私人园区");
        }
        return InteractionResult.SUCCESS;
    }
    @Override public void onRemove(BlockState state,Level level,BlockPos pos,BlockState next,boolean moving) {
        if(!next.is(this) && level instanceof ServerLevel l && Industry.valid(l)) {
            var data=ParkData.get(l);
            var owner=data.owners.remove(pos.asLong());
            var park=data.parks.get(owner);
            if(park!=null) {
                park.settle(l.getGameTime());
                park.buildings.removeIf(w->w.core==pos.asLong());
                data.setDirty();
            }
        }
        super.onRemove(state,level,pos,next,moving);
    }
}
