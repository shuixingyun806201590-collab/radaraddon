package field92probe;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.soldier.FriendlySoldier;
import com.yourname.radaraddon.campaign.soldier.SoldierContent;
import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.client.director.DirectorClient;
import com.yourname.radaraddon.director.DirectorAnchor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Single-use TK-017 integrated client only. No chunk commands, server loading calls or registry changes. */
final class AnchorCheck {
    private AnchorCheck() {}
    private static final int HOME=8, FRONT=200, Z=8;
    private static final Path GAME=Path.of("").toAbsolutePath(), ROOT=GAME.resolve("config/radaraddon/director");
    private static final int SET=1, CLAMP=2, CLEAR=3, RELEASE=4, LOAD=5, SPAWN=6, REC=7,
            REC_STOP=8, STOPPED=9, AWAY=10, ABORT=11, ABORTED=12, SECOND=13, COMPLETE=14, RETURN=15, COLLECT=16;
    private static volatile int phase, since, watched, latestServer, firstServer;
    private static volatile int firstMob, latestMob;
    private static volatile boolean verified;
    private static Vec3 home, nearby, subject;
    private static BlockPos feet;
    private static UUID uuid;
    private static Path folder;
    private static int count, draws, ground, visible, preflight;
    private static int liveAge, liveId;
    private static boolean recording;
    private static Map<?,?> doubles;

    private static synchronized void note(String s) throws IOException {
        RadarAddonMod.LOGGER.info("[AnchorCheck] {}",s);
        Files.writeString(GAME.resolve("anchor-check.txt"),s+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    }
    private static void require(boolean ok,String detail) {
        if(!ok)throw new IllegalStateException("[AnchorCheck] phase="+phase+" "+detail);
    }
    private static void next(int state,int t){since=t;phase=state;}
    private static boolean same(ServerPlayer p,Vec3 expected) {
        return p.gameMode.getGameModeForPlayer()==GameType.CREATIVE && p.position().distanceToSqr(expected)<.01;
    }
    private static boolean released(){return DirectorAnchor.activeChunks()==0 && !DirectorAnchor.following();}
    private static void checkTickets(ServerLevel l,int homeCount,int frontCount) throws IOException {
        var manager=l.getChunkSource().chunkMap.getDistanceManager();
        int a=0,b=0;
        for(int dx=-5;dx<=5;dx++)for(int dz=-5;dz<=5;dz++){
            if(manager.shouldForceTicks(net.minecraft.world.level.ChunkPos.asLong((HOME>>4)+dx,dz)))a++;
            if(manager.shouldForceTicks(net.minecraft.world.level.ChunkPos.asLong((FRONT>>4)+dx,dz)))b++;
        }
        int saved=l.getForcedChunks().size();
        note("FORGE phase="+phase+" forcedHome="+a+" forcedFront="+b+" persistent="+saved);
        require(a==homeCount && b==frontCount && saved==0,"Forge ticket state");
    }
    private static String state(ServerPlayer p,int t) {
        return " t="+t+" player="+p.position()+" mode="+p.gameMode.getGameModeForPlayer()
                +" tickets="+DirectorAnchor.activeChunks()+" following="+DirectorAnchor.following();
    }
    private static void verifyCopy(ServerLevel l) throws IOException {
        String id=System.getProperty("tk017.clientId","");
        Path root=Path.of(System.getProperty("tk017.root","")).toRealPath();
        Path dir=GAME.toRealPath();
        require(id.matches("[0-9a-f]{32}") && id.equals(System.getenv("TK017_CLIENT_ID"))
                && dir.equals(root.resolve("clients").resolve(id))
                && Files.isRegularFile(dir.resolve("mods/tk017-test.jar"))
                && !l.getServer().isDedicatedServer() && l.getServer().overworld()==l
                && l.getServer().getWorldPath(LevelResource.ROOT).toRealPath().equals(dir.resolve("saves/tk017")),
                "not a disposable TK-017 client");
        verified=true;
    }
    /** One chunk, loaded by the visiting player. The lit square is also a recognizable floor in the PNGs. */
    private static Vec3 ground(ServerLevel l,int x,int radius){
        int y=Math.min(l.getMaxBuildHeight()-20,Math.max(70,l.getHeight(Heightmap.Types.WORLD_SURFACE,x,Z)+3));
        for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++){
            BlockPos p=new BlockPos(x+dx,y-1,Z+dz);
            var floor=Math.abs(dx)==3 && Math.abs(dz)==2?Blocks.GLOWSTONE:Blocks.GRASS_BLOCK;
            l.setBlockAndUpdate(p,floor.defaultBlockState());
            for(int k=1;k<=9;k++)if(!l.isEmptyBlock(p.above(k)))l.setBlockAndUpdate(p.above(k),Blocks.AIR.defaultBlockState());
        }
        return new Vec3(x+.5,y,Z+.5);
    }
    private static void place(ServerLevel level,ServerPlayer player,Vec3 p) {
        player.teleportTo(level,p.x,p.y,p.z,37,-13);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance=0;
    }
    private static void post(ServerLevel l,ServerPlayer p) throws IOException {
        subject=ground(l,FRONT,7);
        feet=BlockPos.containing(subject);
        nearby=subject.add(-5,0,0);
        place(l,p,nearby);
        Mob mob=SoldierContent.FRIENDLY.create(l);
        require(mob!=null,"friendly_soldier type");
        CompoundTag data=mob.saveWithoutId(new CompoundTag());
        data.putUUID("FsOwner",p.getUUID());
        data.putLong("FsHold",feet.asLong());
        data.putFloat("FsHoldYaw",0);
        mob.load(data);
        mob.moveTo(subject.x,subject.y,subject.z,0,0);
        mob.setPersistenceRequired();
        require(!mob.isNoAi(),"fixture must retain soldier AI");
        require(l.addFreshEntity(mob) && mob.isAlive(),"soldier spawn");
        uuid=mob.getUUID();
        Files.writeString(GAME.resolve("anchor-subject.txt"),uuid.toString());
        note("SUBJECT uuid="+uuid+" position="+subject+" distance="+subject.subtract(home).horizontalDistance());
    }

