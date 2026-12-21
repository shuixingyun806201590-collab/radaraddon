package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;

/** Six 32 m strips per side, in the same coordinates and order as real district pieces. */
final class TrenchField {
    final FrontEdge edge;
    final int stage;
    final TrenchLog log=new TrenchLog();
    final Map<Long,Long> done=new HashMap<>();
    final List<FrontSite> sites=new ArrayList<>();
    private final ArrayDeque<FrontStrip> queue=new ArrayDeque<>();
    private final UUID lease=UUID.randomUUID();
    private FrontSurvey survey;
    private FrontJournal job;
    private int stalled;
    int skipped,kept,total;

    TrenchField(FrontEdge edge,int stage){
        this.edge=edge;this.stage=stage;
        int middle=Math.floorDiv(edge.lo(),32)+3;
        for(int band:new int[]{0,1,3,2,4,5})if(FrontPlan.enabled(band,stage))
            for(int dx:new int[]{0,-1,1,-2,2,-3})for(int side:new int[]{edge.home(),-edge.home()})
                queue.add(new FrontStrip(edge,middle+dx,side,stage,band));
        total=queue.size();
    }
    static FrontEdge edge(int x,int z,boolean alongX,int home,long seed){
        return edge(x,z,alongX,home,seed,true);
    }
    // A pre-compact drill must still point at its original trenches, including
    // a partially written journal or a field waiting for its owner to return.
    private static FrontEdge edge(int x,int z,boolean alongX,int home,long seed,boolean compact){
        int mid=Math.floorDiv((alongX?x:z)+16,32)*32;
        FrontEdge line=alongX?new FrontEdge(-1,-2,mid-96,z,mid+96,z,home,seed)
                     :new FrontEdge(-1,-2,x,mid-96,x,mid+96,home,seed);
        return compact?line.compactLine():line;
    }
    int x(){return (edge.ax()+edge.bx())/2;}
    int z(){return (edge.az()+edge.bz())/2;}
    boolean built(){return queue.isEmpty();}
    int finished(){return total-queue.size();}
    void release(ServerLevel l){AmmoChunkLeases.release(l,lease);}
    private void request(ServerLevel l,int x,int z){
        AmmoChunkLeases.request(l,lease,new ChunkPos(x>>4,z>>4),LeasePurpose.PREPARATION,3);
    }

    // A small slice at a time. Never synchronously load a missing chunk.
    void build(ServerLevel l,CampaignSavedData d,CampaignCityData cd,long until){
        int budget=log.writes.size()+768;
        while(!queue.isEmpty() && System.nanoTime()<until && log.writes.size()<budget){
            FrontStrip strip=queue.peek();
            long mask=done.getOrDefault(strip.id,0L);
            FrontPiece part=strip.next(mask);
            if(part==null){
                done.put(strip.id,mask|FrontStrip.seal(strip.band,stage));
                queue.remove();stalled=0;
                if(queue.isEmpty())release(l);
                continue;
            }
            if(job==null){
                if(survey==null)survey=new FrontSurvey(strip,part);
                if(!survey.step(l,d,cd,until))return;
                boolean defer=survey.defer;
                if(defer)request(l,survey.missingX,survey.missingZ);
                job=survey.finish();survey=null;
                if(defer && ++stalled<300)return;
                if(job==null)skipped++;
            }
            if(job!=null){
                job.record=log.writes::add;
                if(!job.place(l,d,until,edge,cd)){
                    if(!job.waiting){stalled=0;return;}
                    BlockPos p=job.writes.get(job.cursor).pos();
                    request(l,p.getX(),p.getZ());
                    if(++stalled<80)return;
                    skipped++;
                }else if(job.site!=null)sites.add(job.site);
                job=null;
            }
            stalled=0;
            done.put(strip.id,mask|(1L<<part.part()));
        }
    }

    boolean clear(ServerLevel l,long until){
        var entries=log.writes;
        var changed=new HashSet<Long>();
        try {
            for(int n=0;!entries.isEmpty() && n<512 && System.nanoTime()<until;n++){
                var w=entries.get(entries.size()-1);
                var p=w.pos();
                var current=CampaignVillages.state(l,p);
                if(current==null || !FrontSurvey.loaded(l,p.getX(),p.getZ())){
                    request(l,p.getX(),p.getZ());return false;
                }
                if(!current.equals(w.placed()) || current.hasBlockEntity()
                        || CampaignProtection.locked(l,p) || CampaignVillages.owns(l,p)){
                    kept++;
                }else{
                    if(!w.expected().isAir() && !w.expected().getCollisionShape(l,p).isEmpty()){
                        var occupants=l.getEntitiesOfClass(LivingEntity.class,new AABB(p),e->e.isAlive()&&!e.isSpectator());
                        if(!occupants.isEmpty()){
                            if(occupants.stream().anyMatch(net.minecraft.world.entity.player.Player.class::isInstance))return false;
                            // Never bury a trapped animal or block cleanup of the rest of the field.
                            kept++;entries.remove(entries.size()-1);continue;
                        }
                    }
                    if(l.setBlock(p,w.expected(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE))
                        changed.add(ChunkPos.asLong(p.getX()>>4,p.getZ()>>4));
                    else kept++;
                }
                entries.remove(entries.size()-1);
            }
        }finally{
            for(long key:changed)CampaignFarPreparation.changed(l,ChunkPos.getX(key),ChunkPos.getZ(key));
        }
        return entries.isEmpty();
    }

    CompoundTag save(){
        CompoundTag t=new CompoundTag();
        t.putInt("x",x());t.putInt("z",z());t.putBoolean("along",edge.alongX());t.putBoolean("compact",edge.close());
        t.putInt("home",edge.home());t.putLong("seed",edge.seed());t.putInt("stage",stage);
        t.putInt("skipped",skipped);t.putInt("kept",kept);
        long[] masks=new long[done.size()*2];int i=0;
        for(var entry:done.entrySet()){masks[i++]=entry.getKey();masks[i++]=entry.getValue();}
        t.putLongArray("done",masks);
        if(job!=null)t.put("job",job.save());
        var posts=new ListTag();
        for(var site:sites)posts.add(site.save());
        t.put("sites",posts);
        log.save(t);return t;
    }
    static TrenchField load(CompoundTag t){
        int stage=t.getInt("stage"),home=t.getInt("home");
        if(stage<1||stage>4||Math.abs(home)!=1)return null;
        var field=new TrenchField(edge(t.getInt("x"),t.getInt("z"),t.getBoolean("along"),home,t.getLong("seed"),t.getBoolean("compact")),stage);
        field.skipped=t.getInt("skipped");field.kept=t.getInt("kept");
        long[] mask=t.getLongArray("done");
        for(int i=1;i<mask.length;i+=2)field.done.put(mask[i-1],mask[i]);
        field.queue.removeIf(s->(field.done.getOrDefault(s.id,0L)&FrontStrip.seal(s.band,stage))!=0);
        if(t.contains("job")&&!field.built()){
            var saved=FrontJournal.load(t.getCompound("job"));
            if(saved!=null && saved.belongs(field.edge) && saved.id==field.queue.peek().id)field.job=saved;
        }
        for(var raw:t.getList("sites",Tag.TAG_COMPOUND)){
            var site=FrontSite.load((CompoundTag)raw);
            if(site!=null)field.sites.add(site);
        }
        field.log.load(t);
        return field;
    }
}
