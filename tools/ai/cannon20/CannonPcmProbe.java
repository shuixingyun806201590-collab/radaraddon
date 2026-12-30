package com.yourname.radaraddon.cannon20probe;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.audio.IndependentAudioOutput;
import com.yourname.radaraddon.audio.RadarAudioClient;
import com.yourname.radaraddon.audio.RadarPcmMixer;
import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.cannon.*;
import com.yourname.radaraddon.cannon.client.CannonAudioClient;
import com.yourname.radaraddon.cannon.client.CannonEffects;
import com.yourname.radaraddon.cannon.client.CannonTraces;
import com.yourname.radaraddon.cannon.seat.CannonAudioPacket;
import com.yourname.radaraddon.client.HitSfxClientConfig;
import com.yourname.radaraddon.sfx.hit.HitSfxKind;
import com.yourname.radaraddon.sfx.hit.HitSfxMaterial;
import com.yourname.radaraddon.vs2.*;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.SourceDataLine;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import static com.yourname.radaraddon.cannon.seat.CannonAudioPacket.*;
import static com.yourname.radaraddon.audio.RadarPcmMixer.*;

/** Disposable TK-017-only cinematography. Inputs are scripted production packets, not live combat. */
@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT)
public final class CannonPcmProbe {
    private static final boolean ENABLED = Boolean.getBoolean("cannon20.pcm") && System.getProperty("tk017.slot")!=null;
    private static final int LENGTH=360, PER_TICK=RATE/20;
    private static final AircraftCannonProfile GUN = AircraftCannonProfile.HEAVY, LARGE = AircraftCannonProfile.SINGLE_75;
    private static final Vec3 NORTH = new Vec3(0,0,-1), EAST = new Vec3(1,0,0), UP = new Vec3(0,1,0);
    private static final String[] NAMES = {"cockpit", "external", "airburst", "flyby"};
    private static final int[] CUTS = {0,80,160,280,LENGTH};
    private static Path home, out;
    private static ServerPlayer player;
    private static volatile long ship;
    private static volatile BlockPos seat, mount, origin;
    private static volatile ShipAnchorPoint muzzle;
    private static volatile Vec3 eye;
    private static float yaw, pitch;
    private static double fov;
    private static CompletableFuture<Void> pending;
    private static int age, frames, shot, scene, settled, step, serial=600000;
    private static boolean recording, done;
    private static final StringBuilder events = new StringBuilder("scene,tick,seconds,sample,event,x,y,z,distance,wall_ns\n");
    private static final StringBuilder times = new StringBuilder("frame,scene,tick,seconds,sample,wall_ns,cameraX,cameraY,cameraZ,yaw,pitch,fov\n");
    private static final StringBuilder levels = new StringBuilder("scene,tick,seconds,sample,rms_left,rms_right,peak\n");
    private static Capture capture;

    private static void verify(boolean value, String why) {
        if (!value) throw new IllegalStateException("CPCM " + why);
    }

    /** This runs only inside the isolated client, or via the explicit classpath smoke check below.
     * Substitute the last Java Sound sink. Production resource decode, mixing, attenuation, DSP,
     * frame delays and stereo output remain intact. A zero-gain loop clocks authentic idle silence. */
    private static final class Capture implements AutoCloseable {
        final IndependentAudioOutput bus = IndependentAudioOutput.get();
        final byte[] pcm = new byte[(LENGTH*PER_TICK+BLOCK)*4];
        final Field field;
        final Object original;
        final Handle silent = new Handle(Group.LOOP, true, false, 0, new Pose(0,0,0,1));
        int received, grant;
        boolean closed;

        Capture() throws Exception {
            field=IndependentAudioOutput.class.getDeclaredField("device");
            field.setAccessible(true);
            original=field.get(bus);
            var sink=Proxy.newProxyInstance(SourceDataLine.class.getClassLoader(),new Class<?>[]{SourceDataLine.class},
                    (proxy,m,args) -> switch(m.getName()) {
                        case "write" -> write((int)args[2]);
                        case "close", "stop", "flush", "start" -> null;
                        case "isOpen","isRunning","isActive" -> true;
                        case "toString" -> "TK-017 PCM";
                        default -> throw new IllegalStateException("Unexpected line method "+m.getName());
                    });
            Object device=Proxy.newProxyInstance(field.getType().getClassLoader(),new Class<?>[]{field.getType()},
                    (proxy,m,args)->sink);
            field.set(bus,device);
            try {
                verify(field.get(bus)==device,"cannot install in-memory sink");
                bus.clear();
                bus.probe(this::tap);
                bus.play(silent,"whistle_carrier_light_pcm",true,0,0);
            } catch (Throwable t) { close(); throw t; }
        }

