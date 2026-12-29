package com.yourname.radaraddon.cannon20probe;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.cannon.*;
import com.yourname.radaraddon.cannon.client.CannonEffects;
import com.yourname.radaraddon.cannon.client.CannonTraces;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import java.util.UUID;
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
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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

/** Disposable TK-017 range. Each PNG is one complete game frame with three real block entities. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class CannonScaleProbe {
    private static final boolean ENABLED = Boolean.getBoolean("cannon20.scale")
            && System.getProperty("tk017.slot") != null;
    private static final AircraftCannonProfile[] GUNS = {AircraftCannonProfile.HMG_127,
            AircraftCannonProfile.HEAVY, AircraftCannonProfile.SINGLE_75};
    private static final Vec3 NORTH = new Vec3(0,0,-1), UP = new Vec3(0,1,0);
    private static Path home, folder;
    private static ServerPlayer player;
    private static BlockPos origin;
    private static CompletableFuture<Void> pending;
    private static Vec3 eye, look;
    private static float yaw, pitch;
    private static double fov;
    private enum Scene { FLASH, TRACE, HEI, APDS }
    private static volatile Scene scene = Scene.FLASH;
    private static boolean night;
    private static long before;
    private static boolean daylight;
    private static int pictures;
    private static boolean impact() { return scene==Scene.HEI || scene==Scene.APDS; }
    private static CannonAmmo ammo() { return scene==Scene.APDS ? CannonAmmo.APDS : CannonAmmo.HEI; }
    private static String prefix() { return night ? "scale-night-" : "scale-day-"; }
    private static int waiting, ticks, settled, attempts, replays;
    private static NativeImage baseline;
    private static final Choice peak = new Choice(), smoke = new Choice();
    private static volatile Volley volley;
    private enum Phase { WAIT, STILL, LIVE, REPLAY, RESTORE, DONE }
    private static Phase phase = Phase.WAIT;

    private static void check(boolean ok, String why) {
        if (!ok) throw new IllegalStateException("CSCALE " + why);
    }
    private static BlockPos mount(int i) { return origin.offset(0,4-i*4,i==2?2:1); }
    private static Block gun(int i) {
        return switch (i) {
            case 0 -> AircraftCannonRegistry.HMG_127.get();
            case 1 -> AircraftCannonRegistry.GUN_HEAVY.get();
            default -> AircraftCannonRegistry.GUN75.get();
        };
    }

    private static void begin(Minecraft mc) throws IOException {
        var server = mc.getSingleplayerServer();
        String id = System.getProperty("tk017.clientId", "");
        Path path = Path.of("/tmp/tk017_pool/clients").resolve(id);
        check(id.matches("[a-f0-9]{32}") && path.equals(mc.gameDirectory.toPath().toRealPath())
                && path.resolve("saves/tk017").equals(server.getWorldPath(LevelResource.ROOT).toRealPath()),
                "refusing non-pool save");
        home = path;
        folder = Files.createDirectories(home.resolve("screenshots"));
        mc.options.hideGui = true;
        mc.options.damageTiltStrength().set(0d);
        mc.options.particles().set(net.minecraft.client.ParticleStatus.ALL);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        UUID pilot = mc.player.getUUID();
        pending = CompletableFuture.runAsync(() -> stage(server.getPlayerList().getPlayer(pilot)), server);
        phase = Phase.STILL;
        ticks = 0;
        System.out.println("CSCALE_BEGIN rows=12.7,30x7,75 client=" + id);
    }

    private static void put(ServerLevel level, BlockPos p, Block b) {
        check(level.isEmptyBlock(p) && level.setBlock(p,b.defaultBlockState(),2), "occupied range " + p);
    }

    private static void stage(ServerPlayer sp) {
        player = sp;
        var level = sp.serverLevel();
        check(sp.isSpectator() || sp.setGameMode(GameType.SPECTATOR), "spectator");
        origin = sp.blockPosition().above(24);
        check(level.hasChunksAt(origin.offset(-5,-15,-36),origin.offset(21,12,19)), "range chunks");
        before = level.getDayTime();
        var daylightRule = level.getGameRules().getRule(GameRules.RULE_DAYLIGHT);
        daylight = daylightRule.get();
        daylightRule.set(false,level.getServer());
        for (int z=-35; z<=18; z++) for (int y=-6; y<=12; y++)
            put(level,origin.offset(-5,y,z),z> -7 ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.GRAY_CONCRETE);
        for (int z=-35; z<=18; z++) for (int x=-4; x<=8; x++)
            put(level,origin.offset(x,-6,z),x%4==0 ? Blocks.POLISHED_ANDESITE : Blocks.SMOOTH_STONE);
        for (int x=-2; x<=2; x++) for (int y=-5; y<=5; y++)
            put(level,origin.offset(x,y,-36),Blocks.BEDROCK);
        for (int i=0; i<3; i++) {
            check(level.isEmptyBlock(mount(i)) && level.isEmptyBlock(mount(i).west()), "occupied mount");
            put(level,mount(i).west(2),Blocks.POLISHED_DEEPSLATE);
            for (int z=-2; z<=6; z++) {
                put(level,origin.offset(-1,3-4*i,z),Blocks.SMOOTH_STONE);
                put(level,origin.offset(-2,3-4*i,z),Blocks.POLISHED_ANDESITE);
            }
        }
        prepare();
    }

    private static void prepare() {
        volley = null;
        var level = player.serverLevel();
        level.setDayTime(night ? 13700 : 6000);
        for (int x=-3; x<=3; x++) for (int y=-5; y<=0; y++) {
            BlockPos target = origin.offset(x,y,-27);
            if (!level.isEmptyBlock(target)) {
                check(level.getBlockState(target).is(Blocks.NETHERITE_BLOCK), "foreign target block");
                level.removeBlock(target,false);
            }
            if (impact()) put(level,target,Blocks.NETHERITE_BLOCK);
        }
        for (int i=0; i<3; i++) {
            BlockPos p = mount(i);
            if (level.getBlockState(p).is(gun(i))) level.removeBlock(p,false);
            check(level.setBlock(p,gun(i).defaultBlockState()
                    .setValue(BlockStateProperties.FACING,Direction.NORTH),3), "barrel " + i);
            check(level.getBlockEntity(p) instanceof AircraftCannonBlockEntity be
                    && be.nextAmmo()==CannonAmmo.HEI && be.rounds()==GUNS[i].capacity, "fresh belt");
            var cannon=(AircraftCannonBlockEntity)level.getBlockEntity(p);
            net.minecraft.world.level.block.entity.BlockEntity block = cannon;
            var tag=block.saveWithoutMetadata();
            byte[] belt=new byte[cannon.rounds()];
            java.util.Arrays.fill(belt,ammo().code);
            tag.putByteArray("belt",belt);
            block.load(tag);
            check(cannon.nextAmmo()==ammo(),"test belt");
            level.sendBlockUpdated(p,level.getBlockState(p),level.getBlockState(p),Block.UPDATE_CLIENTS);
        }
        Vec3 aim = Vec3.atCenterOf(origin);
        Vec3 offset;
        if (impact()) {
            aim = aim.add(0,-3.55,-25.6);
            offset = new Vec3(3.7,1.7,5.2);
            fov = 47;
        } else if (scene==Scene.TRACE) {
            aim = aim.add(0,0,-8.3);
            offset = new Vec3(20,0,0);
            fov = 46;
        } else {
            aim = aim.add(0,-.2,.9);
            offset = new Vec3(10.6,5,-2.5);
            fov = 53;
        }
        eye = aim.add(offset);
        look = offset.normalize().scale(-1);
        yaw = (float)Math.toDegrees(Math.atan2(offset.x,-offset.z));
        pitch = (float)Math.toDegrees(Math.atan2(offset.y,offset.horizontalDistance()));
        System.out.println("CSCALE_CAMERA "+prefix()+scene+" time="+level.getDayTime()+" eye="+eye
                +" yaw="+yaw+" pitch="+pitch+" fov="+fov);
        player.setDeltaMovement(Vec3.ZERO);
        player.teleportTo(level,eye.x,eye.y-player.getEyeHeight(),eye.z,yaw,pitch);
    }

    private record Launch(AutocannonShot shell, Vec3 point, Vec3 velocity) {}
    private static final class Volley {
        final Launch[] rounds = new Launch[3];
        final java.util.Map<AircraftCannonProfile,List<CannonTracePacket.Trace>> first =
                new java.util.EnumMap<>(AircraftCannonProfile.class);
        int spin, extra;
        volatile boolean launched, complete;
    }

    private static void power(int i) {
        var level=player.serverLevel();
        BlockPos p=mount(i);
        check(!level.hasNeighborSignal(p) && level.setBlock(p.west(),Blocks.POLISHED_BLACKSTONE_BUTTON
                .defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE,AttachFace.WALL)
                .setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.EAST)
                .setValue(BlockStateProperties.POWERED,true),3) && level.hasNeighborSignal(p), "redstone");
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void launch(TickEvent.LevelTickEvent e) {
        Volley v=volley;
        if (!ENABLED || v==null || v.complete || e.level!=player.serverLevel()) return;
        var level=player.serverLevel();
        if (e.phase==TickEvent.Phase.START) {
            if (v.launched) return;
            if (impact()) power(2);
            else {
                if (v.spin==0) power(1);
                if (v.spin==GUNS[1].spinUp) { power(0); power(2); }
                v.spin++;
            }
            return;
        }
        if (v.launched) {
            if (scene==Scene.FLASH && ++v.extra==13) {
                level.removeBlock(mount(1).west(),false);
                var be=(AircraftCannonBlockEntity)level.getBlockEntity(mount(1));
                check(GUNS[1].capacity-be.rounds()==42,"rotary burst");
                System.out.println("CSCALE_BURST PASS ticks=14 rounds=42");
            }
            return;
        }
        int fired=0;
        for (var shell : AutocannonBallisticsManager.active(level)) {
            if (shell.tickCount!=0) continue;
            int i=List.of(GUNS).indexOf(shell.profile());
            check(i>=0 && shell.ammoType()==ammo(),"round");
            var be=(AircraftCannonBlockEntity)level.getBlockEntity(mount(i));
            double bore=be.localMuzzle().distanceTo(shell.position());
            check(Math.abs(bore-(i==1 ? 2.5/16 : 0))<.002
                    && shell.getDeltaMovement().normalize().dot(NORTH)>.99, "launch geometry");
            v.first.computeIfAbsent(shell.profile(),k->new java.util.ArrayList<>()).add(
                    new CannonTracePacket.Trace(shell.getId(),shell.position(),shell.getDeltaMovement(),
                    shell.ammoType(),shell.tracer()));
            if (v.rounds[i]==null && shell.tracer())
                v.rounds[i]=new Launch(shell,shell.position(),shell.getDeltaMovement());
            fired++;
        }
        if (fired==0) return;
        check(fired==(impact()?1:5),"not simultaneous");
        for (int i=impact()?2:0; i<3; i++) {
            check(v.rounds[i]!=null,"missing tracer");
            if (i!=1 || scene!=Scene.FLASH) level.removeBlock(mount(i).west(),false);
        }
        System.out.println("CSCALE_LAUNCH PASS "+prefix()+scene+" tick="+level.getGameTime()+" rounds="+fired);
        v.launched=true;
    }

    @SubscribeEvent public static void history(TickEvent.ServerTickEvent e) {
        Volley v=volley;
        if (!ENABLED || v==null || !v.launched || v.complete || e.phase!=TickEvent.Phase.END) return;
        if (scene==Scene.FLASH && v.extra<13) return;
        for (Launch r : v.rounds) {
            if (r==null) continue;
            if (!r.shell.isRemoved()) return;
            check(Math.abs(r.shell.position().z-(origin.getZ()-(impact()?26:35)))<.005, "missed stop plate");
        }
        System.out.println("CSCALE_IMPACT PASS "+prefix()+scene+" at="+v.rounds[2].shell.position());
        v.complete=true;
    }

    // Keep this observer's tripod fixed even as the local shake envelopes play out.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tripod(ViewportEvent.ComputeCameraAngles e) {
        if (!ENABLED || eye==null || phase==Phase.DONE) return;
        e.setYaw(yaw);
        e.setPitch(pitch);
        e.setRoll(0);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void field(ViewportEvent.ComputeFov e) {
        if (ENABLED && eye!=null && phase!=Phase.DONE && e.usedConfiguredFov()) e.setFOV(fov);
    }

    private static boolean stable(Minecraft mc) {
        var cam = mc.gameRenderer.getMainCamera();
        if (cam.getPosition().distanceTo(eye)>.065 || Math.abs(Mth.wrapDegrees(cam.getYRot()-yaw))>.21
                || Math.abs(cam.getXRot()-pitch)>.21) return false;
        for (int i=0; i<3; i++) if (!mc.level.getBlockState(mount(i)).is(gun(i))
                || !(mc.level.getBlockEntity(mount(i)) instanceof AircraftCannonBlockEntity)) return false;
        return true;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void render(TickEvent.RenderTickEvent e) {
        if (!ENABLED || phase!=Phase.STILL || e.phase!=TickEvent.Phase.END || pending!=null || ticks<95) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level==null || mc.player==null || mc.isPaused() || !stable(mc)) { settled=0; return; }
        if (++settled<4) return;
        baseline = Screenshot.takeScreenshot(mc.getMainRenderTarget());
        phase = Phase.LIVE;
        ticks = 0;
        if (scene==Scene.FLASH && attempts==0) {
            try { write(baseline,"base","live"); }
            catch (IOException err) { throw new java.io.UncheckedIOException(err); }
        }
        volley = new Volley();
    }

    private static void write(NativeImage image,String name,String source) throws IOException {
        Path dest=folder.resolve(prefix()+name+".png");
        check(!Files.exists(dest),"duplicate "+name);
        image.writeToFile(dest);
        check(Files.size(dest)>1000,"empty frame");
        pictures++;
        System.out.println("CSCALE_WRITE "+prefix()+name+" source="+source);
    }

    private static final class Choice {
        NativeImage frame;
        double score;
        String source;
        void offer(NativeImage next, double value, String when) {
            if (value<=score) { next.close(); return; }
            if (frame!=null) frame.close();
            frame = next;
            score = value;
            source = (phase==Phase.LIVE ? "live" : "client-replay") + " " + when;
        }
        void clear() { if (frame!=null) frame.close(); frame=null; score=0; }
        void save(String name) throws IOException {
            check(frame!=null,"missing frame "+name);
            write(frame,name,source);
            frame.close();
            frame=null;
            score=0;
        }
    }

    // Score one image as a whole. No cropping, painting, compositing or per-lane frame selection.
    private static long lane(NativeImage image, int i, boolean plume) {
        int w=image.getWidth(), h=image.getHeight();
        check(w==baseline.getWidth() && h==baseline.getHeight(),"resized window");
        Vec3 right=look.cross(UP).normalize(), up=right.cross(look);
        boolean side=scene==Scene.TRACE;
        Launch round=volley.rounds[i];
        Vec3 rel=(impact()?round.shell.position():round.point).subtract(eye);
        double scale=h/(2*Math.tan(Math.toRadians(.5*fov))*rel.dot(look));
        double cx=.5*w+rel.dot(right)*scale, cy=.5*h-rel.dot(up)*scale;
        double radius=impact()?2.6:side?.85:i==0?.5:i==1?.95:1.7;
        int x0=(int)Math.max(1,cx+(impact()?-radius:side?3.0:plume?.05:-.45)*scale);
        int x1=(int)Math.min(w-1,cx+(impact()?radius:side?24:2.3*radius)*scale);
        int y0=(int)Math.max(1,cy-radius*scale), y1=(int)Math.min(h-1,cy+radius*scale);
        long value=0;
        int count=0, left=w, rightmost=0;
        for (int y=y0; y<y1; y++) for (int x=x0; x<x1; x++) {
            int c=image.getPixelRGBA(x,y), old=baseline.getPixelRGBA(x,y);
            int r=c&255, g=c>>8&255, b=c>>16&255;
            int dr=r-(old&255), dg=g-(old>>8&255), db=b-(old>>16&255);
            if (impact()) {
                if (scene==Scene.HEI && (r-b<42 || dr-db<23)) continue;
                if (Math.max(r,g)<130 || dr+dg+db<55 || Math.min(dr,dg)<2) continue;
                value+=dr+dg+Math.max(0,db);
            } else if (plume) {
                int change=Math.abs(dr)+Math.abs(dg)+Math.abs(db);
                if (change<13 || Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))>56) continue;
                value+=Math.min(change,120);
            } else {
                if (dr<18 || dg<7 || r<98 || g<44 || r-b<10 && Math.min(r,g)<240) continue;
                value+=dr+dg+Math.max(0,r-b);
            }
            count++;
            left=Math.min(left,x);
            rightmost=Math.max(rightmost,x);
        }
        // Require at least 1.65 ticks of travel on each lane, clear of both the muzzle and the stop.
        if (side && (rightmost-left<5 || rightmost<cx+1.65*volley.rounds[i].velocity.length()*scale
                || rightmost>w-4)) return 0;
        return count>=5 ? value : 0;
    }

    private static void sample(Minecraft mc, float partial, boolean plume) {
        mc.getMainRenderTarget().bindWrite(true);
        RenderSystem.clear(16640,Minecraft.ON_OSX);
        net.minecraft.client.renderer.FogRenderer.setupNoFog();
        RenderSystem.enableCull();
        mc.gameRenderer.render(partial,net.minecraft.Util.getNanos(),true);
        NativeImage image=Screenshot.takeScreenshot(mc.getMainRenderTarget());
        long a=impact()?0:lane(image,0,plume), b=impact()?0:lane(image,1,plume), c=lane(image,2,plume);
        double score=(impact() || plume) ? c : (double)a*b*c;
        String when="t="+ticks+" partial="+partial+" rows="+a+","+b+","+c;
        (plume?smoke:peak).offer(image,score,when);
        System.out.println("CSCALE_SAMPLE "+prefix()+scene+" plume="+plume+" "+when);
    }

    // Only if the live packet missed the capture window, replay that entire verified volley.
    private static void replay(Minecraft mc) {
        check(volley.complete && ++attempts<=2, "no complete simultaneous frame");
        replays++;
        ticks = 0;
        phase = Phase.REPLAY;
        System.out.println("CSCALE_REPLAY "+prefix()+scene+" reason=missed-frame");
        for (Launch r : volley.rounds) {
            var traces=volley.first.get(r.shell.profile());
            CannonTraces.receive(new CannonTracePacket(mc.level.dimension().location(),r.shell.profile(),traces));
            CannonEffects.emit(new CannonFxPacket(r.shell.profile(),false,
                    ShipAnchorPoint.world(r.point.x,r.point.y,r.point.z),NORTH,new Vec3(1,0,0),Vec3.ZERO));
        }
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ClientTickEvent e) throws IOException {
        if (!ENABLED || phase==Phase.DONE || e.phase!=TickEvent.Phase.END) return;
        Minecraft mc=Minecraft.getInstance();
        var server=mc.getSingleplayerServer();
        if (server==null || mc.level==null || mc.player==null || mc.isPaused()
                || mc.getOverlay()!=null || mc.screen!=null) return;
        if (pending!=null) {
            if (!pending.isDone()) return;
            pending.join();
            pending=null;
        }
        check(++ticks<320,"timeout "+phase);
        if (phase==Phase.WAIT) {
            if (ticks>=65) begin(mc);
            return;
        }
        if (phase==Phase.RESTORE) {
            check(pictures==12,"incomplete pictures");
            System.out.println("CSCALE_DONE PASS pictures="+pictures+" replays="+replays);
            Files.move(Files.writeString(home.resolve("cannonscale.tmp"),"PASS"),
                    home.resolve("cannonscale.done"),StandardCopyOption.ATOMIC_MOVE);
            phase=Phase.DONE;
            return;
        }
        if (phase==Phase.STILL || volley==null) return;
        if (!volley.launched || impact() && !volley.complete) {
            if (++waiting>120) check(false,"no launch or impact");
            ticks=0;
            return;
        }
        if (ticks>=95 && volley.complete && (peak.frame==null || scene==Scene.FLASH && smoke.frame==null)) {
            if (impact() || scene==Scene.FLASH && smoke.frame==null) {
                // The impact material and the rotary burst must come from the actual server.
                check(++attempts<=2,"missed live impact or plume");
                System.out.println("CSCALE_RETRY "+prefix()+scene);
                baseline.close();
                peak.clear();
                smoke.clear();
                ticks=settled=waiting=0;
                phase=Phase.STILL;
                pending=CompletableFuture.runAsync(CannonScaleProbe::prepare,server);
                return;
            }
            replay(mc);
        }
        // Capture the actual renderer between logical ticks as well on slow displays.
        if (impact()) {
            if (ticks<=6) sample(mc,.34f,false);
        } else if (ticks<=6 && peak.frame==null) {
            sample(mc,scene==Scene.TRACE?.23f:.44f,false);
            if (scene==Scene.TRACE && peak.frame==null) sample(mc,.87f,false);
        } else if (scene==Scene.FLASH && ticks>=12 && ticks<=16 && smoke.frame==null) sample(mc,.5f,true);
        if (!volley.complete || ticks<12 || peak.frame==null || scene==Scene.FLASH && smoke.frame==null) return;
        baseline.close();
        baseline=null;
        peak.save(scene.name().toLowerCase(java.util.Locale.ROOT));
        if (scene==Scene.FLASH) smoke.save("smoke");
        volley=null;
        ticks=settled=waiting=attempts=0;
        if (scene==Scene.APDS && night) {
            phase=Phase.RESTORE;
            pending=CompletableFuture.runAsync(()->{
                var level=player.serverLevel();
                level.setDayTime(before);
                level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(daylight,server);
            },server);
            return;
        }
        if (scene==Scene.APDS) {
            night=true;
            scene=Scene.FLASH;
        } else scene=Scene.values()[scene.ordinal()+1];
        phase=Phase.STILL;
        pending=CompletableFuture.runAsync(CannonScaleProbe::prepare,server);
    }
}
