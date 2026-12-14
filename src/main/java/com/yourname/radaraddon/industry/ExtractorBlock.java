package com.yourname.radaraddon.industry;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;

final class ExtractorBlock extends Block {
    ExtractorBlock() {
        super(Properties.of().strength(3,8).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level level=ctx.getLevel();
        Player owner=ctx.getPlayer();
        if(!Industry.ENABLED || owner==null || !Industry.valid(level)) return null;
        if(level instanceof ServerLevel l) {
            BlockPos pos=ctx.getClickedPos();
            var data=IndustrialData.get(l);
            var d=data.field(l,pos.getX(),pos.getZ());
            if(!d.contains(pos.getX(),pos.getZ()) || !Industry.surface(l,pos.below())) {
                Industry.hint(owner,"请放在矿场中心 24 格内的天然地表"); return null;
            }
            var pool=data.pools.get(d.key());
            if(pool!=null) {
                boolean free=false;
                for(var id:pool.owners) {
                    if(owner.getUUID().equals(id)) { Industry.hint(owner,"同一矿场每人限一台"); return null; }
                    if(id==null) free=true;
                }
                if(!free) { Industry.hint(owner,"矿场机位已满"); return null; }
            }
        }
        return defaultBlockState();
    }

    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity entity,ItemStack stack) {
        if(!(level instanceof ServerLevel l) || !(entity instanceof Player p) || !Industry.valid(l)) return;
        var data=IndustrialData.get(l);
        var d=data.field(l,pos.getX(),pos.getZ());
        if(!d.contains(pos.getX(),pos.getZ())) return;
        var pool=data.access(d,l.getGameTime());
        if(pool.place(p.getUUID(),pos.asLong())>=0) {
            data.discover(d,p.getUUID());
            Industry.hint(p,d.label()+"  ·  右键收取，潜行查看产量");
        }
    }

    @Override public InteractionResult use(BlockState state,Level level,BlockPos pos,Player p,InteractionHand hand,BlockHitResult hit) {
        if(!Industry.ENABLED) return InteractionResult.PASS;
        if(!(level instanceof ServerLevel l) || !Industry.valid(l)) return InteractionResult.SUCCESS;
        var data=IndustrialData.get(l);
        var d=data.field(l,pos.getX(),pos.getZ());
        var pool=data.pools.get(d.key());
        int i=pool==null ? -1 : pool.slot(pos.asLong());
        if(i<0 || !p.getUUID().equals(pool.owners[i])) {
            Industry.hint(p,i<0 ? "未接入矿场" : "私人矿机"); return InteractionResult.CONSUME;
        }
        data.access(d,l.getGameTime());
        ItemStack held=p.getItemInHand(hand);
        if(p.isShiftKeyDown() && held.is(Industry.stock(d)) && pool.levels[i]==1 && held.getCount()>=8) {
            if(!p.isCreative()) held.shrink(8);
            pool.levels[i]=2;
            Industry.hint(p,"矿机已升级 · 每轮最多 2 份");
        } else {
            int before=pool.stocks[i];
            if(!p.isShiftKeyDown()) while(pool.stocks[i]>0) {
                int n=Math.min(pool.stocks[i],64);
                ItemStack take=new ItemStack(Industry.ore(d),n);
                int slot=p.getInventory().getSlotWithRemainingSpace(take);
                if(slot<0 && p.getInventory().getFreeSlot()<0) break;
                if(slot>=0) {
                    ItemStack partial=p.getInventory().getItem(slot);
                    n=Math.min(n,partial.getMaxStackSize()-partial.getCount());
                    if(n<=0) break;
                    take.setCount(n);
                }
                p.getInventory().add(take);
                pool.stocks[i]-=n-take.getCount();
                if(!take.isEmpty()) break;
            }
            Industry.hint(p,Deposit.NAMES[d.kind()]+"  Lv."+pool.levels[i]+"  仓 "+pool.stocks[i]+"/128  取出 "+(before-pool.stocks[i])
                    +"  矿场机采 "+(3+2*d.grade())+"/5秒"+(pool.levels[i]==1?"  ·  持8份精料潜行升级":""));
        }
        return InteractionResult.CONSUME;
    }

    @Override public void onRemove(BlockState state,Level level,BlockPos pos,BlockState next,boolean moving) {
        if(!next.is(this) && level instanceof ServerLevel l && Industry.valid(l)) {
            var data=IndustrialData.get(l);
            var d=data.field(l,pos.getX(),pos.getZ());
            var pool=data.pools.get(d.key());
            int i=pool==null ? -1 : pool.slot(pos.asLong());
            if(i>=0) {
                data.access(d,l.getGameTime());
                int amount=pool.remove(i);
                for(int n=amount;n>0;n-=64) popResource(l,pos,new ItemStack(Industry.ore(d),Math.min(64,n)));
            }
        }
        super.onRemove(state,level,pos,next,moving);
    }
}
