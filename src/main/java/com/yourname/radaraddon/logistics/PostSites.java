package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.campaign.LogisticRoads;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.logistics.SupplyRules.*;

final class PostSites {
    static boolean live(Level l){return VsPhysics.isLiveLevel(l)&&l.dimension()==Level.OVERWORLD;}
    static boolean canPlace(ServerLevel l,BlockPos at){
        SupplyBook book=SupplyBook.get(l);
        return !book.locked()&&book.posts.size()<MAX_SITES&&book.at(at)==null;
    }
    static void place(ServerLevel l,SupplyAnchor anchor,UUID owner,int kind){
        BlockPos pos=anchor.getBlockPos();
        if(!canPlace(l,pos))return;
        long ship=kind==1?Math.max(0,VsPhysics.shipId(VsPhysics.shipAt(l,pos))):0;
        if(ship==0&&VsPhysics.isShipyardBlock(l,pos)){l.removeBlock(pos,false);return;}
        SupplyBook book=SupplyBook.get(l);SupplyPost post=null;
        if(kind!=2&&ship==0){
            double nearest=AIRFIELD*AIRFIELD;
            for(var other:book.posts.values()){
                if(other.field||other.sea()||!other.owner.equals(owner)||(kind==0?other.barracks:other.airport)!=null)continue;
                double cost=other.anchor().distSqr(pos);
                if(cost<=nearest){post=other;nearest=cost;}
            }
        }
        if(post==null){
            post=new SupplyPost(UUID.randomUUID(),owner,kind==2);
            book.posts.put(post.id,post);
        }
        if(kind==2)post.core=pos;
        else if(kind==0)post.barracks=pos;
        else{post.airport=pos;post.ship=ship;}
        anchor.bind(post);book.setDirty();
    }
    static void reconcile(ServerLevel l,SupplyAnchor a){
        var book=SupplyBook.get(l);if(book.locked())return;
        var p=book.posts.get(a.base);var at=a.getBlockPos();
        // Pasted block NBT is never a second authority for a depot.
        if(p==null||!p.owner.equals(a.owner)||!p.contains(at))return;
        if(at.equals(p.airport)){
            long id=VsPhysics.shipId(VsPhysics.shipAt(l,at));
            if(id>0&&p.ship!=id&&p.barracks==null){p.ship=id;p.zone[4]=null;book.setDirty();}
        }
    }
    static void remove(ServerLevel l,BlockPos pos,UUID base){
        var b=SupplyBook.get(l);var p=b.posts.get(base);
        if(p==null||!p.contains(pos))return;
        if(pos.equals(p.airport)){p.airport=null;p.zone[4]=null;p.ship=0;}
        if(pos.equals(p.barracks))p.barracks=null;
        if(p.field||p.anchor()==null){
            Supplies.orphan(l,b,p);
            b.posts.remove(p.id);
        }
        for(var f:b.posts.values())if(p.id.equals(f.rear)){f.road=false;f.nextScan=0;}
        b.setDirty();
    }
    static void deferLoss(ServerLevel l,BlockPos main){
        var p=SupplyBook.get(l).at(main);
        if(p!=null&&p.field){remove(l,main,p.id);deferCell(l,main);}
    }
    static void deferCell(ServerLevel l,BlockPos cell){
        var b=SupplyBook.get(l);
        if(b.debris.size()<MAX_SITES*8&&b.debris.add(cell.asLong()))b.setDirty();
    }
    static void debris(ServerLevel l,SupplyBook book){
        if(book.debris.isEmpty())return;
        var cells=new ArrayList<Long>();
        for(long key:book.debris){
            BlockPos cell=BlockPos.of(key);
            if(l.hasChunkAt(cell))cells.add(key);
            if(cells.size()==32)break;
        }
        for(long key:cells){
            book.debris.remove(key);book.setDirty();
            BlockPos cell=BlockPos.of(key);
            var state=l.getBlockState(cell);
            if(state.is(LogisticsRegistry.FOB.get())&&book.at(cell)==null||
                state.is(LogisticsRegistry.PART.get())&&book.at(FobPart.root(cell,state))==null)l.removeBlock(cell,false);
        }
    }
    static SupplyPost access(ServerPlayer player,BlockPos pos){
        var l=player.serverLevel();
        if(pos==null||!live(l)||!l.hasChunkAt(pos)||player.isSpectator())return null;
        var p=SupplyBook.get(l).at(pos);
        if(p==null||!player.getUUID().equals(p.owner))return null;
        Vec3 at=p.world(l,Vec3.atCenterOf(pos));
        if(at==null||player.position().distanceToSqr(at)>100)return null;
        var chunk=l.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        return chunk!=null&&chunk.getBlockEntities().get(pos) instanceof SupplyAnchor a&&p.id.equals(a.base)?p:null;
    }
    static SupplyPost scope(ServerPlayer player){
        var l=player.serverLevel();if(!live(l)||player.isSpectator())return null;
        SupplyPost chosen=null;double best=Double.MAX_VALUE;
        for(var p:SupplyBook.get(l).posts.values()){
            if(!p.owner.equals(player.getUUID())||!p.field&&p.airport==null)continue;
            var point=p.world(l);if(point==null)continue;
            int radius=p.field?RADIUS:AIRFIELD;
            double dx=player.getX()-point.x,dz=player.getZ()-point.z,d=dx*dx+dz*dz;
            if(d<=radius*radius&&d<best){chosen=p;best=d;}
        }
        return chosen;
    }
    static String select(ServerPlayer player,BlockPos pos,int kind,BlockPos a,BlockPos b){
        var l=player.serverLevel();var p=scope(player);
        if(p==null||!p.anchor().equals(pos)||kind<0||kind>4||p.field==(kind==4)||a==null||b==null)return "选区与核心不匹配";
        if(!"create:wrench".equals(Warehouse.key(player.getMainHandItem())))return "请手持机械动力扳手";
        if(l.isOutsideBuildHeight(a)||l.isOutsideBuildHeight(b)||!l.hasChunkAt(a)||!l.hasChunkAt(b))return "角点超出可用范围";
        var selected=SupplyZone.of(a,b);
        if(!selected.inside(pos,p.field?RADIUS:AIRFIELD)||!selected.fits(kind))return "区域尺寸不足或超出作用域";
        if(selected.has(pos)||p.field&&selected.overlaps(SupplyZone.of(pos,pos.offset(1,1,1))))return "区域不可占用核心";
        if(p.sea()){
            if(VsPhysics.shipId(VsPhysics.shipAt(l,a))!=p.ship||VsPhysics.shipId(VsPhysics.shipAt(l,b))!=p.ship)return "请选择同一航母的甲板";
        }else if(VsPhysics.isShipyardBlock(l,a)||VsPhysics.isShipyardBlock(l,b))return "陆地选区不可跨船";
        var book=SupplyBook.get(l);
        for(var other:book.posts.values()){
            if(other.ship!=p.ship)continue;
            // A runway can replace its own box, but never cover a facility in the same coordinate space.
            if(kind==4&&(other.airport!=null&&selected.has(other.airport)
                    ||other.barracks!=null&&selected.has(other.barracks)
                    ||other.core!=null&&selected.overlaps(SupplyZone.of(other.core,other.core.offset(1,1,1)))))return "区域不可占用核心";
            for(int i=0;i<5;i++)if((p!=other||i!=kind)&&other.zone[i]!=null&&other.zone[i].overlaps(selected))return "功能区不可重叠";
        }
        if(kind==1)p.containers.clear();
        p.zone[kind]=selected;p.nextScan=0;book.setDirty();
        if(p.field&&p.built())refresh(l,book,p);
        return "";
    }
    static void refresh(ServerLevel l,SupplyBook book,SupplyPost p){
        p.nextScan=l.getGameTime()+200+Math.floorMod(p.id.hashCode(),61);
        if(!p.field||!p.built())return;
        boolean was=p.road;UUID previous=p.rear;
        p.road=false;
        var sources=new ArrayList<SupplyPost>();
        for(var other:book.posts.values())if(other.rearReady()&&!other.sea()&&other.owner.equals(p.owner))sources.add(other);
        sources.sort(Comparator.comparingDouble(q->q.barracks.distSqr(p.core)));
        for(var source:sources){
            if(LogisticRoads.route(l,source.barracks,p.core,true).length==0)continue;
            p.rear=source.id;p.road=true;p.commissioned=true;break;
        }
        if(was!=p.road||!Objects.equals(previous,p.rear))book.setDirty();
    }
    private PostSites(){}
}
