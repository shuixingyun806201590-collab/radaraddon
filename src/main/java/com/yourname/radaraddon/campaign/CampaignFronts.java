package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

/**
 * Per-save front ledger. Counts only active campaign ticks with city contest enabled.
 * A winning town owns the clock. Redrawing the district never creates a new capture.
 * Completed geometry is historical terrain. No regeneration and no cleanup on victory.
 */
final class CampaignFronts {
    private final long[] since=new long[CampaignCityData.SLOTS];
    private long time;
    private final FrontGround selected=new FrontGround();
    private final FrontEscort construction=new FrontEscort();
    private int stageCursor;
    boolean hasHistory(){return !done.isEmpty() || !pending.isEmpty();}
    static boolean contested(ServerLevel l,int x,int z){
        return CampaignSiegeData.get(l).fronts.contested(x,z);
    }
    boolean contested(int x,int z){
        for(var e:edges){
            int k=e.major(x,z);
            if(k<e.lo()-10 || k>e.hi()+10 || !battle.contested(e))continue;
            int m=e.minor(x,z);
            if(m>=FrontPlan.center(e,k,-1,0)-8 && m<=FrontPlan.center(e,k,1,0)+8)return true;
        }
        return false;
    }
    static List<net.minecraft.world.phys.Vec3> contestedAreas(ServerLevel l){
        var f=CampaignSiegeData.get(l).fronts;
        var result=new ArrayList<net.minecraft.world.phys.Vec3>();
        for(var e:f.edges)if(f.battle.contested(e)){
            int k=(e.lo()+e.hi())>>1;
            result.add(new net.minecraft.world.phys.Vec3(e.x(k,e.at(k)),Math.hypot(e.bx()-e.ax(),e.bz()-e.az())*.5+160,e.z(k,e.at(k))));
        }
        return result;
    }
    long clock(){return time;}
    int physicalArmor(){return battle.physicalArmor();}
    int physicalArmor(ServerLevel l){return battle.physicalArmor()+CampaignLift.frontBodies(l);}
    int physicalInfantry(){return battle.physicalInfantry();}
    /** Never generate a chunk to answer a director query. NaN means the height is unknown. */
    Vec3 nearestFront(ServerLevel l,Vec3 pos,double radius){
        var near=FrontBattle.nearest(pos,this,edges,radius);
        if(near==null)return null;
        int y=CampaignVillages.surface(l,near.x,near.z);
        double elevation=y>l.getMinBuildHeight()?y:battle.elevation(near.area,near.x,near.z);
        return new Vec3(near.x+.5,elevation,near.z+.5);
    }
    int nearestFrontZone(Vec3 pos,double radius){
        var near=FrontBattle.nearest(pos,this,edges,radius);
        return near==null?-1:CampaignCityData.zoneOf(near.area.edge().held());
    }
    Vec3 nearestTrench(ServerLevel l,Vec3 pos,double radius){
        if(!CampaignIntel.inWorld(pos))return null;
        Vec3 best=null;
        double limit=radius*radius;
        for(var e:edges){
            var hit=FrontLayer.project(e,pos.x,pos.z,this,radius);
            if(hit==null)continue;
            int k=e.major(hit.x,hit.z),m=hit.area.line(k,e.home());
            int x=e.x(k,m),z=e.z(k,m);
            double dx=x+.5-pos.x,dz=z+.5-pos.z,dist=dx*dx+dz*dz;
            if(dist>limit || !battle.hasPost(hit.area,e.home(),done,k))continue;
            int y=CampaignVillages.surface(l,x,z);
            double elevation=y>l.getMinBuildHeight()?y:battle.elevation(hit.area,x,z);
            if(!Double.isFinite(elevation))continue;
            best=new Vec3(x+.5,elevation,z+.5);
            limit=dist;
        }
        return best;
    }
    static void inactive(ServerLevel l){
        if(l.getGameTime()%20!=0)return;
        var sd=CampaignSiegeData.get(l);
        if(sd.fronts.battle.retire(l,sd.fronts.time))sd.setDirty();
    }
    final FrontBattle battle=new FrontBattle();
    final LogisticFront logistics=new LogisticFront();
    static long musterBase(int town){
        var city=CampaignCitySiege.battle(town);
        if(city!=null)return city.clock<120?50:180;
        return com.yourname.radaraddon.campaign.soldier.SiegeStrength.INTERVAL;
    }
    static long enemyBase(ServerLevel level,int town){
        return CampaignCitySiege.battle(town)==null && CampaignCitySiege.defense(level,town)!=null?900:musterBase(town);
    }
    long interval(int town,boolean ally,long ordinary){
        return battle.interval(this,edges,time,town,ally,ordinary);
    }
    final FrontSites sites=new FrontSites();
    private final Map<Long,Long> done=new HashMap<>();
    private final Map<Long,FrontJournal> pending=new HashMap<>();
    private final ArrayDeque<FrontStrip> queue=new ArrayDeque<>();
    private final List<FrontEdge> edges=new ArrayList<>();
    private final List<FrontEdge> buildLines=new ArrayList<>();
    private final Map<Integer,CityFrontZone> cityZones=new LinkedHashMap<>();
    private long signature, nextScan;
    private boolean stale=true;
    private int startPlayer;
    private FrontSurvey survey;

