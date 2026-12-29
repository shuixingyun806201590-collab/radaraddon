package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.campaign.*;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon")
public final class SupplyEvents {
    private SupplyEvents(){}
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void container(BlockEvent.EntityPlaceEvent e){
        if(e.getEntity() instanceof ServerPlayer player&&e.getLevel()==player.serverLevel())Warehouse.mark(player,e.getPos());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void attach(PlayerInteractEvent.RightClickBlock e){
        // Sneaking with a BlockItem normally bypasses Block.use and places a module.
        if(e.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND&&e.getLevel().hasChunkAt(e.getPos())){
            var block=e.getLevel().getBlockState(e.getPos()).getBlock();
            if(block instanceof SupplyBlock||block instanceof FobPart){
                if(!e.getEntity().isShiftKeyDown()||!"create:wrench".equals(Warehouse.key(e.getItemStack()))){
                    if(e.getUseBlock()!=net.minecraftforge.eventbus.api.Event.Result.DENY)
                        e.setUseBlock(net.minecraftforge.eventbus.api.Event.Result.ALLOW);
                    e.setUseItem(net.minecraftforge.eventbus.api.Event.Result.DENY);
                }
                return;
            }
        }
        if(e.getEntity() instanceof ServerPlayer p&&p.isShiftKeyDown()&&p.getItemInHand(e.getHand()).isEmpty()
            &&Warehouse.mark(p,e.getPos()))p.displayClientMessage(Component.literal("已接入后勤仓库，仅接收对应弹药、建材与燃料"),true);
    }
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!(event.level instanceof ServerLevel l)||!PostSites.live(l))return;
        var book=SupplyBook.get(l);if(book.locked())return;
        if(!book.jobs.isEmpty())DispatchRoutes.tick(l,book);
        long now=l.getGameTime();
        if(now%20!=0&&now<book.nextServiceTick)return;
        var clock=FastCd.get(l);
        book.nextServiceTick=Long.MAX_VALUE;
        if(now%20!=0){
            // Wake only at a paid rearm deadline. Do not accelerate stock pulls or roster ticks.
            if(clock.enabled())for(var p:book.posts.values())if(p.online())for(var u:p.pool.values()){
                if(!u.state.equals("REARM"))continue;
                long due=u.readyAt(clock);
                if(now>=due)Supplies.finishService(l,book,p,u,now);
                else book.nextServiceTick=Math.min(book.nextServiceTick,due);
            }
            return;
        }
        if(book.service.values().removeIf(until->clock.deadline(until,SupplyRules.REARM)<=now))book.setDirty();
        PostSites.debris(l,book);
        Supplies.rehome(l,book);
        var sources=new ArrayList<FrontDepot>();
        int polls=0;
        for(var p:book.posts.values()){
            if(p.field&&now>=p.nextScan&&polls<2){
                PostSites.refresh(l,book,p);polls++;
            }
            if(Warehouse.pull(l,p))book.setDirty();
            Supplies.upkeep(l,book,p);
            if(!p.online())continue;
            if(p.field){
                var point=p.world(l);
                sources.add(new FrontDepot(point.x,point.z,p.health()));
                if((now/20+Math.floorMod(p.id.hashCode(),15))%15==0)DispatchRoutes.restock(l,book,p);
            }else DispatchRoutes.replenish(l,book,p);
        }
        LogisticFront.refresh(l,sources);
    }
}