        private synchronized int write(int bytes) throws InterruptedException {
            while (!closed && received>=grant) wait();
            return bytes;
        }
        private synchronized void tap(byte[] bytes,int size) {
            if (closed) return;
            System.arraycopy(bytes,0,pcm,received*4,size);
            received+=size/4;
            notifyAll();
        }
        synchronized void advance(int tick) throws InterruptedException {
            grant=tick*PER_TICK;
            notifyAll();
            long deadline=System.nanoTime()+5_000_000_000L;
            while (received<grant) {
                verify(silent.active() && System.nanoTime()<deadline,"PCM stall at "+received+"/"+grant);
                wait(25);
            }
        }
        @Override public synchronized void close() throws Exception {
            if (closed) return;
            closed=true;
            bus.probe(null);
            silent.stop();
            field.set(bus,original);
            bus.clear();
            notifyAll();
            verify(field.get(bus)==original,"sink not restored");
        }
        int peak(int from,int to) {
            int peak=0;
            for (int i=4*from; i<4*to; i+=2)
                peak=Math.max(peak,Math.abs((pcm[i]&255)|(pcm[i+1]<<8)));
            return peak;
        }
        void save() throws IOException {
            for (int t=0,s=0;t<LENGTH;t++) {
                if (t==CUTS[s+1]) s++;
                double left=0,right=0;
                for (int i=4*t*PER_TICK;i<4*(t+1)*PER_TICK;i+=4) {
                    int l=(pcm[i]&255)|(pcm[i+1]<<8),r=(pcm[i+2]&255)|(pcm[i+3]<<8);
                    left+=(double)l*l;
                    right+=(double)r*r;
                }
                levels.append(NAMES[s]).append(',').append(t).append(',').append(t*.05).append(',')
                        .append(t*PER_TICK).append(',').append(Math.sqrt(left/PER_TICK)).append(',')
                        .append(Math.sqrt(right/PER_TICK)).append(',').append(peak(t*PER_TICK,(t+1)*PER_TICK)).append('\n');
            }
            Files.write(out.resolve("mix.s16le"), Arrays.copyOf(pcm,4*LENGTH*PER_TICK),StandardOpenOption.CREATE_NEW);
            Files.writeString(out.resolve("levels.csv"),levels,StandardOpenOption.CREATE_NEW);
            for (int i=0;i<NAMES.length;i++) {
                int peak=peak(CUTS[i]*PER_TICK,CUTS[i+1]*PER_TICK);
                System.out.println("CPCM_AUDIO "+NAMES[i]+" peak="+peak+" from="+CUTS[i]*PER_TICK);
                verify(peak>10,"silent "+NAMES[i]);
            }
        }
    }

    /** Run manually with the project Java class path and resources, without a game or device. */
    public static void main(String[] args) throws Exception {
        try (var c=new Capture()) {
            c.advance(2);
            verify(c.peak(0,PER_TICK*2)==0,"silent clock");
            Handle check=new Handle(Group.COMBAT,false,false,0,new Pose(0,.65,.5,1));
            c.bus.play(check,"sonic_boom_near_pcm",true,0,0);
            Thread.sleep(125);
            c.advance(20);
            verify(c.peak(2*PER_TICK,RATE)>100,"empty smoke test");
            System.out.println("CPCM_DEVICE received="+c.received+" peak="+c.peak(0,RATE));
        }
        System.out.println("CPCM_DEVICE PASS restored");
    }