    static void server(ServerLevel l,ServerPlayer p,int t) throws IOException {
        if(!verified){
            verifyCopy(l);
            l.setDayTime(6000);
            p.setGameMode(GameType.SPECTATOR);
            place(l,p,new Vec3(HOME+.5,140,Z+.5));
        }
        int step=phase, elapsed=t-since;
        if(step>=AWAY && Files.isRegularFile(GAME.resolve("anchor-error.txt")))
            throw new IllegalStateException(Files.readString(GAME.resolve("anchor-error.txt")));
        require(elapsed<2400,"stage deadline"+state(p,t));
        int tickets=DirectorAnchor.activeChunks();
        require(tickets>=0 && tickets<=49,"ticket budget "+tickets);
        switch(step){
            case 0 -> {
                if(t<40 || !l.hasChunkAt(new BlockPos(HOME,80,Z)))return;
                require(released(),"nonempty baseline");
                checkTickets(l,0,0);
                home=ground(l,HOME,2);
                place(l,p,home);
                p.setGameMode(GameType.CREATIVE);
                note("ORIGIN"+state(p,t));
                next(SET,t);
            }
            case CLAMP -> {
                if(tickets==49 && same(p,home)) {
                    note("SET_999"+state(p,t));
                    checkTickets(l,49,0);
                    next(CLEAR,t);
                }
            }
            case RELEASE -> {
                if(!released() || !same(p,home))return;
                note("CLEAR"+state(p,t));
                checkTickets(l,0,0);
                p.setGameMode(GameType.SPECTATOR);
                place(l,p,new Vec3(FRONT+.5,140,Z+.5));
                next(LOAD,t);
            }
            case LOAD -> {
                if(elapsed<12 || !l.hasChunkAt(new BlockPos(FRONT,80,Z)))return;
                post(l,p);
                p.setGameMode(GameType.CREATIVE);
                next(SPAWN,t);
            }
            case REC -> {
                if(elapsed<10)return;
                require(same(p,nearby) && tickets==25 && !DirectorAnchor.following(),"recording drift"+state(p,t));
                if(elapsed==10)note("RECORD"+state(p,t));
            }
            case REC_STOP -> {
                if(!released() || !same(p,nearby))return;
                note("REC_STOP"+state(p,t));
                checkTickets(l,0,0);
                place(l,p,home);
                next(STOPPED,t);
            }
            case STOPPED -> {
                if(elapsed<10 || !same(p,home))return;
                require(released() && p.position().subtract(subject).horizontalDistance()>150,"invalid away baseline");
                note("AWAY"+state(p,t));
                next(AWAY,t);
            }
            case ABORT, COMPLETE -> {
                if(!DirectorAnchor.following() || !p.isSpectator() || tickets==0)return;
                if(p.position().subtract(subject).horizontalDistance()>9)return;
                Entity e=l.getEntity(uuid);
                if(!(e instanceof FriendlySoldier) || !e.isAlive() || !l.hasChunkAt(feet)
                        || !l.getBlockState(feet.below()).is(Blocks.GRASS_BLOCK))return;
                if(watched==0) {
                    firstServer=t;
                    firstMob=e.tickCount;
                    note("FOLLOW round="+step+" entity="+e.getUUID()+" mobTick="+e.tickCount+state(p,t));
                    checkTickets(l,0,25);
                }
                latestMob=e.tickCount;
                latestServer=t;
                watched++;
            }
            case ABORTED, RETURN -> {
                if(!released() || !same(p,home))return;
                require(latestServer>firstServer && watched>=2 && latestMob>firstMob,"no server/entity tick progress");
                checkTickets(l,0,0);
                note((step==ABORTED?"ABORT_RESTORED":"COMPLETE_RESTORED")+state(p,t)
                        +" delta="+p.position().distanceTo(home)+" activeTicks="+watched+" first="+firstServer+" last="+latestServer
                        +" mobTicks="+(latestMob-firstMob));
                next(step==ABORTED?SECOND:COLLECT,t);
            }
        }
    }

