package field92probe;

import com.yourname.radaraddon.client.director.DirectorClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.nio.file.*;
import java.lang.invoke.*;
import java.util.ArrayList;
import net.minecraftforge.eventbus.api.EventPriority;

/** Standalone, offline operator. Never package this test harness in the game mod. */
@Mod("field92probe")
@Mod.EventBusSubscriber(modid="field92probe")
public final class Board {
    static final int LENGTH=1100;
    static final ArrayList<String> mapping=new ArrayList<>();
    static final int[] serverClock=new int[LENGTH*2];
    static volatile double frameTick=-1;
    static int last=-1;
    // Bind once on the isolated driver. Never advance a second, unsynchronised replay clock.
    static VarHandle active,sample,export,playback,cursor;
    static VarHandle bind(Class<?> owner,String key) throws Exception{
        var f=owner.getDeclaredField(key);
        return MethodHandles.privateLookupIn(owner,MethodHandles.lookup()).unreflectVarHandle(f);
    }
    static void clock() throws Exception{
        active=bind(com.yourname.radaraddon.client.director.DirectorRecorder.class,"active");
        sample=bind(active.varType(),"tick");export=bind(DirectorClient.class,"export");
        playback=bind(export.varType(),"playback");cursor=bind(playback.varType(),"sourceTick");
    }
    static int recordTick(){
        if(active==null)return -1;
        Object s=active.get();return s==null?-1:(int)sample.get(s);
    }
    static double sourceTick(){return frameTick;}
    static double exportRec(){
        double v=frameTick;if(v<0||v>last)return -1;
        int i=(int)v;return serverClock[i]+(serverClock[Math.min(last,i+1)]-serverClock[i])*(v-i);
    }
    @SubscribeEvent public static void render(TickEvent.RenderTickEvent e){
        if(!enabled||export==null||e.phase!=TickEvent.Phase.START)return;
        try{
            frameTick=-1;
            if(!DirectorClient.ownsCamera())return;
            Object job=export.get();if(job==null)return;
            Object actor=playback.get(job);if(actor==null)return;
            frameTick=(double)cursor.get(actor);
            FrontPose.apply(actor,exportRec());
            Walker.apply(frameTick);
        }catch(Throwable x){stop(x);}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void after(TickEvent.RenderTickEvent e){
        if(enabled&&e.phase==TickEvent.Phase.END&&frameTick>=0)try{Walker.restore();}catch(Throwable x){stop(x);}
    }
    static void capture(){
        int tick=recordTick();
        if(tick<=last || tick<0)return;
        int rec=Math.max(0,age-start);
        serverClock[tick]=rec;mapping.add(tick+" "+rec);last=tick;
        Walker.capture(tick);
    }
    static final Path game=Path.of("").toAbsolutePath().normalize();
    static final boolean enabled=game.equals(Path.of(System.getProperty("field92.fixture","missing")).toAbsolutePath().normalize())
            && Files.isRegularFile(game.resolve("field92-isolated")) && game.endsWith("game")
            && game.getParent().getFileName().toString().startsWith("run-promo");
    static final Path root=game.resolve("config/radaraddon/director");
    static volatile boolean fail, done;
    static volatile int age, start, mode, shot;
    static int readyAt, since;
    static Entity previous;
    static boolean hud;
    static Path manifest;
    static synchronized void note(String text){
        try{Files.writeString(game.resolve("checks.txt"),age+" "+text+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
        catch(Exception e){throw new IllegalStateException(e);}
    }
    static void stop(Throwable t){
        if(!fail){fail=true;note("FAIL "+t);t.printStackTrace();}
    }
    static void cmd(String s) {
        if(!ClientCommandHandler.runCommand("director "+s))throw new IllegalStateException(s);
        note(s);
    }
    @SubscribeEvent public static void server(TickEvent.ServerTickEvent e) {
        if(!enabled||fail||done||e.phase!=TickEvent.Phase.END)return;
        try{
            var srv=e.getServer();
            if(srv.getPlayerList().getPlayers().size()!=1)return;
            int t=++age;
            Stage.tick(srv,t,start==0?-1:t-start);
            if(t%200==0)note("running mode="+mode+" batch="+shot);
        }catch(Throwable ex){stop(ex);}
    }
    @SubscribeEvent public static void operator(RenderLivingEvent.Pre<?, ?> e) {
        // Never put the offline operator's avatar into an establishing shot.
        if(enabled && DirectorClient.ownsCamera() && (e.getEntity() instanceof net.minecraft.world.entity.animal.Animal
                || e.getEntity().getUUID().toString().equals("00000000-0000-4000-8000-000000000092")))
            e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void client(TickEvent.ClientTickEvent e) {
        if(!enabled||done||e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        try {
            if(fail||age>18500||Files.exists(game.resolve("quit"))||Files.exists(root.resolve("rejected.txt"))){
                done=true;note("INCOMPLETE stop");mc.stop();return;
            }
            if(mc.level==null || mc.player==null || !Stage.ready)return;
            if(readyAt==0){readyAt=age;note("stage ready");return;}
            if(age-readyAt<45)return;
            if(mode==1 || mode==2)capture();
            if(mode==0){
                clock();
                Files.createDirectories(root);
                Files.writeString(root.resolve("stage.txt"),Stage.X+" "+Stage.Y+" "+Stage.Z);
                start=age;cmd("rec start promo");mode=1;capture();
            }else if(mode==1 && age-start>=350){
                cmd("mark advance");mode=2;
            }else if(mode==2 && age-start>=LENGTH){
                Walker.finish();Stage.finish();
                Files.write(root.resolve("clock.txt"),mapping);
                cmd("rec stop"); mode=3;since=age;
            }else if(mode==3 && Files.exists(root.resolve("go.txt"))){
                for(String row:Files.readAllLines(root.resolve("gate.txt")))note("PREFLIGHT "+row);
                Action.load(root);
                String take=Files.readString(root.resolve("go.txt")).trim();
                if(!take.matches("take_[a-zA-Z0-9_]+")) throw new IllegalStateException(take);
                manifest=root.resolve("exports/"+take+"/manifest.json");
                previous=mc.getCameraEntity();hud=mc.options.hideGui;
                shot=1;mode=4;since=age;
            }else if(mode==4 && age-since>=12){
                cmd("export batch"+shot+".json");
                mode=5;since=age;
            }else if(mode==5 && DirectorClient.ownsCamera()){
                mode=6;note("camera acquired");since=age;
            }else if(mode==5 && age-since>500){
                throw new IllegalStateException("export did not acquire camera");
            }else if(mode==6 && !DirectorClient.ownsCamera()){
                if(mc.getCameraEntity()!=previous || hud!=mc.options.hideGui)throw new IllegalStateException("restore");
                mode=7;since=age;
            }else if(mode==7 && Files.exists(manifest)){
                Files.move(manifest,manifest.resolveSibling("manifest_0"+shot+".json"));
                note("batch "+shot+" complete");
                if(shot==2){done=true;note("PASS promo");mc.stop();}
                else{shot++;mode=4;since=age;}
            }else if(mode==7 && age-since>160){
                throw new IllegalStateException("director stopped without manifest");
            }
        }catch(Throwable t){stop(t);}
    }
}
