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
        if(e.getEntity() instanceof ServerPlayer p&&p.isShiftKeyDown()&&p.getItemInHand(e.getHand()).isEmpty()
            &&Warehouse.mark(p,e.getPos()))p.displayClientMessage(Component.literal("已接入后勤仓库，仅接收对应弹药、建材与燃料"),true);
    }
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!(event.level instanceof ServerLevel l)||!PostSites.live(l))return;
        var book=SupplyBook.get(l);if(book.locked())return;
        if(!book.jobs.isEmpty())DispatchRoutes.tick(l,book);
        long now=l.getGameTime();
        if(now%20!=0)return;
        if(book.service.values().removeIf(until->until<=now))book.setDirty();
        PostSites.debris(l,book);
        Supplies.rehome(l,book);
        var sources=new ArrayList<FrontDepot>();
        int polls=0;
        for(var p:book.posts.values()){
            if(p.field&&p.built()&&now>=p.nextScan&&polls<2){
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
