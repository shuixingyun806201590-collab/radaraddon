package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.factory.FactorySupply;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.*;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.registries.ForgeRegistries;
import static com.yourname.radaraddon.logistics.SupplyRules.*;

/** A box must be placed or explicitly opened by its owner inside a selected warehouse.
 * Work directly on a loaded single container. Never traverse pipes or pull a double chest's other half. */
final class Warehouse {
    static String key(ItemStack stack){
        if(stack.isEmpty())return "";
        ResourceLocation id=ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id==null?"":id.toString();
    }
    static boolean munition(String id){
        return ammunition(id)&&ForgeRegistries.ITEMS.containsKey(new ResourceLocation(id));
    }
    static boolean accepts(ItemStack stack,String id){
        if(stack.isEmpty()||stack.isDamaged()||stack.isEnchanted()||stack.hasCustomHoverName())return false;
        if(id.equals(FUEL)||id.equals(MATERIALS))return true;
        if(id.equals("createbigcannons:big_cartridge"))return stack.hasTag()&&stack.getTag().getInt("Power")==4;
        return munition(id);
    }
    static BlockEntity existing(ServerLevel l,BlockPos pos){
        var c=l.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        return c==null?null:c.getBlockEntities().get(pos);
    }
    static boolean eligible(BlockEntity be){
        if(!(be instanceof ChestBlockEntity||be instanceof BarrelBlockEntity)||be.isRemoved())return false;
        var tag=be.saveWithoutMetadata();
        return !tag.contains("LootTable")&&!tag.contains("Lock");
    }
    static boolean mark(ServerPlayer player,BlockPos at){
        ServerLevel l=player.serverLevel();
        if(!PostSites.live(l)||player.isSpectator()||!player.isAlive()||player instanceof FakePlayer||!l.mayInteract(player,at))return false;
        var be=existing(l,at);
        if(!eligible(be))return false;
        var book=SupplyBook.get(l);
        if(book.locked())return false;
        // A core can move between polls. Release only a provably out-of-range registration.
        for(var other:book.posts.values())if(other.containers.contains(at.asLong())){
            if(other.field||nearRear(other,at))return false;
            other.containers.remove(at.asLong());book.setDirty();
        }
        for(SupplyPost p:book.posts.values()){
            if(!p.owner.equals(player.getUUID())||p.containers.size()>=32)continue;
            if(p.field?(p.zone[1]==null||!p.zone[1].has(at)):!nearRear(p,at))continue;
            if(!boxSpace(l,p,at))continue;
            var point=p.world(l,net.minecraft.world.phys.Vec3.atCenterOf(at));
            if(point==null||player.position().distanceToSqr(point)>100)continue;
            if(p.containers.add(at.asLong())){book.setDirty();return true;}
        }
        return false;
    }
    private static boolean near(BlockPos core,BlockPos at){return core!=null&&core.distSqr(at)<=64;}
    private static boolean nearRear(SupplyPost p,BlockPos at){
        return near(p.airport,at)||near(p.barracks,at)||p.zone[1]!=null&&p.zone[1].has(at);
    }
    private static boolean boxSpace(ServerLevel l,SupplyPost p,BlockPos at){
        return sameSpace(l,p,at)&&(!p.sea()||l.hasChunkAt(p.anchor())&&sameSpace(l,p,p.anchor()));
    }
    private static boolean sameSpace(ServerLevel level,SupplyPost p,BlockPos at){
        return p.sea()?VsPhysics.shipId(VsPhysics.shipAt(level,at))==p.ship:!VsPhysics.isShipyardBlock(level,at);
    }
    private static boolean linked(ServerLevel level,SupplyPost p,ServerPlayer owner,BlockPos core,BlockPos at){
        return core!=null&&(near(core,at)||core.equals(p.barracks)&&p.zone[1]!=null&&p.zone[1].has(at))&&existing(level,core) instanceof SupplyAnchor a&&!a.isRemoved()
            &&p.id.equals(a.base)&&p.owner.equals(a.owner)&&sameSpace(level,p,core)&&level.mayInteract(owner,core);
    }

    /** One physical stack per registered rear box per poll. No neighbouring inventories or world scans. */
    private static void feed(ServerLevel level,SupplyPost p,ServerPlayer owner,BlockPos at,Container box){
        if(owner==null||owner.serverLevel()!=level
            ||!linked(level,p,owner,p.airport,at)&&!linked(level,p,owner,p.barracks,at))return;
        for(Direction side:Direction.values()){
            var port=FactorySupply.adjacentPort(owner,at,side);
            if(port==null||!sameSpace(level,p,at.relative(side)))continue;
            for(int slot=0;slot<port.getSlots();slot++){
                // Port.extractItem rejects all input slots, including simulated extractions.
                ItemStack offer=port.extractItem(slot,64,true);
                if(offer.isEmpty())continue;
                String id=key(offer);
                if(!ammunition(id)||!accepts(offer,id))continue;
                int count=Math.min(p.free(id),offer.getCount());
                if(count<=0)continue;
                for(int i=0;i<box.getContainerSize();i++){
                    ItemStack current=box.getItem(i);
                    if(!current.isEmpty()&&!ItemStack.isSameItemSameTags(current,offer)||!box.canPlaceItem(i,offer))continue;
                    int room=Math.min(box.getMaxStackSize(),offer.getMaxStackSize())-current.getCount();
                    if(room<=0)continue;
                    ItemStack moved=port.extractItem(slot,Math.min(room,count),false);
                    if(moved.isEmpty())return;
                    if(current.isEmpty())box.setItem(i,moved);
                    else current.grow(moved.getCount());
                    box.setChanged();
                    return;
                }
            }
        }
    }
    static boolean pull(ServerLevel level,SupplyPost p){
        if(p.containers.isEmpty())return false;
        ServerPlayer owner=!p.field&&p.online()?level.getServer().getPlayerList().getPlayer(p.owner):null;
        boolean changed=false;
        var it=p.containers.iterator();
        while(it.hasNext()){
            BlockPos at=BlockPos.of(it.next());
            if(p.field?(p.zone[1]==null||!p.zone[1].has(at)):!nearRear(p,at)){it.remove();changed=true;continue;}
            if(!level.hasChunkAt(at))continue;
            // VS ownership may be unresolved during reload. Neither drain nor deregister the box.
            if(!p.field&&!boxSpace(level,p,at))continue;
            BlockEntity be=existing(level,at);
            if(!(be instanceof ChestBlockEntity||be instanceof BarrelBlockEntity)||be.isRemoved()){
                it.remove();changed=true;continue;
            }
            if(!eligible(be))continue;
            var container=(Container)be;
            if(owner!=null)feed(level,p,owner,at,container);
            for(int i=0;i<container.getContainerSize();i++){
                ItemStack stack=container.getItem(i);
                if(stack.isEmpty())continue;
                String key=key(stack);
                if(!accepts(stack,key))continue;
                int count=Math.min(stack.getCount(),p.free(key));
                if(count<=0)continue;
                ItemStack moved=container.removeItem(i,count);
                if(moved.isEmpty())continue;
                p.add(key,moved.getCount());container.setChanged();changed=true;
            }
        }
        return changed;
    }
    private Warehouse(){}
}