    private static boolean resident(Minecraft mc) {
        return mc.level.getChunkSource().getChunkNow(feet.getX()>>4,feet.getZ()>>4)!=null;
    }
    private static boolean loaded(Minecraft mc) {
        return resident(mc) && mc.level.getBlockState(feet.below()).is(Blocks.GRASS_BLOCK)
                && mc.level.getRawBrightness(feet,0)>0;
    }
    private static SoldierMob trackedMob(Minecraft mc) {
        return mc.level.getEntitiesOfClass(FriendlySoldier.class,new AABB(feet).inflate(14),
                e->uuid.equals(((Entity)e).getUUID()) && ((Entity)e).isAlive()).stream().findFirst().orElse(null);
    }
    private static boolean tracked(Minecraft mc) { return trackedMob(mc)!=null; }
    private static Object read(Class<?> owner,Object object,String name) throws ReflectiveOperationException {
        var field=owner.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(object);
    }
    /** The native renderer extends EntityRenderer, not LivingEntityRenderer. Inspect the pose it actually wrote. */
    static void drawn(Minecraft mc,int age) throws Exception {
        int step=phase;
        if((step!=ABORT && step!=COMPLETE) || !DirectorClient.ownsCamera() || mc.level==null)return;
        if(doubles==null) {
            Object export=read(DirectorClient.class,null,"export");
            Object playback=read(export.getClass(),export,"playback");
            doubles=(Map<?,?>)read(playback.getClass(),playback,"doubles");
        }
        if(!(doubles.get("living_"+uuid) instanceof SoldierMob actor) || !Float.isFinite(actor.lastAge))return;
        if(draws==0) {
            Object export=read(DirectorClient.class,null,"export");
            int frame=(int)read(export.getClass(),export,"frame");
            require(frame==0,"first actor draw after first capture, frame="+frame);
            preflight=age;
        }
        SoldierMob live=trackedMob(mc);
        boolean floor=loaded(mc), real=live!=null;
        if(draws==0)note("FIRST_DRAW round="+step+" frame=0 t="+age+" firstServer="+firstServer
                +" clientUuid="+real+" ground="+floor+" brightness="+mc.level.getRawBrightness(feet,0)
                +" rendererAge="+actor.lastAge+" model="+actor.blendModel
                +" rig="+(actor.rig==null?"none":actor.rig.drawnAge)+" mobTicks="+(latestMob-firstMob));
        require(floor && real && watched>0,"actor drawn before client and server residency");
        int sample=Float.floatToIntBits(live.lastAge);
        if(draws==0) { liveAge=sample; liveId=((Entity)live).getId(); }
        require(DirectorClient.hideLive(live) && liveId==((Entity)live).getId() && liveAge==sample,
                "tracked live soldier also rendered alongside recorded pose");
        draws++;
        if(actor.blendModel!=null || actor.rig!=null && Float.isFinite(actor.rig.drawnAge))visible++;
        if(floor)ground++;
    }

