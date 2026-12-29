package com.yourname.radaraddon.cannon;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Isolated TK-017 only. Runs the production manager on the real server thread, without a gun or network driver. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CannonFlightProbe {
    private static final boolean ACTIVE=Boolean.getBoolean("cannon20.perf") && System.getProperty("tk017.slot")!=null;
    private static final int WARM=100, N=320;
    private static final AircraftCannonProfile GUN=AircraftCannonProfile.HEAVY;
    private static final Vec3 V=new Vec3(GUN.speed(CannonAmmo.API),0,0);
    private static final long[] times=new long[N], ticks=new long[N];
    private static final Vec3[] positions=new Vec3[12];
    private static int age,step,loads;
    private static long startTime;
    private static boolean done, measuring;
    private static Path home;
    private static AutocannonBallisticsManager manager;

    private static void check(boolean ok,String why) { if(!ok) throw new AssertionError(why); }
    @SubscribeEvent public static void load(ChunkEvent.Load e) {
        if (measuring && e.getLevel() instanceof ServerLevel) ++loads;
    }
    private static void setup(ServerLevel level) throws Exception {
        String id=System.getProperty("tk017.clientId","");
        home=Path.of("/tmp/tk017_pool/clients").resolve(id);
        check(id.matches("[a-f0-9]{32}") && home.resolve("saves/tk017").equals(
                level.getServer().getWorldPath(LevelResource.ROOT).toRealPath()),"private world only");
        manager=new AutocannonBallisticsManager(level);
        BlockPos p=level.players().get(0).blockPosition();
        int cx=p.getX()>>4, cz=p.getZ()>>4, y=level.getMaxBuildHeight()-32;
        var source=level.getChunkSource();
        int x=cx+1;
        while(x-cx<64 && source.getChunkNow(x,cz)!=null) x++;
        check(x>cx && x-cx<64 && source.getChunkNow(x+1,cz)==null,"need absent columns");
        int edge=x*16, z=cz*16+8;
        BlockPos plate=new BlockPos(edge-8,y,z);
        var chunk=source.getChunkNow(x-1,cz);
        check(chunk!=null && chunk.getBlockState(plate).isAir(),"loaded empty target");
        for(int i=0;i<12;i++) positions[i]=new Vec3(cx*16+1,y+.5,cz*16+1.2+i*1.2);
        var before=chunk.getBlockState(plate);
        check(level.setBlock(plate,Blocks.BEDROCK.defaultBlockState(),2),"install target");
        try {
            int bottom=level.getMinBuildHeight();
            measuring=true;
            AutocannonShot outbound=manager.launch(new Vec3(edge-3.5,y+.5,z+.5),V,0,null,GUN,CannonAmmo.API,false);
            for(int t=1;t<=GUN.lifetime();t++) {
                check(manager.advance(manager,bottom)==(t==GUN.lifetime()?0:1),"outbound lifetime");
                check(outbound.tickCount==t,"frozen in absent column");
            }
            check(outbound.position().x>edge+290 && outbound.isRemoved(),"lifetime after exit");
            var inbound=manager.launch(new Vec3(edge+22.5,y+.5,z+.5),V.scale(-1),0,null,GUN,CannonAmmo.APDS,false);
            for(int t=0;t<8 && !inbound.isRemoved();t++) manager.advance(manager,bottom);
            check(inbound.isRemoved() && inbound.tickCount==4 && Math.abs(inbound.position().x-(edge-7))<1e-5,
                "missed plate "+inbound.position()+" age="+inbound.tickCount);
            check(loads==0 && source.getChunkNow(x,cz)==null && source.getChunkNow(x+1,cz)==null,"load on contact");
            System.out.printf(Locale.ROOT,"CFLIGHT_EDGE PASS edge=%d outward=%.4f age=%d inbound=%.4f age=%d type=%s loadEvents=%d%n",
                edge,outbound.position().x,outbound.tickCount,inbound.position().x,inbound.tickCount,inbound.ammoType(),loads);
        } finally { measuring=false; level.setBlock(plate,before,2); }
    }

    private static void stats(String tag,long[] samples) {
        Arrays.sort(samples);
        System.out.printf(Locale.ROOT,"CFLIGHT_%s n=%d mean=%.4fms p95=%.4fms p99=%.4fms max=%.4fms >50ms=%d%n",
            tag,N,Arrays.stream(samples).average().orElseThrow()/1e6,samples[(int)Math.ceil(.95*N)-1]/1e6,
            samples[(int)Math.ceil(.99*N)-1]/1e6,samples[N-1]/1e6,Arrays.stream(samples).filter(t->t>50000000).count());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent e) throws Exception {
        if(!ACTIVE || done) return;
        if(e.phase==TickEvent.Phase.START){startTime=System.nanoTime();return;}
        var level=e.getServer().overworld();
        if(level.players().isEmpty() || ++age<80) return;
        if(manager==null) { setup(level); return; }
        final int k=step++;
        int bottom=level.getMinBuildHeight();
        long start=System.nanoTime();
        measuring=true;
        int live;
        try {
            if(k<WARM+N) for(Vec3 at:positions) for(int i=0;i<GUN.volley;i++)
                check(manager.launch(at,V,0,null,GUN,CannonAmmo.API,false)!=null,"launch");
            live=manager.advance(manager,bottom);
        } finally { measuring=false; }
        long end=System.nanoTime();
        if(k>=WARM && k<WARM+N) {
            check(live==36*39,"unexpected contact or drop at "+k+" live="+live);
            times[k-WARM]=end-start; ticks[k-WARM]=end-startTime;
        }
        if(k==WARM+N+38){
            check(live==0 && loads==0,"leak or stream loads "+live+" / "+loads);
            stats("MANAGER",times);stats("SERVER",ticks);
            System.out.println("CFLIGHT_DONE PASS guns=12 rate=3600 steps=1440 warm="+WARM+" drain=39 active="+live+" loadEvents="+loads);
            Files.move(Files.writeString(home.resolve("cannonperf.tmp"),"PASS"),home.resolve("cannonperf.done"),StandardCopyOption.ATOMIC_MOVE);
            done=true;
        }
    }
}