    // Existing 74 worlds use one geometry throughout. Older worlds can adopt
    // compact geometry border by border without ever moving a finished ditch.
    private boolean closeLines=true;
    private final Set<Long> compact=new HashSet<>();
    private boolean recoverBorders;
    CampaignFronts() { Arrays.fill(since,-1); }
    void capture(int slot) { since[slot]=time; stale=true; }
    void forget(int slot) {
        battle.forget(slot);
        since[slot]=-1; stale=true;
        if(Arrays.stream(since).allMatch(v->v<0)){queue.clear();edges.clear();survey=null;}
    }
    int stage(int slot) {return FrontAge.stage(time,since[slot]);}

    void save(CompoundTag root) {
        // A pool can exist before the first successful siege and survive losing the last city.
        logistics.save(root);
        if(time==0 && cityZones.isEmpty() && done.isEmpty() && pending.isEmpty() && Arrays.stream(since).allMatch(v->v<0))return;
        CompoundTag tag=new CompoundTag();
        tag.putLong("active",time);
        tag.putBoolean("compact74",closeLines);
        tag.putBoolean("recoverBorders",recoverBorders);
        if(!closeLines)tag.putLongArray("compactLines",compact.stream().mapToLong(Long::longValue).toArray());
        tag.putLongArray("since",since.clone());
        long[] masks=new long[done.size()*2];
        int i=0;
        for(var e:done.entrySet()){masks[i++]=e.getKey();masks[i++]=e.getValue();}
        tag.putLongArray("strips",masks);
        ListTag jobs=new ListTag();
        for(FrontJournal entry:pending.values()) jobs.add(entry.save());
        tag.put("pending",jobs);
        selected.save(tag);
        ListTag zones=new ListTag();
        for(var zone:cityZones.values())zones.add(zone.save());
        tag.put("cityZones",zones);
        sites.save(tag);
        battle.save(tag,time);
        root.put("fronts",tag);
    }
    void load(CompoundTag root) {
        logistics.load(root);
        CompoundTag tag=root.getCompound("fronts");
        closeLines=tag.getBoolean("compact74") || (!tag.contains("pending") && !tag.contains("strips"));
        time=Math.max(0,tag.getLong("active"));
        for(long key:tag.getLongArray("compactLines"))compact.add(key);
        long[] a=tag.getLongArray("since");
        for(int i=0;i<Math.min(a.length,since.length);i++)since[i]=a[i]>=0&&a[i]<=time?a[i]:-1;
        long[] masks=tag.getLongArray("strips");
        for(int i=1;i<masks.length;i+=2)done.put(masks[i-1],masks[i]);
        recoverBorders=tag.contains("recoverBorders")?tag.getBoolean("recoverBorders")
                : !done.isEmpty() || !tag.getList("pending",Tag.TAG_COMPOUND).isEmpty();
        selected.load(tag);
        for(var raw:tag.getList("cityZones",Tag.TAG_COMPOUND)){
            var zone=CityFrontZone.load((CompoundTag)raw);
            if(zone!=null)cityZones.put(zone.town()*4+zone.direction(),zone);
        }
        sites.load(tag,done);
        battle.load(tag,time);
        for(Tag raw:tag.getList("pending",Tag.TAG_COMPOUND)){
            FrontJournal j=FrontJournal.load((CompoundTag)raw);
            if(j!=null)pending.put(j.id,j);
        }
    }

