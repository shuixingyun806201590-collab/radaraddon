package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Save-local simulation. Only the nearest section per observer is physical. */
final class FrontBattle {
    private Long hottest;
    boolean hasHeavy(){
        for(var row:armor.values())if(row.hasHeavy())return true;
        return false;
    }

    private void allocateHeavy(ServerLevel level,long now) {
        FrontSector best=null;
        int max=-1;
        var all=new java.util.LinkedHashSet<FrontSector>(active.keySet());
        all.addAll(standby.remoteSectors());
        for(var area:all){
            if(area.edge().drill())continue;
            var pair=active.get(area);
            if(pair!=null && (pair[0].troops.count()==0 || pair[1].troops.count()==0))continue;
            int heat=line(area.edge(),now).intensity();
            if(heat>max || (heat==max && (java.util.Objects.equals(hottest,area.key())
                    || (!java.util.Objects.equals(hottest,best.key()) && area.key()<best.key())))){
                best=area;max=heat;
            }
        }
        hottest=best==null?null:best.key();
        boolean occupied=false;
        for(var e:armor.entrySet()){
            var row=e.getValue();
            if(!java.util.Objects.equals(e.getKey(),hottest))row.heavyAllowed(level,false);
            occupied |= row.hasHeavy();
        }
        if(best!=null && !occupied){
            var row=armor.computeIfAbsent(best.key(),ignored->new FrontTanks());
            row.quota(max);
            row.heavyAllowed(level,true);
        }
    }

