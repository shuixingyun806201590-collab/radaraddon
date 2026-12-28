package field92probe;

import com.yourname.radaraddon.client.director.DirectorClient;
import com.yourname.radaraddon.client.director.DirectorRecorder;
import com.yourname.radaraddon.worldgen.continent.ContinentTerrain;
import java.io.*;
import java.lang.invoke.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Standalone stage manager for the shipping mod. No frame, particle, sound, damage or projectile generators. */
@Mod("field92probe")
@Mod.EventBusSubscriber(modid="field92probe")
public final class V3 {
    private static final Path game=Path.of("").toAbsolutePath().normalize();
    private static final Path out=game.resolve("config/radaraddon/director");
    private static final boolean enabled=game.equals(Path.of(System.getProperty("field92.fixture","missing")).toAbsolutePath().normalize())
            && game.getParent().getFileName().toString().startsWith("run-promov3") && game.endsWith("game")
            && Files.isRegularFile(game.resolve("field92-isolated")) && Files.isRegularFile(game.resolve("v3-session"));
    private static final BlockPos center=new BlockPos(Integer.getInteger("v3.x",22976),70,Integer.getInteger("v3.z",6376));
    private static final BlockPos flank=center.offset(76,0,-30);
    public static final boolean repeat=enabled && Files.isRegularFile(game.resolve("play-pickup"));
    public static final boolean replay=enabled && (repeat || Files.isRegularFile(game.resolve("play-v3m")));
    public static final boolean pickup=enabled && System.getProperty("pickup.kind")!=null;
    public static volatile boolean hold;
    private static int settling;
    private static final int DURATION=Integer.getInteger("v3.duration",2100);
    private static BufferedWriter data;
    private static int rows,groundAt,launch=-1,clock=-1,job,cut,count,ageAt;
    private static volatile int age,rec=-10000,start=-1;
    private static volatile boolean failure,done,roll,finished,closing;
    private static volatile boolean closed;
    private static Path manifest;
    private static boolean textureChecked;
    private static volatile int residentTicks;
    private static boolean resident(Minecraft mc,long id) {
        if(id<=0)return false;
        var ship=com.yourname.radaraddon.vs2.VsPhysics.clientShip(mc.level,id);
        if(ship==null||ship.getShipAABB()==null)return false;
        var box=ship.getShipAABB();
        int x0=box.minX()>>4,x1=box.maxX()>>4,z0=box.minZ()>>4,z1=box.maxZ()>>4;
        if(x1-x0>8 || z1-z0>8)throw new IllegalStateException("unexpected resident hull");
        var active=ship.getActiveChunksSet();
        if(active==null || active.getSize()==0)return false;
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)
            if((id==Armor.s50 || active.contains(x,z)) && mc.level.getChunkSource().getChunkNow(x,z)==null)return false;
        return true;
    }
    private static VarHandle active,sample,bodies,rig;
    private static final AtomicBoolean stopping=new AtomicBoolean();

    static synchronized void note(String text) {
        if(!enabled || closed || failure) return;
        try {
            if(text.length()>8192 || ++rows>200000 || text.indexOf('\n')>=0) throw new IOException("event budget: "+rows);
            if(data==null) data=Files.newBufferedWriter(game.resolve(replay?"layout.tsv":"field.tsv"),StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
            data.write(age+" "+rec+" "+text);data.newLine();
            if((rows&255)==0)data.flush();
        } catch(IOException err){throw new UncheckedIOException(err);}
    }
    static synchronized void report(String text) {
        if(!enabled)return;
        try {
            Files.writeString(game.resolve("checks.txt"),age+" "+rec+" "+text+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
            System.out.println("[FilmV3] "+age+" "+rec+" "+text);
        }catch(IOException err){throw new UncheckedIOException(err);}
    }
    static synchronized void freeze() throws IOException {
        if(closed)return;
        closed=true;
        if(data!=null)data.close();
        report("sealed "+rows+" rows");
    }
    static void fail(Throwable e) {
        if(failure)return;
        failure=true;report("FAIL "+e);e.printStackTrace();
        try{freeze();}catch(IOException err){err.printStackTrace();}
    }
    private static String sha(Path p)throws Exception {
        var digest=MessageDigest.getInstance("SHA-256");
        try(var in=new java.security.DigestInputStream(Files.newInputStream(p),digest)){
            in.transferTo(OutputStream.nullOutputStream());
        }
        return HexFormat.of().formatHex(digest.digest());
    }
    static VarHandle bind(Class<?> owner,String name)throws ReflectiveOperationException{
        var f=owner.getDeclaredField(name);
        return MethodHandles.privateLookupIn(owner,MethodHandles.lookup()).unreflectVarHandle(f);
    }
    private static void begin(ServerLevel l,ServerPlayer p)throws Exception{
        var s=l.getServer();
        if(s.isDedicatedServer() || s.getPlayerList().getPlayerCount()!=1 ||
           !s.getWorldPath(LevelResource.ROOT).toRealPath().equals(game.resolve("saves").resolve(Files.readString(game.resolve("v3-session")).strip())))
            throw new IllegalStateException("unexpected game directory");
        String hash=sha(game.resolve("mods/early-warning-0.1.7.0.jar"));
        if(!hash.equalsIgnoreCase(System.getProperty("v3.release","")))throw new IllegalStateException("unverified production jar");
        note("OFFICIAL "+hash);
        var guide=ContinentTerrain.guide();
        if(guide==null||guide.coast(center.getX(),center.getZ())<400)throw new IllegalStateException("inland continent required");
        for(String arg:List.of("gamerule doMobSpawning false","gamerule doDaylightCycle false",
                "gamerule doWeatherCycle false","gamerule doFireTick false","gamerule randomTickSpeed 0",
                "time set 12100","weather clear 3600"))
            s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(),arg);
        p.setGameMode(GameType.CREATIVE);
        p.getAbilities().flying=true;p.onUpdateAbilities();
        p.teleportTo(l,center.getX()+.5,center.getY()+4,center.getZ()+.5,pickup&&!Pickup.front?90:0,pickup?-65:0);
        report("inland "+center+" coast="+guide.coast(center.getX(),center.getZ())+" "+hash);
    }

    private static boolean survey(ServerLevel l) {
        if(Pickup.wide)for(int dz=-222;dz<=222;dz+=12)for(int dx=-96;dx<=96;dx+=12) {
            if(l.getChunkSource().getChunkNow((center.getX()+dx)>>4,(center.getZ()+dz)>>4)==null)return false;
        }
        int lo=2048,hi=-2048,n=0,plains=0;
        for(int dz=-90;dz<=90;dz+=30)for(int dx=-96;dx<=96;dx+=24){
            BlockPos a=center.offset(dx,0,dz);
            if(l.getChunkSource().getChunkNow(a.getX()>>4,a.getZ()>>4)==null)return false;
            int h=l.getHeight(Heightmap.Types.OCEAN_FLOOR,a.getX(),a.getZ());
            lo=Math.min(lo,h);hi=Math.max(hi,h);n++;
            var b=l.getBiome(a.atY(h));
            if(b.is(net.minecraft.world.level.biome.Biomes.PLAINS)||b.is(net.minecraft.world.level.biome.Biomes.SUNFLOWER_PLAINS)
                ||b.is(net.minecraft.world.level.biome.Biomes.MEADOW))plains++;
        }
        note("SITE "+center.getX()+" "+center.getY()+" "+center.getZ()+" "+lo+" "+hi+" "+plains+" "+n);
        report("terrain min="+lo+" max="+hi+" plains="+plains+"/"+n);
        if(lo<64||hi-lo>14||plains*2<n) throw new IllegalStateException("not open plains");
        return true;
    }
    @SubscribeEvent public static void server(TickEvent.ServerTickEvent e){
        if(!enabled||done||e.phase!=TickEvent.Phase.END)return;
        var s=e.getServer();
        if(s.getPlayerList().getPlayerCount()!=1)return;
        var l=s.overworld();
        try {
            int t=++age;
            if(t%250==0)report("live stage="+job+" lines="+rows+" clock="+clock);
            if(closure(l))return;
            var p=s.getPlayerList().getPlayers().get(0);
            if(t==1){begin(l,p);return;}
            if(groundAt==0){
                if(t>1200)throw new IllegalStateException("terrain deadline");
                if(t>60&&t%20==0&&survey(l))groundAt=t;
                return;
            }
            if(!Groundwork.prepare(l,center,t-groundAt))return;
            if(start>=0)rec=t-start;
            else if(launch>=0)rec=Math.min(-1,t-launch-300);
            if(pickup){
                if(Pickup.front && launch<0 && !Line.tick(l,p,t-groundAt-97,center,rec))return;
                if(launch<0){launch=t;rec=-300;}
                int local=t-launch;
                if(local>850 && start<0)throw new IllegalStateException("pickup not assembled");
                roll=Pickup.tick(l,p,center,local,rec);
                if(repeat && roll && residentTicks>=12 && (!Pickup.wide || Armor.n1000!=0)) {
                    if(Armor.s50!=6 || (Pickup.wide && Armor.n1000!=7))
                        throw new IllegalStateException("pickup ship order mismatch");
                    closing=true;
                    closure(l);
                    report("resident models ready for sealed pickup");
                }
                if(rec>=DURATION || Pickup.complete(rec))finished=true;
                return;
            }
            boolean line=Line.tick(l,p,t-groundAt-97,center,rec);
            if(launch<0){
                if(t-groundAt>9900)throw new IllegalStateException("trench advance deadline");
                if(!line)return;
                // GA autonomously chooses its own target. Keep the player clear of the armor lane.
                var stand=replay?center:flank;
                p.teleportTo(l,stand.getX()+.5,stand.getY()+4,stand.getZ()+.5,90,0);
                launch=t;rec=-300;report("troops approaching, launching flight over "+flank);
            }
            if(replay) {
                if(t==launch){
                    Wing.rebuild(l,center);
                    for(long id=6;id<=9;id++)Armor.park(l,center,id);
                }
                if(t-launch==90 && Armor.n54==12)Armor.park(l,center,12);
                if(t-launch>245)throw new IllegalStateException("playback assembly timed out");
                if(t-launch>=40 && Armor.tick(l,p,t-launch-40,center,-1)&&t-launch>=100) {
                    if(Armor.n54!=12 || Armor.s50!=13 || Armor.n1000!=14)throw new IllegalStateException("ship order mismatch");
                    report("Live replay set ready for archived v3m");
                    closing=true;
                    closure(l);
                    roll=true;
                    hold=true;
                }
                return;
            }
            Wing.tick(l,p,t-launch,flank,rec);
            if(t-launch>=265)Armor.tick(l,p,t-launch-265,center,rec);
            if(t-launch>=300)roll=true;
            if(rec>=DURATION)finished=true;
        }catch(Throwable ex){fail(ex);}
    }
    private static boolean closure(ServerLevel l)throws Exception{
        if(!closing&&!failure)return false;
        if(!closed){
            try { if(pickup)ArmorEvidence.close(l);else Wing.close(l); }
            finally { try { Armor.close(l); } finally {if(!pickup)Line.close();freeze();if(pickup)hold=true;} }
        }
        return true;
    }
    private static void cmd(String command){
        if(!ClientCommandHandler.runCommand("director "+command)) throw new IllegalStateException("director "+command);
        report("/director "+command);
    }
    private static void stop(Minecraft mc,boolean pass){
        if(!stopping.compareAndSet(false,true))return;
        closing=true;
        if(DirectorClient.ownsCamera())cmd("abort");
        if(job==1)cmd("rec stop");
        report(pass?"PASS promo":"INCOMPLETE no release");
        done=true;hold=false;
        mc.stop();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void client(TickEvent.ClientTickEvent e) {
        if(!enabled||done||e.phase!=TickEvent.Phase.END)return;
        Minecraft mc=Minecraft.getInstance();
        try {
            if(failure||age>19000||Files.exists(game.resolve("quit"))||Files.exists(out.resolve("rejected.txt"))){stop(mc,false);return;}
            if(mc.level==null||mc.player==null)return;
            if(!textureChecked){
                Class<?> entry=Class.forName("com.yourname.radaraddon.client.display.DisplayTexturePool$Entry");
                var lookup=MethodHandles.privateLookupIn(entry,MethodHandles.lookup());
                var create=lookup.findConstructor(entry,MethodType.methodType(void.class,String.class,int.class));
                for(String key:List.of("airborne_s256_LOW_hud_0","airborne_s256_HIGH_hud_0")){
                    Object sampleEntry=create.invoke(key,16);
                    String normalized=bind(entry,"location").get(sampleEntry).toString();
                    if(!normalized.equals("radaraddon:dynamic/sensor_display/"+key.toLowerCase(java.util.Locale.ROOT)))
                        throw new IllegalStateException("bad texture path "+normalized);
                }
                if(Pickup.front||replay)ResidentTerrain.prepare();
                textureChecked=true;report("sensor display texture paths verified");
            }
            if(!roll)return;
            if(Pickup.front && job==0) {
                if(!resident(mc,Armor.s50) || (Pickup.wide && !resident(mc,Armor.n1000))){
                    residentTicks=0;
                    return;
                }
                if(++residentTicks<12)return;
                if(residentTicks==12)report("all pickup shipyard chunks resident for 12 ticks");
            }
            if(replay && job==0) {
                if(hold && settling==0)SingleAssembly.prepare();
                if(!hold || ++settling<45)return;
                for(int x=-7;x<=7;x++)for(int z=-7;z<=7;z++){
                    if(mc.level.getChunkSource().getChunkNow((center.getX()>>4)+x,(center.getZ()>>4)+z)!=null)continue;
                    if(settling>500)throw new IOException("incomplete terrain "+x+","+z);
                    return;
                }
                report("projection terrain resident 225/225, no extra forced tickets");
                if(!repeat) {
                    if(!sha(game.resolve("original.bin")).equals("1da01870d91c9ce8c09a63df94e8df13803b98dc3540d8e3c5439d2cd65ffbe2"))
                        throw new IOException("native packet archive changed");
                    Continuity.restore(game.resolve("original.bin"));
                } else report("replaying recorded actors, rig, sounds and native cues only");
                job=2;
            }
            if(job==0){
                Files.createDirectories(out);
                active=bind(DirectorRecorder.class,"active");
                sample=bind(active.varType(),"tick");
                if(Pickup.front) {
                    bodies=bind(active.varType(),"bodies");
                    rig=bind(bodies.varType(),"rig");
                }
                start=age;rec=0;cmd("rec start v3");job=1;
            }
            if(job==1){
                var scene=active.get();
                if(scene==null)throw new IllegalStateException("no capture scene");
                int n=(int)sample.get(scene);
                if(n>clock){
                    clock=n;
                    Continuity.recording=n;
                    note("CLOCK "+n+" "+mc.level.getGameTime());
                    if(Pickup.front) {
                        var frame=(com.yourname.radaraddon.director.NativeRig)rig.get(bodies.get(scene));
                        if(frame!=null)note("RIG_CLOCK "+n+" "+frame.tick());
                    }
                }
                if(finished||Files.exists(game.resolve("cut"))){
                    Continuity.recording=-1;
                    cmd("rec stop");job=2;closing=true;ageAt=age;
                }
                return;
            }
            if(job==2 && closed && Files.isRegularFile(out.resolve("approved.txt"))){
                List<String> lines=Files.readAllLines(out.resolve("approved.txt"));
                if(lines.size()<6||!lines.get(0).equals("NATIVE_V3_PASS")||!lines.get(1).matches("take_[a-zA-Z0-9_]+_v3(_flight|_grip|_wing(_line)?)?"))
                    throw new IllegalStateException("no verified take");
                String id=lines.get(1);
                if(!sha(out.resolve("takes/"+id+".json")).equals(lines.get(2))||!sha(game.resolve("field.tsv")).equals(lines.get(3))
                    ||!sha(out.resolve("gate.txt")).equals(lines.get(4)))throw new IllegalStateException("evidence changed");
                for(String msg:Files.readAllLines(out.resolve("gate.txt")))report("PRECHECK "+msg);
                count=lines.size()-5;
                if(count>12)throw new IllegalStateException("batch budget");
                for(int i=1;i<=count;i++)if(!sha(out.resolve("batch"+i+".json")).equals(lines.get(4+i)))throw new IllegalStateException("bad plan digest");
                manifest=out.resolve("exports/"+id+"/manifest.json");
                Continuity.load(game.resolve("field.tsv"));
                job=3;cut=1;
            } else if(job==3){
                cmd("export batch"+cut+".json");ageAt=age;job=4;
                if(replay||pickup) {
                    var reset=Class.forName("com.yourname.radaraddon.client.director.DirectorAnchorClient").getDeclaredMethod("clear");
                    reset.setAccessible(true);
                    report("Paused set, using centered resident terrain: "+reset.invoke(null));
                    settling=0;
                }
            } else if(job==4 && DirectorClient.ownsCamera()){
                job=5;ageAt=age;report("camera "+cut);
            } else if(job==4 && (age-ageAt>800 || replay&&++settling>800))throw new IllegalStateException("camera acquisition deadline");
            else if(job==5 && !DirectorClient.ownsCamera()){job=6;ageAt=age;}
            else if(job==6&&Files.isRegularFile(manifest)){
                Files.move(manifest,manifest.resolveSibling("pass_"+cut+".json"));
                report("exported "+cut);
                Continuity.report();
                if(++cut>count)stop(mc,true);else job=3;
            } else if(job==6 && (age-ageAt>450 || replay&&++settling>450))throw new IllegalStateException("no complete manifest");
        }catch(Throwable ex){fail(ex);}
    }
}