    // CampaignRuntime has already excluded fake worlds, paused campaigns and empty servers.
    static void advance(ServerLevel l,CampaignSavedData d) {
        CampaignSiegeData sd=CampaignSiegeData.get(l);
        CampaignFronts f=sd.fronts;
        long now=l.getGameTime();
        CampaignCityData cd=CampaignCityData.get(l);
        if(f.stale || now%20==0) f.refresh(l,cd,d,sd);
        if(sd.taken.isEmpty())inactive(l);
        else {
            f.time++;
            sd.setDirty();
            f.sites.tick(l,d,cd,sd,f.edges,f.time);
            f.battle.tick(l,d,cd,f,f.edges,f.done,f.time);
        }
        if(f.buildLines.isEmpty() || !CampaignBudget.room())return;
        if(f.queue.isEmpty() && now>=f.nextScan) f.scan(l);
        if(f.queue.isEmpty() || !CampaignBudget.take())return;
        // Several pieces may finish within a single slice. Never spend catch-up
        // time after a late tick, or spin on the same pending chunk.
        sd.setDirty();
        boolean late=l.getServer().getAverageTickTime()>45f;
        long limit=System.nanoTime()+Math.min(CampaignBudget.remaining(),late?650_000L:2_400_000L);
        if(!CampaignRoadQuery.planningReady(l)) {
            var roads=CampaignRoadData.get(l);
            for(int i=0;i<roads.graphs.length;i++){
                var g=roads.graphs[i];
                if(g!=null && !g.blockMaskReady(CampaignRoads.PARAMS)){
                    g.warmBlockMask(CampaignRoads.PARAMS,CampaignRoads.builder(i)::cachedLine,128);
                    return;
                }
            }
            return;
        }
        for(int i=0;i<(late?1:12) && !f.queue.isEmpty() && System.nanoTime()<limit;i++){
            var first=f.queue.peek();
            long before=f.done.getOrDefault(first.id,0L);
            f.step(l,d,cd,sd,limit);
            if(f.queue.peek()==first && before==f.done.getOrDefault(first.id,0L)
                    && !f.pending.containsKey(first.id)) break;
        }
    }

    void refresh(ServerLevel l,CampaignCityData cd,CampaignSavedData d,CampaignSiegeData sd) {
        long hash=17;
        for(int i=0;i<since.length;i++){
            if(sd.taken.contains(i)){
                if(since[i]<0){capture(i);sd.setDirty();} // Pre-upgrade saves have no reliable capture date.
            } else if(since[i]>=0) forget(i);
            if(cd.vertex(i))hash=FrontEdge.mix(hash+i+site(cd,i)+(CampaignCityBuild.operational(cd,i)?1:0)+(sd.taken.contains(i)?256:0));
        }
        for(var zone:d.regions)hash=hash*31+Arrays.hashCode(zone.x)*59L+Arrays.hashCode(zone.z);
        for(var z:cityZones.values())hash=31*hash+z.control(sd);
        if(!stale && hash==signature)return;
        signature=hash; stale=false;sites.invalidate();
        queue.clear();survey=null;edges.clear();buildLines.clear();nextScan=0;
        // Only recover older orders here. Newly registered cities have their own permanent lines.
        if(recoverBorders)for(var region:d.regions){
            int[] poly=new int[2*region.x.length];
            for(int i=0;i<region.x.length;i++){
                poly[2*i]=(int)Math.round(region.x[i]);poly[2*i+1]=(int)Math.round(region.z[i]);
            }
            List<int[]> points=new ArrayList<>();
            for(int i=region.id;i<since.length;i+=CampaignCityData.ZONES)
                if(cd.vertex(i))points.add(new int[]{cd.x[i],cd.z[i],i});
            Map<Integer,int[]> districts=new LinkedHashMap<>();
            for(int[] p:points)if(CampaignCityBuild.operational(cd,p[2]))
                districts.put(p[2],OperationGeometry.district(poly,p[0],p[1],points));
            for(int a:districts.keySet()) if(sd.taken.contains(a))
                for(int b:districts.keySet()) if(!sd.taken.contains(b)){
                    long key=FrontEdge.mix(site(cd,a)^Long.rotateLeft(site(cd,b),23));
                    var shared=FrontEdge.between(a,b,districts.get(a),districts.get(b),cd.x[a],cd.z[a],key);
                    if(shared.isEmpty() || !started(shared))continue;
                    for(var edge:shared)edges.add(closeLines || compact.contains(key)?edge.compactLine():edge);
                }
        }
        if(!edges.isEmpty())selected.choose(l,this,edges,d,cd);
        buildLines.addAll(edges);
        cityZones.values().removeIf(z->!cd.vertex(z.town()) || z.site()!=site(cd,z.town()));
        var terrain=l==null?null:com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot.capture(l.getServer(),l.getSeed());
        for(int town=0;town<since.length;town++)if(cd.vertex(town)){
            boolean ready=CampaignCityBuild.operational(cd,town);
            for(int dir=0;dir<4;dir++){
                int id=4*town+dir;
                var z=cityZones.get(id);
                if(z==null)z=CityFrontZone.plan(cd,d,town,dir,site(cd,town),terrain==null?null:terrain.guide());
                if(z==null)continue;
                if(!ready){
                    cityZones.put(id,new CityFrontZone(town,dir,z.site(),z.from(),z.cross(),z.stage(),-1,false));
                    continue;
                }
                z=z.update(cd,sd);
                var e=z.edge();
                if(z.active()){
                    edges.add(e);
                    z=new CityFrontZone(town,dir,z.site(),z.from(),z.cross(),Math.max(z.stage(),stage(e.held())),z.opponent(),z.held());
                }
                cityZones.put(id,z);
                buildLines.add(e);
            }
        }
        sd.setDirty();
        battle.reconcile(edges);
        // An unfinished strip from an obsolete map may never continue as an old order.
        pending.values().removeIf(j->buildLines.stream().noneMatch(j::belongs));
    }

