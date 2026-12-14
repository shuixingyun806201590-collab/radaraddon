package com.yourname.radaraddon.industry;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import com.yourname.radaraddon.company.tech.WorldTechSavedData;
import com.yourname.radaraddon.campaign.*;
import net.minecraftforge.event.level.BlockEvent;

public final class ParkOps {
    public static void open(ServerPlayer player) { handle(player,new int[0],true); }

    public static void protect(BlockEvent.BreakEvent e,ServerLevel l) {
        var data=ParkData.get(l);
        long pos=e.getPos().asLong();
        UUID owner=data.owners.get(pos);
        if(owner==null) return;
        var park=data.parks.get(owner);
        if(!owner.equals(e.getPlayer().getUUID()) || !e.getPlayer().isShiftKeyDown()) {
            e.setCanceled(true);
            Industry.hint(e.getPlayer(),"仅业主可以潜行拆除控制台，拆除即停产");
            return;
        }
        park.settle(l.getGameTime());
        data.setDirty();
        for(var w:park.buildings) if(w.core==pos && !park.canRemove(w)) {
            e.setCanceled(true);
            Industry.hint(e.getPlayer(),"请先取出超出剩余容量的库存");
        }
    }

    static Item item(int id) {
        if(id<4) return Industry.ORES.get(id).get();
        if(id<8) return Industry.PRODUCTS.get(id-4).get();
        return id==8?Industry.METER.get():Industry.DRILL.get().asItem();
    }
    private static boolean near(ServerPlayer player,Park park) {
        for(var w:park.buildings) if(BlockPos.of(w.core).closerThan(player.blockPosition(),16)) return true;
        return false;
    }
    static int materials(ServerPlayer player,int count) {
        int n=0;
        for(ItemStack s:player.getInventory().items) {
            if(s.isEmpty() || s.hasTag()) continue;
            for(int i=4;i<8;i++) if(s.is(item(i))) {
                int k=s.getCount();
                if(count>0) {
                    int used=Math.min(k,count);
                    s.shrink(used);
                    count-=used;
                }
                n+=k;
                break;
            }
        }
        return n;
    }
    static String transfer(ServerPlayer player,Park park,int action,int id) {
        if(!near(player,park)) return "请在控制台 16 格内装卸";
        int moved=0;
        for(int i=0;i<Park.ITEMS;i++) {
            if(id!=-1 && i!=id || action==3 && i>=8) continue;
            if(action==3) {
                for(var s:player.getInventory().items) if(s.is(item(i)) && !s.hasTag()) {
                    int n=Math.min(s.getCount(),Math.max(0,park.capacity()-park.stock[i]));
                    park.stock[i]+=n;
                    moved+=n;
                    s.shrink(n);
                }
            } else {
                var inv=player.getInventory();
                int max=Math.min(park.stock[i],item(i).getMaxStackSize());
                for(int k=0;k<max;k++) {
                    var stack=new ItemStack(item(i));
                    if(inv.getSlotWithRemainingSpace(stack)<0 && inv.getFreeSlot()<0 || !inv.add(stack)) break;
                    park.stock[i]--; moved++;
                }
            }
        }
        player.getInventory().setChanged();
        return (action==3?"存入 ":"取出 ")+moved+" 件";
    }
    static String act(ServerPlayer p,ParkData data,Park park,int[] a,boolean tech) {
        var l=p.serverLevel();
        UUID owner=p.getUUID();
        if(a.length==0) return "";
        if(!p.mayBuild() || p.isSpectator()) return "当前无法操作";
        int op=a[0];
        if(op==1 || op==2) {
            if(!tech) return "需先研究基础工程建设";
            ParkPlot plot;
            if(op==1) {
                data.previews.remove(owner);
                if(a.length!=2 || a[1]<0 || a[1]>2) return "建筑类型无效";
                plot=new ParkPlot(p.blockPosition().relative(p.getDirection(),3),p.getDirection(),a[1],l.getGameTime()+600);
            } else plot=data.previews.remove(owner);
            if(plot==null) return "请先预览";
            String error=plot.validate(p,park);
            if(!error.isEmpty()) return error;
            if(op==1) {
                data.previews.put(owner,plot);
                plot.preview(p);
                return Park.TYPES[plot.type()]+" 入口 "+plot.front().toShortString()+"  ·  30 秒内确认";
            }
            if(!p.isCreative() && materials(p,0)<32) return "背包需 32 份精料，可混用";
            if(!plot.build(p)) return "施工被阻止，已回退";
            if(!p.isCreative()) materials(p,32);
            park.city=plot.city(l);
            long pos=plot.core().asLong();
            park.buildings.add(new Workshop(plot.type(),pos));
            data.owners.put(pos,owner);
            data.parks.put(owner,park);
            p.getInventory().setChanged();
            return "已建成 "+Park.TYPES[plot.type()]+"，右键门旁控制台管理";
        }
        if((op==3 || op==4) && a.length==2 && a[1]>=-1 && a[1]<Park.ITEMS) return transfer(p,park,op,a[1]);
        if(op==5 && a.length==6) {
            int b=a[1],slot=a[2],recipe=a[3],mode=a[4],amount=a[5];
            if(b<0 || b>=park.buildings.size() || slot<0 || slot>=3 || mode<0 || mode>3 || amount<1 || amount>park.capacity()) return "配置无效";
            var w=park.buildings.get(b);
            if(w.type==2 || recipe<0 || recipe>=(w.type==0?4:2)) return "配方无效";
            w.recipe[slot]=recipe;
            w.mode[slot]=mode;
            w.amount[slot]=amount;
            return "生产计划已保存";
        }
        return "操作无效";
    }
    public static void handle(ServerPlayer p,int[] args,boolean open) {
        var l=p.serverLevel();
        if(!Industry.valid(l)) { Industry.hint(p,"园区仅支持主世界"); return; }
        var data=ParkData.get(l);
        var park=data.parks.getOrDefault(p.getUUID(),new Park(l.getGameTime()));
        long old=park.epoch;
        park.settle(l.getGameTime());
        boolean tech=WorldTechSavedData.get(p.server).node("ind_build").complete;
        String notice=act(p,data,park,args,tech);
        if(args.length>0 || old!=park.epoch) data.setDirty();
        var t=ParkData.encode(park);
        t.putBoolean("open",open);
        t.putBoolean("tech",tech);
        t.putBoolean("local",near(p,park));
        t.putBoolean("preview",args.length>0 && args[0]==1 && data.previews.containsKey(p.getUUID()));
        if(t.getBoolean("preview")) {
            var plot=data.previews.get(p.getUUID());
            t.putLong("front",plot.front().asLong());
            t.putInt("dir",plot.facing().get2DDataValue());
        }
        t.putString("notice",notice);
        var root=new CompoundTag();
        root.put("industrialPark",t);
        CampaignNetwork.operations(p,new OperationSnapshot(root));
    }
}
