package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.*;
import com.yourname.radaraddon.campaign.road.*;
import java.util.*;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import com.yourname.radaraddon.worldgen.continent.ContinentGuide;
import java.util.concurrent.CompletableFuture;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;

/** One cache per save. Never asks for a chunk. Only one reconstruction is outstanding. */
final class OperationAtlas {
    private static final org.slf4j.Logger LOGGER=com.mojang.logging.LogUtils.getLogger();
    private final long[] retryAt=new long[CampaignCityData.SLOTS];
    private CityHeights pendingHeights;
    private CompletableFuture<CompoundTag> pending;
    private int pendingSlot;
    private long pendingKey;
    private long next;
    CompoundTag atlas=new CompoundTag();
    long version=UUID.randomUUID().getLeastSignificantBits();
    private static final int S=OperationGeometry.SIZE;

    private ContinentGuide guide;
    private CompletableFuture<CompoundTag> terrain;
    private CompoundTag relief;
    static CompoundTag sampleGuide(ContinentGuide g) {
        int n=OperationGeometry.RELIEF;
        byte[] data=new byte[n*n];
        double[] water=new double[6];
        double w=g.nx*g.cell,h=g.nz*g.cell;
        for(int j=0;j<n;j++)for(int i=0;i<n;i++){
            double x=g.x0+(i+.5)*w/n,z=g.z0+(j+.5)*h/n;
            double coast=g.coast(x,z);
            int band=coast<-100?0:coast<0?1:coast<110?2:coast<1000?3:coast<3000?4:5;
            if(coast>=0&&g.water(x,z,water)&&water[0]<Math.min(18,w/n*.3))band=6;
            data[j*n+i]=(byte)band;
        }
        CompoundTag t=new CompoundTag();
        t.putDouble("x",g.x0);t.putDouble("z",g.z0);t.putDouble("w",w);t.putDouble("h",h);
        if(g.v9()) t.putIntArray("trunks",g.trunks().chart());
        t.putByteArray("image",data);return t;
    }
    private void terrain(ServerLevel l,CompoundTag out){
        var snapshot=TerrainWorldSnapshot.capture(l.getServer(),l.getSeed());
        var current=snapshot==null?null:snapshot.guide();
        if(current!=guide){
            guide=current;relief=null;
            terrain=current==null?null:CompletableFuture.supplyAsync(()->sampleGuide(current),CampaignCityBuild.pool());
        }
        if(terrain!=null&&terrain.isDone()){
            try{relief=terrain.join();}
            catch(RuntimeException ex){LOGGER.warn("[Operations] Terrain preview failed",ex);}
            terrain=null;
        }
        if(relief!=null)out.put("relief",relief);
    }
    private boolean adjoining(int[] a,int[] b,RoadGraph g,int i,int j){
        if(guide==null)return OperationGeometry.borders(a,b)&&connected(g,i,j);
        double[] water=new double[6];
        return OperationGeometry.borders(a,b,(x,z)->guide.coast(x,z)>0 &&
            (!guide.water(x,z,water)||water[0]>=0)) && (connected(g,i,j)||landPath(i,j));
    }
    private boolean landPath(int i,int j) {
        long a=centres[i],b=centres[j];
        double x=CityPlan.cellX(a),z=CityPlan.cellZ(a),dx=CityPlan.cellX(b)-x,dz=CityPlan.cellZ(b)-z;
        int n=Math.min(1024,Math.max(2,(int)Math.ceil(Math.hypot(dx,dz)/40)));
        for(int k=1;k<n;k++) if(guide.coast(x+dx*k/n,z+dz*k/n)<0)return false;
        return true;
    }
    private final long[] centres=new long[CampaignCityData.SLOTS];

