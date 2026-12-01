package hsebench;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class GroundCase {
    static final boolean ON=Boolean.getBoolean("chunk.groundCase");
    static ServerPlayer ground;
    static GroundConnection connection;
    static final List<String> rows=new ArrayList<>();
    static boolean saved,failed;
    @SubscribeEvent(priority=EventPriority.HIGH) public static void save(TickEvent.ClientTickEvent e)throws Exception{
        if(ON&&e.phase==TickEvent.Phase.END&&TransitionFlight.done&&!saved){saved=true;Files.write(TransitionFlight.OUT.resolve("ground-player.csv"),rows);}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void tick(TickEvent.ServerTickEvent e)throws Exception{
        if(!ON||failed||e.phase!=TickEvent.Phase.END||TransitionFlight.latest==null)return;
        try{step();}catch(Throwable ex){failed=true;rows.add("ERROR "+ex);ex.printStackTrace();}
    }
    static void step()throws Exception{
        var t=TransitionFlight.latest;
        if(TransitionFlight.done)return;
        if(ground==null){
            var world=TransitionFlight.world;var server=world.m_7654_();
            var origin=Airframe.start;
            var chunk=world.m_7726_().m_7131_(origin.m_123341_()>>4,origin.m_123343_()>>4);
            Airframe.require(chunk!=null,"ground witness needs the already loaded origin");
            int height=chunk.m_5885_(Heightmap.Types.MOTION_BLOCKING,origin.m_123341_()&15,origin.m_123343_()&15)+1;
            ground=new ServerPlayer(server,world,new com.mojang.authlib.GameProfile(new UUID(0,2),"GroundBench"));
            connection=new GroundConnection();
            server.m_6846_().m_11261_(connection,ground);
            ground.m_143403_(GameType.CREATIVE);ground.m_20242_(true);ground.m_20331_(true);
            ground.m_8999_(world,origin.m_123341_()+8.5,height+1,origin.m_123343_()+8.5,0,0);
            rows.add("worldTick,phase,players,worldPlayerEntities,connected,delivered,forgotten,retained,expected13,missing13,nativeViewExpected,nativeViewMissing,groundState,pilotState");
        }
        connection.acknowledge();
        if(t.worldTick()%20!=0)return;
        var c=ground.m_8965_();int missing=0,expected=0,nativeExpected=0,nativeMissing=0;
        for(int dz=-14;dz<=14;dz++)for(int dx=-14;dx<=14;dx++)if(net.minecraft.server.level.ChunkMap.m_200878_(c.m_123170_()+dx,c.m_123222_()+dz,c.m_123170_(),c.m_123222_(),13)){
            boolean absent=!connection.chunks.contains(net.minecraft.world.level.ChunkPos.m_45589_(c.m_123170_()+dx,c.m_123222_()+dz));
            nativeExpected++;if(absent)nativeMissing++;
            if(Math.max(Math.abs(dx),Math.abs(dz))<=13){expected++;if(absent)missing++;}
        }
        String gs="baseline13",ps="baseline13";
        try{var method=Class.forName("com.yourname.radaraddon.world.FlightChunkRadius").getMethod("status",ServerPlayer.class);gs=method.invoke(null,ground).toString();ps=method.invoke(null,TransitionFlight.world.m_6907_().get(0)).toString();}catch(ClassNotFoundException baseline){}
        rows.add(t.worldTick()+","+TransitionFlight.stage(t.phase())+","+TransitionFlight.world.m_7654_().m_6846_().m_11314_().size()+","+TransitionFlight.world.m_6907_().size()+","+connection.connected+","+connection.deliveries+","+connection.forgets+","+connection.chunks.size()+","+expected+","+missing+","+nativeExpected+","+nativeMissing+","+gs+","+ps);
    }
}
