package field92probe;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.tac.WingCheck;
import com.yourname.radaraddon.limb.WalkerCheck;
import com.yourname.radaraddon.client.director.DirectorClient;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

/** Only injected into the private TK-017 copy by pack.py. Never included in a shipping jar. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class NativeCheck {
    private static final String mode=mode();
    private static final Path game=Path.of("").toAbsolutePath();
    private static final Path root=game.resolve("config/radaraddon/director");
    private static volatile int age,step;
    private static volatile boolean march,recording,stop,done;
    private static volatile String failure;
    private static int wait,phase,frames,deadline;
    private static BlockPos base;
    private static Path manifest;

    private static String mode() {
        if(System.getProperty("tk017.clientId")==null)return "";
        System.setProperty("radaraddon.s50.trace","true");
        try(var r=NativeCheck.class.getResourceAsStream("/native-check-mode.txt")){
            return new String(r.readAllBytes(),StandardCharsets.UTF_8).trim();
        } catch(IOException ex){throw new UncheckedIOException(ex);}
    }
    private static void cmd(ServerLevel l,String c) {
        var s=l.getServer();
        s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(),c);
    }
    private static void say(String s) { RadarAddonMod.LOGGER.info("[NativeCheck] age={} step={} {}",age,step,s); }
    private static void fail(Exception ex) {
        if(failure!=null)return;
        failure=ex.toString();
        RadarAddonMod.LOGGER.error("[NativeCheck] FAILURE age={} step={}",age,step,ex);
    }
    @SubscribeEvent public static void server(TickEvent.ServerTickEvent e) {
        if(mode.isEmpty()||done||failure!=null||e.phase!=TickEvent.Phase.END)return;
        var s=e.getServer();
        if(s.getPlayerList().getPlayerCount()!=1)return;
        var l=s.overworld();
        var player=s.getPlayerList().getPlayers().get(0);
        try {
            int t=++age;
            if(mode.equals("anchor")) {
                AnchorCheck.server(l,player,t);
                return; // This scenario never runs the combat setup or its forced chunk command.
            }
            if(t==1) {
                say("start "+mode+" "+game);
                cmd(l,"gamerule doMobSpawning false");cmd(l,"gamerule doDaylightCycle false");
                cmd(l,"gamerule doWeatherCycle false");cmd(l,"weather clear");cmd(l,"gamerule doFireTick false");
                l.setDayTime(11450);
                player.setGameMode(GameType.SPECTATOR);
                player.teleportTo(l,0,120,0,0,60);
                cmd(l,"forceload add -48 -80 48 80");
            }
            if(t%100==0)say("working march="+march+" recording="+recording+" phase="+phase);
            if(t<115)return;
            if(base==null) {
                int y=l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,0,0);
                base=new BlockPos(0,Math.max(68,Math.min(118,y+1)),0);
                say("ground "+base+" terrain "+y);
            }
            int y=base.getY();
            if(t<135) {
                int z=-80+(t-115)*8;
                cmd(l,"fill -44 "+y+" "+z+" 44 "+(y+38)+" "+(z+7)+" minecraft:air");
                cmd(l,"fill -44 "+(y-4)+" "+z+" 44 "+(y-1)+" "+(z+7)+" minecraft:grass_block");
                return;
            }
            if(t<155)return;
            if(t==155 && !mode.equals("air")) {
                // Rehome grazing animals outside the patrol lane in this disposable pool copy.
                for(String type:new String[]{"cow","sheep","pig","chicken"})
                    cmd(l,"tp @e[type=minecraft:"+type+",x=0,y="+y+",z=0,distance=..62] -32 "+y+" 73");
            }
            if(step==0) {
                if(mode.equals("air")||mode.equals("both")) {
                    if(!WingCheck.tick(l,player,t,base))return;
                    say("air finished");
                    if(mode.equals("air")){step=6;return;}
                }
                player.setGameMode(GameType.SPECTATOR);
                player.teleportTo(l,15.5,y+3,-26,-90,-75);
                step=1;wait=t;
            }
            if(step==1&&t-wait>15) {
                boolean ready=WalkerCheck.tick(l,player,t,base);
                if(WalkerCheck.walking()&&!march){march=true;wait=t;say("march ready");}
                if(mode.equals("walk") && march && t-wait>=236) {step=4;wait=t;}
                if(ready){step=2;wait=t;}
            }
            if(step==2 && recording && t-wait>=5) {
                if(BreakCheck.tick(l,player,t,WalkerCheck.stalker(),WalkerCheck.tank())) {step=4;wait=t;}
            }
            if(step==4 && t-wait>55) {step=5;stop=true;}
        } catch(Exception err){fail(err);}
    }

    static void director(String sub) {
        if(!ClientCommandHandler.runCommand("director "+sub))throw new IllegalStateException(sub);
        say(sub);
    }
    @SubscribeEvent(priority=EventPriority.NORMAL) public static void render(TickEvent.RenderTickEvent e) {
        if(!mode.equals("anchor")||done||failure!=null||e.phase!=TickEvent.Phase.END)return;
        try { AnchorCheck.drawn(Minecraft.getInstance(),age); }
        catch(Exception err) { fail(err); }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void client(TickEvent.ClientTickEvent e) {
        if(mode.isEmpty()||done||e.phase!=TickEvent.Phase.END)return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null||mc.screen!=null||mc.getOverlay()!=null)return;
        try {
            if(mode.equals("anchor")) {
                if(failure!=null) {
                    try { AnchorCheck.cleanup(); }
                    finally { finish(); }
                } else if(AnchorCheck.client(mc,age))finish();
                return;
            }
            if(failure!=null && phase==1) {stop=true; say("retain incomplete trial for diagnosis");}
            else if(failure!=null && phase!=2 || step==6) {finish();return;}
            if(phase==0 && march) {
                director("rec start native");recording=true;phase=1;
            }
            if(phase==1&&stop) {director("rec stop");phase=2;deadline=age+450;}
            if(phase==2 && (age%5==0 || failure!=null)) {
                if(age>deadline || ++frames>580){finish();return;}
                Path take;
                try(var ls=Files.list(root.resolve("takes"))){
                    take=ls.filter(f->f.toString().endsWith("_native.json")).findFirst().orElse(null);
                }
                if(take==null)return;
                String id=take.getFileName().toString().replace(".json","");
                say("take="+id+" bytes="+Files.size(take));
                if(failure!=null){if(frames>80)finish();return;}
                Path plan=root.resolve("native.json");
                if(!Files.isRegularFile(plan))return;
                director("export native.json");
                manifest=root.resolve("exports/"+id+"/manifest.json");
                phase=3;deadline=age+480;
            } else if(phase==3) {
                if(DirectorClient.ownsCamera()) {phase=4;say("acquired");}
                else if(age>deadline)throw new IllegalStateException("camera timeout");
            } else if(phase==4 && !DirectorClient.ownsCamera()) {
                if(!Files.isRegularFile(manifest)) {
                    if(++frames>300)throw new IllegalStateException("no manifest");
                    return;
                }
                phase=5;say("manifest ready");
            } else if(phase==5 && Files.exists(game.resolve("collected")))finish();
        }catch(Exception err){fail(err);}
    }
    private static void finish() throws IOException {
        say(failure==null?"PASS "+mode:"FAILED "+failure);
        Path temp=game.resolve("native.tmp");
        Files.writeString(temp,failure==null?"PASS":failure);
        Files.move(temp,game.resolve("native.done"),StandardCopyOption.ATOMIC_MOVE);
        done=true;
    }
}
