package com.yourname.radaraddon.cannon20probe;

import com.mojang.blaze3d.platform.NativeImage;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.cannon.*;
import com.yourname.radaraddon.cannon.client.CannonEffects;
import com.yourname.radaraddon.cannon.client.CannonTraces;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static com.yourname.radaraddon.cannon.AircraftCannonProfile.*;
import static com.yourname.radaraddon.cannon.AircraftCannonRegistry.*;

/**
 * Disposable TK-017 integrated-server fixture. Each moving shot is a fresh, single-round
 * belt fired by redstone. Save complete unmodified render targets, never composite effects.
 * Low frame rates can miss the first 50 ms. Tag any official client replay in the log.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class CannonVfxProbe {
    private static final boolean ENABLED = Boolean.getBoolean("cannon20.vfx")
            && !Boolean.getBoolean("cannon20.seat") && System.getProperty("tk017.slot") != null;
    private static final Vec3 NORTH = new Vec3(0,0,-1), RIGHT = new Vec3(1,0,0), UP = new Vec3(0,1,0);
    private enum View { FRONT, SIDE, NOSE, TRACE, VT, METAL_FRONT, METAL_SIDE, FEED }
    private enum Phase { WAIT, PREPARE, STILL, LIVE, REPLAY, CLEANUP, DONE }
    private record Scene(AircraftCannonProfile model, View view) {
        boolean still() { return view == View.METAL_FRONT || view == View.METAL_SIDE || view == View.FEED; }
        boolean burst() { return view == View.VT; }
        boolean trace() { return view == View.TRACE; }
        boolean smoke() { return view == View.SIDE; }
        String name() {
            String stem = still() ? "metal-" + CannonSoundRules.bank(model) : "vfx-" + model.caliberMm;
            return stem + "-" + view.name().toLowerCase(Locale.ROOT).replace("metal_", "");
        }
        Block gun() {
            return switch (model) {
                case HMG_127 -> com.yourname.radaraddon.cannon.AircraftCannonRegistry.HMG_127.get();
                case SINGLE_20 -> GUN.get();
                case SINGLE_30 -> GUN30.get();
                case BELLY_30 -> com.yourname.radaraddon.cannon.AircraftCannonRegistry.BELLY_30.get();
                case ROTARY_20 -> GUN_ROTARY.get();
                case HEAVY -> GUN_HEAVY.get();
                case TWIN -> GUN_TWIN.get();
                case SINGLE_40 -> GUN40.get();
                case SINGLE_57 -> GUN57.get();
                case SINGLE_75 -> GUN75.get();
            };
        }
        double feedZ() {
            return switch (model) {
                case HMG_127 -> 1.20;
                case SINGLE_20 -> 1.50;
                case SINGLE_30 -> 1.70;
                case BELLY_30 -> .32;
                case ROTARY_20 -> 1.68;
                case HEAVY -> 2.73;
                case TWIN -> 2.16;
                case SINGLE_40 -> 2.28;
                case SINGLE_57 -> 3.03;
                case SINGLE_75 -> 3.32;
            };
        }
        double lift() { return still() && model == SINGLE_75 ? 5/16d : 0; }
    }
    private static final List<Scene> scenes = new ArrayList<>();
    private static final Set<String> written = new HashSet<>();
    private static Path home, folder;
    private static Phase phase = Phase.WAIT;
    private static CompletableFuture<Void> pending;
    private static int ticks, sceneIndex, settled, replays, firstFrame, captures;
    private static BlockPos origin;
    private static Scene scene;
    private static Vec3 eye, look;
    private static float yaw, pitch;
    private static double fov;
    private static NativeImage baseline;
    private static final Choice peak = new Choice(), smoke = new Choice();
    private static boolean replayed;
    private static int attempts;
    private static volatile Shot shot;
    private static final class Shot {
        final Scene scene;
        Shot(Scene scene) { this.scene = scene; }
        AutocannonShot flying;
        int id;
        CannonAmmo ammo;
        Vec3 velocity, traceStart, traceEnd;
        volatile Vec3 muzzle, impact;
    }
    // Server-owned. Stage changes are published to the render thread through pending.
    private static ServerPlayer player;
    private static Mob target;
    private static Difficulty restore;
    private static final List<BlockPos> range = new ArrayList<>();
    private static final List<BlockPos> references = new ArrayList<>();
    private static boolean grass;
    private static void check(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException("CVFX " + reason);
    }

    private static void begin(Minecraft mc) throws IOException {
        String id = System.getProperty("tk017.clientId", "");
        Path path = Path.of("/tmp/tk017_pool/clients").resolve(id);
        var server = mc.getSingleplayerServer();
        check(id.matches("[a-f0-9]{32}") && path.equals(mc.gameDirectory.toPath().toRealPath())
                && path.resolve("saves/tk017").equals(server.getWorldPath(LevelResource.ROOT).toRealPath()),
                "refusing non-pool save");
        home = path;
        folder = Files.createDirectories(home.resolve("screenshots"));
        for (var model : List.of(SINGLE_20,SINGLE_30,SINGLE_40,SINGLE_57,SINGLE_75,AircraftCannonProfile.HMG_127)) {
            for (View v : List.of(View.FRONT,View.SIDE,View.NOSE,View.TRACE)) scenes.add(new Scene(model,v));
            if (model.caliberMm >= 40) scenes.add(new Scene(model,View.VT));
        }
        for (var model : List.of(SINGLE_20,SINGLE_30,ROTARY_20,HEAVY,TWIN,SINGLE_40,SINGLE_57,SINGLE_75))
            for (View v : List.of(View.METAL_FRONT,View.METAL_SIDE,View.FEED)) scenes.add(new Scene(model,v));
        mc.options.hideGui = true;
        mc.options.damageTiltStrength().set(0d);
        mc.options.particles().set(net.minecraft.client.ParticleStatus.ALL);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        UUID pilot = mc.player.getUUID();
        pending = CompletableFuture.runAsync(() -> stage(server.getPlayerList().getPlayer(pilot)), server);
        phase = Phase.PREPARE;
        System.out.println("CVFX_BEGIN shots=27 smoke=6 grass=24 client=" + id);
    }

    private static void stage(ServerPlayer sp) {
        player = sp;
        ServerLevel level = sp.serverLevel();
        check(sp.isSpectator() || sp.setGameMode(GameType.SPECTATOR), "spectator");
        origin = sp.blockPosition().above(24);
        check(level.hasChunksAt(origin.offset(-12,-3,-28),origin.offset(12,7,12)), "range chunks");
        check(level.isEmptyBlock(origin) && level.isEmptyBlock(origin.below()), "range origin");
        for (int z=-28; z<=8; z++) {
            for (int x=-7; x<=6; x++) put(level, x,-3,z,Blocks.SMOOTH_STONE);
            for (int y=-2; y<=5; y++) {
                put(level,-7,y,z,Blocks.GRAY_CONCRETE);
                if (z==-28 || z==8) for (int x=-6; x<=6; x++)
                    put(level,x,y,z,z==-28 && Math.abs(x)<=1 && Math.abs(y)<=1 ? Blocks.BEDROCK : Blocks.GRAY_CONCRETE);
            }
        }
        put(level,0,-2,0,Blocks.POLISHED_DEEPSLATE);
        if (level.getServer().getWorldData().getDifficulty()==Difficulty.PEACEFUL) {
            restore = Difficulty.PEACEFUL;
            level.getServer().setDifficulty(Difficulty.EASY,true);
        }
    }

    private static void put(ServerLevel level, int x, int y, int z, Block b) {
        BlockPos p = origin.offset(x,y,z);
        check(level.isEmptyBlock(p) && level.setBlock(p,b.defaultBlockState(),2), "occupied range " + p);
        range.add(p);
    }

    private static void display(ServerLevel level, Scene s) {
        if (!grass) {
            for (BlockPos p : range) level.removeBlock(p,false);
            range.clear();
            for (int x=-14; x<=14; x++) for (int z=-14; z<=14; z++) put(level,x,-1,z,Blocks.GRASS_BLOCK);
            grass = true;
        }
        check(RadarAddonMod.HEAVY_RCWS_BARREL.isPresent(), "comparison barrel");
        for (BlockPos p:references) level.removeBlock(p,false);
        references.clear();
        if (s.view==View.METAL_FRONT) {
            references.add(origin.west().north());
            references.add(origin.west(2).north());
            references.add(origin.east(2).north());
        } else {
            int z = s.view==View.FEED ? (int)Math.round(s.feedZ()) : 1;
            int x = s.view==View.FEED ? 1 : 2;
            references.add(origin.offset(-x,0,z));
            references.add(origin.offset(-x-1,0,z-1));
            references.add(origin.offset(-x-1,0,z+1));
        }
        check(level.setBlock(references.get(0),RadarAddonMod.HEAVY_RCWS_BARREL.get().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH),3), "comparison barrel place");
        check(level.setBlock(references.get(1),Blocks.DEEPSLATE.defaultBlockState(),3), "comparison deepslate");
        check(level.setBlock(references.get(2),Blocks.IRON_BLOCK.defaultBlockState(),3), "comparison iron");
    }

    private static void prepare(Scene s) {
        var level = player.serverLevel();
        shot = null;
        if (target != null) { target.discard(); target = null; }
        if (!grass) level.removeBlock(origin.below(),false);
        if (!level.isEmptyBlock(origin)) level.removeBlock(origin,false);
        if (s.still()) display(level,s);
        check(level.setBlock(origin,s.gun().defaultBlockState()
                .setValue(BlockStateProperties.FACING,Direction.NORTH),3), "gun " + s.name());
        BlockEntity be = level.getBlockEntity(origin);
        check(be instanceof AircraftCannonBlockEntity, "block entity");
        if (!s.still()) {
            var tag = be.saveWithoutMetadata();
            tag.putInt("ammo",1);
            tag.putByteArray("belt",new byte[]{s.burst() ? CannonAmmo.VT.code : CannonAmmo.HEI.code});
            be.load(tag);
            check(((AircraftCannonBlockEntity)be).rounds()==1, "one round belt");
            if (s.burst()) {
                target = EntityType.HUSK.create(level);
                check(target!=null, "airburst target");
                target.setNoAi(true);
                target.setNoGravity(true);
                target.setPersistenceRequired();
                target.setPos(muzzle().add(2,-1,-18));
                check(level.addFreshEntity(target), "off-axis target");
            }
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.teleportTo(level,eye.x,eye.y-player.getEyeHeight(),eye.z,yaw,pitch);
    }

    // The underslung 75 mm magazine hangs 4.56 px below its anchor. Raise it by five
    // wrench steps after the client has received the block and can consume the sync.
    private static void adjustStand(double lift) {
        ServerLevel level=player.serverLevel();
        BlockEntity be=level.getBlockEntity(origin);
        for (int n=0; n<5 && RackVisualShift.offset(be).y < lift; n++)
            check(RackVisualShift.applyNudge(level,origin,Direction.UP,null), "wrench");
        check(Math.abs(RackVisualShift.offset(be).y-lift)<.001, "mount elevation");
        level.sendBlockUpdated(origin,level.getBlockState(origin),level.getBlockState(origin),Block.UPDATE_CLIENTS);
    }

    private static void trigger(Shot trial) {
        var level = player.serverLevel();
        check(!level.hasNeighborSignal(origin), "already powered");
        shot = trial;
        check(level.setBlock(origin.below(),Blocks.POLISHED_BLACKSTONE_BUTTON.defaultBlockState()
                .setValue(BlockStateProperties.ATTACH_FACE,AttachFace.FLOOR)
                .setValue(BlockStateProperties.POWERED,true),3) && level.hasNeighborSignal(origin), "redstone");
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void launch(TickEvent.LevelTickEvent e) {
        Shot s = shot;
        if (!ENABLED || s==null || e.phase!=TickEvent.Phase.END || e.level!=player.serverLevel()) return;
        for (var shell : AutocannonBallisticsManager.active(player.serverLevel())) {
            if (shell.tickCount!=0) continue;
            check(s.muzzle==null && shell.position().distanceTo(muzzle())<.002, "muzzle");
            check(shell.profile()==s.scene.model && shell.tracer()
                    && shell.ammoType()==(s.scene.burst()?CannonAmmo.VT:CannonAmmo.HEI), "round");
            s.id = shell.getId();
            s.ammo = shell.ammoType();
            s.velocity = shell.getDeltaMovement();
            check(s.velocity.normalize().dot(NORTH)>.99, "shot direction");
            s.flying = shell;
            s.muzzle = shell.position();
            System.out.println("CVFX_FIRE " + s.scene.name() + " at=" + s.muzzle + " v=" + s.velocity);
        }
    }

    @SubscribeEvent public static void history(TickEvent.ServerTickEvent e) {
        Shot s=shot;
        if (!ENABLED || s==null || s.flying==null || e.phase!=TickEvent.Phase.END || s.impact!=null) return;
        AutocannonShot shell=s.flying;
        Vec3 at=shell.position();
        if (s.scene.trace() && s.traceEnd==null) {
            if (shell.tickCount==1) {
                check(at.distanceTo(s.muzzle.add(s.velocity))<.001, "first tracer step");
                s.traceStart=at;
            } else if (shell.tickCount==2) {
                check(s.traceStart!=null && at.distanceTo(s.traceStart.add(s.velocity))<.04, "second tracer step");
                s.traceEnd=at;
            }
        }
        if (!shell.isRemoved()) return;
        if (s.scene.burst()) {
            check(shell.detonatedByProximity() && at.distanceTo(s.muzzle)>=12-1e-5
                    && at.distanceTo(s.muzzle)<18, "not a real VT burst");
            System.out.println("CVFX_VT PASS " + s.scene.name() + " at=" + at);
        }
        if (s.scene.trace()) {
            check(s.traceEnd!=null && Math.abs(at.z-(origin.getZ()-27))<.005, "tracer missed stop plate");
            System.out.println("CVFX_TRACE PASS " + s.scene.name() + " from=" + s.traceStart
                    + " to=" + s.traceEnd + " impact=" + at);
        }
        s.impact = at;
    }
    private static Vec3 muzzle() { return Vec3.atCenterOf(origin).add(NORTH.scale(scene.model.halfLength/16d)); }

    private static void camera(Vec3 aim, double x, double y, double z, double degrees) {
        eye = aim.add(x,y,z);
        look = aim.subtract(eye).normalize();
        yaw = (float)Math.toDegrees(Math.atan2(x,-z));
        pitch = (float)Math.toDegrees(Math.atan2(y,Math.hypot(x,z)));
        fov = degrees;
    }

    private static void compose() {
        Vec3 center = Vec3.atCenterOf(origin);
        Vec3 tip = muzzle();
        double size = (scene.model.caliberMm-20)/55d;
        double rear = switch (scene.model) {
            case HMG_127 -> 1.71875;
            case SINGLE_20, ROTARY_20 -> 2.25;
            case SINGLE_30 -> 2.625;
            case BELLY_30 -> .92;
            case SINGLE_40, TWIN -> 3.4375;
            case HEAVY -> 4.625;
            case SINGLE_57 -> 3.875;
            case SINGLE_75 -> 4.0625;
        };
        double barrel = scene.model.halfLength/16d;
        switch(scene.view) {
            case FRONT -> camera(tip,0,.04,-3.85-3*size,37);
            case SIDE -> camera(tip.add(0,.03,(rear+barrel)*.34),4.85+3.95*size,.60,0,37);
            case NOSE -> {
                double height = switch(scene.model) {
                    case HMG_127 -> .64;
                    case SINGLE_20 -> .65;
                    case SINGLE_30 -> .55;
                    case SINGLE_75 -> .76;
                    default -> .78;
                };
                // Level, directly along the bore. The sight sits over the breech, in front of the feed.
                camera(center.add(0,height,0),0,0,.74,56);
            }
            case TRACE -> camera(tip.add(0,0,-10.25),9.5,.72,0,49);
            case VT -> {
                double r = scene.model.proximityRadius();
                camera(tip.add(0,0,Math.sqrt(r*r-2.9)-17.7),8.2+size*2.6,1.12,0,46);
            }
            case METAL_FRONT -> camera(center.add(0,.04,-1),0,1.19,-6.75,31);
            case METAL_SIDE -> camera(center.add(-.42,.14,(rear-barrel)*.5),5.1+(rear+barrel)*.48,3.2,-.62,34);
            case FEED -> {
                double z = scene.feedZ();
                double y = switch (scene.model) {
                    case SINGLE_75 -> .01;
                    case HEAVY,SINGLE_40,SINGLE_57 -> .24;
                    default -> .065;
                };
                camera(center.add(.22,y,z),2.95,scene.model==SINGLE_75?.20:1.20,-.66,30);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void field(ViewportEvent.ComputeFov e) {
        if (ENABLED && scene!=null && e.usedConfiguredFov()) e.setFOV(fov);
    }

    private static boolean stable(Minecraft mc) {
        var cam = mc.gameRenderer.getMainCamera();
        if (mc.getOverlay()!=null || mc.screen!=null || cam.getPosition().distanceTo(eye)>.065
                || Math.abs(Mth.wrapDegrees(cam.getYRot()-yaw))>.21 || Math.abs(cam.getXRot()-pitch)>.21
                || !mc.level.getBlockState(origin).is(scene.gun())
                || !(mc.level.getBlockEntity(origin) instanceof AircraftCannonBlockEntity be)) return false;
        return !scene.still() || mc.level.getBlockState(references.get(0)).is(RadarAddonMod.HEAVY_RCWS_BARREL.get())
                && mc.level.getBlockState(references.get(1)).is(Blocks.DEEPSLATE)
                && mc.level.getBlockState(references.get(2)).is(Blocks.IRON_BLOCK)
                && mc.level.getBlockState(origin.below()).is(Blocks.GRASS_BLOCK)
                && Math.abs(RackVisualShift.offset(be).y-scene.lift())<.001;
    }

    private static void write(NativeImage image, String name, String source, long score) throws IOException {
        Path dest = folder.resolve(name + ".png");
        check(written.add(name) && !Files.exists(dest), "duplicate " + dest);
        image.writeToFile(dest);
        check(Files.size(dest)>1000, "empty " + name);
        System.out.println("CVFX_WRITE " + name + " source=" + source + " score=" + score);
    }

    private static final class Choice {
        NativeImage frame;
        String source;
        int when;
        long score;
        void offer(NativeImage candidate, int age, long value, boolean replay) {
            if (value<=score) { candidate.close(); return; }
            if (frame!=null) frame.close();
            frame = candidate;
            when = age;
            score = value;
            source = replay ? "client-replay" : "live";
        }
        void save(String name) throws IOException {
            check(frame!=null, "no visible change: " + name);
            try { write(frame,name,source+"@"+when,score); }
            finally { frame.close(); frame=null; score=0; }
        }
    }

    // Compare with this camera's own settled baseline. A hot pixel must be inside the
    // projected effect region and brighter than it was before trigger. Ignore the HUD,
    // the stand, flying cases, distant impacts and the gun movement in the smoke score.
    private static long score(NativeImage image, boolean plume) {
        int w = image.getWidth(), h = image.getHeight();
        check(w==baseline.getWidth() && h==baseline.getHeight(), "resolution changed");
        double focal = h/(2*Math.tan(Math.toRadians(fov*.5)));
        Vec3 side = look.cross(UP).normalize(), up = side.cross(look);
        Vec3 point = scene.burst() ? shot.impact : scene.trace() ? shot.muzzle.add(0,0,-10.25) : shot.muzzle;
        Vec3 rel = point.subtract(eye);
        double scale = focal/rel.dot(look);
        double cx = .5*w + rel.dot(side)*scale;
        double cy = .5*h - rel.dot(up)*scale;
        double radius = scene.burst()?3.6:scene.trace()?.54:.82+.013*scene.model.caliberMm;
        double width = (scene.trace()?7:radius)*scale;
        int x0 = (int)Math.max(1,cx-width), x1 = (int)Math.min(w-1,cx+width);
        int y0 = (int)Math.max(1,cy-radius*scale), y1 = (int)Math.min(h-1,cy+radius*scale);
        long value = 0;
        int count = 0, minX = w, maxX = 0;
        for (int y=y0; y<y1; y++) for (int x=x0; x<x1; x++) {
            // Side camera looks west; forward (-Z) projects to the right.
            if (plume && x<cx+.05*scale) continue;
            int c = image.getPixelRGBA(x,y), old = baseline.getPixelRGBA(x,y);
            int r = c&255, g = c>>8&255, b = c>>16&255;
            int dr = r-(old&255), dg = g-(old>>8&255), db = b-(old>>16&255);
            if (plume) {
                int change = Math.abs(dr)+Math.abs(dg)+Math.abs(db);
                if (change<13 || Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))>56) continue;
                value += Math.min(change,120);
            } else {
                if (dr<18 || dg<7 || r<100 || g<44 || r-b<12 && Math.min(r,g)<244) continue;
                if (scene.trace() && r-g>130) continue;
                value += dr+dg+Math.max(0,r-b);
            }
            count++;
            minX = Math.min(minX,x);
            maxX = Math.max(maxX,x);
        }
        if (scene.trace() && maxX-minX < 5) return 0;
        return count < (scene.trace()?6:plume?30:12) ? 0 : value;
    }

    private static void replay(Minecraft mc) {
        ++replays;
        ++attempts;
        firstFrame=ticks;
        replayed=true;
        System.out.println("CVFX_REPLAY " + scene.name() + " reason=missed-frame");
        if (scene.trace()) {
            // Reuse the completed round's measured span through the normal client trace path.
            check(shot.traceStart!=null && shot.traceEnd!=null, "missing recorded tracer span");
            var trace = new CannonTracePacket.Trace(shot.id,shot.traceStart,
                    shot.traceEnd.subtract(shot.traceStart),shot.ammo,true);
            CannonTraces.receive(new CannonTracePacket(mc.level.dimension().location(),scene.model,List.of(trace)));
            CannonTraces.stop(shot.id,shot.traceEnd);
            return;
        }
        Vec3 at=scene.burst()?shot.impact:shot.muzzle;
        Vec3 axis=scene.burst()?shot.velocity.normalize():NORTH;
        CannonEffects.emit(new CannonFxPacket(scene.model,scene.burst(),ShipAnchorPoint.world(at.x,at.y,at.z),
                axis,scene.burst()?axis.cross(UP).normalize():RIGHT,Vec3.ZERO));
    }

    private static void next() {
        ++sceneIndex;
        if (baseline!=null) baseline.close();
        baseline=null;
        phase = Phase.PREPARE;
        ticks = 0;
    }

    private static void complete() throws IOException {
        check(sceneIndex==51 && written.size()==57,"incomplete captures " + written.size());
        System.out.println("CVFX_DONE PASS pictures=" + written.size() + " replays=" + replays);
        Files.move(Files.writeString(home.resolve("cannonvfx.tmp"),"PASS"),
                home.resolve("cannonvfx.done"),StandardCopyOption.ATOMIC_MOVE);
        phase=Phase.DONE;
    }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.ClientTickEvent e) throws IOException {
        if (!ENABLED || phase==Phase.DONE || e.phase!=TickEvent.Phase.END) return;
        Minecraft mc=Minecraft.getInstance();
        var server=mc.getSingleplayerServer();
        if (server==null || mc.player==null || mc.level==null || mc.isPaused() || mc.getOverlay()!=null || mc.screen!=null) return;
        if (pending!=null) {
            if (!pending.isDone()) return;
            pending.join();
            pending=null;
        }
        ticks++;
        if (phase==Phase.WAIT) {
            if (ticks>=65) begin(mc);
            return;
        }
        if (phase==Phase.CLEANUP) { complete(); return; }
        if (phase==Phase.PREPARE) {
            if (sceneIndex>=scenes.size()) {
                pending=CompletableFuture.runAsync(()->{
                    if (restore!=null) server.setDifficulty(restore,true);
                },server);
                phase=Phase.CLEANUP;
                return;
            }
            scene=scenes.get(sceneIndex);
            compose();
            pending=CompletableFuture.runAsync(()->prepare(scene),server);
            settled=ticks=captures=0;
            firstFrame=-1;
            replayed=false;
            attempts=0;
            phase=Phase.STILL;
            return;
        }
        if (phase==Phase.STILL && scene.lift()>0 && ticks==6) {
            pending=CompletableFuture.runAsync(()->adjustStand(scene.lift()),server);
            return;
        }
        // High-cost software rendering can step past a one-tick flash between two video frames.
        // Record the very same full game view from the current logical tick as well.
        if ((phase==Phase.LIVE || phase==Phase.REPLAY && replayed)
                && shot!=null && shot.muzzle!=null && (!scene.burst() || shot.impact!=null) && stable(mc)) {
            if (firstFrame<0) firstFrame=ticks;
            int age=ticks-firstFrame;
            boolean hot=age<=3 && peak.frame==null;
            boolean plume=scene.smoke() && age>=4 && age<=9 && smoke.frame==null;
            if (hot || plume) {
                mc.getMainRenderTarget().bindWrite(true);
                com.mojang.blaze3d.systems.RenderSystem.clear(16640,Minecraft.ON_OSX);
                net.minecraft.client.renderer.FogRenderer.setupNoFog();
                com.mojang.blaze3d.systems.RenderSystem.enableCull();
                mc.gameRenderer.render(.58f,net.minecraft.Util.getNanos(),true);
                NativeImage frame=Screenshot.takeScreenshot(mc.getMainRenderTarget());
                long value=score(frame,plume);
                (plume?smoke:peak).offer(frame,age,value,replayed);
                System.out.println("CVFX_SAMPLE "+scene.name()+" t="+age+" plume="+plume+" score="+value);
            }
        }
        check(ticks<320,scene.name()+" timed out in "+phase+" settled="+settled+" frames="+captures);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(TickEvent.RenderTickEvent e) throws IOException {
        if (!ENABLED || scene==null || phase==Phase.DONE || phase==Phase.PREPARE || phase==Phase.CLEANUP) return;
        Minecraft mc=Minecraft.getInstance();
        if ((pending!=null && phase!=Phase.LIVE) || mc.level==null || mc.player==null || mc.isPaused()) return;
        if (e.phase==TickEvent.Phase.START) {
            if (phase==Phase.REPLAY && !replayed && (!scene.trace() || e.renderTickTime>.22f || ticks>70))
                replay(mc);
            return;
        }
        if (!stable(mc)) { settled=0; return; }
        if (phase==Phase.STILL) {
            // Clear residual particles and wait for the chunks, barrel and references to settle.
            int delay=sceneIndex==0 || sceneIndex==27 ? 36 : scene.still()?8:22;
            if (ticks<delay || ++settled<4) return;
            if (scene.still()) {
                try (NativeImage image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    write(image,scene.name(),"blocks",0);
                }
                next();
            } else {
                baseline=Screenshot.takeScreenshot(mc.getMainRenderTarget());
                phase=Phase.LIVE;
                ticks=0;
                var trial=new Shot(scene);
                pending=CompletableFuture.runAsync(()->trigger(trial),mc.getSingleplayerServer());
            }
            return;
        }
        if (shot==null || shot.muzzle==null || scene.burst() && shot.impact==null) return;
        if (phase==Phase.REPLAY && !replayed) return;
        if (firstFrame<0) firstFrame=ticks;
        int age=ticks-firstFrame;
        boolean plume=scene.smoke() && (!replayed || smoke.frame==null || smoke.source.equals("client-replay"))
                && age>=3 && age<=11
                && (peak.frame==null || age>=peak.when+2 || replayed && peak.source.equals("live"));
        boolean flash=age<=6 && (!replayed || peak.frame==null || peak.source.equals("client-replay"));
        if ((plume || flash) && captures++<90) {
            NativeImage frame=Screenshot.takeScreenshot(mc.getMainRenderTarget());
            long hot=flash ? score(frame,false) : 0;
            if (hot>peak.score) peak.offer(frame,age,hot,replayed);
            else if (plume) smoke.offer(frame,age,score(frame,true),replayed);
            else frame.close();
        }
        if (age<12 || shot.impact==null) return;
        if (peak.frame==null || scene.smoke() && smoke.frame==null) {
            if (!replayed) {
                if (age<30) return;
                captures=0;
                phase=Phase.REPLAY;
                return;
            }
            if (attempts<3) {
                if (age<24) return;
                captures=0;
                replayed=false;
                return;
            }
            throw new IllegalStateException("CVFX no visible effect " + scene.name()
                    +" hot="+peak.score+" smoke="+smoke.score+" frames="+captures);
        }
        peak.save(scene.name());
        if (scene.smoke()) smoke.save("vfx-"+scene.model.caliberMm+"-smoke");
        next();
    }
}