    private boolean started(List<FrontEdge> shared){
        if(done.isEmpty() && pending.isEmpty())return false;
        for(var edge:shared){
            int high=Math.floorDiv(edge.hi()-1,32);
            for(int i=Math.floorDiv(edge.lo(),32);i<=high;i++)if(existing(edge,i))return true;
        }
        return false;
    }

    private static long site(CampaignCityData cd,int i) {
        return FrontEdge.mix(OperationAtlas.site(cd,i))^FrontEdge.mix(i+131L);
    }

    // Outside the new corridor finish incomplete bands only where this save already
    // started construction. Do not extend an old order to the entire district border.
    boolean existing(FrontEdge edge,int index){
        for(int side=-1;side<=1;side+=2)for(int band=0;band<FrontPlan.BANDS;band++){
            long id=edge.key(index,side,band);
            if(done.containsKey(id) || pending.containsKey(id))return true;
        }
        return false;
    }

    private void scan(ServerLevel l) {
        nextScan=l.getGameTime()+20;
        int n=l.players().size();
        if(n==0)return;
        Set<Long> scheduled=new HashSet<>();
        // The initial build starts even when the capturing player stays in town.
        // Request only a moving work window. Never synchronously read missing terrain.
        int first=Math.floorMod(stageCursor++,buildLines.size());
        for(int e=0;e<buildLines.size() && queue.size()<8;e++){
            var edge=buildLines.get((e+first)%buildLines.size());
            int phase=edge.city()>=0 && edge.held()==edge.other()?1:stage(edge.held());
            if(phase==0)continue;
            for(int i=edge.lo()/32;i<edge.hi()/32 && queue.size()<8;i++)for(int side=-1;side<=1;side+=2){
                long id=edge.key(i,side,0);
                if((done.getOrDefault(id,0L)&FrontStrip.seal(0,phase))!=0)continue;
                if(scheduled.add(id))queue.addLast(new FrontStrip(edge,i,side,phase,0));
            }
        }
        for(int i=0;i<n && queue.size()<128;i++) {
            var p=l.players().get((startPlayer+i)%n);
            if(p.isSpectator() || !p.isAlive() || p instanceof FakePlayer)continue;
            var pos=CampaignIntel.playerPos(p);
            int x=(int)Math.floor(pos.x),z=(int)Math.floor(pos.z);
            for(FrontEdge edge:edges) {
                int phase=stage(edge.held());
                if(phase==0)continue;
                int k=edge.major(x,z);
                if(k<edge.lo()-192 || k>edge.hi()+192)continue;
                var bounds=FrontSector.window(edge);
                if(bounds==null)continue;
                int mid=Math.floorDiv(k,32);
                for(int j=0;j<=12;j++){
                    int index=mid+(j%2==0?j/2:-(j+1)/2);
                    int origin=index*32;
                    if(origin<edge.lo() || origin+32>edge.hi())continue;
                    if(bounds.clamp(origin)!=origin && !existing(edge,index))continue;
                    int cross=edge.minor(x,z), delta=cross-edge.at(origin+16);
                    if(Math.abs(delta)>464)continue;
                    int nearer=delta<0?-1:1;
                    for(int pass=0;pass<2;pass++){
                        int side=pass==0?nearer:-nearer;
                        for(int band=0;band<FrontPlan.BANDS;band++){
                            if(!FrontPlan.enabled(band,phase))continue;
                            int focus=FrontPlan.focus(edge,origin+16,side,band);
                            if(Math.abs(focus-cross)>192)continue;
                            long id=edge.key(index,side,band);
                            if((done.getOrDefault(id,0L)&FrontStrip.seal(band,phase))!=0 || !scheduled.add(id))continue;
                            if(queue.size()>=128){startPlayer=(startPlayer+i+1)%n;return;}
                            queue.addLast(new FrontStrip(edge,index,side,phase,band));
                        }
                    }
                }
            }
        }
        startPlayer=(startPlayer+1)%n;
    }