    static long site(CampaignCityData cd,int i) {
        return cd.seed[i]^((long)cd.x[i]<<32)^(cd.z[i]&0xffffffffL)^((long)cd.radius[i]<<16);
    }
    private static void put(byte[] a,int r, CityPlan p,int x,int z,int type) {
        int u=(int)Math.floor((x-p.cx+r)*S/(2.0*r)), v=(int)Math.floor((z-p.cz+r)*S/(2.0*r));
        if(u>=0 && v>=0 && u<S && v<S) a[v*S+u]=(byte)type;
    }
    static CompoundTag tile(CityPlan p,CityHeights h) {
        CompoundTag t=new CompoundTag();
        int r=p.radius+48;
        byte[] a=new byte[S*S];
        int sea=0, rim=0;
        if(h!=null) for(int v=0;v<S;v++) for(int u=0;u<S;u++) {
            int x=p.cx-r+2*r*u/S,z=p.cz-r+2*r*v/S;
            if(h.water(x,z)==h.sea && h.ground(x,z)<h.sea-1) {
                if(Math.abs(x-p.cx)<p.radius && Math.abs(z-p.cz)<p.radius) a[v*S+u]=1;
                sea++;
                if(u==0||v==0||u==S-1||v==S-1) rim++;
            }
        }
        for(long c:p.street.keySet()) put(a,r,p,CityPlan.cellX(c),CityPlan.cellZ(c),3);
        int[] owners=new int[a.length];
        int building=0;
        for(var house:p.houses) {
            building++;
            int[] rect=house.rect;
            for(int x=rect[0];x<=rect[2];x++) for(int z=rect[1];z<=rect[3];z++) {
                if(house.cells!=null&&!house.cells.contains(CityPlan.cell(x,z)))continue;
                int u=(int)Math.floor((x-p.cx+r)*S/(2.0*r)),v=(int)Math.floor((z-p.cz+r)*S/(2.0*r));
                if(u>=0&&v>=0&&u<S&&v<S)owners[v*S+u]=building;
            }
        }
        for(int j=0;j<a.length;j++){
            int id=owners[j];
            if(id==0)continue;
            boolean boundary=j%S==0||j<S||owners[j-1]!=id||owners[j-S]!=id;
            a[j]=(byte)(boundary?7:4);
        }
        for(var group:List.of(p.quay,p.dock,p.pier,p.navalPier,p.breakwater,p.slipway))
            for(long c:group) put(a,r,p,CityPlan.cellX(c),CityPlan.cellZ(c),5);
        t.putInt("buildings",building);
        t.putInt("streets",p.streets.size());
        int beach=LandingRules.shore(a,S);
        if(beach>=0){
            t.putInt("shoreX",p.cx-r+2*r*(beach%S)/S);
            t.putInt("shoreZ",p.cz-r+2*r*(beach/S)/S);
        }
        OperationGeometry.trace(a);
        t.putString("name",p.name); t.putInt("extent",r); t.putByteArray("tile",a);
        t.putBoolean("port",p.seaPort);
        t.putBoolean("coast",p.seaPort || (sea>S*S/20 && rim>S/4));
        return t;
    }
    static boolean validChart(CompoundTag chart,int radius){
        byte[] pixels=chart.getByteArray("tile");
        if(pixels.length!=S*S || chart.getInt("extent")!=radius+48)return false;
        for(byte b:pixels)if(b<0||b>7)return false;
        return true;
    }

