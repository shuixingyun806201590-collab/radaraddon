package hsebench;

import java.lang.reflect.Field;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class ChunkWitness {
    public static long arrivals;
    static final long[][] CLIENT=new long[15000][10];
    static final String[] SERVER=new String[750];
    static int clients,servers,lastPhase=-1;
    static boolean saved,looked;
    static java.lang.reflect.Method status;
    static final Set<Integer> photographed=new HashSet<>();
    static final ArrayList<String> detail=new ArrayList<>();
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void server(TickEvent.ServerTickEvent e){
        if(e.phase!=TickEvent.Phase.END || TransitionFlight.world==null || TransitionFlight.latest==null)return;
        var t=TransitionFlight.latest;
        if(t.worldTick()%20!=0)return;
        try {
            if(!looked){looked=true;try{status=Class.forName("com.yourname.radaraddon.world.FlightChunkRadius").getMethod("status",net.minecraft.server.level.ServerPlayer.class);}catch(ClassNotFoundException expectedBaseline){}}
            var p=TransitionFlight.world.m_6907_().get(0);
            String state=status==null?"baseline radius=13":String.valueOf(status.invoke(null,p));
            String row=t.worldTick()+","+System.nanoTime()+","+TransitionFlight.stage(t.phase())+","+state;
            if(servers<SERVER.length)SERVER[servers++]=row;
            if(t.phase()!=lastPhase){lastPhase=t.phase();System.out.println("[CHUNK-R1] "+row+" y="+t.y()+" speed="+t.actual());}
            if(Boolean.getBoolean("chunk.photos") && t.phase()==9 && t.worldTick()%100==0){
                var real=com.yourname.radaraddon.vs2.VsPhysics.viewerPosition(p);
                var map=TransitionFlight.world.m_7726_().f_8325_;
                var type=Class.forName("com.yourname.radaraddon.world.ChunkSendSpread");
                var ready=type.getDeclaredMethod("ticking",net.minecraft.server.level.ChunkMap.class,int.class,int.class);ready.setAccessible(true);
                int wx=p.m_8965_().m_123170_(),wz=p.m_8965_().m_123222_();
                StringBuilder gaps=new StringBuilder();int count=0;
                for(int z=wz-14;z<=wz+14;z++)for(int x=wx-14;x<=wx+14;x++)if(net.minecraft.server.level.ChunkMap.m_200878_(x,z,wx,wz,13) && !(boolean)ready.invoke(null,map,x,z)){count++;gaps.append(x-wx).append(':').append(z-wz).append(' ');}
                synchronized(detail){detail.add("server tick="+t.worldTick()+" watch="+wx+","+wz+" viewer="+real+" raw="+p.m_20182_()+" unavailable="+count+" gaps="+gaps);}
            }
        } catch(Exception err){throw new RuntimeException(err);}
    }
    @SubscribeEvent(priority=EventPriority.HIGH) public static void client(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        try {
            if(TransitionFlight.done){if(!saved){saved=true;write();}return;}
            var mc=Minecraft.m_91087_();var l=mc.f_91073_;var t=TransitionFlight.latest;
            if(l==null||t==null||!TransitionFlight.active||clients==CLIENT.length)return;
            int cx=(int)Math.floor(t.x()/16),cz=(int)Math.floor(t.z()/16);
            int front=0,landing=0,full=-1,padding=-1;
            for(int dz=1;dz<=3;dz++)for(int dx=-1;dx<=1;dx++)if(l.m_7726_().m_7131_(cx+dx,cz-dz)==null)front++;
            for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++)if(l.m_7726_().m_7131_(cx+dx,cz+dz)==null)landing++;
            if(t.phase()==9 && clients%4==0){
                full=padding=0;
                int wx=TransitionFlight.watchX,wz=TransitionFlight.watchZ;
                for(int z=wz-14;z<=wz+14;z++)for(int x=wx-14;x<=wx+14;x++)
                    if(net.minecraft.server.level.ChunkMap.m_200878_(x,z,wx,wz,13) && l.m_7726_().m_7131_(x,z)==null){
                        if(Math.max(Math.abs(x-wx),Math.abs(z-wz))<=13)full++;else padding++;
                    }
            }
            long[] row=CLIENT[clients++];row[0]=System.nanoTime();row[1]=t.worldTick();row[2]=t.phase();
            row[3]=front;row[4]=landing;row[5]=full;row[6]=arrivals;row[7]=TransitionFlight.stableOnSurface?1:0;row[8]=TransitionFlight.touchedSurface?1:0;
            row[9]=padding;
            if(Boolean.getBoolean("chunk.photos") && t.phase()==9 && clients%100==0){
                Object storage=null;for(var f:l.m_7726_().getClass().getDeclaredFields())if(f.getType().getName().endsWith("ClientChunkCache$Storage")){f.setAccessible(true);storage=f.get(l.m_7726_());break;}
                StringBuilder values=new StringBuilder();if(storage!=null)for(var f:storage.getClass().getDeclaredFields())if(f.getType()==int.class){f.setAccessible(true);values.append(f.getName()).append('=').append(f.get(storage)).append(' ');}
                int wx=TransitionFlight.watchX,wz=TransitionFlight.watchZ;StringBuilder gaps=new StringBuilder();
                for(int z=wz-14;z<=wz+14;z++)for(int x=wx-14;x<=wx+14;x++)if(net.minecraft.server.level.ChunkMap.m_200878_(x,z,wx,wz,13) && l.m_7726_().m_7131_(x,z)==null)gaps.append(x-wx).append(':').append(z-wz).append(' ');
                synchronized(detail){detail.add("client tick="+t.worldTick()+" watch="+wx+","+wz+" storage="+values+" gaps="+gaps);}
            }
        } catch(Exception err){throw new RuntimeException(err);}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void frame(TickEvent.RenderTickEvent e){
        if(!Boolean.getBoolean("chunk.photos") || e.phase!=TickEvent.Phase.END)return;
        var t=TransitionFlight.latest;if(t==null || t.phase()<1 || t.phase()>9 || photographed.contains(t.phase()))return;
        if(t.phase()!=9 && t.worldTick()%100!=0)return;
        if(t.phase()==9 && !TransitionFlight.stopped)return;
        photographed.add(t.phase());
        try {
            Path p=TransitionFlight.OUT.resolve("photos");Files.createDirectories(p);
            try(var im=Screenshot.m_92279_(Minecraft.m_91087_().m_91385_())){im.m_85066_(p.resolve(TransitionFlight.stage(t.phase())+".png"));}
        }catch(IOException err){throw new UncheckedIOException(err);}
    }
    static void write()throws IOException{
        try {
            var cloud=Class.forName("com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer");
            Files.writeString(TransitionFlight.OUT.resolve("cloud-state.txt"),"active="+cloud.getMethod("active").invoke(null)
                    +" frames="+cloud.getMethod("renderedFrames").invoke(null)+" glError="+org.lwjgl.opengl.GL11.glGetError()+"\n");
        } catch(ReflectiveOperationException err){throw new IOException(err);}
        try(var w=Files.newBufferedWriter(TransitionFlight.OUT.resolve("chunk-client.csv"))){
            w.write("nano,worldTick,phase,frontMissing3,landingMissing3,full13Missing,arrivals,stopped,touchdown,border14PaddingMissing\n");
            for(int i=0;i<clients;i++){long[] r=CLIENT[i];w.write(r[0]+","+r[1]+","+TransitionFlight.stage((int)r[2])+","+r[3]+","+r[4]+","+r[5]+","+r[6]+","+r[7]+","+r[8]+","+r[9]+"\n");}
        }
        Files.write(TransitionFlight.OUT.resolve("chunk-server.csv"),Arrays.asList(SERVER).subList(0,servers));
        if(!detail.isEmpty())Files.write(TransitionFlight.OUT.resolve("chunk-detail.txt"),detail);
    }
}
