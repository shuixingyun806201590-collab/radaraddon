package hsebench;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class EntityWitness {
    static final boolean ON=Boolean.getBoolean("chunk.sentinel");
    static AlwaysTrackedStand serverEntity;
    static volatile int id=-1;
    public static long rendered;
    static final ArrayList<String> rows=new ArrayList<>();
    static final ArrayList<String> serverRows=new ArrayList<>();
    static boolean saved;
    public static void rendered(Entity e){if(ON && e.m_19879_()==id)rendered++;}
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void server(TickEvent.ServerTickEvent e){
        if(!ON || e.phase!=TickEvent.Phase.END || TransitionFlight.latest==null || TransitionFlight.done)return;
        var t=TransitionFlight.latest;
        if(serverEntity==null){
            serverEntity=new AlwaysTrackedStand(TransitionFlight.world);
            serverEntity.m_6034_(t.x(),t.y()+10,t.z()-144);
            Airframe.require(TransitionFlight.world.m_7967_(serverEntity),"entity witness spawn");
            id=serverEntity.m_19879_();
        }
        serverEntity.m_6034_(t.x(),t.y()+10,t.z()-144);
        if(t.worldTick()%20==0){
            int watchers=-1;
            try {
                var f=net.minecraft.server.level.ChunkMap.class.getDeclaredField("f_140150_");f.setAccessible(true);
                Object tracker=((it.unimi.dsi.fastutil.ints.Int2ObjectMap<?>)f.get(TransitionFlight.world.m_7726_().f_8325_)).get(id);
                if(tracker!=null)for(var field:tracker.getClass().getDeclaredFields())if(java.util.Set.class.isAssignableFrom(field.getType())){field.setAccessible(true);watchers=((Set<?>)field.get(tracker)).size();}
            }catch(Exception ex){throw new RuntimeException(ex);}
            if(serverRows.isEmpty())serverRows.add("worldTick,phase,age,removed,watchers,x,y,z");
            serverRows.add(t.worldTick()+","+TransitionFlight.stage(t.phase())+","+serverEntity.f_19797_+","+serverEntity.m_213877_()+","+watchers+","+serverEntity.m_20185_()+","+serverEntity.m_20186_()+","+serverEntity.m_20189_());
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGH) public static void client(TickEvent.ClientTickEvent e)throws Exception{
        if(!ON || e.phase!=TickEvent.Phase.END)return;
        if(TransitionFlight.done){if(!saved){saved=true;Files.write(TransitionFlight.OUT.resolve("entity-witness.csv"),rows);Files.write(TransitionFlight.OUT.resolve("entity-server.csv"),serverRows);}return;}
        var t=TransitionFlight.latest;var mc=Minecraft.m_91087_();
        if(t==null||mc.f_91073_==null)return;
        Entity entity=mc.f_91073_.m_6815_(id);
        int age=entity==null?-1:entity.f_19797_,loaded=-1,forced=-1;
        if(entity!=null){var p=entity.m_146902_();loaded=mc.f_91073_.m_7726_().m_7131_(p.f_45578_,p.f_45579_)!=null?1:0;}
        try {forced=(int)Class.forName("com.yourname.radaraddon.dhground.client.DhGroundFlightEntities").getMethod("keptChunks").invoke(null);}catch(ClassNotFoundException baseline){}
        if(rows.isEmpty())rows.add("nano,worldTick,phase,clientAge,terrainLoaded,forcedChunks,rendered");
        rows.add(System.nanoTime()+","+t.worldTick()+","+TransitionFlight.stage(t.phase())+","+age+","+loaded+","+forced+","+rendered);
    }
}
