package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.VertexBuffer;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundNetwork;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** Exercise the actual client state machine across real worker handoffs and injected upload boundaries. */
@SuppressWarnings("unchecked")
public final class ObjectClientReview {
    static int checks, tick;
    static final Minecraft MC=Minecraft.getInstance();
    static void check(boolean ok,String text){if(!ok)throw new AssertionError(text);checks++;}
    static Field field(String name)throws Exception{Field f=DhGroundObjectClient.class.getDeclaredField(name);f.setAccessible(true);return f;}
    @SuppressWarnings("unchecked") static <T>T get(String name)throws Exception{return (T)field(name).get(null);}
    static void set(String name,Object value)throws Exception{field(name).set(null,value);}
    static long token()throws Exception{return (Long)get("subscription");}
    static void step(Vec3 at){DhGroundNetwork.TICK=++tick;DhGroundObjectClient.tick(MC,at);}
    static void reset(){
        DhGroundObjectClient.forget();MC.connection=new Minecraft.Listener();MC.level=new net.minecraft.client.multiplayer.ClientLevel();
        DhGroundConfig.ENABLED=true;DhGroundConfig.RADIUS=2048;VertexBuffer.FAIL_AT=-1;
        DhGroundNetwork.CHANNEL.sent.clear();DhGroundNetwork.CHANNEL.times.clear();tick=0;step(Vec3.ZERO);
    }
    static Map<Long,DhGroundObjectLive> live()throws Exception{return get("LIVE");}
    static void accept(DhGroundObjectChunk chunk)throws Exception{DhGroundObjectClient.accept("minecraft:overworld",1,token(),chunk);}
    static void pump(Vec3 at,BooleanSupplier until)throws Exception{
        long limit=System.nanoTime()+5_000_000_000L;
        while(!until.getAsBoolean()&&System.nanoTime()<limit){step(at);DhGroundObjectClient.uploadStep();Thread.sleep(1);}
        check(until.getAsBoolean(),"bounded worker/upload pipeline made progress");
    }
    static int count(){return DhGroundObjectClient.prepareCoverage(Vec3.ZERO);}
    public static void main(String[]args)throws Exception{
        reset();accept(ObjectGeometryReview.flat(0,0,1,0x932B38));
        pump(Vec3.ZERO,()->count()==1);
        DhGroundObjectLive first=live().get(0L);
        check(first.parts.size()==1,"greedy ordinary chunk uploads as one group part");
        int[] coverage=new int[3];DhGroundObjectClient.copyCoverage(coverage,0);
        check(coverage[0]==0&&coverage[1]==0&&coverage[2]==16,"partial group only owns the one complete chunk");
        accept(ObjectGeometryReview.chunk(0,0,2,(x,z)->List.of()));
        pump(Vec3.ZERO,()->{try{return live().get(0L)!=first;}catch(Exception e){throw new RuntimeException(e);}});
        check(count()==1&&live().get(0L).parts.isEmpty(),"complete empty snapshot atomically replaces old geometry with actual void coverage");
        check(first.parts.get(0).buffer().closed(),"replaced old VBO retired after new transaction");

        reset();accept(ObjectGeometryReview.flat(0,0,1,0x123456));pump(Vec3.ZERO,()->count()==1);
        DhGroundObjectLive before=live().get(0L);
        DhGroundObjectChunk[] members=new DhGroundObjectChunk[16];members[0]=ObjectGeometryReview.flat(0,0,2,0x999999);
        DhGroundObjectBuilt p1=DhGroundObjectMeshBuild.build((Long)get("generation"),0,2,members,()->false);
        DhGroundObjectBuilt p2=DhGroundObjectMeshBuild.build((Long)get("generation"),0,2,members,()->false);
        DhGroundObjectBuilt replacement=new DhGroundObjectBuilt((Long)get("generation"),0,2,new long[]{0},List.of(p1.parts.get(0),p2.parts.get(0)));
        Map<Long,Long> versions=get("VERSIONS");versions.put(0L,2L);set("ready",replacement);
        VertexBuffer.FAIL_AT=VertexBuffer.UPLOADS+2;
        DhGroundObjectClient.uploadStep();
        check(live().get(0L)==before&&count()==1,"partial upload cannot publish new coverage or retire old VBO");
        DhGroundObjectClient.uploadStep();
        check(live().get(0L)==before&&!before.parts.get(0).buffer().closed(),"second-part upload failure keeps complete prior group");
        check((Boolean)get("uploadBlocked"),"ambiguous upload ownership is quarantined instead of double releasing");

        long obsolete=token();DhGroundObjectClient.forget();step(Vec3.ZERO);
        DhGroundObjectClient.accept("minecraft:overworld",1,obsolete,ObjectGeometryReview.flat(0,0,10,1));
        check(((Map<?,?>)get("CACHE")).isEmpty()&&count()==0,"old subscription cannot repopulate a reset client");
        DhGroundObjectClient.accept("other:dimension",1,token(),ObjectGeometryReview.flat(0,0,10,1));
        check(((Map<?,?>)get("CACHE")).isEmpty(),"wrong dimension packet is rejected");

        reset();accept(ObjectGeometryReview.flat(0,0,1,0x998877));pump(Vec3.ZERO,()->count()==1);
        DhGroundObjectLive retained=live().get(0L);long oldToken=token();
        for(int move=1;move<=16;move++)for(int t=0;t<40;t++)step(new Vec3(move*32,0,0));
        check(token()>=oldToken+2,"ordinary heartbeats cannot erase cumulative 256-block resubscription distance");
        check(live().get(0L)==retained,"soft subscription replay preserves already live same-world geometry");
        for(int i=1;i<DhGroundNetwork.CHANNEL.times.size();i++)check(DhGroundNetwork.CHANNEL.times.get(i)-DhGroundNetwork.CHANNEL.times.get(i-1)>=10,"demand changes obey server minimum interval");
        int messages=DhGroundNetwork.CHANNEL.sent.size();
        for(int t=0;t<40;t++)step(new Vec3(512+t*80,0,0));
        check(DhGroundNetwork.CHANNEL.sent.size()-messages<=4,"fast flight coalesces changing subscriptions");
        for(int i=1;i<DhGroundNetwork.CHANNEL.times.size();i++)check(DhGroundNetwork.CHANNEL.times.get(i)-DhGroundNetwork.CHANNEL.times.get(i-1)>=10,"fast subscription packets cannot be silently throttled by the server");

        reset();accept(ObjectGeometryReview.flat(0,0,1,1));pump(Vec3.ZERO,()->count()==1);
        Map<Long,DhGroundObjectChunk> cache=get("CACHE");versions=get("VERSIONS");
        long farGroup=DhGroundObjectChunk.key(10,0);
        DhGroundObjectChunk far=ObjectGeometryReview.flat(40,0,1,0x774422);
        cache.put(far.key(),far);versions.put(farGroup,100L);
        live().put(farGroup,new DhGroundObjectLive(farGroup,new long[]{far.key()},List.of(),DhGroundObjectClient.MAX_GPU_BYTES));
        set("gpuBytes",DhGroundObjectClient.MAX_GPU_BYTES+live().get(0L).bytes);
        DhGroundObjectBuilt candidate=new DhGroundObjectBuilt((Long)get("generation"),0,1,new long[]{0},List.of());
        Method room=DhGroundObjectClient.class.getDeclaredMethod("makeRoom",DhGroundObjectBuilt.class);room.setAccessible(true);
        check((Boolean)room.invoke(null,candidate),"near candidate can evict a farther GPU group");
        check(!live().containsKey(farGroup)&&((Set<?>)get("WAITING_ROOM")).contains(farGroup),"GPU eviction retains a pending residency state");
        pump(new Vec3(640,0,0),()->{try{return live().containsKey(farGroup);}catch(Exception e){throw new RuntimeException(e);}});
        check(live().get(farGroup).parts.size()==1,"moving back rebuilds from cached equal revision without any new packet");

        long waitingGroup=DhGroundObjectChunk.key(20,0);
        DhGroundObjectChunk waiting=ObjectGeometryReview.flat(80,0,1,0x55AA44);
        cache.put(waiting.key(),waiting);versions.put(waitingGroup,200L);
        ((Set<Long>)get("WAITING_ROOM")).add(waitingGroup);
        accept(ObjectGeometryReview.chunk(40,0,2,(x,z)->List.of()));
        pump(new Vec3(640,0,0),()->{try{return live().containsKey(waitingGroup);}catch(Exception e){throw new RuntimeException(e);}});
        check(live().get(waitingGroup).parts.size()==1,"smaller committed geometry wakes cached waiting groups without camera movement");

        reset();DhGroundConfig.RADIUS=4096;for(int i=0;i<11;i++)step(Vec3.ZERO);set("sessionEpoch",1L);cache=get("CACHE");
        for(int x=-32;x<32;x++)for(int z=-32;z<32;z++){
            DhGroundObjectChunk c=ObjectGeometryReview.chunk(x,z,1,(a,b)->List.of());cache.put(c.key(),c);
        }
        set("cpuBytes",4096L*(64+257*4));
        accept(ObjectGeometryReview.chunk(200,0,1,(x,z)->List.of()));
        check(cache.containsKey(DhGroundObjectChunk.key(0,0))&&!cache.containsKey(DhGroundObjectChunk.key(200,0)),"far incoming packets cannot FIFO-evict the nearer city at cache capacity");
        check(cache.size()==4096&&(Long)get("cpuBytes")<=DhGroundObjectClient.MAX_CPU_BYTES,"snapshot count and bytes stay bounded");
        DhGroundDhCoverageAtlas nearAtlas=new DhGroundDhCoverageAtlas();
        nearAtlas.update(new int[]{-512,-512,512, -512,0,512, 0,-512,512, 0,0,512},4,4096,0,4);
        DhGroundObjectClient.priorityCoverage(nearAtlas,Vec3.ZERO,0,32);
        accept(ObjectGeometryReview.chunk(200,0,1,(x,z)->List.of()));
        check(cache.containsKey(DhGroundObjectChunk.key(200,0)),"compiled near coverage cannot monopolize CPU snapshots and reject the visible outer ring");
        long beforeCoverageReplay=token();
        DhGroundDhCoverageAtlas noOwners=new DhGroundDhCoverageAtlas();noOwners.update(new int[0],0,4096,0,0);
        DhGroundObjectClient.priorityCoverage(noOwners,Vec3.ZERO,0,32);
        for(int i=0;i<11;i++)step(Vec3.ZERO);
        check(token()==beforeCoverageReplay,"ordinary R/G fingerprint changes cannot continuously restart the server's far scan");
        DhGroundObjectClient.priorityCoverage(noOwners,Vec3.ZERO,0,16);
        for(int i=0;i<11;i++)step(Vec3.ZERO);
        check(token()>beforeCoverageReplay&&cache.containsKey(DhGroundObjectChunk.key(200,0)),"global view-distance shrink replays discarded hidden chunks without moving or clearing known CPU data");
        long stableToken=token();
        noOwners.update(new int[]{0,0,16},1,4096,0,0);DhGroundObjectClient.priorityCoverage(noOwners,Vec3.ZERO,0,16);
        for(int i=0;i<41;i++)step(Vec3.ZERO);
        check(token()==stableToken,"B-only ownership churn does not repeatedly resubscribe");

        reset();set("sessionEpoch",1L);cache=get("CACHE");versions=get("VERSIONS");
        for(int x=-8;x<8;x++)for(int z=-6;z<6;z++){
            long key=DhGroundObjectChunk.key(x,z);DhGroundObjectChunk c=ObjectGeometryReview.flat(x*4,z*4,1,0x112233);
            cache.put(c.key(),c);versions.put(key,1L);
            live().put(key,new DhGroundObjectLive(key,new long[]{c.key()},List.of(),4096));
        }
        set("gpuBytes",192L*4096);DhGroundObjectClient.priorityCoverage(nearAtlas,Vec3.ZERO,0,32);
        long outer=DhGroundObjectChunk.key(9,0);DhGroundObjectChunk c=ObjectGeometryReview.flat(36,0,1,0xFF2200);
        cache.put(c.key(),c);versions.put(outer,1L);members=new DhGroundObjectChunk[16];members[0]=c;
        set("ready",DhGroundObjectMeshBuild.build((Long)get("generation"),outer,1,members,()->false));
        DhGroundObjectClient.uploadStep();
        check(live().size()==192&&live().containsKey(outer),"RD32: outer-ring object becomes resident although all 192 closer groups are already drawn by vanilla");
        Method externallyOwned=DhGroundObjectClient.class.getDeclaredMethod("externallyOwned",int.class,int.class);externallyOwned.setAccessible(true);
        DhGroundDhCoverageAtlas dhAtlas=new DhGroundDhCoverageAtlas();dhAtlas.update(new int[]{0,0,1024},1,4096,1,0);
        DhGroundObjectClient.priorityCoverage(dhAtlas,Vec3.ZERO,32,32);
        check((Boolean)externallyOwned.invoke(null,0,0),"current DH upload proof inside its radius may lower duplicate object's priority");
        check(!(Boolean)externallyOwned.invoke(null,1,1),"a chunk crossing DH radius is not treated as fully hidden");
        DhGroundObjectClient.priorityCoverage(dhAtlas,Vec3.ZERO,0,32);
        check(!(Boolean)externallyOwned.invoke(null,0,0),"inactive DH cannot lower priority merely because data exists");
        DhGroundObjectClient.priorityCoverage(null,null,0,-1);
        check(!(Boolean)externallyOwned.invoke(null,0,0),"unknown external coverage leaves objects eligible");

        reset();long priorToken=token();accept(ObjectGeometryReview.flat(0,0,1,1));step(Vec3.ZERO);DhGroundObjectClient.forget();
        Thread.sleep(30);step(Vec3.ZERO);
        check(count()==0&&live().isEmpty()&&token()>priorToken,"retired world worker cannot publish stale geometry/coverage");
        accept(ObjectGeometryReview.flat(0,0,1,1));pump(Vec3.ZERO,()->count()==1);
        long beforeReload=token();DhGroundObjectLive preReload=live().get(0L);int closedBeforeReload=VertexBuffer.CLOSED;
        DhGroundObjectClient.resourceReloaded();
        check(live().get(0L)==preReload&&VertexBuffer.CLOSED==closedBeforeReload,"resource reload callback only schedules retirement");
        step(Vec3.ZERO);
        check(live().isEmpty()&&token()>beforeReload&&preReload.parts.get(0).buffer().closed(),"next client tick invalidates old reload generation and retires old VBOs");
        for(int i=0;i<11;i++)step(Vec3.ZERO);
        check(DhGroundNetwork.CHANNEL.sent.get(DhGroundNetwork.CHANNEL.sent.size()-1).subscription()==token(),"resource reload resubscribes with the new token");
        DhGroundObjectClient.accept("minecraft:overworld",1,beforeReload,ObjectGeometryReview.flat(0,0,5,1));
        check(((Map<?,?>)get("CACHE")).isEmpty(),"old pre-reload packets cannot restore retired geometry");
        accept(ObjectGeometryReview.flat(0,0,1,1));step(Vec3.ZERO);DhGroundObjectClient.resourceReloaded();step(Vec3.ZERO);Thread.sleep(30);
        check(count()==0&&live().isEmpty()&&get("completed")==null,"resource reload rejects worker results queued by the old generation");
        DhGroundConfig.ENABLED=false;for(int i=0;i<11;i++)step(Vec3.ZERO);
        check(count()==0&&live().isEmpty(),"disable removes object ownership and geometry");
        check(!DhGroundNetwork.CHANNEL.sent.get(DhGroundNetwork.CHANNEL.sent.size()-1).enabled(),"disable explicitly retires the server lease");
        DhGroundObjectClient.forget();
        System.out.println("ObjectClientReview PASS "+checks+" lifecycle/subscription/residency/fault-injection assertions; Minecraft/GL boundaries are fixtures");
    }
}