    private static void begin(int step,int t) throws IOException {
        draws=ground=visible=watched=firstServer=latestServer=0;
        doubles=null;
        note("UNLOADED round="+step+" t="+t+" clientUuid=false floorChunk=false");
        next(step,t);
        NativeCheck.director("export native.json");
    }
    private static void prove(int step) throws IOException {
        require(ground==draws && visible>0 && latestServer>firstServer,"no lit soldier render");
        note("DRAWS round="+step+" count="+draws+" withModel="+visible+" withGround="+ground
                +" duplicateLiveDraws=0 beforeFirstPng="+preflight);
        doubles=null;
    }
    static boolean client(Minecraft mc,int t) throws Exception {
        if(!verified)return false;
        switch(phase) {
            case SET -> {
                if(mc.gameMode.getPlayerMode()!=GameType.CREATIVE || mc.player.position().distanceToSqr(home)>.01)return false;
                NativeCheck.director("anchor set 999");
                next(CLAMP,t);
            }
            case CLEAR -> {NativeCheck.director("anchor clear");next(RELEASE,t);}
            case SPAWN -> {
                if(mc.gameMode.getPlayerMode()!=GameType.CREATIVE || !loaded(mc) || !tracked(mc))return false;
                NativeCheck.director("rec start native");
                recording=true;
                next(REC,t);
            }
            case REC -> {
                if(loaded(mc) && tracked(mc) && ++count>=135) {
                    NativeCheck.director("rec stop");
                    recording=false;
                    next(REC_STOP,t);
                }
            }
            case AWAY, SECOND -> {
                if(t-since<8 || mc.player.position().distanceToSqr(home)>.01 || mc.gameMode.getPlayerMode()!=GameType.CREATIVE
                        || resident(mc) || tracked(mc) || !Files.isRegularFile(ROOT.resolve("native.json")))return false;
                if(folder==null) {
                    try(var takes=Files.list(ROOT.resolve("takes"))) {
                        String id=takes.filter(p->p.toString().endsWith("_native.json")).findFirst().orElseThrow().getFileName().toString();
                        folder=ROOT.resolve("exports").resolve(id.substring(0,id.length()-5));
                    }
                }
                require(!Files.exists(folder.resolve("manifest.json")),"aborted attempt published manifest");
                begin(phase==AWAY?ABORT:COMPLETE,t);
            }
            case ABORT -> {
                if(visible<2 || watched<3 || !DirectorClient.ownsCamera() || !Files.isDirectory(folder))return false;
                try(var runs=Files.list(folder)) {
                    if(runs.noneMatch(p->Files.isRegularFile(p.resolve("shot_001/000002.png"))))return false;
                }
                prove(ABORT);
                NativeCheck.director("abort");
                next(ABORTED,t);
            }
            case COMPLETE -> {
                if(DirectorClient.ownsCamera() || !Files.isRegularFile(folder.resolve("manifest.json")))return false;
                prove(COMPLETE);
                next(RETURN,t);
            }
            case COLLECT -> {
                if(!Files.exists(GAME.resolve("anchor-ready")))Files.createFile(GAME.resolve("anchor-ready"));
                return Files.exists(GAME.resolve("collected"));
            }
        }
        return false;
    }
    static void cleanup() {
        if(!verified)return;
        if(recording)NativeCheck.director("rec stop");
        if(DirectorClient.ownsCamera())NativeCheck.director("abort");
        NativeCheck.director("anchor clear");
    }
}