    private static void start(Minecraft mc) throws Exception {
        var server=mc.getSingleplayerServer();
        String id=System.getProperty("tk017.clientId","");
        home=Path.of("/tmp/tk017_pool/clients").resolve(id);
        Path dest=Path.of(System.getProperty("cannon20.pcm.out")).toRealPath();
        verify(id.matches("[a-f0-9]{32}") && id.equals(System.getenv("TK017_CLIENT_ID"))
                && "1".equals(System.getenv("TK017_VS2"))
                && home.equals(mc.gameDirectory.toPath().toRealPath())
                && Files.readString(dest.resolve("client.id")).strip().equals(id)
                && server.getWorldPath(LevelResource.ROOT).toRealPath().equals(home.resolve("saves/tk017")),
                "refuse outside private TK-017 world");
        verify(HitSfxClientConfig.independentAudio() && HitSfxClientConfig.flyby(),"PCM or flyby disabled");
        out=Files.createDirectory(dest.resolve("pcm"));
        Files.createDirectory(out.resolve("frames"));
        mc.options.hideGui=true;
        if (mc.options.renderDistance().get()<4) mc.options.renderDistance().set(4);
        mc.options.pauseOnLostFocus=false;
        mc.options.particles().set(net.minecraft.client.ParticleStatus.ALL);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
        mc.options.graphicsMode().set(net.minecraft.client.GraphicsStatus.FAST);
        mc.options.damageTiltStrength().set(0d);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 768,432);
        mc.resizeDisplay();
        UUID pilot=mc.player.getUUID();
        pending=CompletableFuture.runAsync(()->build(server.getPlayerList().getPlayer(pilot)),server);
        age=0;
        System.out.println("CPCM_BEGIN private="+id+" output="+out+" timebase=20fps capture=10fps sample_rate=44100");
    }

    private static void build(ServerPlayer p) {
        player=p;
        p.setGameMode(GameType.CREATIVE);
        p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        var level=p.serverLevel();
        origin=p.blockPosition().above(8);
        verify(level.hasChunksAt(origin.offset(-5,-1,-6),origin.offset(5,5,6)),"missing stage");
        List<BlockPos> hull=new ArrayList<>();
        for (int x=-4;x<=4;x++) for (int z=-4;z<=3;z++) {
            if (Math.abs(x)>2 && (z<-2 || z>1)) continue;
            BlockPos at=origin.offset(x,0,z);
            verify(level.isEmptyBlock(at),"occupied stage");
            Block block=Math.abs(x)==2? Blocks.POLISHED_DEEPSLATE : Math.abs(x)>2 ? Blocks.SMOOTH_STONE : Blocks.IRON_BLOCK;
            level.setBlock(at,block.defaultBlockState(),2);
            hull.add(at);
        }
        BlockPos anchor=origin.above();
        level.setBlock(anchor,((Block)MianbaosModernwarfareModBlocks.SEATBLOCK.get()).defaultBlockState(),3);
        hull.add(anchor);
        for(int s:new int[]{-1,1}) for(int z=-1;z<=1;z++) {
            var at=origin.offset(s,1,z);
            level.setBlock(at,Blocks.POLISHED_DEEPSLATE.defaultBlockState(),2);
            hull.add(at);
            if (z==1) {
                level.setBlock(at.above(),Blocks.IRON_BARS.defaultBlockState(),2);
                hull.add(at.above());
            }
        }
        var vs=VS2ShipOps.createShipWithBlocks(level,origin,hull);
        ship=VsPhysics.shipId(vs);
        verify(ship>0 && VsPhysics.setStatic(vs,true),"VS2 assembly");
        p.teleportTo(level,origin.getX()+.5,origin.getY()+2,origin.getZ()+5,180,8);
        System.out.println("CPCM_HULL id="+ship+" origin="+origin);
    }

    private static void board() {
        var level=player.serverLevel();
        Object hull=VsPhysics.loadedShipById(level,ship);
        if (hull==null) return;
        if (seat==null) {
            var b=VsPhysics.localBounds(hull);
            if (b==null) return;
            for(var candidate:BlockPos.betweenClosed(BlockPos.containing(b.minX,b.minY,b.minZ),
                    BlockPos.containing(b.maxX,b.maxY,b.maxZ))) {
                if (level.getBlockState(candidate).is(MianbaosModernwarfareModBlocks.SEATBLOCK.get())) {
                    seat=candidate.immutable();
                    break;
                }
            }
            if (seat==null) return;
            mount=seat.offset(2,0,-3);
            verify(level.setBlock(mount,((Block)AircraftCannonRegistry.GUN_HEAVY.get()).defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.NORTH),3),"VS2 gun");
            var be=(AircraftCannonBlockEntity)level.getBlockEntity(mount);
            muzzle=ShipAnchor.at(level,be.localMuzzle());
            verify(muzzle!=null && muzzle.shipId==ship,"gun ship mismatch");
            System.out.println("CPCM_MOUNT seat="+seat+" mount="+mount+" ship="+ship);
            return;
        }
        if (player.getVehicle()==null) {
            level.getBlockState(seat).use(level,player,InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(seat),Direction.UP,seat,false));
        }
    }

    private static void observe() {
        var l=player.serverLevel();
        if (player.isPassenger()) player.stopRiding();
        player.setGameMode(GameType.SPECTATOR);
        Vec3 gun=new Vec3(muzzle.wx,muzzle.wy,muzzle.wz);
        eye=scene==1 ? gun.add(5.4,2.2,2.7) : Vec3.atCenterOf(origin).add(15,-5.2,4);
        if(scene==1) aim(eye,gun.add(0,0,.6),54);
        else if(scene==2) aim(eye,eye.add(0,12,-171),12);
        else aim(eye,eye.add(0,1,-35),58);
        player.setDeltaMovement(Vec3.ZERO);
        player.teleportTo(l,eye.x,eye.y-player.getEyeHeight(),eye.z,yaw,pitch);
        System.out.println("CPCM_GROUND scene="+NAMES[scene]+" eye="+eye);
    }

    private static void aim(Vec3 from,Vec3 target,double field) {
        var v=target.subtract(from);
        yaw=(float)Math.toDegrees(Math.atan2(-v.x,v.z));
        pitch=(float)Math.toDegrees(Math.atan2(-v.y,v.horizontalDistance()));
        fov=field;
    }

    private static boolean stable(Minecraft mc) {
        if (mc.getCameraEntity()!=mc.player) return false;
        var cam=mc.gameRenderer.getMainCamera();
        if (scene<=1 && (mount==null || !(mc.level.getBlockEntity(mount) instanceof AircraftCannonBlockEntity))) return false;
        if (scene==0) {
            if (!(mc.player.getVehicle() instanceof Seat2Entity) || VsPhysics.shipId(VsPhysics.seatedShip(mc.player))!=ship)
                return false;
            eye=cam.getPosition();
            Vec3 muzzlePos=ShipAnchor.resolve(mc.level,muzzle);
            if (eye.distanceTo(muzzlePos)>8) return false;
            aim(eye,muzzlePos.add(-1.35,.25,-1.2),65);
            return true;
        }
        return !mc.player.isPassenger() && cam.getPosition().distanceTo(eye)<.15;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tripod(ViewportEvent.ComputeCameraAngles e) {
        if (!ENABLED || eye==null || done) return;
        e.setYaw(yaw);
        e.setPitch(pitch);
        e.setRoll(0);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void field(ViewportEvent.ComputeFov e) {
        if (ENABLED && eye!=null && !done && e.usedConfiguredFov()) e.setFOV(fov);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void range(ViewportEvent.RenderFog e) {
        if (ENABLED && scene==2 && eye!=null && !done) {
            // Keep the distant airburst within clear-day visibility on the low-distance software profile.
            e.setNearPlaneDistance(202);
            e.setFarPlaneDistance(220);
            e.setCanceled(true);
        }
    }

    private static void mark(String kind,Vec3 at) {
        events.append(NAMES[scene]).append(',').append(step).append(',').append(step*.05).append(',')
                .append(step*PER_TICK).append(',').append(kind).append(',').append(at.x).append(',')
                .append(at.y).append(',').append(at.z).append(',').append(at.distanceTo(eye))
                .append(',').append(System.nanoTime()).append('\n');
    }
    private static ShipAnchorPoint world(Vec3 p) { return ShipAnchorPoint.world(p.x,p.y,p.z); }

    private static void audio(Minecraft mc, long source, AircraftCannonProfile gun, int cue, ShipAnchorPoint p) {
        CannonAudioClient.receive(new CannonAudioPacket(mc.level.dimension().location(),source,gun,cue,p));
    }
    private static void trace(Minecraft mc,int id,AircraftCannonProfile profile,CannonAmmo ammo,Vec3 at,Vec3 velocity) {
        CannonTraces.receive(new CannonTracePacket(mc.level.dimension().location(),profile,List.of(
                new CannonTracePacket.Trace(id,at,velocity,ammo,true))));
    }

    private static void rotary(Minecraft mc,int t) {
        var gun=(AircraftCannonBlockEntity)mc.level.getBlockEntity(mount);
        var p=ShipAnchor.resolve(mc.level,muzzle);
        verify(gun!=null && gun.profile==GUN,"mounted gun disappeared");
        if (scene==0) verify(mc.player.isPassenger() && VsPhysics.shipId(VsPhysics.seatedShip(mc.player))==ship,"unseated");
        int j=t<41 ? t-6 : t-41;
        if (j==0) {
            audio(mc,mount.asLong(),GUN,SPIN,muzzle);
            mark("spin",p);
        }
        if (j>=0 && j<GUN.spinUp) ((net.minecraft.world.level.block.entity.BlockEntity)gun).triggerEvent(2,0);
        int elapsed=j-GUN.spinUp;
        if (elapsed>=0 && elapsed<19) {
            ((net.minecraft.world.level.block.entity.BlockEntity)gun).triggerEvent(1,GUN.volley);
            if (elapsed%CannonSoundRules.PULSE_TICKS==0)
                audio(mc,mount.asLong(),GUN,FIRE,muzzle);
            CannonEffects.emit(new CannonFxPacket(GUN,false,muzzle,NORTH,EAST,Vec3.ZERO,ship,GUN.volley));
            var traces=new ArrayList<CannonTracePacket.Trace>();
            for (int i=0;i<GUN.volley;i++) {
                double angle=2*Math.PI*(shot%7)/7;
                Vec3 at=p.add(2.5/16*Math.cos(angle),2.5/16*Math.sin(angle),0);
                Vec3 v=NORTH.add(.006*Math.sin(shot*1.3),.008*Math.cos(shot*1.5),0).normalize()
                        .scale(GUN.speed(CannonAmmo.HEI));
                traces.add(new CannonTracePacket.Trace(++serial,at,v,CannonAmmo.HEI,CannonVisuals.of(GUN).tracer(shot++)));
            }
            CannonTraces.receive(new CannonTracePacket(mc.level.dimension().location(),GUN,traces));
            mark("volley_3",p);
        }
        if (elapsed==19) {
            audio(mc,mount.asLong(),GUN,STOP,muzzle);
            mark("stop",p);
        }
    }

    private static void remote(Minecraft mc, int t) {
        for (int i=0;i<2;i++) {
            int j=t-(i==0?12:54), id=729000+i;
            if (j!=0 && j!=6) continue;
            int s=i==0?1:-1;
            Vec3 target=eye.add(7*s,i==0?10:15,-170);
            Vec3 v=EAST.scale(s*LARGE.speed(CannonAmmo.VT));
            Vec3 start=target.subtract(v.scale(6));
            if (j==0) {
                audio(mc,id,LARGE,FIRE,world(start));
                CannonEffects.emit(new CannonFxPacket(LARGE,false,world(start),v.normalize(),NORTH.scale(-s),Vec3.ZERO));
                trace(mc,id,LARGE,CannonAmmo.VT,start,v);
                mark("distant_75",start);
            } else {
                CannonImpactFx.receive(new CannonHitPacket(mc.level.dimension().location(),id,LARGE,CannonAmmo.VT,
                        0,world(target),HitSfxKind.SURFACE,HitSfxMaterial.EARTH,v.normalize(),UP,
                        CannonImpact.Burst.AIR,true,true));
                mark("VT_airburst",target);
            }
        }
    }

    private static void passes(Minecraft mc, int t) {
        for(int i=0;i<3;i++) {
            int j=t-8-i*23, id=735000+i;
            if (j!=0 && j!=4) continue;
            Vec3 closest=eye.add(i==1?.95:-1.05,.24,0);
            Vec3 flight=NORTH.scale(-GUN.speed(CannonAmmo.API));
            if (j==0) {
                Vec3 origin=closest.subtract(flight.scale(4.56));
                trace(mc,id,GUN,CannonAmmo.API,origin,flight);
                mark("incoming",origin);
            } else {
                audio(mc,id,GUN,PASS_SUPER,world(closest));
                mark(i==1?"pass_right":"pass_left",closest);
            }
        }
    }

    private static boolean sample;
    private static double originalMaster=-1, originalBlocks=-1;
    private static void setupSound(Minecraft mc) throws Exception {
        // Only the disposable client's in-game gains. The mixer never writes to the host device.
        var master=mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER);
        var blocks=mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.BLOCKS);
        originalMaster=master.get();
        originalBlocks=blocks.get();
        master.set(1d);
        blocks.set(1d);
        RadarAudioClient.clear();
        capture=new Capture();
    }
    private static void cleanup(Minecraft mc) throws Exception {
        if (capture!=null) {
            capture.close();
            capture=null;
        }
        if (originalMaster>=0) {
            mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(originalMaster);
            mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.BLOCKS).set(originalBlocks);
            originalMaster=-1;
        }
        done=true;
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void feed(TickEvent.ClientTickEvent e) throws Exception {
        if (!ENABLED || done || e.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        sample=false;
        try {
            var server=mc.getSingleplayerServer();
            if (server==null || mc.player==null || mc.level==null || mc.isPaused()
                    || mc.getOverlay()!=null || mc.screen!=null) return;
            verify(++age<800,"stage timeout scene="+scene+" mounted="+mc.player.isPassenger()
                    +" hull="+VsPhysics.shipId(VsPhysics.seatedShip(mc.player))+" seat="+seat);
            if (home==null) {
                if (age>=75) start(mc);
                return;
            }
            if (pending!=null) {
                if (!pending.isDone()) return;
                pending.join();
                pending=null;
            }
            if (!recording) {
                if (scene==0 && age>=24 && age%6==0 && !mc.player.isPassenger()) {
                    pending=CompletableFuture.runAsync(CannonPcmProbe::board,server);
                    return;
                }
                if (age<26 || !stable(mc)) { settled=0; return; }
                if (++settled<10) return;
                if (capture==null) setupSound(mc);
                if (scene==0) System.out.println("CPCM_SEAT PASS passenger="+mc.player.getVehicle().getClass().getName()+" hull="+ship);
                if (scene==2) verify(mc.gameRenderer.getDepthFar()>190,"far plane "+mc.gameRenderer.getDepthFar());
                System.out.println("CPCM_SCENE "+NAMES[scene]+" tick="+step+" ship="+ship+" eye="+eye);
                shot=0;
                recording=true;
            }
            int t=step-CUTS[scene];
            if (scene<=1) rotary(mc,t);
            else if (scene==2) remote(mc,t);
            else passes(mc,t);
            sample=true;
        } catch(Throwable failure) {
            cleanup(mc);
            throw failure;
        }
    }

    private static void photograph(Minecraft mc) throws IOException {
        mc.getMainRenderTarget().bindWrite(true);
        RenderSystem.clear(16640,Minecraft.ON_OSX);
        net.minecraft.client.renderer.FogRenderer.setupNoFog();
        RenderSystem.enableCull();
        mc.gameRenderer.render(.5f,net.minecraft.Util.getNanos(),true);
        var cam=mc.gameRenderer.getMainCamera();
        var pos=cam.getPosition();
        String file=String.format(Locale.ROOT,"%04d.png",frames);
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            if (frames==0) System.out.println("CPCM_RESOLUTION "+image.getWidth()+"x"+image.getHeight());
            image.writeToFile(out.resolve("frames").resolve(file));
        }
        times.append(frames).append(',').append(NAMES[scene]).append(',').append(step).append(',')
                .append(step*.05).append(',').append(step*PER_TICK).append(',').append(System.nanoTime()).append(',')
                .append(pos.x).append(',').append(pos.y).append(',').append(pos.z).append(',')
                .append(cam.getYRot()).append(',').append(cam.getXRot()).append(',').append(fov).append('\n');
        frames++;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void record(TickEvent.ClientTickEvent e) throws Exception {
        if(!ENABLED || done || e.phase!=TickEvent.Phase.END || !sample) return;
        sample=false;
        var mc=Minecraft.getInstance();
        try {
            if (step%2==0) photograph(mc);
            capture.advance(++step);
            if (step!=CUTS[scene+1]) return;
            Files.writeString(out.resolve("events.csv"),events);
            Files.writeString(out.resolve("frames.csv"),times);
            System.out.println("CPCM_CUT "+NAMES[scene]+" tick="+step+" frames="+frames
                    +" pcm="+capture.received+" peak="+capture.peak(CUTS[scene]*PER_TICK,step*PER_TICK));
            recording=false;
            age=settled=0;
            if (++scene<NAMES.length) {
                pending=CompletableFuture.runAsync(CannonPcmProbe::observe,mc.getSingleplayerServer());
                return;
            }
            verify(frames==LENGTH/2 && capture.received>=PER_TICK*LENGTH,"short capture");
            capture.save();
            cleanup(mc);
            System.out.println("CPCM_DONE PASS frames="+frames+" samples="+LENGTH*PER_TICK
                    +" fps=10 rate=44100 channels=2 format=s16le production=packet-replay sink=memory");
            Files.move(Files.writeString(home.resolve("cannonpcm.tmp"),"PASS"),
                    home.resolve("cannonpcm.done"),StandardCopyOption.ATOMIC_MOVE);
        } catch(Throwable failure) {
            cleanup(mc);
            throw failure;
        }
    }
}