    private void step(ServerLevel l,CampaignSavedData d,CampaignCityData cd,CampaignSiegeData sd,long until) {
        FrontStrip task=queue.peek();
        FrontEdge e=task.edge;
        boolean dormant=e.city()>=0 && e.held()==e.other();
        if(!dormant && (!sd.taken.contains(e.held()) || sd.taken.contains(e.other()))
                || !CampaignCityBuild.operational(cd,e.held()) || !CampaignCityBuild.operational(cd,e.other())) {
            stale=true;survey=null;queue.clear();return;
        }
        if(task.parts==null){
            int k=task.index*32+16,m=FrontPlan.focus(e,k,task.side,task.band);
            if(CampaignVillages.chunk(l,e.x(k,m),e.z(k,m))==null){
                if(task.band==0)construction.request(l,e.x(k,m),e.z(k,m),l.getGameTime());
                queue.remove();survey=null;return;
            }
        }
        long mask=done.getOrDefault(task.id,0L);
        FrontPiece part=task.next(mask);
        if(part==null){
            done.put(task.id,mask|FrontStrip.seal(task.band,task.stage));
            // Remember verified boards while they are resident. The reserve director only receives active edges.
            battle.posts(l,task,time);
            queue.remove();survey=null;return;
        }
        FrontJournal job=pending.get(task.id);
        if(job==null){
            if(survey==null)survey=new FrontSurvey(task,part);
            if(!survey.step(l,d,cd,until))return;
            if(survey.defer){
                if(task.band==0)construction.request(l,survey.missingX,survey.missingZ,l.getGameTime());
                queue.remove();survey=null;return;
            }
            job=survey.finish();
            survey=null;
            if(job!=null)pending.put(task.id,job);
        }
        if(job!=null){
            if(!job.belongs(e)){pending.remove(task.id);queue.remove();return;}
            if(!job.place(l,d,until,e,cd)){
                if(job.waiting){
                    if(task.band==0 && job.cursor<job.writes.size()){
                        var p=job.writes.get(job.cursor).pos();
                        construction.request(l,p.getX(),p.getZ(),l.getGameTime());
                    }
                    queue.remove();
                }
                return;
            }
            pending.remove(task.id);
            done.put(task.id,mask|(1L<<job.part));
            sites.add(job.site);
        } else done.put(task.id,mask|(1L<<part.part()));
    }

    static String status(ServerLevel l) {
        var sd=CampaignSiegeData.get(l);var f=sd.fronts;
        var d=CampaignSavedData.get(l);var cd=CampaignCityData.get(l);
        f.refresh(l,cd,d,sd);
        StringBuilder text=new StringBuilder("城市外围战壕 · 预设 "+f.cityZones.size()+" 区 · 交战 "+f.edges.size()+" 段");
        text.append(f.sites.status());
        if(!d.enabled || d.paused || !CampaignCitySiege.enabled(d))text.append("（计时暂停）");
        for(var e:f.edges) {
            int s=f.stage(e.held());
            text.append("\n").append(CampaignCitySiege.townName(cd,e.held())).append(" ↔ ")
                .append(CampaignCitySiege.townName(cd,e.other())).append(" · ").append(FrontAge.name(s));
            if(s>0)text.append(" · 每侧规划 ").append(Math.min(3,s)).append(" 道")
                    .append(f.battle.status(l,e,f.time))
                    .append(" · 攻城补员 我/敌 ").append((f.interval(e.other(),true,musterBase(e.other()))+19)/20)
                    .append("/").append((f.interval(e.other(),false,enemyBase(l,e.other()))+19)/20).append(" 秒");
            if(s<4)text.append(" · 距下阶 ").append((FrontAge.remaining(f.time,f.since[e.held()])+1199)/1200).append(" 分钟");
            text.append(" · 边界中点 ").append((e.ax()+e.bx())/2).append(", ").append((e.az()+e.bz())/2);
        }
        return text.toString();
    }
}
