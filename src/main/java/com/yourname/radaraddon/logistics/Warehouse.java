package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.*;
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
    private static final Set<String> AMMO=Set.of(
        "createbigcannons:big_cartridge","createbigcannons:ap_shot","createbigcannons:autocannon_cartridge",
        "radaraddon:far_missile_2","radaraddon:agmmissile_1",
        "radaraddon:spike_nlos","radaraddon:kh38mt","radaraddon:laser_guided_missile","radaraddon:closemissile_1","radaraddon:tvguidedmissile",
        "radaraddon:rockets","radaraddon:machinegun_normal_ammunition","radaraddon:ammobox_1",
        "radaraddon:antitankmissile_2","radaraddon:ap_sammo","radaraddon:ur77_line_charge");
    static boolean munition(String id){
        return id!=null&&AMMO.contains(id)&&ForgeRegistries.ITEMS.containsKey(new ResourceLocation(id));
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
        if(!PostSites.live(l)||player.isSpectator()||player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(at))>100)return false;
        var be=existing(l,at);
        if(!eligible(be))return false;
        var book=SupplyBook.get(l);
        for(SupplyPost p:book.posts.values()){
            if(!p.owner.equals(player.getUUID())||p.containers.size()>=32)continue;
            if(p.field?(p.zone[1]==null||!p.zone[1].has(at)):(!p.contains(at.below())&&p.anchor().distSqr(at)>64))continue;
            if(p.sea() && VsPhysics.shipId(VsPhysics.shipAt(l,at))!=p.ship)continue;
            if(p.containers.add(at.asLong())){book.setDirty();return true;}
        }
        return false;
    }
    static boolean pull(ServerLevel level,SupplyPost p){
        if(p.containers.isEmpty())return false;
        boolean changed=false;
        var it=p.containers.iterator();
        while(it.hasNext()){
            BlockPos at=BlockPos.of(it.next());
            if(!level.hasChunkAt(at))continue;
            BlockEntity be=existing(level,at);
            if(!(be instanceof ChestBlockEntity||be instanceof BarrelBlockEntity)||be.isRemoved()){
                it.remove();changed=true;continue;
            }
            if(!eligible(be))continue;
            var container=(Container)be;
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
