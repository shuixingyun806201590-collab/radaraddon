package com.yourname.radaraddon.dhground.client;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.mojang.blaze3d.vertex.VertexBuffer;
import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
/** Real production state machines; fake GL counts/uploads with deterministic failure injection. */
public final class LifecycleV2Checks {
    static int checks;static final Minecraft MC=Minecraft.getInstance();
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);checks++;}
    @SuppressWarnings("unchecked") static <T>T get(Class<?> c,String n)throws Exception{Field f=c.getDeclaredField(n);f.setAccessible(true);return (T)f.get(null);}
    static void set(Class<?> c,String n,Object value)throws Exception{Field f=c.getDeclaredField(n);f.setAccessible(true);f.set(null,value);}
    static Object invoke(Class<?> c,String n,Class<?>[]types,Object...values)throws Exception{Method m=c.getDeclaredMethod(n,types);m.setAccessible(true);return m.invoke(null,values);}
    static DhGroundObjectChunk flat(int x,int z,long rev){int[]o=new int[257],rgb=new int[256];short[]b=new short[256],t=new short[256];byte[]k=new byte[256];for(int i=0;i<256;i++){o[i]=i;b[i]=-64;t[i]=64;rgb[i]=0x557733;k[i]=1;}o[256]=256;return new DhGroundObjectChunk(x,z,-64,320,rev,o,b,t,rgb,k);}
    static void tick(Vec3 at){DhGroundObjectClient.tick(MC,at);}
    static long token()throws Exception{return get(DhGroundObjectClient.class,"subscription");}
    static int ownership(int x,int z){int n=DhGroundObjectClient.prepareCoverage(Vec3.ZERO);int[]r=new int[n*3];DhGroundObjectClient.copyCoverage(r,0);DhGroundDhCoverageAtlas a=new DhGroundDhCoverageAtlas();a.update(r,n,4096,0,0,DhGroundObjectClient.fineCoverageCount(),DhGroundObjectCoarse.surfaceCoverage());return a.owners(x,z);}
    static void pumpUntil(java.util.function.BooleanSupplier done)throws Exception{long end=System.nanoTime()+8_000_000_000L;while(!done.getAsBoolean()&&System.nanoTime()<end){tick(Vec3.ZERO);for(int i=0;i<4;i++)DhGroundObjectClient.uploadStep();Thread.sleep(1);}check(done.getAsBoolean(),"bounded workers and four-slot upload lane make progress");}
    static void batchEviction() {
        var random=new Random(1903);
        var cache=new LinkedHashMap<DhGroundObjectChunk,Double>();
        for(int i=0;i<256;i++)cache.put(flat(i,0,1),(double)random.nextInt(32));
        var victims=new DhGroundObjectVictims();
        for(int i=0;i<512;i++){
            if(victims.empty())cache.forEach(victims::offer);
            double incoming=random.nextInt(40);
            double worst=incoming;
            DhGroundObjectChunk expected=null;
            for(var e:cache.entrySet())if(e.getValue()>=worst){worst=e.getValue();expected=e.getKey();}
            check(victims.take(incoming)==expected,"batch eviction differs from full scan");
            if(expected==null)continue;
            cache.remove(expected);
            var next=flat(i,1,1);
            cache.put(next,incoming);
            victims.admitted(next,incoming);
            if((i&31)==31)victims.clear();
        }
    }
    static void inFlight() throws Exception {
        var gate = new DhGroundObjectFirstPage();
        gate.begin(8, 40, true);
        check(gate.current(8,40,41L) && !gate.current(8,39,41L), "one additive first snapshot");
        gate.invalidate(7);
        check(gate.current(8,40,42L) && !gate.current(8,40,null), "unrelated changes and prune");
        gate.invalidate(8);
        check(!gate.current(8,40,43L), "destructive change cancels snapshot");
        gate.begin(8,44,false);
        check(!gate.current(8,44,45L), "never relax replacement checks");
        gate.begin(8,46,true); gate.clear();
        check(!gate.current(8,46,47L), "reset cancels pending snapshot");

        var scan = new com.yourname.radaraddon.dhground.DhGroundObjectFlightScan();
        var approach = new DhGroundObjectApproach();
        long page = DhGroundObjectChunk.key(-7,-1);
        scan.position(-1040,-32,false); scan.position(-1024,-32,true);
        check(scan.distantPage(-7,-1),"first read ahead");
        approach.remember(page,0x8001,100);
        check(approach.take(scan,2,120,200)==DhGroundObjectApproach.NONE,"no immediate far re-read");
        for(int x=-1008;x<=-672;x+=16)scan.position(x,-32,true);
        check(approach.take(scan,2,105,200)==DhGroundObjectApproach.NONE,"minimum retry age");
        check(approach.take(scan,3,124,200)==DhGroundObjectApproach.NONE,"reserved opportunity");
        check(approach.take(scan,6,125,200)==page,"miss on approach");
        check(approach.selected(0,300,200) && approach.selected(15,300,200)
                && !approach.selected(1,300,200) && !approach.selected(0,301,200),"only original missing columns");
        check(approach.take(scan,10,130,200)==DhGroundObjectApproach.NONE,"one retry");
        approach.remember(page,1,130);
        check(approach.take(scan,14,330,200)==DhGroundObjectApproach.NONE,"expired token");
        approach.remember(page,1,330); approach.clear();
        check(approach.take(scan,18,360,200)==DhGroundObjectApproach.NONE,"world isolation");

        tick(Vec3.ZERO);
        Object conn=MC.getConnection().getConnection();
        check(DhGroundObjectClient.acceptImported(MC.level,conn,flat(0,0,1)),"admit first column");
        tick(Vec3.ZERO); // start the real workers, do not publish yet
        check(DhGroundObjectClient.acceptImported(MC.level,conn,flat(1,0,1)),"add sibling before upload");
        pumpUntil(()->ownership(0,0)==12 && ownership(1,0)==12);
        DhGroundObjectFirstPage fine=get(DhGroundObjectClient.class,"FIRST");
        check(fine.partial()>0 && DhGroundObjectCoarse.earlyCommits()>0,"both first snapshots publish and refine");
        DhGroundObjectClient.forget();
    }
    public static void main(String[]args)throws Exception{
        inFlight();
        batchEviction();
        check(DhGroundObjectClient.advanceFrame(131,1000),"first frame advances");
        for(int tick=1;tick<10;tick++)
            check(!DhGroundObjectClient.advanceFrame(131,1000+tick*1000000L),"catch-up ticks share one frame budget");
        check(DhGroundObjectClient.advanceFrame(132,12000000),"new visible frame unblocks");
        check(DhGroundObjectClient.advanceFrame(132,112000000),"missing sky callback cannot stall source");
        tick(Vec3.ZERO);Object conn=MC.getConnection().getConnection();ClientLevel initial=MC.level;
        check(!DhGroundObjectClient.acceptImported(new ClientLevel(),conn,flat(0,0,1)),"DH result from another world rejected");
        check(!DhGroundObjectClient.acceptImported(initial,new Object(),flat(0,0,1)),"DH result from another connection rejected");
        MC.MAIN_THREAD=false;check(!DhGroundObjectClient.acceptImported(initial,conn,flat(0,0,1)),"DH handoff cannot mutate client state off-thread");MC.MAIN_THREAD=true;
        check(DhGroundObjectClient.acceptImported(initial,conn,flat(0,0,1)),"current DH full snapshot accepted");
        pumpUntil(()->ownership(0,0)==12);
        Map<Long,DhGroundObjectChunk> cache=get(DhGroundObjectClient.class,"CACHE");cache.remove(0L);
        check(!DhGroundObjectClient.hasObserved(0,0),"near DH-only coarse record requests missing fine again");
        check(DhGroundObjectClient.acceptImported(initial,conn,flat(0,0,1)),"identical DH revision restores evicted fine snapshot");
        check(DhGroundObjectClient.hasObserved(0,0),"restored fine snapshot stops repeat imports");
        DhGroundObjectCoarse.accept(flat(100,0,1),false,Vec3.ZERO);
        check(DhGroundObjectClient.hasObserved(100,0),"distant retained coarse is adequate until approaching");
        tick(new Vec3(1600,0,0));check(!DhGroundObjectClient.hasObserved(100,0),"moving toward a former distant DH record enables detail import");tick(Vec3.ZERO);
        DhGroundObjectClient.accept("minecraft:overworld",5,token(),flat(0,0,2));
        check(!DhGroundObjectClient.acceptImported(initial,conn,flat(0,0,999)),"unrelated DH revision cannot replace server authority");
        pumpUntil(()->ownership(0,0)==12);
        Map<Long,DhGroundObjectLive> fineLive=get(DhGroundObjectClient.class,"LIVE");DhGroundObjectLive old=fineLive.remove(0L);
        invoke(DhGroundObjectClient.class,"retire",new Class[]{DhGroundObjectLive.class},old);
        check(ownership(0,0)==8,"fine GPU eviction retains complete real coarse A ownership");
        Map<Long,Integer> steps=get(DhGroundObjectCoarse.class,"STEPS");steps.put(0L,32);
        Map<Long,Long> version=get(DhGroundObjectClient.class,"VERSIONS");long generation=get(DhGroundObjectClient.class,"generation");
        DhGroundObjectChunk[] source=new DhGroundObjectChunk[16];source[0]=flat(0,0,2);
        byte[] sourceAuthority=new byte[source.length];sourceAuthority[0]=DhGroundObjectProof.SERVER;
        DhGroundObjectBuilt candidate=DhGroundObjectMeshBuild.build(generation,0,version.get(0L),source,()->false,Map.of(),sourceAuthority);
        set(DhGroundObjectClient.class,"ready",candidate);
        boolean uploaded=(Boolean)invoke(DhGroundObjectClient.class,"uploadFineStep",new Class[]{});
        check(!uploaded&&ownership(0,0)==8,"wide parent stays complete while fine waits for per-chunk seam geometry");
        Set<Long> fineParents=get(DhGroundObjectCoarse.class,"FINE_PARENTS");check(fineParents.contains(0L),"pending fine registers a parent quota exemption");
        pumpUntil(()->ownership(0,0)==12);
        check(steps.get(0L)<=16,"fine publishes only after a seam-capable parent commits");
        DhGroundObjectCoarse.accept(flat(0,1,3),true,Vec3.ZERO);pumpUntil(()->(ownership(0,1)&8)!=0);
        Map<Long,DhGroundObjectCoarseChunk> retained=get(DhGroundObjectCoarse.class,"CACHE");retained.remove(DhGroundObjectChunk.key(0,1));
        DhGroundDhCoverageAtlas external=new DhGroundDhCoverageAtlas();external.update(new int[]{0,0,16},1,4096,0,1);
        DhGroundObjectClient.priorityCoverage(external,Vec3.ZERO,0,8);DhGroundObjectCoarse.prepareCoverage(Vec3.ZERO);
        int draws=DhGroundObjectCoarse.draw(new net.minecraft.client.renderer.ShaderInstance(),new org.joml.Matrix4f(),new org.joml.Matrix4f(),Vec3.ZERO,true,false,false,0,0);
        check(draws>0,"DH/vanilla skip checks published members, including CPU-evicted chunks, rather than hiding the whole page");
        DhGroundObjectClient.priorityCoverage(null,null,0,-1);
        Map<Long,DhGroundObjectLive> coarseLive=get(DhGroundObjectCoarse.class,"LIVE");DhGroundObjectLive before=coarseLive.get(0L);
        Map<Long,Long> coarseVersion=get(DhGroundObjectCoarse.class,"VERSIONS");long coarseGeneration=get(DhGroundObjectCoarse.class,"generation");
        DhGroundObjectCoarseChunk[] incomplete=new DhGroundObjectCoarseChunk[256];incomplete[1]=new DhGroundObjectCoarseChunk(flat(0,1,3),true);
        DhGroundObjectBuilt partial=DhGroundObjectMeshBuild.coarse(coarseGeneration,0,coarseVersion.get(0L),incomplete,()->false,Map.of(),16);
        set(DhGroundObjectCoarse.class,"ready",partial);set(DhGroundObjectCoarse.class,"readyStep",16);DhGroundObjectCoarse.uploadStep();
        check(coarseLive.get(0L)==before&&ownership(0,0)==12,"CPU sample eviction cannot replace complete GPU truth with a partial page and expose an old mountain");
        DhGroundObjectCoarseChunk[] page=new DhGroundObjectCoarseChunk[256];page[0]=new DhGroundObjectCoarseChunk(flat(0,0,3),true);page[1]=new DhGroundObjectCoarseChunk(flat(0,1,3),true);
        DhGroundObjectBuilt bad=DhGroundObjectMeshBuild.coarse(coarseGeneration,0,coarseVersion.get(0L),page,()->false,Map.of(),16);
        set(DhGroundObjectCoarse.class,"ready",bad);set(DhGroundObjectCoarse.class,"readyStep",16);VertexBuffer.FAIL_AT=VertexBuffer.UPLOADS+1;
        DhGroundObjectCoarse.uploadStep();check(coarseLive.get(0L)==before&&ownership(0,0)==12,"GPU failure keeps previous complete coarse page and all ownership");
        check((Boolean)get(DhGroundObjectCoarse.class,"blocked"),"failed GL lane quarantines until reset");VertexBuffer.FAIL_AT=-1;
        long oldToken=token();MC.level=new ClientLevel();tick(Vec3.ZERO);
        check(ownership(0,0)==0&&!DhGroundObjectCoarse.hasData(),"world switch clears both levels and retired pending data");
        check(!DhGroundObjectClient.acceptImported(initial,conn,flat(0,0,1000)),"delayed old-world result stays rejected");
        DhGroundObjectClient.accept("minecraft:overworld",6,oldToken,flat(0,0,4));check(ownership(0,0)==0,"retired subscription cannot recreate ownership");
        check(!(Boolean)get(DhGroundObjectCoarse.class,"blocked"),"world reset releases GPU quarantine");
        DhGroundObjectClient.forget();System.out.println("LifecycleV2Checks PASS "+checks+" source/refinement/atomic-parent/failure/world/subscription assertions; GL/network/model are explicit boundaries");
    }
}