    // Recover legacy charts one at a time, preferring towns already open for attack.
    // The regular planner publishes its own raster before releasing the large block index.
    void charts(CampaignCityData cd,long now) {
        if(pending!=null){
            if(!pending.isDone())return;
            int i=pendingSlot;
            try {
                CompoundTag chart=pending.join();
                if(cd.vertex(i) && cd.state[i]!=CampaignCityData.SITED && !CampaignCityBuild.undoing(i)
                        && site(cd,i)==pendingKey && cd.heights[i]==pendingHeights && cd.charts[i]==null){
                    cd.charts[i]=chart;
                    cd.setDirty();
                }
            }catch(RuntimeException ex){
                LOGGER.warn("[Operations] Failed to chart city {}, retry in 30 seconds",i,ex);
                retryAt[i]=now+600;
            }
            pending=null;
            pendingHeights=null;
        }
        int best=-1,priority=Integer.MAX_VALUE;
        for(int i=0;i<CampaignCityData.SLOTS;i++){
            if(!cd.vertex(i)||cd.state[i]==CampaignCityData.SITED||cd.charts[i]!=null
                    ||CampaignCityBuild.undoing(i)||CampaignCityBuild.planning(i)||now<retryAt[i])continue;
            boolean ready=CampaignCityBuild.operational(cd,i);
            if(CampaignCityBuild.planOf(i)==null && (!ready||cd.heights[i]==null||!CityPlanner.compatible(cd.planner[i])))continue;
            int rank=(ready?0:2)+(CampaignCitySiege.capital(cd,i)?1:0);
            if(rank<priority){best=i;priority=rank;}
        }
        if(best<0)return;
        CityHeights h=cd.heights[best];
        CityPlan plan=CampaignCityBuild.planOf(best);
        if(plan!=null && plan.cx==cd.x[best] && plan.cz==cd.z[best]){
            pending=CompletableFuture.supplyAsync(()->tile(plan,h),CampaignCityBuild.pool());
        }else{
            pending=CampaignCityBuild.replan(cd,best,p->tile(p,h));
            if(pending==null)return;
        }
        pendingSlot=best;
        pendingKey=site(cd,best);
        pendingHeights=h;
    }

    String chartStatus(CampaignCityData cd,int i,long now){
        if(CampaignCityBuild.undoing(i))return "拆除中";
        if(cd.state[i]==CampaignCityData.SITED)return "尚无施工图";
        if(now<retryAt[i])return "出图失败，稍后重试";
        if(cd.heights[i]==null)return "缺少地形记录";
        if(!CityPlanner.compatible(cd.planner[i]))return "规划版本不符";
        if((pending!=null && pendingSlot==i) || CampaignCityBuild.planning(i))return "正在出图";
        return "等待出图";
    }

