package com.yourname.radaraddon.cannon20probe;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.cannon.*;
import com.yourname.radaraddon.cannon.client.CannonRadarClient;
import com.yourname.radaraddon.cannon.client.TurretSight;
import com.yourname.radaraddon.cannon.seat.SeatCannonClient;
import com.yourname.radaraddon.client.CameraPositions;
import com.yourname.radaraddon.client.eo.EoClientSession;
import com.yourname.radaraddon.client.eo.EoKeys;
import com.yourname.radaraddon.client.eo.FlightPhotoOptics;
import com.yourname.radaraddon.client.eo.FlightPhotoPick;
import com.yourname.radaraddon.eo.EoStations;
import com.yourname.radaraddon.rotor.RotorKind;
import com.yourname.radaraddon.rotor.RotorRegistry;
import com.yourname.radaraddon.testflight.craft.CraftSessions;
import com.yourname.radaraddon.testflight.craft.client.CraftClient;
import com.yourname.radaraddon.testflight.craft.client.CraftKeys;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;

import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import org.joml.Quaterniond;

import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * One disposable TK-017 VS2 world. The range uses live projectiles, not replayed effects.
 * The rotor rig rides a narrow stand. A scripted series of world poses exercises tracking
 * across an arc independently of the aircraft's lift, trim and pilot skill.
 */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CannonTurretProbe {
    private static final boolean POSE_ONLY=Boolean.getBoolean("cannon20.turret.pose");
    private static final boolean IMPACT=Boolean.getBoolean("cannon20.turret.impact");
    private static final boolean ENABLED = Boolean.getBoolean("cannon20.turret")
            && System.getProperty("tk017.slot")!=null;
    private enum Step { START, MODEL, BELT, EMPTY, HEI, APDS, BUILD, BOARD, WARM, ASSIST, LEFT, RIGHT, LIMIT,
        MANUAL, CAMERA, RETURN, PHOTO, SELECT, LOCK, HIDE, RETAIN, ARC, FIRE, CEASE, UNLOCK, RELEASE,
        DAY, DUSK, COOL, RANGE, ZOOM, SIGHT, SHOT, BURST, DONE }
    private static volatile Step step=Step.START;
    private static volatile Throwable failedCheck;
    private static int ticks, frames, images, calm, shotsBefore, arc, attempts, sampled;
    private static long first, lastFrame;
    private static Path home, folder;
    private static boolean isolated, body, held;
    private static ServerPlayer pilot;
    private static ServerLevel world;
    private static volatile BlockPos stand, seat, turret;
    private static BlockPos mount;
    private static volatile long shipId, targetId;
    private static Object hull, target;
    private static volatile Vec3 point, shipWorld, targetWorld;
    private static Vec3 homePos, originTarget, standPose;
    private static volatile String mode="NONE";
    private static volatile boolean clear;
    private static volatile float yaw, pitch;
    private static volatile int fired, age, linked;
    private static int roundTick;
    private static volatile AutocannonShot testRound;
    private static volatile boolean atPlate;
    private static final int DECK_DROP=73;
    private static final double SIDE_SPEED=1.8;
    private static volatile boolean drift;
    private static volatile Vec3 hullSpeed, contactPoint;
    private static Vec3 rigAnchor, measuredCenter, measuredCross, localEye, frameRay, launchCenter;
    private static long clientClock, exposureClock;
    private static int shiftTicks, contactAge;
    private static long idleHeat;
    private static CompletableFuture<Void> pending;
    private static Vec3 eye;
    private static float cameraYaw, cameraPitch;
    private static double lens;
    private static long strongest;
    private static com.mojang.blaze3d.platform.NativeImage best;

    private static void check(boolean ok, String why) {
        if (!ok) throw new IllegalStateException("CTURRET "+why);
    }

    private static void go(Step next) {
        step=next;
        ticks=calm=frames=sampled=0;
        System.out.println("CTURRET_STEP "+step+" t="+age+" rounds="+fired+" mode="+mode+" yaw="+yaw+" pitch="+pitch);
    }

    private static void task(Runnable action) {
        check(pending==null,"overlapping server jobs");
        pending=CompletableFuture.runAsync(action,Minecraft.getInstance().getSingleplayerServer());
    }

    private static void begin(Minecraft mc) throws Exception {
        var server=mc.getSingleplayerServer();
        String id=System.getProperty("tk017.clientId","");
        Path path=Path.of("/tmp/tk017_pool/clients").resolve(id);
        check(id.matches("[a-f0-9]{32}") && id.equals(System.getenv("TK017_CLIENT_ID"))
                && "1".equals(System.getenv("TK017_VS2")) && System.getenv("DISPLAY").matches(":[0-9]+")
                && path.equals(mc.gameDirectory.toPath().toRealPath())
                && path.resolve("saves/tk017").equals(server.getWorldPath(LevelResource.ROOT).toRealPath()),
                "refusing non-pool display or save");
        home=path;
        isolated=true;
        folder=Files.createDirectories(home.resolve("screenshots"));
        mc.options.pauseOnLostFocus=false;
        mc.options.hideGui=true;
        mc.options.particles().set(net.minecraft.client.ParticleStatus.ALL);
        mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
        mc.options.graphicsMode().set(net.minecraft.client.GraphicsStatus.FAST);
        mc.options.damageTiltStrength().set(0d);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        GLFW.glfwFocusWindow(mc.getWindow().getWindow());
        UUID idPlayer=mc.player.getUUID();
        first=System.nanoTime();
        if (IMPACT) {
            check(!POSE_ONLY,"choose one private probe");
            if (mc.options.renderDistance().get()<6) {
                mc.options.renderDistance().set(6);
                mc.options.broadcastOptions();
            }
        }
        // Register the tripod after existing pilot camera listeners. Cockpit and EO shots use no override.
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,CannonTurretProbe::tripod);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,CannonTurretProbe::field);
        task(()->range(server.getPlayerList().getPlayer(idPlayer)));
        go(Step.MODEL);
        System.out.println("CTURRET_BEGIN private="+id+" controls=flight-mouse,camera,keyboard,attack orbit=scripted-vs-poses");
    }

    private static void input(String... args) throws Exception {
        check(isolated,"not a private display");
        var command=new ArrayList<>(List.of("/usr/bin/xdotool"));
        command.addAll(List.of(args));
        var child=new ProcessBuilder(command).inheritIO().start();
        if (!child.waitFor(2,TimeUnit.SECONDS)) {
            child.destroyForcibly();
            throw new IOException("input timeout");
        }
        check(child.exitValue()==0,"input "+command);
    }

    private static void button(boolean down) throws Exception {
        if (held==down) return;
        input(down?"mousedown":"mouseup","1");
        held=down;
    }

    private static void tripod(ViewportEvent.ComputeCameraAngles e) {
        if (eye==null || step==Step.DONE) return;
        CameraPositions.setDirector(e.getCamera(),eye);
        e.setYaw(cameraYaw);
        e.setPitch(cameraPitch);
        e.setRoll(0);
    }
    private static void field(ViewportEvent.ComputeFov e) {
        if (eye!=null && step!=Step.DONE && e.usedConfiguredFov()) e.setFOV(lens);
    }
    private static void view(Vec3 at, double x, double y, double z, double fov) {
        eye=at.add(x,y,z);
        lens=fov;
        cameraYaw=(float)Math.toDegrees(Math.atan2(x,-z));
        cameraPitch=(float)Math.toDegrees(Math.atan2(y,Math.hypot(x,z)));
        Minecraft.getInstance().options.hideGui=true;
        frames=0;
    }
    private static void cockpit(Minecraft mc) {
        eye=null;
        mc.options.hideGui=false;
        frames=0;
    }
    private static void outside(Minecraft mc, boolean wide) {
        var clientHull=VsPhysics.seatedShip(mc.player);
        Vec3 pivot=VsPhysics.pointToWorld(clientHull,Vec3.atCenterOf(turret),true);
        check(pivot!=null,"client hull transform");
        if (wide) view(pivot.add(0,-.95,-1.75),6.6,-1.25,-2.15,48);
        else if (step==Step.ASSIST || step==Step.CAMERA) view(pivot.add(0,-.47,-.40),.93,-1.80,-4.55,37);
        else view(pivot.add(0,-.48,-.56),4.15,-1.48,-2.65,38);
    }

    private static void write(com.mojang.blaze3d.platform.NativeImage image,String name) throws IOException {
        Path dest=folder.resolve("turret-"+name+".png");
        check(!Files.exists(dest),"duplicate "+name);
        image.writeToFile(dest);
        check(Files.size(dest)>1000,"empty "+name);
        images++;
        System.out.println("CTURRET_WRITE turret-"+name+" t="+age+" mode="+mode+" yaw="+yaw+" pitch="+pitch+
                " clear="+clear+" shots="+fired+" ship="+shipWorld+" lock="+point+" target="+targetWorld);
    }
    private static boolean synced(Minecraft mc) {
        return mc.level.getBlockEntity(turret) instanceof BellyTurretCannonBlockEntity b
                && Math.abs(b.yawDegrees(1)-yaw)<.5 && Math.abs(b.pitchDegrees(1)-pitch)<.5
                && b.canFire()==clear && b.trackingMode().equals(mode);
    }
    private static void photo(Minecraft mc,String name) throws IOException {
        if(eye!=null && turret!=null) {
            // Release the mounted camera for one external exposure, outside all pilot input ticks.
            boolean prior=com.yourname.radaraddon.client.PeriscopeClientController.isActive;
            try {
                if (step==Step.CAMERA) com.yourname.radaraddon.client.PeriscopeClientController.isActive=true;
                renderNow(mc);
            } finally {
                com.yourname.radaraddon.client.PeriscopeClientController.isActive=prior;
            }
        }
        if (turret!=null && mc.level.getBlockEntity(turret) instanceof BellyTurretCannonBlockEntity b)
            System.out.println("CTURRET_CLIENT "+name+" yaw="+b.yawDegrees(1)+" pitch="+b.pitchDegrees(1)
                    +" ready="+b.canFire()+" mode="+b.trackingMode()+" eye="+mc.gameRenderer.getMainCamera().getPosition());
        try (var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {write(image,name);}
    }
    private static void renderNow(Minecraft mc) {
        // Slow software rendering can advance several ticks between display swaps. Score whole frames only.
        mc.getMainRenderTarget().bindWrite(true);
        RenderSystem.clear(16640,Minecraft.ON_OSX);
        net.minecraft.client.renderer.FogRenderer.setupNoFog();
        RenderSystem.enableCull();
        mc.gameRenderer.render(.90f,net.minecraft.Util.getNanos(),true);
    }
    private static void sample(Minecraft mc,boolean impact) {
        renderNow(mc);
        var image=Screenshot.takeScreenshot(mc.getMainRenderTarget());
        int w=image.getWidth(),h=image.getHeight();
        long score=0;
        for (int x=w/6; x<5*w/6; ++x) for (int y=h/6; y<5*h/6; ++y) {
            int pixel=image.getPixelRGBA(x,y), r=pixel&255, g=(pixel>>>8)&255, b=(pixel>>>16)&255;
            if(r>138 && g>82 && r-b>28) score+=r+g-b;
        }
        if (best==null || score>strongest) {
            if (best!=null) best.close();
            best=image;
            strongest=score;
        } else image.close();
        System.out.println("CTURRET_SAMPLE "+step+" shot="+fired+" impact="+impact+" energy="+score);
    }
    private static void brightest(String name) throws IOException {
        check(best!=null && strongest>0,"no transient captured "+name);
        write(best,name);
        best.close();
        best=null;
        strongest=0;
    }

    private static void put(BlockPos p, Block block) {
        check(world.hasChunkAt(p) && world.isEmptyBlock(p) && world.setBlock(p,block.defaultBlockState(),2),
            "range block "+p);
    }
    private static void station(BlockPos p) {
        check(world.setBlock(p,((Block)AircraftCannonRegistry.BELLY_30.get()).defaultBlockState()
                .setValue(BlockStateProperties.FACING,Direction.NORTH),3),"mount "+p);
        check(world.getBlockEntity(p) instanceof BellyTurretCannonBlockEntity b && b.rounds()==1200
                && b.profile==AircraftCannonProfile.BELLY_30,"default magazine");
    }
    private static void belt(BlockPos pos,int count,CannonAmmo ammo) {
        BlockEntity block=world.getBlockEntity(pos);
        var nbt=block.saveWithoutMetadata();
        byte[] order=new byte[count];
        java.util.Arrays.fill(order,ammo.code);
        nbt.putInt("ammo",count);
        nbt.putByteArray("belt",order);
        block.load(nbt);
        check(((BellyTurretCannonBlockEntity)block).rounds()==count,"test magazine");
        world.sendBlockUpdated(pos,world.getBlockState(pos),world.getBlockState(pos),Block.UPDATE_CLIENTS);
    }
    private static void range(ServerPlayer p) {
        pilot=p;
        world=p.serverLevel();
        check(p.isSpectator() || p.setGameMode(GameType.SPECTATOR),"spectator");
        stand=p.blockPosition().above(IMPACT?78:24);
        mount=stand.east(8);
        world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,world.getServer());
        world.setDayTime(6000);
        if (IMPACT) {
            p.teleportTo(world,stand.getX()+.5,stand.getY()+3,stand.getZ()+4,180,0);
            return;
        }
        for (int x=-2;x<=2;x++) for (int z=-1;z<=3;z++)
            put(mount.offset(x,1,z),Math.abs(x)==2?Blocks.POLISHED_ANDESITE:Blocks.IRON_BLOCK);
        for (int x=-4;x<=4;x++) for (int y=-4;y<=4;y++) put(mount.offset(x,y,-26),Blocks.NETHERITE_BLOCK);
        for (int x=-4;x<=4;x++) for (int z=-28;z<=2;z++) put(mount.offset(x,-5,z),Blocks.SMOOTH_STONE);
        station(mount);
        p.teleportTo(world,mount.getX()+4.5,mount.getY(),mount.getZ()-1.5,90,0);
    }
    private static void plate(CannonAmmo ammo) {
        testRound=null;
        atPlate=false;
        for(int x=-4;x<=4;x++) for(int y=-4;y<=4;y++) {
            var pos=mount.offset(x,y,-26);
            if(world.isEmptyBlock(pos)) put(pos,Blocks.NETHERITE_BLOCK);
        }
        belt(mount,1,ammo);
        Vec3 look=Vec3.atCenterOf(mount).add(0,-.19,-25.35);
        pilot.teleportTo(world,look.x+2.5,look.y,look.z+4,148,13);
    }
    private static void trigger() {
        check(world.setBlock(mount.south(),Blocks.REDSTONE_BLOCK.defaultBlockState(),3)
                && world.hasNeighborSignal(mount),"trigger");
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void shot(TickEvent.LevelTickEvent event) {
        if (!ENABLED || failedCheck!=null) return;
        try { checkShots(event); }
        catch (RuntimeException | AssertionError t) { failedCheck=t; }
    }
    private static void checkShots(TickEvent.LevelTickEvent event) {
        if (!ENABLED || !isolated || event.level!=world || step==Step.DONE || event.phase!=TickEvent.Phase.END) return;
        for (var shell:AutocannonBallisticsManager.active(world)) {
            if(shell.tickCount!=0 || shell.profile()!=AircraftCannonProfile.BELLY_30) continue;
            if (step==Step.HEI || step==Step.APDS) {
                check(shell.ammoType()==(step==Step.HEI ? CannonAmmo.HEI : CannonAmmo.APDS),"round type");
                world.removeBlock(mount.south(),false);
                testRound=shell;
                System.out.println("CTURRET_ROUND "+shell.ammoType()+" pos="+shell.position());
            } else {
                check(turret!=null && step!=Step.LIMIT,"unexpected shot "+step);
                check(!world.hasNeighborSignal(turret),"redstone on rotor rig");
                if (IMPACT) impactLaunch(shell);
                if (step==Step.FIRE) {
                    check(mode.equals(body?"PT":"AREA") && point!=null,"fired without lock");
                    double dot=shell.getDeltaMovement().normalize().dot(point.subtract(shell.position()).normalize());
                    check(dot>.995,"shot off tracked point "+dot);
                }
                fired++;
                System.out.println("CTURRET_LAUNCH "+step+" count="+fired+" mode="+mode+
                        " pos="+shell.position()+" velocity="+shell.getDeltaMovement()+" interval="+(age-roundTick));
                roundTick=age;
            }
        }
    }

    private static void rig() {
        check(pilot.setGameMode(GameType.CREATIVE),"creative");
        pilot.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        for(int x=-4;x<=4;x++) for(int z=-28;z<=3;z++) for(int y=-5;y<=4;y++) {
            BlockPos p=mount.offset(x,y,z);
            if(!world.isEmptyBlock(p)) world.removeBlock(p,false);
        }
        // Rear skids sit on a level, narrow stand. The suspended nose has free space underneath.
        for(int x=-11;x<=11;x++) for(int z=-2;z<=5;z++) {
            // Leave the belly camera path empty, including non-rendering colliders.
            if(Math.abs(x)>=2 || z>=2) put(stand.offset(x,-2,z),Blocks.POLISHED_DEEPSLATE);
        }
        if (IMPACT) {
            // A solid level target in a disposable world. Its position is never passed to the weapon.
            for(int x=-18;x<=30;x++) for(int z=-64;z<=-36;z++) {
                var tile=stand.offset(x,-DECK_DROP,z);
                if(!world.hasChunkAt(tile)) continue;
                put(tile, Math.abs(x)<=17 && z<=-40 && z>=-58 ? Blocks.BEDROCK
                        : x%5==0 || z%5==0 ? Blocks.POLISHED_ANDESITE : Blocks.SMOOTH_STONE);
            }
        } else for(int x=-15;x<=24;x++) for(int z=-37;z<=-4;z++) {
            Block b=x%5==0 || z%5==0 ? Blocks.POLISHED_ANDESITE : Blocks.SMOOTH_STONE;
            put(stand.offset(x,-18,z),Math.abs(x)<=5 && z <= -10 ? Blocks.BEDROCK : b);
            put(stand.offset(x,-19,z),Blocks.BEDROCK);
        }
        var blocks=new ArrayList<BlockPos>();
        for(int z=-4;z<=4;z++) {
            int wing=z==-4 || z>=3 ? 1 : z==-3 ? 2 : 3;
            for(int x=-wing;x<=wing;x++) {
                BlockPos p=stand.offset(x,0,z);
                put(p,Math.abs(x)==wing ? Blocks.POLISHED_ANDESITE : Blocks.IRON_BLOCK);
                blocks.add(p);
                if(Math.abs(x)>=2 && z>=-1 && z<=2) {
                    put(p.below(),Blocks.POLISHED_DEEPSLATE);
                    blocks.add(p.below());
                }
            }
        }
        put(stand.above(),MianbaosModernwarfareModBlocks.SEATBLOCK.get());
        blocks.add(stand.above());
        var vs=VS2ShipOps.createShipWithBlocks(world,stand,blocks);
        shipId=VsPhysics.shipId(vs);
        check(shipId>0,"rotor hull");
        pilot.teleportTo(world,stand.getX()+.5,stand.getY()+2,stand.getZ()+4,180,0);
        System.out.println("CTURRET_HULL "+shipId+" origin="+stand);
    }
    private static void board() {
        hull=VsPhysics.loadedShipById(world,shipId);
        if(hull==null) return;
        if(seat==null) {
            var b=VsPhysics.localBounds(hull);
            if(b==null) return;
            for(var p:BlockPos.betweenClosed(BlockPos.containing(b.minX,b.minY,b.minZ),
                    BlockPos.containing(b.maxX,b.maxY,b.maxZ))) {
                if(world.getBlockState(p).is(MianbaosModernwarfareModBlocks.SEATBLOCK.get())) {
                    seat=p.immutable();
                    break;
                }
            }
            if(seat==null) return;
            turret=seat.offset(0,-2,-4);
            station(turret);
            belt(turret,1200,IMPACT?CannonAmmo.HEI:CannonAmmo.APDS);
            check(VsPhysics.setStatic(hull,false),"dynamic");
            System.out.println("CTURRET_MOUNT ship="+shipId+" seat="+seat+" gun="+turret+" pod=none");
        }
        if(!pilot.isPassenger()) {
            world.getBlockState(seat).use(world,pilot,InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(seat),Direction.UP,seat,false));
        }
    }
    private static void engage() {
        if (CraftSessions.active(pilot)) return;
        if (world.isEmptyBlock(seat.south(3))) put(seat.south(3),RotorRegistry.BLOCKS.get(RotorKind.HELI_2).get());
        CraftSessions.board(pilot,seat);
    }

    private static void buildTarget(Vec3 eyePos,Vec3 surface) {
        // Back up along the measured sight line so that the front face is visible above the floor.
        Vec3 ray=surface.subtract(eyePos);
        BlockPos at=BlockPos.containing(eyePos.add(ray.scale(.80)));
        check(at.getY()>=stand.getY()-15 && at.getZ()<stand.getZ()-7,"target separation "+at);
        List<BlockPos> blocks=new ArrayList<>();
        for(int x=-2;x<=2;x++) for(int z=-1;z<=1;z++) for(int y=-1;y<=1;y++) {
            BlockPos p=at.offset(x,y,z);
            put(p,y==0 && x!=0?Blocks.POLISHED_ANDESITE:Blocks.NETHERITE_BLOCK);
            blocks.add(p);
        }
        var vs=VS2ShipOps.createShipWithBlocks(world,at,blocks);
        check(vs!=null && VsPhysics.setStatic(vs,true),"moving target");
        targetId=VsPhysics.shipId(vs);
        check(targetId>0 && targetId!=shipId,"target id");
        System.out.println("CTURRET_TARGET ship="+targetId+" at="+at);
    }
    private static void moveRig(int index) {
        if(homePos==null) homePos=VsPhysics.worldPos(hull);
        if(body && originTarget==null) originTarget=VsPhysics.worldPos(target);
        double dx=body ? .95*index : -.95*index;
        Vec3 position=homePos.add(dx,0,-dx*dx/60);
        standPose=position;
        check(VsPhysics.teleportPose(world,hull,position,new Quaterniond()),"airframe pose");
        if(body) check(VsPhysics.teleportPose(world,target,originTarget.add(-.60*index,0,0),new Quaterniond()),
                "target pose");
        System.out.println("CTURRET_ARC index="+index+" PT="+body+" own="+position);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void server(TickEvent.ServerTickEvent e) {
        if (!ENABLED || failedCheck!=null) return;
        try { checkServer(e); }
        catch (RuntimeException | AssertionError t) { failedCheck=t; }
    }
    private static void checkServer(TickEvent.ServerTickEvent e) {
        if(!ENABLED || !isolated || pilot==null || step==Step.DONE || e.phase!=TickEvent.Phase.END) return;
        age++;
        if(IMPACT) checkContact();
        else if(testRound!=null && !atPlate && testRound.isRemoved()) {
            Vec3 hit=testRound.position();
            check(Math.abs(hit.z-(mount.getZ()-25))<.01,"missed plate "+hit);
            System.out.println("CTURRET_HIT PASS "+testRound.ammoType()+" at="+hit);
            atPlate=true;
        }
        if (turret==null) return;
        if (targetId>0) {
            target=VsPhysics.loadedShipById(world,targetId);
            if(target!=null) targetWorld=VsPhysics.worldPos(target);
        }
        shipWorld=VsPhysics.worldPos(hull);
        // Restrain the test stand, without sending any angle to the turret or modifying seat controls.
        if (IMPACT && step.ordinal()>=Step.PHOTO.ordinal()) driveStand();
        else if (step==Step.WARM && linked>0 && standPose==null) standPose=homePos=shipWorld;
        if (standPose!=null) {
            Vec3 f=VsPhysics.directionToWorld(hull,new Vec3(0,0,-1),false);
            if (Math.abs(shipWorld.x-standPose.x)>.18 || Math.abs(shipWorld.z-standPose.z)>.20 || Math.abs(shipWorld.y-standPose.y)>.70 || f!=null && f.z>-.9997)
                check(VsPhysics.teleportPose(world,hull,standPose,new Quaterniond()),"fixture shifted");
        }
        var block=world.getBlockEntity(turret);
        check(block instanceof BellyTurretCannonBlockEntity,"missing station");
        var b=(BellyTurretCannonBlockEntity)block;
        yaw=b.yawDegrees(1);
        pitch=b.pitchDegrees(1);
        mode=b.trackingMode();
        clear=b.canFire();
        if (step==Step.WARM) {
            linked=com.yourname.radaraddon.cannon.seat.TurretControl.current(world,hull)==null ? 0 : linked+1;
        }
        if (step.ordinal()>=Step.ASSIST.ordinal()) {
            check(CraftSessions.active(pilot) && CraftSessions.cannonHeading(pilot,hull)==Direction.NORTH,
                    "lease lost "+step+" "+CraftSessions.status(pilot));
            var lock=EoStations.turretLock(world,pilot,shipId);
            point=lock==null?null:lock.position();
            if(lock!=null && body) check(lock.target().shipId()==targetId,"tracked wrong ship");
            check(b.rounds()==1200-fired,"unexpected belt count "+b.rounds()+" fired="+fired);
        }
    }

    private static void aim(double turn,double down) {
        Vec3 current=CraftClient.aimDirection();
        check(current!=null,"ASSIST camera");
        double yaw0=Math.toDegrees(Math.atan2(-current.x,current.z));
        double pitch0=Math.toDegrees(Math.atan2(-current.y,current.horizontalDistance()));
        check(CraftClient.mouse(Math.IEEEremainder(180+turn-yaw0,360)/.15,(down-pitch0)/.15),"mouse not routed");
    }
    private static void manual(Minecraft mc) {
        var p=mc.player;
        p.setXRot(31f);
        p.xRotO=31f;
        p.setYRot(-155f);
        p.yRotO=-155f;
    }
    private static void jump(Minecraft mc) {
        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),768,432);
        mc.resizeDisplay();
        mc.options.guiScale().set(1);
        mc.resizeDisplay();
        cockpit(mc);
        task(CannonTurretProbe::rig);
        go(Step.BUILD);
    }
    private static boolean waitFor(boolean condition,int duration) {
        if (!condition) { calm=0; return false; }
        return ++calm>=duration;
    }
    private static boolean ready(Minecraft mc) {
        return mc.player.getVehicle() instanceof Seat2Entity && mc.screen==null && mc.isWindowActive()
                && VsPhysics.shipId(VsPhysics.seatedShip(mc.player))==shipId && turret!=null
                && mc.level.getBlockEntity(turret) instanceof BellyTurretCannonBlockEntity;
    }
    private static boolean onTarget() {
        return point!=null && mode.equals(body?"PT":"AREA") && clear && FlightPhotoOptics.turretLocked();
    }
    private static String focus() { return body?"pt":"area"; }

    // The sight test uses two single clicks. Only the aircraft is positioned by the test stand.
    // Camera input, measurement, trigger, spread, contact and the displayed cross all stay live.
    private static String pass() { return drift?"drift":"hover"; }
    private static void driveStand() {
        if(rigAnchor==null) {
            rigAnchor=Vec3.atCenterOf(stand).add(0,1,0);
            standPose=null;
            // Remove the temporary boarding skids before the moving lens crosses a support.
            for(int x=-11;x<=11;x++) for(int z=-2;z<=5;z++) {
                var pad=stand.offset(x,-2,z);
                if(world.getBlockState(pad).is(Blocks.POLISHED_DEEPSLATE)) world.removeBlock(pad,false);
            }
        }
        hullSpeed=VsPhysics.linearVelocity(hull);
        if(drift) shiftTicks++;
        Vec3 velocity=drift?new Vec3(SIDE_SPEED,0,0):Vec3.ZERO;
        check(VS2ShipOps.teleportKinematic(world,hull,rigAnchor.add(velocity.scale(.05*shiftTicks)),
                new Quaterniond(),velocity),"range fixture");
    }
    private static void impactLaunch(AutocannonShot shot) {
        check(step==Step.SHOT && testRound==null && shot.ammoType()==CannonAmmo.HEI,"unexpected live shot");
        Vec3 origin=shot.position(), actualSpeed=VsPhysics.pointVelocity(hull,origin);
        Vec3 carrier=VsPhysics.linearVelocity(hull);
        double dx=VsPhysics.worldPos(hull).x-rigAnchor.x;
        // At low FPS the integrated server may advance while the client draws a single frame.
        // Preserve that frame's world-space optical axis and move its mount to the launch tick.
        // The saved HUD values stay in their original world coordinates as an independent check.
        Vec3 sight=VsPhysics.pointToWorld(hull,localEye,false);
        check(sight!=null,"launch camera transform");
        var ray=WorldShipRayClip.clip(world,sight,sight.add(frameRay.scale(180)),shipId);
        check(!ray.miss() && ray.shipId()==0,"launch sight missed ground");
        launchCenter=ray.location();
        System.out.println("CTURRET_IMPACT_LAUNCH "+pass()+" id="+shot.getId()+" age="+age+
                " muzzle="+origin+" velocity="+shot.getDeltaMovement()+" ship="+carrier+
                " atMuzzle="+actualSpeed+" displacement="+dx+" ticks="+shiftTicks+
                " clientFrame="+clientClock+" serverLaunch="+world.getGameTime()+
                " msSinceHud="+(System.nanoTime()-exposureClock)/1e6+" eye="+sight+" ray="+frameRay+
                " launchCenter="+launchCenter+" hudShift="+launchCenter.distanceTo(measuredCenter));
        check(drift ? dx>.4 && carrier.x>1 && actualSpeed.x>1 && carrier.x<6
                    : Math.abs(carrier.x)<.3 && Math.abs(actualSpeed.x)<.35 && Math.abs(dx)<.2,
                "wrong measured lateral motion "+carrier+" muzzle "+actualSpeed);
        testRound=shot;
    }
    private static void checkContact() {
        var shell=testRound;
        if(shell==null || contactPoint!=null || !shell.isRemoved())return;
        var hit=shell.position();
        System.out.println("CTURRET_IMPACT_CONTACT "+pass()+" id="+shell.getId()+" age="+age+
                " ticks="+shell.tickCount+" previous="+shell.previous()+" hit="+hit+
                " serverHit="+world.getGameTime()+" frameError="+hit.distanceTo(measuredCenter)+
                " centerError="+hit.distanceTo(launchCenter)+" predictionError="+hit.distanceTo(measuredCross));
        check(shell.tickCount>1 && shell.tickCount<shell.maxAge()
                && Math.abs(hit.y-(stand.getY()-DECK_DROP+1))<.02, "not a contact on the target surface "+hit);
        contactAge=age;
        contactPoint=hit;
    }
    private static void clickAttack() {
        var down=new InputEvent.MouseButton.Pre(GLFW.GLFW_MOUSE_BUTTON_LEFT,GLFW.GLFW_PRESS,0);
        try {
            SeatCannonClient.mouse(down);
            check(down.isCanceled(),"pilot did not handle attack");
        } finally {
            SeatCannonClient.mouse(new InputEvent.MouseButton.Pre(GLFW.GLFW_MOUSE_BUTTON_LEFT,GLFW.GLFW_RELEASE,0));
        }
    }
    private static long centerHeat(com.mojang.blaze3d.platform.NativeImage image) {
        int cx=image.getWidth()/2,cy=image.getHeight()/2;
        long energy=0;
        for(int x=cx-41;x<=cx+41;x++)for(int y=cy-38;y<=cy+38;y++) {
            int pixel=image.getPixelRGBA(x,y),r=pixel&255,g=(pixel>>8)&255,b=(pixel>>16)&255;
            if(r>130 && g>61 && r-b>23) energy+=r+g-b;
        }
        return energy;
    }
    private static void fireFromHud(Minecraft mc) throws IOException {
        var camera=mc.gameRenderer.getMainCamera();
        var vector=camera.getLookVector();
        Vec3 from=camera.getPosition(),ray=new Vec3(vector.x(),vector.y(),vector.z()).normalize();
        var hit=WorldShipRayClip.clip(mc.level,from,from.add(ray.scale(180)),shipId);
        var center=TurretSight.aimPoint(mc);
        var cross=TurretSight.predictedImpact(mc);
        if(frames%6==0) System.out.println("CTURRET_IMPACT_VIEW "+pass()+" from="+from+" ray="+ray+
                " surface="+hit+" center="+center+" predicted="+cross+" speed="+hullSpeed);
        if(hit.miss() || hit.shipId()!=0 || center==null || cross==null) return;
        double distance=from.distanceTo(hit.location()), mismatch=center.distanceTo(hit.location());
        double zoom=FlightPhotoView.zoom();
        System.out.println("CTURRET_IMPACT_HUD "+pass()+" age="+age+" zoom="+zoom+" R="+distance+
                " eye="+from+" ray="+ray+" rayHit="+hit.location()+" center="+center+
                " cross="+cross+" rayError="+mismatch+" separation="+cross.distanceTo(center)+
                " yaw="+yaw+" pitch="+pitch+" state="+mode);
        check(distance>=80 && distance<=150 && Math.abs(zoom-2)<.01,"zoom or distance");
        check(mismatch<.4,"center ray does not match HUD "+mismatch);
        check(!FlightPhotoOptics.turretLocked() && "MOUSE".equals(mode),"unexpected lock");
        measuredCenter=hit.location();
        measuredCross=cross;
        var carrier=VsPhysics.clientCarrier(mc.player);
        check(carrier!=null && carrier.getId()==shipId,"missing render transform");
        localEye=VsPhysics.pointToLocal(carrier,from,true);
        check(localEye!=null,"camera unprojection");
        frameRay=ray;
        clientClock=mc.level.getGameTime();
        exposureClock=System.nanoTime();
        shotsBefore=fired;
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            idleHeat=centerHeat(image);
            go(Step.SHOT);
            clickAttack();
            write(image,"impact-"+pass()+"-hud");
        }
    }
    private static void exposure(Minecraft mc) {
        renderNow(mc);
        var image=Screenshot.takeScreenshot(mc.getMainRenderTarget());
        long energy=centerHeat(image);
        if(best==null || energy>strongest) {
            if(best!=null)best.close();
            best=image;
            strongest=energy;
        } else image.close();
        System.out.println("CTURRET_IMPACT_SAMPLE "+pass()+" after="+(age-contactAge)+" heat="+energy+" idle="+idleHeat);
    }
    private static void verifyImpact(Minecraft mc) throws Exception {
        check(ready(mc) && FlightPhotoView.selected() && FlightPhotoView.blend()>.98,"pilot optics lost");
        switch(step) {
            case RANGE -> {
                if(ticks<18 || frames<5)return;
                double amount=54-CraftClient.photoPitch();
                if(Math.abs(amount)>.25) {
                    check(++attempts<=8,"camera pitch failed to settle at "+CraftClient.photoPitch());
                    check(CraftClient.mouse(0,amount/.15),"EO input rejected");
                    ticks=frames=0;
                    return;
                }
                input("click","4");
                go(Step.ZOOM);
            }
            case ZOOM -> {
                if(frames<5 || Math.abs(FlightPhotoView.zoom()-2)>.005)return;
                go(Step.SIGHT);
            }
            case SIGHT -> {
                waitFor(clear && synced(mc) && hullSpeed!=null &&
                        (drift?hullSpeed.x>1:Math.abs(hullSpeed.x)<.3),6);
            }
            case SHOT -> {
                if(contactPoint==null) {
                    check(ticks<90,"no live hit, rounds="+(fired-shotsBefore));
                    return;
                }
                go(Step.BURST);
                exposure(mc);
            }
            case BURST -> {
                if(ticks<=4)exposure(mc);
                if(ticks<10)return;
                check(fired-shotsBefore==1,"not a single tap");
                var actual=contactPoint;
                double centerError=actual.distanceTo(launchCenter), crossError=actual.distanceTo(measuredCross);
                double frameError=actual.distanceTo(measuredCenter);
                check(best!=null,"no frame");
                write(best,"impact-"+pass()+"-burst");
                best.close();
                best=null;
                long delta=strongest-idleHeat;
                strongest=0;
                check(centerError<=1.5 && crossError<=1.5 && frameError<=1.5 && measuredCenter.distanceTo(measuredCross)<=1.5,
                        "impact deviation launch="+centerError+" frame="+frameError+" predicted="+crossError);
                check(delta>0,"no flash near reticle");
                System.out.println("CTURRET_IMPACT_PASS "+pass()+" center="+launchCenter+" cross="+measuredCross+
                        " hit="+actual+" centerError="+centerError+" frameError="+frameError+
                        " predictionError="+crossError+" heatDelta="+delta);
                if(drift) {
                    check(fired==2 && images==4,"missing shots or frames");
                    finish("PASS");
                } else {
                    task(()->{ testRound=null; contactPoint=null; drift=true; });
                    go(Step.SIGHT);
                }
            }
            default -> throw new IllegalStateException("unexpected test phase");
        }
    }

    private static void finish(String status) throws IOException {
        go(Step.DONE);
        try { button(false); } catch(Exception e) { status="FAIL release "+e; }
        System.out.println("CTURRET_DONE "+status+" pictures="+images+" rounds="+fired);
        Files.move(Files.writeString(home.resolve("cannonturret.tmp"),status),
                home.resolve("cannonturret.done"),StandardCopyOption.ATOMIC_MOVE);
    }

    @SubscribeEvent
    public static void render(TickEvent.RenderTickEvent e) {
        if(!ENABLED || !isolated || step==Step.DONE || e.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        long now=System.nanoTime();
        if (step==Step.WARM && (!ready(mc) || now-lastFrame>650_000_000L)) frames=0;
        else frames++;
        lastFrame=now;
        if (IMPACT && step==Step.SIGHT && failedCheck==null && frames>=4 && calm>=6
                && ready(mc) && clear && synced(mc) && FlightPhotoView.selected()) {
            try { fireFromHud(mc); }
            catch (IOException | RuntimeException | AssertionError error) { failedCheck=error; }
        }
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ClientTickEvent e) throws Exception {
        if(!ENABLED || step==Step.DONE || e.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if (isolated && (failedCheck!=null || first>0 && System.nanoTime()-first>=720_000_000_000L)) {
            if (failedCheck!=null) failedCheck.printStackTrace();
            finish("FAIL "+step+" "+(failedCheck==null?"timeout":failedCheck.toString()));
            return;
        }
        if(mc.level==null || mc.player==null || mc.getSingleplayerServer()==null
                || mc.screen!=null || mc.isPaused() || mc.getOverlay()!=null) return;
        try {
            if (pending!=null) {
                if(!pending.isDone())return;
                pending.join();
                pending=null;
            }
            if(++ticks%64==0 && step!=Step.START) {
                var state=EoClientSession.state();
                System.out.println("CTURRET_WAIT "+step+" ticks="+ticks+" frames="+frames+
                        " seat="+CraftClient.turretMode()+" yaw="+yaw+" pitch="+pitch+" fire="+clear+" lock="+mode+
                        " T="+FlightPhotoView.selected()+" blend="+FlightPhotoView.blend()+" EO="+FlightPhotoOptics.code()+
                        " source="+EoClientSession.position()+" ready="+EoClientSession.ready()+
                        " client="+(turret!=null && mc.level.getBlockEntity(turret) instanceof BellyTurretCannonBlockEntity b ? b.yawDegrees(1)+","+b.pitchDegrees(1) : "-")
                        +" aim="+(state==null?null:state.aim)+" point="+point+" ship="+shipWorld+" shots="+fired+" sight="+CraftClient.aimDirection());
            }
            check(ticks<420,"timeout "+step);
            advance(mc);
        } catch(Throwable t) {
            t.printStackTrace();
            if(!isolated) throw t;
            finish("FAIL "+step+" "+t);
        }
    }

    private static void advance(Minecraft mc) throws Exception {
        switch(step) {
            case START -> { if (ticks>=70) begin(mc); }
            case MODEL -> {
                if(POSE_ONLY || IMPACT) { jump(mc); return; }
                if(ticks==1) view(Vec3.atCenterOf(mount).add(0,-.01,-.70),3.4,-1.43,-2.1,32);
                if(ticks<75 || frames<5 || !(mc.level.getBlockEntity(mount) instanceof BellyTurretCannonBlockEntity b)
                        || b.rounds()!=1200) return;
                photo(mc,"a-mounted");
                view(Vec3.atCenterOf(mount).add(.24,.03,.05),1.37,-.24,-.40,34);
                go(Step.BELT);
            }
            case BELT -> {
                if(frames<5 || ticks<12) return;
                photo(mc,"a-loaded");
                task(()->belt(mount,0,CannonAmmo.HEI));
                go(Step.EMPTY);
            }
            case EMPTY -> {
                if(!waitFor(mc.level.getBlockEntity(mount) instanceof BellyTurretCannonBlockEntity b
                        && b.rounds()==0 && b.beltRound(0)==null,12) || frames<4) return;
                photo(mc,"a-empty");
                task(()->plate(CannonAmmo.HEI));
                view(Vec3.atCenterOf(mount).add(0,-.19,-25.35),2.5,1.3,4,36);
                go(Step.HEI);
            }
            case HEI, APDS -> {
                if(ticks<85 || frames<5) return;
                if(attempts==0 || retry) {
                    attempts++;
                    retry=false;
                    task(CannonTurretProbe::trigger);
                    return;
                }
                if(!atPlate) return;
                if(sampled++<5) {sample(mc,true);return;}
                String label=step==Step.HEI?"hei":"apds";
                if(strongest==0 && attempts<3) {
                    best.close();
                    best=null;
                    System.out.println("CTURRET_RETRY live shot "+label);
                    var type=step==Step.HEI?CannonAmmo.HEI:CannonAmmo.APDS;
                    task(()->plate(type));
                    // Let the first plume clear before the next shot.
                    sampled=ticks=0;
                    retry=true;
                    return;
                }
                brightest("d-"+label);
                attempts=0;
                testRound=null;
                if(step==Step.HEI) {
                    task(()->plate(CannonAmmo.APDS));
                    go(Step.APDS);
                } else jump(mc);
            }
            case BUILD -> {
                if(ticks<26) return;
                go(Step.BOARD);
            }
            case BOARD -> {
                if(!ready(mc)) {
                    if(ticks%5==0) task(CannonTurretProbe::board);
                    return;
                }
                if(!mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.grabMouse();
                go(Step.WARM);
            }
            case WARM -> {
                if(frames<8 || ticks<150) return;
                if(linked<12 || CraftClient.turretMode()!=1 || !turret.equals(CannonRadarClient.turret(shipId))) {
                    if(ticks%12==0) task(CannonTurretProbe::engage);
                    return;
                }
                check(ready(mc),"camera");
                System.out.println("CTURRET_SEAT PASS mode=ASSIST id="+shipId+" station="+turret);
                if(IMPACT) {
                    aim(0,6);
                    go(Step.PHOTO);
                } else go(Step.ASSIST);
            }
            case ASSIST -> {
                if(ticks%24==1) aim(-31,12);
                if(!waitFor(yaw < -23 && pitch>4 && clear && synced(mc),7)) return;
                Vec3 v=TurretSight.input(mc);
                check(v!=null && v.dot(CraftClient.aimDirection())>.999,"ASSIST source");
                photo(mc,"b-assist-hud");
                outside(mc,false);
                go(Step.LEFT);
            }
            case LEFT -> {
                if(frames<4 || !synced(mc) || !clear || yaw>-23) return;
                photo(mc,"b-assist-left");
                aim(32,16);
                go(Step.RIGHT);
            }
            case RIGHT -> {
                if(ticks%24==0) aim(32,16);
                if(!waitFor(yaw>23 && pitch>7 && clear && synced(mc),8)) return;
                photo(mc,"b-assist-right");
                cockpit(mc);
                aim(150,-25);
                shotsBefore=fired;
                go(Step.LIMIT);
            }
            case LIMIT -> {
                if(!held && ticks%24==0) aim(150,-25);
                if(!waitFor(yaw>=109.95 && pitch<=-10.95 && !clear && synced(mc),7)) return;
                if(!held) {
                    photo(mc,"b-limit");
                    button(true);
                    sampled=age;
                    return;
                }
                if(age<sampled+14 || !EoKeys.down(mc.options.keyAttack)) return;
                check(shotsBefore==fired,"limit fired");
                System.out.println("CTURRET_LIMIT PASS yaw="+yaw+" pitch="+pitch+" rounds=0");
                button(false);
                go(Step.MANUAL);
            }
            case MANUAL -> {
                if(ticks<9 || EoKeys.down(mc.options.keyAttack)) return;
                if(CraftClient.turretMode()!=2) {
                    if(ticks==9 || ticks%70==0) KeyMapping.click(CraftKeys.MODE.getKey());
                    return;
                }
                manual(mc);
                go(Step.CAMERA);
            }
            case CAMERA -> {
                manual(mc);
                if(!waitFor(yaw>13 && yaw<48 && pitch>22 && clear && synced(mc),8) || frames<4) return;
                Vec3 v=TurretSight.input(mc);
                check(CraftClient.turretMode()==2 && CraftClient.aimDirection()==null && v!=null && v.y<-.30,
                        "MANUAL source");
                System.out.println("CTURRET_MANUAL PASS dir="+v);
                photo(mc,"b-manual-hud");
                outside(mc,false);
                photo(mc,"b-manual-down");
                cockpit(mc);
                KeyMapping.click(CraftKeys.MODE.getKey());
                go(Step.RETURN);
            }
            case RETURN -> {
                if(!waitFor(CraftClient.turretMode()==1 && CraftClient.ownsView(),8)) return;
                if (POSE_ONLY) { check(images==6 && fired==0,"pose exposures"); finish("PASS"); return; }
                aim(0,6);
                attempts=0;
                go(Step.PHOTO);
            }
            case PHOTO -> {
                if(ticks==15) input("key","t");
                if(!FlightPhotoView.selected() || FlightPhotoView.blend()<.99 || !EoClientSession.ready())return;
                check(turret.equals(EoClientSession.position()),"not using integrated sight");
                System.out.println("CTURRET_EO PASS source="+turret+" external=no projection="+FlightPhotoView.mountLabel());
                go(IMPACT?Step.RANGE:Step.SELECT);
            }
            case SELECT -> {
                if (ticks%32==0) {
                    Vec3 eyePos=CraftClient.photoPosition(),look=Vec3.directionFromRotation(CraftClient.photoPitch(),CraftClient.photoYaw());
                    var hit=eyePos==null ? null : com.yourname.radaraddon.vs2.WorldShipRayClip.clip(mc.level,eyePos,eyePos.add(look.scale(600)),shipId);
                    System.out.println("CTURRET_PICK fresh="+EoClientSession.observationFresh()+" eye="+eyePos+" ray="+look+" hit="+hit);
                }
                if(ticks<24 || frames<5 || !EoClientSession.observationFresh()) return;
                Vec3 camera=CraftClient.photoPosition();
                if(camera==null)return;
                Vec3 axis=Vec3.directionFromRotation(CraftClient.photoPitch(),CraftClient.photoYaw());
                var pick=FlightPhotoPick.pick(mc,camera,axis,shipId,FlightPhotoView.zoom());
                if(pick==null)return;
                if(body && targetId==0) {
                    check(pick.area(),"clear rig");
                    Vec3 surface=pick.point();
                    task(()->buildTarget(camera,surface));
                    return;
                }
                if(body && (targetWorld==null || pick.shipId()!=targetId)) return;
                check(pick.area()!=body,"unexpected optical target");
                System.out.println("CTURRET_F "+focus()+" pick="+pick.point()+" eye="+camera+" dir="+axis);
                input("key","f");
                go(Step.LOCK);
            }
            case LOCK -> {
                if(!waitFor(onTarget(),6)) {
                    if(ticks>=55 && !FlightPhotoOptics.turretLocked() && !"ACQ".equals(FlightPhotoOptics.code())
                            && ++attempts<=2) go(Step.SELECT);
                    return;
                }
                photo(mc,"c-"+focus()+"-lock");
                input("key","t");
                go(Step.HIDE);
            }
            case HIDE -> {
                if(FlightPhotoView.selected() || FlightPhotoView.blend()>.01)return;
                aim(-15,25);
                go(Step.RETAIN);
            }
            case RETAIN -> {
                if(!waitFor(onTarget() && !FlightPhotoView.selected(),12) || frames<4) return;
                photo(mc,"c-"+focus()+"-retained");
                System.out.println("CTURRET_KEEP PASS "+focus()+" point="+point+" mouse="+TurretSight.input(mc));
                arc=0;
                beforeArc=yaw;
                shotsBefore=fired;
                task(()->moveRig(body?-2:1));
                go(Step.ARC);
            }
            case ARC -> {
                if(!waitFor(onTarget() && !FlightPhotoView.selected(),9) || frames<3) return;
                double side=body?-2+arc:1+arc;
                if(Math.abs(shipWorld.x-homePos.x-(body?.95:-.95)*side)>.38) return;
                if(body && Math.abs(targetWorld.x-originTarget.x+.60*side)>.35) return;
                outside(mc,false);
                go(Step.FIRE);
            }
            case FIRE -> {
                if (held && (point==null || !mode.equals(body?"PT":"AREA") || fired>sampled+12)) {
                    button(false);
                    throw new IllegalStateException("tracking burst interrupted "+focus()+" "+mode+" "+point);
                }
                if(!waitFor(onTarget(),5) || frames<3) return;
                if(!held) {
                    button(true);
                    sampled=fired;
                    return;
                }
                if(fired<sampled+2 || frames<5 || !synced(mc))return;
                photo(mc,"c-"+focus()+"-arc-"+arc);
                button(false);
                go(Step.CEASE);
            }
            case CEASE -> {
                if(EoKeys.down(mc.options.keyAttack) || ticks<9)return;
                if(++arc<3) {
                    int index=body?-2+arc:1+arc;
                    task(()->moveRig(index));
                    go(Step.ARC);
                    return;
                }
                check(fired-shotsBefore>=6,"no live fire");
                System.out.println("CTURRET_TRACK PASS "+focus()+" shots="+(fired-shotsBefore)+" firstYaw="+beforeArc+
                        " lastYaw="+yaw+" hull="+shipWorld+" target="+targetWorld);
                cockpit(mc);
                input("key","g");
                go(Step.UNLOCK);
            }
            case UNLOCK -> {
                if(!waitFor(point==null && "MOUSE".equals(mode) && !FlightPhotoOptics.turretLocked(),8))return;
                System.out.println("CTURRET_G PASS "+focus()+" back to mouse");
                if(!body) {
                    task(()->moveRig(0));
                    go(Step.RELEASE);
                } else {
                    aim(5,12);
                    outside(mc,true);
                    go(Step.DAY);
                }
            }
            case RELEASE -> {
                if(ticks<22 || Math.abs(shipWorld.x-homePos.x)>.35)return;
                body=true;
                attempts=0;
                aim(0,6);
                go(Step.PHOTO);
            }
            case DAY, DUSK -> {
                if(ticks<48 || !clear || frames<5)return;
                if(!held) {
                    shotsBefore=fired;
                    button(true);
                    return;
                }
                if(fired==shotsBefore)return;
                if(sampled++<8) sample(mc,false);
                if(fired<shotsBefore+10 || sampled<8) return;
                String time=step==Step.DAY?"day":"dusk";
                brightest("d-"+time+"-flash");
                photo(mc,"d-"+time+"-gas");
                check(step==Step.DAY || shotsBefore>0,"no previous burst");
                System.out.println("CTURRET_BURST PASS "+time+" rounds="+(fired-shotsBefore));
                button(false);
                if(step==Step.DAY) {
                    task(()->world.setDayTime(13200));
                    go(Step.DUSK);
                } else go(Step.COOL);
            }
            case COOL -> {
                if(!waitFor(!EoKeys.down(mc.options.keyAttack),10)) return;
                if(calm==10)shotsBefore=fired;
                if(calm<36)return;
                check(shotsBefore==fired,"fire after release");
                check(images==25,"missing captures "+images);
                finish("PASS");
            }
            case RANGE, ZOOM, SIGHT, SHOT, BURST -> verifyImpact(mc);
            case DONE -> {}
        }
    }
    private static float beforeArc;
    private static boolean retry;
}
