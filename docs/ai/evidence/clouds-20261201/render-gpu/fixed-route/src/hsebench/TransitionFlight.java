package hsebench;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ChunkDemand;
import com.yourname.radaraddon.world.ChunkDemandWorld;
import com.yourname.radaraddon.world.RiderChunkGate;
import java.io.BufferedWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import jdk.jfr.Event;
import jdk.jfr.Name;
import jdk.jfr.Label;
import jdk.jfr.StackTrace;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod("hsebenchprobe")
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public class TransitionFlight {
    static final Path OUT=Path.of(System.getProperty("transition.out","."));
    static final int MAX_TICKS=15000, MAX_FRAMES=131072;
    static final long[] frameNano=new long[MAX_FRAMES], frameState=new long[MAX_FRAMES];
    static final long[] frameWorld=new long[MAX_FRAMES]; static final byte[] frameCamera=new byte[MAX_FRAMES];
    static final TickRow[] ticks=new TickRow[MAX_TICKS];
    static final AtomicLong loads=new AtomicLong(), newChunks=new AtomicLong(), unloads=new AtomicLong();
    static final AtomicLong clientLoads=new AtomicLong(), clientUnloads=new AtomicLong();
    static volatile ServerLevel world;
    static volatile UUID seatUUID;
    static volatile boolean cameraReady;
    static volatile boolean done, active; static volatile long publishedWorld, publishedState;
    static volatile String result;
    static volatile TickRow latest;
    static boolean saved; static int age,routeTick=-1,frames,rows,previousPhase=-1;
    static long startNanos,firstEpoch,firstMono,firstBracket;
    static int freshFastTicks, measured;
    static long landingAt=-1;
    static double ground=Double.NaN;
    static volatile boolean stopped;
    static volatile int watchX,watchZ;
    static volatile boolean stableOnSurface, touchedSurface;
    static Map<?,?> demandWorlds; static ChunkDemandWorld demand;
    static boolean demandUnavailable;
    static long startWorldTime;
    @Name("radarbench.SpeedTransition") @Label("NOXES route phase or real rider gate change") @StackTrace(false)
    public static class Mark extends Event {public String phase; public long worldTick;public long monoNanos; public double distance; public double actualMps; public boolean tooFast;}
    record TickRow(long worldTick,int routeTick,int phase,long startNano,long endNano,
        double target,double actual,double x,double y,double z,double north,int fresh,int loaded,int ticking,int tooFast,int gate,
        long loadedTotal,long newTotal,long unloadedTotal,long clientLoad,long clientUnload,
        long held,long released,long heldView,long releasedView,int heldNow,int heldViewNow,int inFlight,int lookups,int atX,int atZ) {}
    static String stage(int p){return p<0?"setup":Route.NAMES[p];}
    static int phaseOf(long val){return (int)(val&255)-1;}
    static int tickOf(long val){return (int)(val>>8)-1;}
    static long state(int tick,int p){return (((long)tick+1)<<8)|(p+1);}
    static void beginClock(){
        long pre=System.nanoTime();firstEpoch=System.currentTimeMillis();long post=System.nanoTime();
        firstMono=pre+(post-pre)/2;firstBracket=post-pre;
    }
    static void mark(int p,long wt,double n,double speed,boolean fast){
        Mark m=new Mark();m.phase=stage(p);m.worldTick=wt;m.monoNanos=System.nanoTime();
        m.distance=n;m.actualMps=speed;m.tooFast=fast;m.commit();
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void start(TickEvent.ServerTickEvent event){
        if(event.phase==TickEvent.Phase.START)startNanos=System.nanoTime();
    }
    @SubscribeEvent public static void load(ChunkEvent.Load event){
        if(world==null||done)return;
        if(event.getLevel()==world){loads.incrementAndGet();if(event.isNewChunk())newChunks.incrementAndGet();}
        else if(event.getLevel()==Minecraft.m_91087_().f_91073_)clientLoads.incrementAndGet();
    }
    @SubscribeEvent public static void unload(ChunkEvent.Unload event){
        if(world==null||done)return;
        if(event.getLevel()==world)unloads.incrementAndGet();
        else if(event.getLevel()==Minecraft.m_91087_().f_91073_)clientUnloads.incrementAndGet();
    }
    static void getDemand() throws ReflectiveOperationException{
        if(demand!=null||demandUnavailable)return;
        if(demandWorlds==null){
            var f=ChunkDemand.class.getDeclaredField("BY_MANAGER");f.setAccessible(true);demandWorlds=(Map<?,?>)f.get(null);
        }
        for(var w:demandWorlds.values()) if(w instanceof ChunkDemandWorld cw&&cw.level==world){demand=cw;break;}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void serverTick(TickEvent.ServerTickEvent event){
        if(done||event.phase!=TickEvent.Phase.END||event.getServer().m_6982_())return;
        try {
            var server=event.getServer();var l=server.m_129783_();
            if(l.m_6907_().isEmpty()){if(world!=null)throw new IllegalStateException("rider left");return;}
            var p=l.m_6907_().get(0);
            watchX=p.m_8965_().m_123170_();watchZ=p.m_8965_().m_123222_();
            if(world==null){
                Airframe.require(l.m_6907_().size()==1&&Files.isDirectory(OUT)&&!Files.exists(OUT.resolve("session.txt")),"isolated run required");
                Airframe.require(server.m_129843_(LevelResource.f_78182_).toRealPath().equals(Path.of(System.getProperty("transition.world")).toRealPath()),"world path mismatch");
                Airframe.require(l.m_7328_()==742011,"wrong terrain seed");
                world=l;startWorldTime=l.m_46467_();beginClock();
            }
            Airframe.age=++age;
            if(age==20)Airframe.create(l,p);
            if(age>20&&Airframe.vehicle==null)Airframe.seat(l,p);
            if(age>=1100&&!active)throw new IllegalStateException("startup seat/camera timeout");
            if(age>14500||rows>=MAX_TICKS)throw new IllegalStateException("route timeout");
            if(Airframe.vehicle==null)return;
            Airframe.require(p.m_20202_()==Airframe.vehicle&&VsPhysics.shipId(VsPhysics.entityShip(p))==Airframe.shipId,"seat or VS ship lost");
            seatUUID=Airframe.vehicle.m_20148_();
            if(!active){
                if(age<80||!cameraReady||!Airframe.steerPlane(l))return;
                active=true;
            }
            Airframe.steerPlane(l);
            var at=Airframe.center();var vel=VsPhysics.linearVelocity(Airframe.ship);
            Airframe.require(at!=null&&vel!=null&&Double.isFinite(at.f_82481_)&&Math.abs(at.f_82479_-Airframe.start.m_123341_())<220,"no valid northbound hull");
            double n=Airframe.start.m_123343_()-at.f_82481_, sp=Math.hypot(vel.f_82479_,vel.f_82481_);
            int ph=Route.phase(n);
            if(ph>=1)++routeTick;
            var cell=BlockPos.m_274446_(at);
            int cx=cell.m_123341_()>>4,cz=cell.m_123343_()>>4;
            boolean fr=Airframe.freshAt(cell),loaded=l.m_7726_().m_7131_(cx,cz)!=null,ticking=l.m_143340_(cell),fast=RiderChunkGate.tooFast(p);
            if(ph==0&&n>=1024&&fr&&!loaded&&!ticking&&sp>=130)freshFastTicks++;
            if(ph>0&&previousPhase==0)Airframe.require(freshFastTicks>=10,"approach did not enter fresh unloaded terrain at speed");
            if(ph>=1&&ph<=8&&fr&&!loaded)measured++;
            if(!demandUnavailable)try{getDemand();}catch(ReflectiveOperationException failure){demandUnavailable=true;System.err.println("Chunk demand counters unavailable: "+failure);}
            double target=Route.target(n);
            Airframe.drive(target);
            if(ph==9){
                if(landingAt<0)landingAt=l.m_46467_();
                var chunk=l.m_7726_().m_7131_(cx,cz);
                if(chunk!=null){ground=chunk.m_5885_(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,cell.m_123341_()&15,cell.m_123343_()&15)+1;}
                if(Double.isFinite(ground)) {
                    if(at.f_82480_<ground+25)stopped=true;
                    if(stopped){target=0;Airframe.drive(0);}
                    double keel=VsPhysics.centerOfMassInShip(Airframe.ship).f_82480_-Airframe.localHull.f_82289_;
                    Airframe.landHeight(ground+keel-0.15);
                    touchedSurface=at.f_82480_-keel-ground<0.6;
                    stableOnSurface=stopped&&sp<1&&Math.abs(vel.f_82480_)<0.5&&touchedSurface;
                }
            }
            long wt=l.m_46467_();
            if(ph!=previousPhase||(rows>0&&ticks[rows-1].tooFast()!=(fast?1:0)))mark(ph,wt,n,sp,fast);
            var d=demand;
            ticks[rows++]=new TickRow(wt,routeTick,ph,startNanos,System.nanoTime(),target,sp,at.f_82479_,at.f_82480_,at.f_82481_,n,fr?1:0,loaded?1:0,ticking?1:0,fast?1:0,RiderChunkGate.fastPlayers(),loads.get(),newChunks.get(),unloads.get(),clientLoads.get(),clientUnloads.get(),d==null?-1:d.heldEver,d==null?-1:d.releasedEver,d==null?-1:d.heldViewEver,d==null?-1:d.releasedViewEver,d==null?-1:d.held.size(),d==null?-1:d.heldView.size(),d==null?-1:d.handedAt.size(),d==null?-1:d.askedThisTick,cx,cz);
            previousPhase=ph;latest=ticks[rows-1];
            if(ph==9 && l.m_46467_()-landingAt>=1000){Airframe.require(measured>=20,"no adequate cold terrain on measured route");finish("END");}
        } catch(Throwable ex){ex.printStackTrace();finish("ERROR "+ex);}
    }
    static void finish(String reason){
        result=reason;active=false;done=true;
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void frame(TickEvent.RenderTickEvent event){
        var tick=latest;
        if(event.phase!=TickEvent.Phase.START||done||!active||tick==null)return;
        if(frames==MAX_FRAMES){finish("ERROR frame buffer full");return;}
        var mc=Minecraft.m_91087_();var p=mc.f_91074_;var vehicle=p==null?null:p.m_20202_();
        frameNano[frames]=System.nanoTime();frameState[frames]=state(tick.routeTick(),tick.phase());frameWorld[frames]=tick.worldTick();
        frameCamera[frames]=(byte)(p!=null&&mc.m_91288_()==p&&vehicle!=null&&vehicle.m_20148_().equals(seatUUID)&&mc.f_91066_.m_92176_()==CameraType.THIRD_PERSON_BACK?1:0);frames++;
    }
    @SubscribeEvent public static void clientTick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.m_91087_();if(done){
            if(!saved){saved=true;try{write();}catch(Exception failure){failure.printStackTrace();}mc.m_91395_();}return;
        }
        var p=mc.f_91074_;if(seatUUID==null||p==null)return;
        if(mc.f_91066_.m_92176_()!=CameraType.THIRD_PERSON_BACK)mc.f_91066_.m_92157_(CameraType.THIRD_PERSON_BACK);
        var v=p.m_20202_();
        cameraReady=v!=null&&v.m_20148_().equals(seatUUID)&&mc.m_91288_()==p;
    }
    static void write() throws Exception{
        try(BufferedWriter w=Files.newBufferedWriter(OUT.resolve("ticks.csv"))){
            w.write("worldTick,routeTick,phase,startNano,endNano,targetMps,actualMps,x,y,z,north,freshRegion,chunkLoaded,chunkTicking,tooFast,fastPlayers,loads,newChunks,unloads,clientLoads,clientUnloads,heldEver,releasedEver,heldViewEver,releasedViewEver,heldNow,heldViewNow,handedOut,lookupsThisTick,cx,cz\n");
            for(int i=0;i<rows;i++){var t=ticks[i];w.write(String.format(Locale.ROOT,"%d,%d,%s,%d,%d,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d%n",t.worldTick,t.routeTick,stage(t.phase),t.startNano,t.endNano,t.target,t.actual,t.x,t.y,t.z,t.north,t.fresh,t.loaded,t.ticking,t.tooFast,t.gate,t.loadedTotal,t.newTotal,t.unloadedTotal,t.clientLoad,t.clientUnload,t.held,t.released,t.heldView,t.releasedView,t.heldNow,t.heldViewNow,t.inFlight,t.lookups,t.atX,t.atZ));}
        }
        try(BufferedWriter w=Files.newBufferedWriter(OUT.resolve("frames.csv"))){
            w.write("nano,serverTick,routeTick,phase,thirdPersonMounted,frameMs\n");
            for(int i=0;i<frames;i++){w.write(String.format(Locale.ROOT,"%d,%d,%d,%s,%d,%.5f%n",frameNano[i],frameWorld[i],tickOf(frameState[i]),stage(phaseOf(frameState[i])),frameCamera[i],i==0?0:(frameNano[i]-frameNano[i-1])/1e6));}
        }
        long pre=System.nanoTime(),epoch=System.currentTimeMillis(),post=System.nanoTime();
        Files.writeString(OUT.resolve("session.txt"),"result="+result+"\nseed=742011\nstartWorldTick="+startWorldTime+"\nepochMillis="+firstEpoch+"\nmonoNanos="+firstMono+"\nepochBracketNanos="+firstBracket+"\nendEpochMillis="+epoch+"\nendMonoNanos="+(pre+(post-pre)/2)+"\nendEpochBracketNanos="+(post-pre)+"\nrows="+rows+"\nframes="+frames+"\napproachFreshFastTicks="+freshFastTicks+"\nmeasuredFreshUnloadedTicks="+measured+"\n");
    }
}

