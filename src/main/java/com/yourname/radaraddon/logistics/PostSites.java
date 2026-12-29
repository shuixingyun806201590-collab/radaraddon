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
        long ship=kind!=2?Math.max(0,VsPhysics.shipId(VsPhysics.shipAt(l,pos))):0;
        if(ship==0&&VsPhysics.isShipyardBlock(l,pos)){l.removeBlock(pos,false);return;}
        SupplyBook book=SupplyBook.get(l);SupplyPost post=null;
        if(kind!=2){
            // Deck coordinates are only comparable inside a confirmed claim. No land radius on a ship.
            double nearest=ship==0?AIRFIELD*AIRFIELD:Double.MAX_VALUE;
            for(var other:book.posts.values()){
                if(other.field||other.ship!=ship||!other.owner.equals(owner)||(kind==0?other.barracks:other.airport)!=null)continue;
                if(ship!=0&&!aboard(l,other,other.anchor()))continue;
                if(ship==0&&VsPhysics.isShipyardBlock(l,other.anchor()))continue;
                double cost=other.anchor().distSqr(pos);
                if(cost<=nearest){post=other;nearest=cost;}
            }
        }
        if(post==null){
            post=new SupplyPost(UUID.randomUUID(),owner,kind==2);
            book.posts.put(post.id,post);
        }
        post.ship=ship;
        if(kind==2)post.core=pos;
        else if(kind==0)post.barracks=pos;
        else post.airport=pos;
        anchor.bind(post);
        // A second core may have been placed in a previous functional area.
        for(var other:book.posts.values())if(other.ship==ship)for(int i=0;i<5;i++){
            var area=other.zone[i];
            if(area!=null&&(kind==2?area.overlaps(SupplyZone.of(pos,pos.offset(1,1,1))):area.has(pos))){
                other.zone[i]=null;other.automatic&=~(1<<i);
                if(i==1&&other.field)other.containers.clear();
            }
        }
        ZonePlanner.fit(l,book,post);
    }
    static String autoZone(ServerLevel level,SupplyBook book,SupplyPost p){
        int missing=ZonePlanner.fit(level,book,p);
        return missing==0?"§a已自动贴合，保留手动区域":"有 "+missing+" 区未找到可用平地，保留原设置";
    }
    static boolean groundReady(ServerLevel l,SupplyPost p){
        return p.online()&&(p.field||hasBarracks(l,p))&&(!p.sea()||VsPhysics.loadedShipById(l,p.ship)!=null);
    }
    static boolean ready(ServerLevel l,SupplyPost p){
        return p.online()&&(!p.sea()||groundReady(l,p)||carrierReady(l,p,false));
    }
    static boolean liftReady(ServerLevel l,SupplyPost p){
        return p.lift()&&(!p.sea()||(p.airfield()?carrierReady(l,p,false)
            :groundReady(l,p)&&ZonePlanner.sameSpace(l,p,p.zone[0])));
    }
    static Vec3 liftPoint(ServerLevel l,SupplyPost p){
        return liftReady(l,p)?p.world(l,p.liftPad()):null;
    }
    /** Read only the existing block entity. A claim alone is not proof of a live owned core. */
    private static SupplyAnchor bound(ServerLevel l,SupplyPost p,BlockPos pos){
        if(pos==null||!l.hasChunkAt(pos))return null;
        var chunk=l.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        if(chunk==null||!(chunk.getBlockEntities().get(pos) instanceof SupplyAnchor a)||a.isRemoved()
                ||!p.id.equals(a.base)||!p.owner.equals(a.owner))return null;
        return a.getBlockState().is(pos.equals(p.airport)?LogisticsRegistry.AIRPORT.get():LogisticsRegistry.BARRACKS.get())?a:null;
    }
    private static boolean aboard(ServerLevel l,SupplyPost p,BlockPos pos){
        return bound(l,p,pos)!=null&&VsPhysics.shipId(VsPhysics.shipAt(l,pos))==p.ship;
    }
    static boolean hasBarracks(ServerLevel l,SupplyPost p){
        return p.barracks!=null&&(!p.sea()||aboard(l,p,p.barracks)&&(p.zone[4]==null||!p.zone[4].has(p.barracks)));
    }
    static boolean carrierReady(ServerLevel l,SupplyPost p,boolean troops){
        if(p==null||!p.sea()||p.field||!p.airfield()||!live(l)||VsPhysics.loadedShipById(l,p.ship)==null
                ||!aboard(l,p,p.airport)||troops&&!hasBarracks(l,p))return false;
        var deck=p.zone[4];
        return deck.fits(4)&&deck.inside(p.airport,AIRFIELD)&&!deck.has(p.airport)
                &&VsPhysics.shipId(VsPhysics.shipAt(l,deck.min()))==p.ship
                &&VsPhysics.shipId(VsPhysics.shipAt(l,deck.max()))==p.ship;
    }
    /** Both the nearest-pad search and in-flight tracking use the current transformed deck. */
    static Vec3 servicePad(ServerLevel l,SupplyPost p){
        if(p==null||!p.airfield()||p.sea()&&!carrierReady(l,p,false))return null;
        Vec3 at=p.world(l,p.pad());
        return at!=null&&Double.isFinite(at.lengthSqr())?at:null;
    }
    static void reconcile(ServerLevel l,SupplyAnchor a){
        var book=SupplyBook.get(l);if(book.locked())return;
        var p=book.posts.get(a.base);var at=a.getBlockPos();
        // Pasted block NBT is never a second authority for a depot.
        if(p==null||p.field||!p.owner.equals(a.owner)||!p.contains(at)||bound(l,p,at)!=a)return;
        long id=VsPhysics.shipId(VsPhysics.shipAt(l,at));
        if(id<=0||VsPhysics.loadedShipById(l,id)==null)return;
        // On a VS split, neither half may move the other half's stock to a different hull.
        BlockPos peer=at.equals(p.airport)?p.barracks:p.airport;
        if(peer!=null&&(bound(l,p,peer)==null||VsPhysics.shipId(VsPhysics.shipAt(l,peer))!=id))return;
        if(p.ship!=id){p.ship=id;Arrays.fill(p.zone,null);p.automatic=0;ZonePlanner.fit(l,book,p);}
        if(peer==null)joinDeck(l,book,p);
    }
    /** Separate loads can leave two half-posts. Keep the airport UUID, runway and all its orders.
     * Never discard a second account holding inventory, reservations or a shipment. */
    private static void joinDeck(ServerLevel l,SupplyBook book,SupplyPost post){
        SupplyPost other=null;
        double nearest=Double.MAX_VALUE;
        for(var candidate:book.posts.values()){
            if(candidate==post||candidate.field||candidate.ship!=post.ship||!candidate.owner.equals(post.owner)
                    ||candidate.barracks!=null&&candidate.airport!=null
                    ||(candidate.airport==null)==(post.airport==null)||!aboard(l,candidate,candidate.anchor()))continue;
            double d=post.anchor().distSqr(candidate.anchor());
            if(d<nearest){other=candidate;nearest=d;}
        }
        if(other==null)return;
        var camp=post.airport==null?post:other;
        var deck=post.airport==null?other:post;
        if(!camp.pool.isEmpty()||!camp.stock.isEmpty()||!camp.containers.isEmpty()||!camp.deficits.isEmpty())return;
        for(var job:book.jobs.values())if(camp.id.equals(job.from)||camp.id.equals(job.to))return;
        SupplyAnchor barracks=bound(l,camp,camp.barracks);
        if(barracks==null)return;
        deck.barracks=camp.barracks;
        deck.nextOffer=Math.max(deck.nextOffer,camp.nextOffer);
        deck.nextInfantry=Math.max(deck.nextInfantry,camp.nextInfantry);
        for(int i=0;i<4;i++)deck.zone[i]=camp.zone[i];
        deck.automatic=(deck.automatic&16)|(camp.automatic&15);
        barracks.bind(deck);
        book.posts.remove(camp.id);
        book.setDirty();
    }
    static void remove(ServerLevel l,BlockPos pos,UUID base){
        var b=SupplyBook.get(l);var p=b.posts.get(base);
        if(p==null||!p.contains(pos))return;
        if(pos.equals(p.airport)){p.airport=null;p.zone[4]=null;}
        if(pos.equals(p.barracks)){p.barracks=null;Arrays.fill(p.zone,0,4,null);p.automatic&=16;}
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
        if(p.sea()&&(!aboard(l,p,pos)||VsPhysics.loadedShipById(l,p.ship)==null))return null;
        Vec3 at=p.world(l,Vec3.atCenterOf(pos));
        if(at==null||player.position().distanceToSqr(at)>100)return null;
        var chunk=l.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        return chunk!=null&&chunk.getBlockEntities().get(pos) instanceof SupplyAnchor a&&p.id.equals(a.base)?p:null;
    }
    static SupplyPost scope(ServerPlayer player){
        var l=player.serverLevel();if(!live(l)||player.isSpectator())return null;
        SupplyPost chosen=null;double best=Double.MAX_VALUE;
        for(var p:SupplyBook.get(l).posts.values()){
            if(!p.owner.equals(player.getUUID()))continue;
            for(int slot=0;slot<=4;slot+=4){
                var core=ZonePlanner.center(p,slot);
                if(core==null||p.sea()&&!aboard(l,p,core))continue;
                var point=p.world(l,Vec3.atCenterOf(core));if(point==null)continue;
                int radius=p.field?RADIUS:AIRFIELD;
                double dx=player.getX()-point.x,dz=player.getZ()-point.z,d=dx*dx+dz*dz;
                if(d<=radius*radius&&d<best){chosen=p;best=d;}
                if(p.field)break;
            }
        }
        return chosen;
    }
    static String select(ServerPlayer player,BlockPos pos,int kind,BlockPos a,BlockPos b){
        var l=player.serverLevel();var p=scope(player);
        if(p==null||!p.anchor().equals(pos)||kind<0||kind>4||(ZonePlanner.mask(p)&1<<kind)==0||a==null||b==null)return "选区与核心不匹配";
        if(!"create:wrench".equals(Warehouse.key(player.getMainHandItem())))return "请手持机械动力扳手";
        if(l.isOutsideBuildHeight(a)||l.isOutsideBuildHeight(b)||!l.hasChunkAt(a)||!l.hasChunkAt(b))return "角点超出可用范围";
        var selected=SupplyZone.of(a,b);
        if(!selected.inside(ZonePlanner.center(p,kind),p.field?RADIUS:AIRFIELD)||!selected.fits(kind))return "区域尺寸不足或超出作用域";
        if(!ZonePlanner.sameSpace(l,p,selected))return "区域须在已加载的同一陆地或甲板上";
        var book=SupplyBook.get(l);
        if(book.locked())return "后勤账本已锁定";
        if(!ZonePlanner.clear(book,p,kind,selected))return "区域不可占用核心或其他功能区";
        if(kind==1&&p.field)p.containers.clear();
        p.zone[kind]=selected;p.automatic&=~(1<<kind);p.nextScan=0;book.setDirty();
        return "";
    }
    static void refresh(ServerLevel l,SupplyBook book,SupplyPost p){
        p.nextScan=l.getGameTime()+200+Math.floorMod(p.id.hashCode(),61);
        if(!p.field)return;
        boolean was=p.road;UUID previous=p.rear;
        p.road=false;p.rear=null;p.commissioned=true;
        var sources=new ArrayList<SupplyPost>();
        for(var other:book.posts.values())if(other.rearReady()&&other.online()&&!other.sea()&&other.barracks!=null&&other.owner.equals(p.owner))sources.add(other);
        sources.sort(Comparator.comparingDouble(q->q.barracks.distSqr(p.core)));
        for(var source:sources){
            if(p.rear==null)p.rear=source.id;
            if(LogisticRoads.route(l,source.barracks,p.core,true).length==0)continue;
            p.rear=source.id;p.road=true;p.commissioned=true;break;
        }
        if(was!=p.road||!Objects.equals(previous,p.rear))book.setDirty();
    }
    private PostSites(){}
}