    private static int[] road(RoadEdge e) {
        int n=Math.min(96,e.points()), out[]=new int[2*n];
        for(int i=0;i<n;i++) {
            int j=(int)((long)i*(e.points()-1)/Math.max(1,n-1));
            out[2*i]=e.px[j]; out[2*i+1]=e.pz[j];
        }
        return out;
    }
    static boolean connected(RoadGraph g,int from,int to) {
        if(g==null) return false;
        int start=CampaignCities.CITY_ID+from, end=CampaignCities.CITY_ID+to;
        Set<Integer> reached=new HashSet<>();
        reached.add(start);
        boolean changed;
        do {
            changed=false;
            for(RoadEdge e:g.edges) if(e.usable()&&e.state!=RoadEdge.FERRY&&e.points()>1) {
                if(reached.contains(e.a)) changed|=reached.add(e.b);
                if(reached.contains(e.b)) changed|=reached.add(e.a);
            }
        } while(changed);
        return reached.contains(end);
    }
    void refresh(ServerLevel l,boolean force) {
        long now=l.getGameTime();
        if(now<next && (!force||now==next-40)) return;
        next=now+40;
        CampaignSavedData d=CampaignSavedData.get(l);
        CampaignCityData cd=CampaignCityData.get(l);
        CampaignSiegeData sd=CampaignSiegeData.get(l);
        charts(cd,now);
        sd.territory.prepare(l,d,sd);
        ListTag control=new ListTag();
        CompoundTag out=new CompoundTag();
        ListTag cities=new ListTag(), borders=new ListTag(), roads=new ListTag();
        var nativeRoads = new java.util.BitSet();
        out.put("cities",cities); out.put("regions",borders); out.put("roads",roads);
        terrain(l,out);out.put("control92",control);
        int total=0, held=0;
        for(int i=0;i<CampaignCityData.SLOTS;i++) if(cd.vertex(i)&&i%CampaignCityData.ZONES<d.regions.size()) {
            centres[i]=CityPlan.cell(cd.x[i],cd.z[i]);
            total++; if(sd.taken.contains(i)) held++;
        }
        int expected=Math.max(total,CampaignCities.perZone(d)*d.regions.size());
        out.putInt("expected",expected);
        out.putInt("held",held);
        out.putBoolean("enabled",d.enabled);
        for(CampaignRegion zone:d.regions) {
            control.add(sd.territory.snapshot(zone.id));
            int[] poly=new int[2*zone.x.length];
            for(int k=0;k<zone.x.length;k++){poly[2*k]=(int)Math.round(zone.x[k]); poly[2*k+1]=(int)Math.round(zone.z[k]);}
            borders.add(new IntArrayTag(poly));
            RoadGraph g=CampaignRoadData.get(l).graphs[zone.id];
            if(g!=null) for(var e:g.edges) if(e.usable()&&e.state!=RoadEdge.FERRY&&e.points()>1&&roads.size()<256) {
                // Keep the full chart, but avoid drawing a second uniform strip over the native road.
                if(e.id>=TrunkRoadGraph.NATIVE) nativeRoads.set(roads.size());
                roads.add(new IntArrayTag(road(e)));
            }
            List<int[]> points=new ArrayList<>();
            Map<Integer,int[]> districts=new LinkedHashMap<>();
            for(int i=zone.id;i<CampaignCityData.SLOTS;i+=CampaignCityData.ZONES)
                if(cd.vertex(i)) points.add(new int[]{cd.x[i],cd.z[i],i});
            for(int[] p:points) districts.put(p[2],OperationGeometry.district(poly,p[0],p[1],points));
            for(int i:districts.keySet()) {
                CompoundTag t=new CompoundTag(), chart=cd.charts[i];
                if(chart!=null && cd.state[i]!=CampaignCityData.SITED && !CampaignCityBuild.undoing(i))
                    for(String key:chart.getAllKeys())t.put(key,chart.get(key));
                boolean capital=CampaignCitySiege.capital(cd,i), taken=sd.taken.contains(i);
                boolean locked=capital && (expected<=1||held<expected-1);
                boolean land=sd.territory.path(cd,i);
                t.putInt("id",i); t.putLong("site",site(cd,i)); t.putInt("x",cd.x[i]); t.putInt("z",cd.z[i]);
                t.putInt("radius",cd.radius[i]); t.putIntArray("district",districts.get(i));
                t.putBoolean("capital",capital); t.putBoolean("held",taken); t.putBoolean("locked",locked);
                t.putString("stage",CampaignCityBuild.mapStage(cd,i,now));
                if(t.getString("name").isBlank()) t.putString("name",capital?"首都":"城"+i);
                if(guide!=null&&!t.getBoolean("port")&&t.getBoolean("coast")&&guide.coast(cd.x[i],cd.z[i])>cd.radius[i]+360)
                    t.putBoolean("coast",false);
                t.putString("mode",!taken && !locked && !t.contains("tile") ? chartStatus(cd,i,now)
                        : OperationGeometry.mode(taken,locked,land,t.getBoolean("coast"),t.contains("tile")));
                if(OperationBoard.get(l).active()==i)t.putString("mode",OperationBoard.get(l).mode());
                sd.territory.progress(l,d,cd,i,t);
                cities.add(t);
            }
        }
        if(!nativeRoads.isEmpty()) out.putLongArray("nativeRoads",nativeRoads.toLongArray());
        if(!atlas.equals(out)) {atlas=out; version++;}
    }
    CompoundTag city(int id) {
        for(Tag v:atlas.getList("cities",10)) if(((CompoundTag)v).getInt("id")==id) return (CompoundTag)v;
        return null;
    }
}
