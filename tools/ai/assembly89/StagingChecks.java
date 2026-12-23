package com.yourname.radaraddon.campaign;

import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.data.schematic.AISchematic;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

public class StagingChecks {
    static final SchematicKey KEY=new SchematicKey("test","a");
    static final CampaignSavedData data=new CampaignSavedData();
    static final ServerLevel level=new ServerLevel();
    static CampaignUnit unit(){
        var u=new CampaignUnit();
        data.units.put(u.id,u);
        return u;
    }
    static void budgets(int size) throws Exception {
        long[] clock={0};
        AssemblySlices s=new AssemblySlices(()->clock[0]);
        int[] progress={0};
        AssemblySlices.Work w=()->{clock[0]+=100; return ++progress[0]==size;};
        assert !s.run(w,0,10) && !s.run(w,1,0) && s.steps==0;
        while(!s.run(w,15000,512)) assert s.peak<=15000;
        assert s.steps==size && s.slices==(size+149)/150;
        assert s.run(()->{clock[0]+=60000;return true;},1,1);
        assert s.worst==60000 && s.peak==60000;
        try{ s.run(()->{throw new IllegalStateException();},20,1); throw new AssertionError(); }
        catch(IllegalStateException expected){}
        System.out.println("synthetic steps="+size+" budgeted slices="+(s.slices-2));
    }
    static void pair(int count) throws Exception {
        AircraftStaging lane=new AircraftStaging();
        AISchematic src=AIServer.current=new AISchematic(count);
        var a=unit(); var b=unit();
        var first=lane.request(a,KEY,src,data.clock,false);
        var second=lane.request(b,KEY,src,data.clock,true);
        int ticks=0;
        while(!first.done || !second.done){
            data.clock++;
            lane.request(a,KEY,src,data.clock,false);
            lane.request(b,KEY,src,data.clock,true);
            lane.tick(level,data);
            if(++ticks>2500) throw new AssertionError("starved");
        }
        assert src.resolves==count && first.layout()==second.layout();
        assert first.batch!=second.batch && level.written.isEmpty();
        for(var job:new AircraftStaging.Job[]{first,second}){
            lane.consume(job,data.clock);
            BlockEntity.loads=0;
            var center=new BlockPos(0,0,0);
            job.layout().install(level,src,null,center,6,job.batch,new AssemblyTrace());
            assert BlockEntity.loads==count && src.savedBeTags.get(0).n==3;
            int prev=-1;
            for(int i=0;i<count;i++){
                var p=level.written.get(i);
                int key=((p.x()+80)<<16)|((p.y()+80)<<8)|(p.z()+80);
                assert key>prev;
                prev=key;
            }
            level.written.clear();
            try { job.layout().install(level,src,null,center,6,job.batch,new AssemblyTrace()); throw new AssertionError(); }
            catch(IllegalStateException expected){assert level.written.isEmpty();}
        }
        assert src.glue==2;
        System.out.println("isolated pair cells="+count+" shared resolutions="+src.resolves+" slices="+ticks);
    }
    static void cancel(int mode) {
        AircraftStaging lane=new AircraftStaging();
        var u=unit();
        AISchematic src=AIServer.current=new AISchematic(2000);
        var j=lane.request(u,KEY,src,data.clock,mode!=5);
        lane.tick(level,data);
        assert !j.done;
        switch(mode){
            case 0 -> u.alive=false;
            case 1 -> u.shipId=4;
            case 2 -> u.blueprint="test:b";
            case 3 -> data.units.remove(u.id);
            case 4 -> AIServer.current=new AISchematic(2);
            case 5 -> DhGroundMemoryGuard.hot=true;
            case 6 -> data.clock+=121;
            case 7 -> u.representation="LIVE";
        }
        lane.tick(level,data);
        DhGroundMemoryGuard.hot=false;
        assert j!=lane.request(u,KEY,src,data.clock,true);
        assert src.glue==0 && level.written.isEmpty();
    }
    static void rejected(int count,int bytes) {
        var lane=new AircraftStaging();
        AISchematic src=AIServer.current=new AISchematic(count);
        src.savedBeTags.get(0).bytes=bytes;
        var u=unit();
        var j=lane.request(u,KEY,src,data.clock,true);
        for(int k=0;k<500 && !j.done;k++) lane.tick(level,data);
        assert j.done && j.layout()==null && j.batch==null;
        assert src.glue==0 && level.written.isEmpty();
    }
    static void publication(int mode){
        var pool=AIServer.MANAGER;
        pool.purged=0;pool.available=true;pool.level.written.clear();
        var src=AIServer.current=new AISchematic(185);
        var lane=new AircraftStaging();
        var j=lane.request(unit(),KEY,src,data.clock,true);
        for(int k=0;k<100 && !j.done;k++) lane.tick(pool.level,data);
        assert j.done;
        var frame=new CampaignAirframe(6,pool.center,src,KEY,j.layout(),j.batch);
        if(mode==0) AIServer.current=new AISchematic(2);
        if(mode==1) pool.available=false;
        pool.level.missing=mode==2;
        com.yourname.radaraddon.vs2.VsPhysics.relocate=mode!=3;
        try {
            var result=frame.publish(pool.level,new net.minecraft.world.phys.Vec3(),null);
            assert result.id==(mode==4?6:0);
            assert mode<2 || mode==4;
            assert pool.purged==0;
            if(mode<2) assert pool.level.written.isEmpty();
        } catch(IllegalStateException expected) {
            assert mode==2 || mode==3;
            assert pool.purged==1 && !pool.available;
        }
        assert !com.verr1.taov.unstable.data.schematic.SchematicDropSuppressor.active;
    }
    public static void main(String[] args) throws Exception {
        for(int n:new int[]{185,2000,20000,100000}) budgets(n);
        for(int n:new int[]{185,2000,20000,32768}) pair(n);
        for(int k=0;k<8;k++) cancel(k);
        rejected(32769,12); rejected(1,12); rejected(3,2100000);
        for(int i=0;i<5;i++) publication(i);
        System.out.println("isolation, cancellation, fallback and publication cleanup passed");
    }
}