    private static final int MAX_SECTIONS=2;
    final FrontReserve standby=new FrontReserve();
    private final Map<Long,FrontPressure> lines=new HashMap<>();
    private final Map<Long,FrontRoster> reserves=new HashMap<>();
    private final Map<FrontSector,FrontParty[]> active=new LinkedHashMap<>();
    private final Map<UUID,Long> notice=new HashMap<>();
    private final Map<Long,FrontTanks> armor=new LinkedHashMap<>();
    private int turn,armorTurn;
    private long workAt;
    private long scanAt;
    // Keep the same section through small movements across a seam.
    private final Map<UUID,FrontSector> watching=new LinkedHashMap<>();
    private final Set<FrontSector> wanted=new LinkedHashSet<>();
    private FrontPressure line(FrontEdge e,long now){
        var p=lines.computeIfAbsent(e.seed(),FrontPressure::new);
        p.update(now);return p;
    }
    void save(CompoundTag tag,long now){
        ListTag history=new ListTag(),posts=new ListTag();
        lines.forEach((key,p)->{
            p.update(now);
            if(p.kills()==0)return;
            CompoundTag t=new CompoundTag();t.putLong("line",key);t.putLongArray("kills",p.history());history.add(t);
        });
        for(var pair:active.values())for(var p:pair)p.troops.remember();
        reserves.forEach((key,r)->{
            if(r.smokeSpent==0 && !r.depleted() && r.chargeAfter<=now && !r.watch.changed())return;
            CompoundTag t=new CompoundTag();t.putLong("section",key);t.putLong("loss",r.missing);t.putLong("loss92",r.missingHigh);
            t.putLong("next",r.due);t.putLong("rush",r.chargeAfter);
            t.putInt("smokeSpent",r.smokeSpent);
            t.putLong("searched92",r.searched);
            t.putBoolean("secured92",r.secured);
            t.putLongArray("watch",r.watch.save(now));posts.add(t);
        });
        ListTag vehicles=new ListTag();
        armor.forEach((key,row)->vehicles.add(row.save(key)));
        tag.put("armor",vehicles);
        tag.put("pressure",history);tag.put("rosters",posts);
    }
    void load(CompoundTag tag,long now){
        for(Tag raw:tag.getList("armor",Tag.TAG_COMPOUND)){
            var t=(CompoundTag)raw;
            armor.put(t.getLong("section"),FrontTanks.load(t,now));
        }
        for(Tag raw:tag.getList("pressure",Tag.TAG_COMPOUND)){
            var t=(CompoundTag)raw;long key=t.getLong("line");
            var p=new FrontPressure(key);p.restore(now,t.getLongArray("kills"));lines.put(key,p);
        }
        for(Tag raw:tag.getList("rosters",Tag.TAG_COMPOUND)){
            var t=(CompoundTag)raw;FrontRoster r=new FrontRoster();
            r.restoreLoss(t.getLong("loss"),t.getLong("loss92"));
            r.due=Math.min(now+2*FrontRoster.WAVE,t.getLong("next"));
            r.chargeAfter=Math.min(now+FrontRoster.CHARGE_REST,t.getLong("rush"));
            r.smokeSpent=t.getInt("smokeSpent");
            r.searched=t.getLong("searched92");
            r.secured=t.getBoolean("secured92");
            r.watch.load(t.getLongArray("watch"),now);
            reserves.put(t.getLong("section"),r);
        }
    }
    boolean contested(FrontEdge e){
        int strip=Math.floorDiv(e.lo(),32);
        var a=reserves.get(e.key(strip,e.home(),71));
        var b=reserves.get(e.key(strip,-e.home(),71));
        return a!=null && b!=null && !a.secured && !b.secured && a.manned() && b.manned();
    }
    /** The construction window already has these columns. Seed each real plank
     * only once so a newly completed remote line can fight without a spectator.
     * The journal can seal a rejected strip, so inspect the actual ground. */
    void posts(ServerLevel l,FrontStrip task,long now){
        if(task.band!=0 || task.edge.drill())return;
        var e=task.edge;
        var area=FrontSector.at(e,task.index*32);
        if(area==null || active.containsKey(area))return;
        int count=area.strength(line(e,now).strength());
        long key=e.key(Math.floorDiv(area.from(),32),task.side,71);
        var roster=reserves.computeIfAbsent(key,id->new FrontRoster());
        var boards=new ArrayList<net.minecraft.core.BlockPos>();
        for(int k=task.index*32;k<task.index*32+32;k++){
            int m=area.line(k,task.side),x=e.x(k,m),z=e.z(k,m);
            var c=CampaignVillages.chunk(l,x,z);
            if(c==null)continue;
            int y=CampaignVillages.surface(l,x,z);
            if(y<=l.getMinBuildHeight() || y+1>=l.getMaxBuildHeight())continue;
            var p=new net.minecraft.core.BlockPos(x,y,z);
            var floor=c.getBlockState(p.below());
            if(!floor.is(net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS) &&
                    !floor.is(net.minecraft.world.level.block.Blocks.DARK_OAK_PLANKS))continue;
            if(FrontSurvey.grass(c.getBlockState(p)) && FrontSurvey.grass(c.getBlockState(p.above())))boards.add(p);
        }
        for(int i=0;i<count && !boards.isEmpty();i++){
            int k=area.post(i,count);
            if(Math.floorDiv(k,32)!=task.index || roster.watch.known(i) || roster.replacement(i))continue;
            int nearest=0;
            for(int j=1;j<boards.size();j++){
                var a=boards.get(j);var b=boards.get(nearest);
                if(Math.abs(e.major(a.getX(),a.getZ())-k)<Math.abs(e.major(b.getX(),b.getZ())-k))nearest=j;
            }
            var p=boards.remove(nearest);
            roster.watch.position(i,p.getX(),p.getY(),p.getZ());
        }
    }
    void reconcile(List<FrontEdge> edges){
        var kept=new HashSet<Long>();
        for(var edge:edges){
            var area=FrontSector.at(edge,edge.lo());
            if(area!=null)kept.add(area.key());
        }
        armor.forEach((key,row)->{if(!kept.contains(key))row.retire();});
        scanAt=0;
    }
    void forget(int town){
        standby.forget(town);
        active.entrySet().removeIf(entry->{
            var e=entry.getKey().edge();
            if(e.held()!=town && e.other()!=town)return false;
            var row=armor.get(entry.getKey().key());
            if(row!=null)row.retire();
            for(var side:entry.getValue())side.troops.close();
            return true;
        });
        scanAt=0;
    }
    private static FrontSector nearest(ServerLevel l,Vec3 p,CampaignFronts fronts,List<FrontEdge> edges){
        int x=(int)Math.floor(p.x),z=(int)Math.floor(p.z);
        double best=112*112;
        FrontSector result=null;
        for(FrontEdge e:edges){
            int stage=fronts.stage(e.held());
            if(stage<1)continue;
            int along=e.major(x,z),across=e.minor(x,z);
            if(along<e.lo()-320 || along>e.hi()+320)continue;
            int k=FrontApproach.observedPost(e,along,across);
            var sector=FrontSector.at(e,k);
            if(sector==null)continue;
            k=sector.clamp(k);
            var bounds=FrontSector.window(e);
            if(bounds.clamp(k)!=k && !fronts.existing(e,Math.floorDiv(k,32)))continue;
            int side=e.minor(x,z)<e.at(k)?-1:1;
            for(int lane=0;lane<Math.min(stage,3);lane++){
                int m=FrontPlan.center(e,k,side,lane);
                int u=e.x(k,m),v=e.z(k,m);
                // Keep a section observed along its reinforcement corridor as well as at the ditch.
                // Still require actual completed construction for observers outside the usual radius.
                if(lane==0 && (across-m)*side>0 && fronts.existing(e,Math.floorDiv(k,32))){
                    double dk=FrontApproach.rearMajor(e,k,side)-k;
                    double dm=FrontApproach.rearMinor(sector,k,side)-m;
                    double progress=((along-k)*dk+(across-m)*dm)/(dk*dk+dm*dm);
                    if(progress>=0 && progress<=1.1){
                        int a=k+(int)Math.round(dk*Math.min(1,progress));
                        int b=m+(int)Math.round(dm*Math.min(1,progress));
                        u=e.x(a,b);v=e.z(a,b);
                    }
                }
                double dist=(p.x-u)*(p.x-u)+(p.z-v)*(p.z-v);
                if(dist>=best)continue;
                int y=CampaignVillages.surface(l,u,v);
                if(y==Integer.MIN_VALUE || Math.abs(y-p.y)>64)continue;
                if(dist<best){best=dist;result=sector;}
            }
        }
        return result;
    }
    private FrontParty create(FrontSector sector,int side,long time,Map<Long,Long> done){
        boolean home=side==sector.edge().home();
        long key=sector.edge().key(Math.floorDiv(sector.from(),32),side,71);
        var troops=new FrontPlatoon(home,key,line(sector.edge(),time),reserves.computeIfAbsent(key,k->new FrontRoster()));
        return new FrontParty(sector,side,troops,done);
    }
    void tick(ServerLevel l,CampaignSavedData d,CampaignCityData cd,CampaignFronts fronts,List<FrontEdge> edges,
              Map<Long,Long> done,long time){
        if(time>=scanAt){
            scanAt=time+20;
            for (var e : edges) if (!e.drill()) {
                int morale = fronts.logistics.morale(e);
                // Do not allocate pressure ledgers for unvisited fronts in a pre-logistics world.
                var pressure = morale == 0 ? lines.get(e.seed()) : line(e,time);
                if (pressure != null) pressure.morale(morale);
            }
            wanted.clear();
            notice.values().removeIf(next->time>=next);
            var previous=new HashMap<>(watching);
            watching.clear();
            for(var player:SoldierPlayers.of(l)){
                if(player.isSpectator() || !player.isAlive())continue;
                var pos=SoldierPlayers.at(l,player);
                if(pos==null)continue;
                var sector=nearest(l,pos,fronts,edges);
                var old=previous.get(player.getUUID());
                if(sector!=null && old!=null && old.edge().equals(sector.edge())){
                    var edge=old.edge();
                    int x=(int)Math.floor(pos.x),z=(int)Math.floor(pos.z);
                    int k=FrontApproach.observedPost(edge,edge.major(x,z),edge.minor(x,z));
                    if(Math.abs(k-old.clamp(k))<16)sector=old;
                }
                if(sector==null || wanted.size()>=MAX_SECTIONS && !wanted.contains(sector))continue;
                watching.put(player.getUUID(),sector);
                wanted.add(sector);
                if(notice.putIfAbsent(player.getUUID(),time+240)==null){
                    var edge=sector.edge();var p=line(edge,time);
                    player.displayClientMessage(Component.literal("§6前线 "+p.intensity()+"% §f小时消耗 §b我 "
                        +Math.round(p.rate(true))+" §c敌 "+Math.round(p.rate(false))+" §f· 攻城补员 §b"
                        +fronts.interval(edge.other(),true,6000)/20+"s §c"
                        +(CampaignNuke.phase(l,edge.other())==1 ? "暂停" :
                            CampaignSiegeData.frontInterval(l,edge.other(),false,CampaignFronts.enemyBase(l,edge.other()))/20+"s")
                        +" §f· 近1h击杀 "+p.kills()),true);
                }
            }
            active.entrySet().removeIf(entry->{
                if(wanted.contains(entry.getKey()))return false;
                for(var party:entry.getValue())party.close(l);
                return true;
            });
            for(var sector:wanted)active.computeIfAbsent(sector,key->{
                int home=key.edge().home();
                return new FrontParty[]{create(key,home,time,done),create(key,-home,time,done)};
            });
            standby.advance(fronts,edges,active,reserves,lines,time);
            allocateHeavy(l,time);
            standby.armor(armor);
            standby.reinforce(l,time,(sector)->line(sector.edge(),time).intensity());
        }
        if(time%10==0){
            for(var row:armor.values())row.observe(null,null);
            var observed=new HashSet<Long>();
            for(var entry:watching.entrySet()){
                var section=entry.getValue();
                var pair=active.get(section);
                if(pair==null || !(l.getPlayerByUUID(entry.getKey()) instanceof net.minecraft.server.level.ServerPlayer player)
                        || !player.isAlive() || player.isSpectator())continue;
                if(!observed.add(section.key()))continue;
                var row=armor.get(section.key());
                if(row==null){
                    var pressure=line(section.edge(),time);
                    if(pair[0].troops.count()+pair[1].troops.count()<8)continue;
                    row=new FrontTanks();
                    armor.put(section.key(),row);
                }
                row.quota(line(section.edge(),time).intensity());
                row.observe(player,pair);
            }
            armor.values().removeIf(row->!row.maintain(l,time));
        }
        if(active.isEmpty())return;
        if(time%100==0){
            int best=-1;
            FrontSector hot=null;
            for(var pair:active.values()){
                var area=pair[0].area;
                if(area.edge().drill() || !wanted.contains(area) || pair[0].troops.count()==0 || pair[1].troops.count()==0)continue;
                int heat=line(area.edge(),time).intensity();
                if(heat>best){best=heat;hot=area;}
            }
            if(hot!=null){
                int k=(hot.from()+hot.to())/2,m=hot.line(k,hot.edge().home());
                int x=hot.edge().x(k,m),z=hot.edge().z(k,m);
                var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
                if(chunk!=null){
                    int y=chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15);
                    d.air.frontWave(l,d,cd,d.zoneCount()==1?0:CampaignCityData.zoneOf(hot.edge().held()),new Vec3(x+.5,y+1,z+.5));
                }
            }
        }
        if(!armor.isEmpty() && time%2!=0 && time>=workAt && CampaignBudget.remaining()>=1_000_000L){
            workAt=time+4;
            var rows=new ArrayList<>(active.keySet());
            for(int n=0;n<rows.size();n++){
                var row=armor.get(rows.get(Math.floorMod(armorTurn++,rows.size())).key());
                if(row!=null && CampaignBudget.take() && row.work(l,d,cd,time))break;
            }
        }
        for(var pair:active.values()){
            if(time%10==0 || pair[0].limit==0){
                var p=line(pair[0].area.edge(),time);
                pair[0].troops.roster.morale(p.morale());
                for(var party:pair)party.update(l,time,p.strength());
                coordinate(l,armor.get(pair[0].area.key()),pair);
                pair[0].attack(l,pair[1],time);pair[1].attack(l,pair[0],time);
            }
        }
        if(time%2!=0 || CampaignBudget.remaining()<500_000L || !CampaignBudget.take())return;
        int index=Math.floorMod(turn++,active.size()*2);
        for(var pair:active.values()){
            if(index<2){pair[index].work(l,d,cd,time);break;}
            index-=2;
        }
    }
    // One snapshot for both parties. Only physically identified vehicles can
    // signal readiness. No new chunk request, path lookup or remote parked hull.
    private void coordinate(ServerLevel l,FrontTanks row,FrontParty[] pair){
        var area=pair[0].area;
        var edge=area.edge();
        for(var party:pair)party.rally.begin();
        for(int slot=0;slot<FrontArmor.CAP;slot++){
            var v=row==null?null:row.member(slot);
            int owner=-1,k=0,rear=0;
            if(v!=null && v.present(l)){
                var ship=VsPhysics.loadedShipById(l,v.id);
                if(ship!=null){
                    var pos=VsPhysics.worldPos(ship);
                    if(CampaignIntel.inWorld(pos)){
                        int x=(int)Math.floor(pos.x),z=(int)Math.floor(pos.z);
                        int side=v.home?edge.home():-edge.home();
                        k=edge.major(x,z);
                        int m=edge.minor(x,z);
                        rear=(m-area.line(area.clamp(k),side))*side;
                        // The 250 m rear point can be 177 columns off on diagonal fronts.
                        // Project the approach back to its post until the hull arrives.
                        if(rear>28)k=FrontApproach.observedPost(edge,k,m);
                        if(Math.abs(k-area.clamp(k))<=72 && rear>=-256 && rear<=480)owner=v.home?0:1;
                    }
                }
            }
            for(int s=0;s<2;s++)pair[s].rally.vehicle(slot,owner==s?v.id:0,k,rear,
                    owner==s && "n1000".equals(v.model),owner==s && v.service.busy());
        }
        for(var party:pair)party.rally.finish();
    }
    String formationStatus(int x,int z){
        FrontParty found=null;
        long best=Long.MAX_VALUE;
        for(var pair:active.values()){
            var area=pair[0].area;
            var edge=area.edge();
            int k=edge.major(x,z);
            int u=area.clamp(k);
            long dx=(long)k-u,dz=(long)edge.minor(x,z)-area.line(u,edge.home());
            if(Math.abs(dx)>32 || Math.abs(dz)>320)continue;
            long cost=dx*dx+dz*dz;
            if(cost<best){best=cost;found=pair[0];}
        }
        return found==null?"":found.formationStatus();
    }
    void appendFormations(ListTag rows,int limit){
        for(var pair:active.values()){
            if(rows.size()>=Math.min(16,limit))return;
            var party=pair[0];
            if(party.troops.count()==0 && !party.rally.visible())continue;
            var edge=party.area.edge();
            int k=party.rally.center(),m=party.area.line(k,edge.home());
            CompoundTag row=new CompoundTag();
            row.putInt("x",edge.x(k,m));row.putInt("z",edge.z(k,m));
            row.putString("state",party.formationStatus());
            rows.add(row);
        }
    }
    /** Multiple routes to one target share its reinforcement clock, weighted by border length. */
    long interval(CampaignFronts fronts,List<FrontEdge> edges,long time,int town,boolean ally,long ordinary){
        double total=0,weights=0;
        for(var e:edges)if(e.other()==town && fronts.stage(e.held())>0){
            double weight=Math.hypot(e.bx()-e.ax(),e.bz()-e.az());
            total+=weight*line(e,time).multiplier(ally);weights+=weight;
        }
        return weights==0?ordinary:Math.max(1,Math.round(ordinary*total/weights));
    }
    boolean retire(ServerLevel l,long time){
        standby.clear();
        boolean changed=!active.isEmpty();
        for(var pair:active.values())for(var party:pair)party.close(l);
        active.clear();watching.clear();wanted.clear();scanAt=0;
        if(armor.isEmpty())return changed;
        for(var row:armor.values())row.retire();
        armor.values().removeIf(row->!row.maintain(l,time));
        return true;
    }
    String status(ServerLevel l,FrontEdge e,long time){
        var p=line(e,time);
        int ours=0,theirs=0,armorHome=0,armorAway=0;
        for(var entry:active.entrySet())if(entry.getKey().edge().equals(e)){
            var row=armor.get(entry.getKey().key());
            if(row!=null){
                armorHome+=row.count(l,true);
                armorAway+=row.count(l,false);
            }
            ours+=entry.getValue()[0].troops.count();theirs+=entry.getValue()[1].troops.count();
        }
        return " · 烈度 "+p.intensity()+"% · 每段每侧 "+p.strength()+" 人 · 在场我/敌 "+ours+"/"+theirs
            +"\n每小时消耗 我 "+Math.round(p.rate(true))+" / 敌 "+Math.round(p.rate(false))
            +" · 近一小时玩家击杀 "+p.kills()+" · 装甲支援触发率 "+Math.round(p.tankChance()*100)+"% · 在场我/敌 "+armorHome+"/"+armorAway+" · 战损后 5 分钟补车";
    }
}
