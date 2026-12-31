package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.coordination.Participant;
import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** The battle map, the operation board and node ownership read the very same cells. */
public final class CampaignTerritory {
    private final Map<Integer,ProvinceGrid> grids=new HashMap<>();
    private final Map<Integer,CompoundTag> saved=new HashMap<>();
    private final Map<Integer,ProvinceSurvey> scans=new HashMap<>();
    private final BitSet legacy=new BitSet();
    private final BitSet reset=new BitSet();
    private final Map<String,Long> last=new HashMap<>();
    private long nextEncounter;
    final FieldSignals signals=new FieldSignals();
    void save(CompoundTag root){
        var t=new CompoundTag();
        t.putLongArray("inherit",legacy.toLongArray());t.putLongArray("reset",reset.toLongArray());
        t.putLong("next",nextEncounter);
        saved.forEach((id,v)->t.put("grid"+id,v.copy()));
        grids.forEach((id,g)->t.put("grid"+id,g.snapshot().copy()));
        signals.save(t);root.put("territory92",t);
    }
    void load(CompoundTag root,Set<Integer> taken){
        if(!root.contains("territory92")){for(int i:taken)if(i>=0&&i<64)legacy.set(i);return;}
        var t=root.getCompound("territory92");
        legacy.or(BitSet.valueOf(t.getLongArray("inherit")));reset.or(BitSet.valueOf(t.getLongArray("reset")));
        nextEncounter=t.getLong("next");signals.load(t);
        for(int id=0;id<CampaignCityData.ZONES;id++){
            var grid=t.getCompound("grid"+id);
            if(ProvinceGrid.validSnapshot(grid))saved.put(id,grid);
        }
    }
    void forget(int slot){
        legacy.clear(slot);reset.set(slot);
        var g=grids.get(CampaignCityData.zoneOf(slot));
        if(g!=null)clear(g,slot);
    }
    private void clear(ProvinceGrid g,int id){
        for(int k=g.blue.nextSetBit(0);k>=0;k=g.blue.nextSetBit(k+1))if(g.district[k]==id)g.set(k,false);
        reset.clear(id);
    }
    CompoundTag snapshot(int id){
        ProvinceGrid g=grids.get(id);
        return g==null?saved.getOrDefault(id,new CompoundTag()):g.snapshot();
    }
    boolean ready(int id){
        int zone=CampaignCityData.zoneOf(id);
        return grids.containsKey(zone)||saved.containsKey(zone);
    }
    // A missing survey must never grant territory, a supply route or an airspace exemption.
    boolean canLaunch(int slot,long now){
        var survey=scans.get(CampaignCityData.zoneOf(slot));
        return ready(slot)||survey!=null&&survey.allowFallback(now);
    }
    boolean controls(int zone,int id,Vec3 point){
        ProvinceGrid g=grids.get(zone);
        if(g==null){
            if(reset.get(id))return false;
            var t=saved.get(zone);if(t==null)return legacy.get(id);
            int step=t.getInt("step");if(step<=0)return false;
            int a=Math.floorDiv((int)Math.floor(point.x)-t.getInt("x"),step);
            int b=Math.floorDiv((int)Math.floor(point.z)-t.getInt("z"),step);
            int width=t.getInt("w");
            if(a<0||b<0||a>=width||b>=t.getInt("h"))return false;
            int cell=a+b*width;
            long[] words=t.getLongArray("bits");
            return (cell>>>6)<words.length&&(words[cell>>>6]&(1L<<(cell&63)))!=0;
        }
        return g.controls((int)Math.floor(point.x),(int)Math.floor(point.z));
    }
    private static long mask(CampaignSiegeData sd){
        long m=0;
        for(int i:sd.taken)m|=1L<<i;
        if(sd.raid.defending(sd.raid.target))m|=1L<<sd.raid.target;
        return m;
    }
    void sync(CampaignSiegeData sd){
        long bits=mask(sd);
        for(var g:grids.values())g.cities(bits);
    }
    void prepare(ServerLevel l,CampaignSavedData d,CampaignSiegeData sd){
        var cd=CampaignCityData.get(l);
        var snap=TerrainWorldSnapshot.capture(l.getServer(),l.getSeed());
        prepare(cd,d,sd,snap,l.getGameTime());
    }
    void prepare(CampaignCityData cd,CampaignSavedData d,CampaignSiegeData sd,TerrainWorldSnapshot snap,long now){
        for(CampaignRegion r:d.regions){
            int zone=r.id;
            int[] a=new int[CampaignCityData.PER_ZONE*4];int n=0;
            for(int i=zone;i<CampaignCityData.SLOTS;i+=CampaignCityData.ZONES)if(cd.vertex(i)){
                a[n++]=i;a[n++]=cd.x[i];a[n++]=cd.z[i];a[n++]=cd.radius[i];
            }
            if(n==0){scans.remove(zone);continue;}
            final int[] sites=Arrays.copyOf(a,n);
            final long key=Objects.hash(Arrays.hashCode(r.x),Arrays.hashCode(r.z),Arrays.hashCode(sites),snap==null?0L:snap.guideFingerprint(),r.exclusions);
            var old=grids.get(zone);
            if(old!=null&&old.key==key){scans.remove(zone);nodes(d,cd,zone,old);continue;}
            var survey=scans.computeIfAbsent(zone,ignored->new ProvinceSurvey(now));
            try{
                var g=survey.poll();
                if(g==null||g.key!=key){
                    if(survey.due(now)){
                        int step=old!=null?old.step:saved.containsKey(zone)?saved.get(zone).getInt("step"):0;
                        survey.submit(r,snap,sites,key,step);
                    }
                    continue;
                }
                nodes(d,cd,zone,g);
                g.restore(snapshot(zone),legacy);
                for(int i=0;i<n;i+=4){
                    int id=sites[i];legacy.clear(id);if(reset.get(id))clear(g,id);
                }
                grids.put(zone,g);saved.remove(zone);scans.remove(zone);last.clear();sd.setDirty();
            }catch(RuntimeException error){
                survey.failed(zone,now,error);
            }
        }
        sync(sd);
    }
    private static void nodes(CampaignSavedData d,CampaignCityData cd,int zone,ProvinceGrid g){
        for(var n:d.nodes.values())if(!n.temporary && n.zone==zone && (n.coastal()||CampaignPacCycle.manages(n)))
            g.node((int)Math.floor(n.pos.x),(int)Math.floor(n.pos.z),CounterRaid.district(cd,zone,n.pos));
    }
    boolean path(CampaignCityData cd,int i){
        var g=grids.get(CampaignCityData.zoneOf(i));
        return g!=null&&g.path(i,cd.x[i],cd.z[i],cd.radius[i]);
    }
    void progress(ServerLevel l,CampaignSavedData d,CampaignCityData cd,int id,CompoundTag t){
        int zone=CampaignCityData.zoneOf(id);var g=grids.get(zone);if(g==null)return;
        int total=g.total[id],blue=g.held[id];
        var seen=new BitSet();
        for(Vec3 area:CampaignFronts.contestedAreas(l)){
            int k=g.index((int)area.x,(int)area.z);if(k<0)continue;
            ControlGrid.disc(k%g.w,k/g.w,2+(int)(area.y/g.step),g.w,g.h,i->{
                if(g.district[i]==id && CampaignFronts.contested(l,g.worldX(i),g.worldZ(i)))seen.set(i);
            });
        }
        total-=seen.cardinality();seen.and(g.blue);blue-=seen.cardinality();
        int missing=0;
        for(var n:d.nodes.values())if(!n.temporary && n.zone==zone && (n.coastal()||CampaignPacCycle.manages(n))
                && CounterRaid.district(cd,zone,n.pos)==id && !controls(zone,id,n.pos))missing++;
        t.putInt("control",100*blue/Math.max(1,total));t.putInt("nodesLeft",missing);
        t.putBoolean("liberated",ControlGrid.liberated(t.getBoolean("held"),missing==0,blue,total));
    }
    public static void claim(ServerLevel l,int x,int z,boolean friendly){
        var sd=CampaignSiegeData.get(l);sd.territory.paint(sd,x,z,friendly);
    }
    private boolean paint(CampaignSiegeData sd,int x,int z,boolean friendly){
        for(var g:grids.values()){
            int k=g.index(x,z);
            if(k<0||!g.land.get(k)||g.urban.get(k))continue;
            boolean changed=g.blue.get(k)!=friendly;
            ControlGrid.disc(k%g.w,k/g.w,1,g.w,g.h,n->{
                if(!g.urban.get(n)&&g.set(n,friendly))sd.setDirty();
            });
            return changed;
        }
        return false;
    }
    void tick(ServerLevel l,CampaignSiegeData sd,RemoteSquads remote){
        var d=CampaignSavedData.get(l);if(!d.enabled||d.paused)return;
        prepare(l,d,sd);signals.tick(l,sd);
        List<Participant> list=new ArrayList<>();
        RegionSquads.ground(l,list::add);remote.ground(list::add);
        var active=new HashSet<String>();
        // Resolve simultaneous claims against one snapshot. An occupied cell with equal
        // opposition retains its last colour; withdrawing from it does not erase ownership.
        Map<ProvinceGrid,Map<Integer,Integer>> influence=new HashMap<>();
        for(var p:list)for(var g:grids.values()){
            int k=g.index((int)Math.floor(p.x()),(int)Math.floor(p.z()));
            if(k<0||!g.land.get(k)||g.urban.get(k))continue;
            var cover=influence.computeIfAbsent(g,a->new HashMap<>());
            int strength=(p.owner()!=null?1:-1)*p.size();
            ControlGrid.disc(k%g.w,k/g.w,1,g.w,g.h,i->{
                if(g.land.get(i)&&!g.urban.get(i))cover.merge(i,strength*(i==k?2:1),Integer::sum);
            });
        }
        var advanced=new HashSet<Long>();
        influence.forEach((g,cover)->cover.forEach((i,score)->{
            if(score==0||!g.set(i,score>0))return;
            sd.setDirty();
            if(score>0)advanced.add((((long)g.worldX(i))<<32)|(g.worldZ(i)&0xffffffffL));
        }));
        for (var entry : grids.entrySet()) {
            var g = entry.getValue();
            if (!scans.containsKey(entry.getKey()) && sd.fronts.logistics.march(sd.fronts, d, g, entry.getKey(),
                    influence.getOrDefault(g, Map.of()))) sd.setDirty();
        }
        for(var p:list){
            if(p.owner()==null||!active.add(p.key()))continue;
            int x=(int)Math.floor(p.x()),z=(int)Math.floor(p.z());
            long pos=((long)x<<32)|(z&0xffffffffL);
            Long old=last.put(p.key(),pos);
            if(old==null||old==pos||advanced.isEmpty()||l.getGameTime()<nextEncounter)continue;
            if(CampaignNuke.gray(d,p.x(),p.z()))continue;
            boolean movingFront=false;
            for(long b:advanced)if(Math.hypot(x-(int)(b>>32),z-(int)b)<=80){movingFront=true;break;}
            if(!movingFront||l.random.nextInt(5)!=0)continue;
            int dx=x-(int)(old>>32),dz=z-old.intValue();
            double length=Math.hypot(dx,dz);
            if(length<=0 || length>48)continue;
            int made=0,amount=1+l.random.nextInt(3);
            for(int i=0;i<amount;i++){
                int px=x+(int)((dx*(88+12*i)-dz*(i-1)*20)/length);
                int pz=z+(int)((dz*(88+12*i)+dx*(i-1)*20)/length);
                if(CampaignNuke.gray(d,px+.5,pz+.5))continue;
                for(var g:grids.values()){
                    int k=g.index(px,pz);
                    if(k>=0&&g.land.get(k)&&!g.urban.get(k)&&!g.blue.get(k)&&remote.field(l,px,pz,x,z)) {made++;break;}
                }
            }
            if(made>0){
                nextEncounter=l.getGameTime()+1200+l.random.nextInt(1801);sd.setDirty();RegionOrders.get(l).setDirty();
                var player=l.getServer().getPlayerList().getPlayer(p.owner());
                if(player!=null)player.displayClientMessage(net.minecraft.network.chat.Component.literal("§6[野战] "+p.key()+" 在 "+x+" / "+z+" 附近发现敌军，可呼叫橙烟标记"),false);
            }
        }
        last.keySet().retainAll(active);
    }
}
