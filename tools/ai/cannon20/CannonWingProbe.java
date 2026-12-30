package com.yourname.radaraddon.cannon20probe;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.cannon.*;
import com.yourname.radaraddon.cannon.client.CannonEffects;
import com.yourname.radaraddon.cannon.client.CannonTraces;
import com.yourname.radaraddon.client.CameraPositions;
import com.yourname.radaraddon.sfx.hit.HitSfxKind;
import com.yourname.radaraddon.sfx.hit.HitSfxMaterial;
import com.yourname.radaraddon.vs2.*;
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
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Private static VS2 set. Preview real client effect paths only. No trigger, projectile or damage test. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CannonWingProbe {
    private static final boolean ENABLED=Boolean.getBoolean("cannon20.wing") && System.getProperty("tk017.slot")!=null;
    private static final Vec3 NORTH=new Vec3(0,0,-1), EAST=new Vec3(1,0,0);
    private static final AircraftCannonProfile[] GUNS={AircraftCannonProfile.HMG_127, AircraftCannonProfile.SINGLE_30};
    private static final Block LIGHT=Blocks.LIGHT_GRAY_CONCRETE, MID=Blocks.POLISHED_ANDESITE,
            DARK=Blocks.GRAY_CONCRETE, EDGE=Blocks.SMOOTH_STONE_SLAB, METAL=Blocks.IRON_BLOCK;
    private static Path home;
    private static ServerLevel level;
    private static BlockPos mount, target;
    private static long airframe, drone;
    private static Vec3 eye;
    private static float yaw, pitch;
    private static double fov;
    private static int age, pictures, frames, pulse, oldView;
    private static boolean done, close;
    private static CompletableFuture<Void> pending;

    private static void check(boolean ok,String what) {
        if(!ok) throw new IllegalStateException("CWING "+what);
    }
    private static void begin(Minecraft mc) throws Exception {
        String id=System.getProperty("tk017.clientId","");
        var server=mc.getSingleplayerServer();
        Path root=Path.of("/tmp/tk017_pool/clients").resolve(id);
        check(id.matches("[a-f0-9]{32}") && id.equals(System.getenv("TK017_CLIENT_ID"))
                && "1".equals(System.getenv("TK017_VS2"))
                && root.equals(mc.gameDirectory.toPath().toRealPath())
                && root.resolve("saves/tk017").equals(server.getWorldPath(LevelResource.ROOT).toRealPath()),
                "private TK-017 VS2 save required");
        home=root;
        Files.createDirectories(home.resolve("screenshots"));
        oldView=mc.options.renderDistance().get();
        mc.options.renderDistance().set(5);
        mc.options.hideGui=true;
        mc.options.particles().set(net.minecraft.client.ParticleStatus.ALL);
        mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
        mc.options.damageTiltStrength().set(0d);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);
        mc.resizeDisplay();
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,CannonWingProbe::camera);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,CannonWingProbe::lens);
        var pilot=mc.player.getUUID();
        pending=CompletableFuture.runAsync(()->stage(server.getPlayerList().getPlayer(pilot)),server);
        System.out.println("CWING_BEGIN private="+id+" mode=static-VS2-client-VFX-preview liveFire=false damage=false");
    }

    private static void put(List<BlockPos> list,BlockPos p,Block block) {
        check(level.isEmptyBlock(p) && level.setBlock(p,block.defaultBlockState(),2),"occupied "+p);
        list.add(p);
    }
    private static long assemble(BlockPos core,List<BlockPos> list) {
        var ship=VS2ShipOps.createShipWithBlocks(level,core,list);
        check(ship!=null && VsPhysics.shipId(ship)>0 && VsPhysics.setStatic(ship,true),"assembly");
        return VsPhysics.shipId(ship);
    }

    private static void stage(ServerPlayer p) {
        level=p.serverLevel();
        check(p.isSpectator() || p.setGameMode(GameType.SPECTATOR),"spectator");
        var a=p.blockPosition().above(28);
        var b=a.north(15).above();
        check(level.hasChunksAt(a.offset(-10,-1,-21),a.offset(10,4,15)),"columns");
        level.setDayTime(3600);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,level.getServer());
        var wing=new ArrayList<BlockPos>();
        // Swept leading edge, thin tips and elevons, paired exhausts, recessed canopy.
        for(int x=-8;x<=8;x++) {
            int side=Math.abs(x);
            int front=new int[]{-6,-4,-3,-2,-2,-1,0,1,2}[side];
            int rear =new int[]{ 4, 4, 4, 3, 3, 3,3,3,3}[side];
            for(int z=front;z<=rear;z++) {
                Block block=side==8 || side>2 && z==rear ? EDGE : z==front ? MID :
                        side==2 && z>1 ? DARK : side>2 && z==2 ? Blocks.SMOOTH_STONE : LIGHT;
                if(x==0 && z==0) block=Blocks.CHISELED_STONE_BRICKS;
                if(side==2 && z==rear) block=Blocks.POLISHED_BLACKSTONE;
                put(wing,a.offset(x,0,z),block);
            }
        }
        for(int z=-4;z<=3;z++) {
            Block cap=z==-4||z==3 ? EDGE : z>=-3 && z<=-1 ? Blocks.CYAN_TERRACOTTA : MID;
            put(wing,a.offset(0,1,z),cap);
        }
        put(wing,a.offset(0,2,-2),Blocks.TINTED_GLASS);
        put(wing,a.offset(0,2,-1),Blocks.TINTED_GLASS);
        for(int s:new int[]{-1,1}) {
            for(int z=-1;z<=3;z++) put(wing,a.offset(2*s,1,z),z==-1?EDGE:z==3?Blocks.POLISHED_BLACKSTONE:MID);
            put(wing,a.offset(2*s,2,2),LIGHT);
            put(wing,a.offset(2*s,2,3),EDGE);
            put(wing,a.offset(4*s,1,0),Blocks.POLISHED_DEEPSLATE_SLAB);
            put(wing,a.offset(4*s,1,1),EDGE);
        }
        airframe=assemble(a,wing);
        var metal=new ArrayList<BlockPos>();
        for(int x=-6;x<=6;x++) {
            int side=Math.abs(x);
            for(int z=side==0?-4:side<=2?-2:side<=4?-1:0;z<=1;z++) {
                Block block=side==6?Blocks.POLISHED_DEEPSLATE_SLAB:side==4 && z==1 ? METAL :
                        side==0 && z==0 ? Blocks.CHISELED_STONE_BRICKS:z==1?DARK:MID;
                put(metal,b.offset(x,0,z),block);
            }
        }
        for(int z=-2;z<=1;z++) put(metal,b.offset(0,1,z),z<0?Blocks.POLISHED_BLACKSTONE:DARK);
        for(int s:new int[]{-1,1}) put(metal,b.offset(2*s,1,1),DARK);
        drone=assemble(b,metal);
        check(drone!=airframe,"two distinct aircraft");
        var pos=Vec3.atCenterOf(a).add(.5,6.8,13.5);
        p.teleportTo(level,pos.x,pos.y-p.getEyeHeight(),pos.z,180,20);
        System.out.println("CWING_SET airframe="+airframe+" target="+drone+" parts="+wing.size()+"+"+metal.size());
    }

    private static BlockPos center(long shipId) {
        var ship=VsPhysics.loadedShipById(level,shipId);
        if(ship==null) return null;
        var box=VsPhysics.localBounds(ship);
        if(box==null) return null;
        var min=BlockPos.containing(box.minX,box.minY,box.minZ);
        var max=BlockPos.containing(box.maxX,box.maxY,box.maxZ);
        for(var cell:BlockPos.betweenClosed(min,max))
            if(level.hasChunkAt(cell) && level.getBlockState(cell).is(Blocks.CHISELED_STONE_BRICKS)) return cell.immutable();
        return null;
    }
    private static BlockPos gun(int i) { return mount.offset(i==0?-4:4,1,-2); }
    private static BlockPos plate(int i) { return target.offset(i==0?-4:4,0,1); }
    private static void equip() {
        var a=center(airframe);
        var b=center(drone);
        if(a==null || b==null) return;
        mount=a;
        target=b;
        for(int i=0;i<2;i++) {
            var block=(i==0?AircraftCannonRegistry.HMG_127:AircraftCannonRegistry.GUN30).get();
            check(level.isEmptyBlock(gun(i)) && level.setBlock(gun(i),
                    block.defaultBlockState().setValue(AircraftCannonBlock.FACING,Direction.NORTH),3),"mount");
            check(level.getBlockState(plate(i)).is(METAL),"target panel");
        }
    }
    private static boolean ready(Minecraft mc) {
        for(int i=0;i<2;i++) if(!(mc.level.getBlockEntity(gun(i)) instanceof AircraftCannonBlockEntity be)
                || be.profile!=GUNS[i] || !mc.level.getBlockState(plate(i)).is(METAL)) return false;
        return VsPhysics.loadedShipById(mc.level,airframe)!=null && VsPhysics.loadedShipById(mc.level,drone)!=null;
    }

    private static ShipAnchorPoint anchor(Minecraft mc,long id,Vec3 local) {
        Object ship=VsPhysics.loadedShipById(mc.level,id);
        var w=VsPhysics.pointToWorld(ship,local,true);
        check(w!=null && Double.isFinite(w.lengthSqr()),"render transform");
        return new ShipAnchorPoint(id,local.x,local.y,local.z,w.x,w.y,w.z);
    }
    private static void aim(Minecraft mc) {
        Vec3 pivot=ShipAnchor.resolve(mc.level,anchor(mc,airframe,Vec3.atCenterOf(mount)));
        Vec3 body=ShipAnchor.resolve(mc.level,anchor(mc,drone,Vec3.atCenterOf(target)));
        eye=close?body.add(.35,2.13,10.3):pivot.add(.5,6.8,13.5);
        Vec3 to=(close?body.add(0,.18,.8):pivot.add(0,.68,-3.5)).subtract(eye);
        yaw=(float)Math.toDegrees(Math.atan2(-to.x,to.z));
        pitch=(float)Math.toDegrees(Math.atan2(-to.y,to.horizontalDistance()));
        fov=close?40:48;
        frames=0;
        System.out.println("CWING_CAMERA mode="+(close?"contact":"chase")+" at="+eye+" FOV="+fov);
    }
    private static void camera(ViewportEvent.ComputeCameraAngles e) {
        if(done || eye==null) return;
        CameraPositions.setDirector(e.getCamera(),eye);
        e.setYaw(yaw); e.setPitch(pitch); e.setRoll(0);
    }
    private static void lens(ViewportEvent.ComputeFov e) {
        if(!done && eye!=null && e.usedConfiguredFov()) e.setFOV(fov);
    }

    private static void preview(Minecraft mc) {
        for(int i=0;i<2;i++) {
            var muzzle=anchor(mc,airframe,((AircraftCannonBlockEntity)mc.level.getBlockEntity(gun(i))).localMuzzle());
            var face=anchor(mc,drone,Vec3.atCenterOf(plate(i)).add(0,0,.501));
            Vec3 a=ShipAnchor.resolve(mc.level,muzzle), b=ShipAnchor.resolve(mc.level,face);
            check(muzzle.onShip() && face.onShip() && b.subtract(a).normalize().dot(NORTH)>.96,"axes");
            if(!close) {
                CannonEffects.emit(new CannonFxPacket(GUNS[i],false,muzzle,NORTH,EAST,Vec3.ZERO));
                var trace=new CannonTracePacket.Trace(810+i,a,NORTH.scale(GUNS[i].speed(CannonAmmo.API)),CannonAmmo.API,true);
                CannonTraces.receive(new CannonTracePacket(mc.level.dimension().location(),GUNS[i],List.of(trace)));
            }
            // A simultaneous earlier impact and new muzzle event illustrate the two ends of a burst.
            CannonImpactFx.receive(new CannonHitPacket(mc.level.dimension().location(),800+i,GUNS[i],CannonAmmo.API,
                    airframe,face,HitSfxKind.PENETRATE,HitSfxMaterial.STEEL,NORTH,NORTH.scale(-1),
                    CannonImpact.Burst.NONE,true,false));
            if(!close) CannonTraces.stop(810+i,b);
            System.out.println("CWING_SHOT preview=true close="+close+" lane="+i+" muzzle="+a+" strike="+b);
        }
    }

    private static void capture(Minecraft mc,String name,float partial) throws IOException {
        mc.getMainRenderTarget().bindWrite(true);
        RenderSystem.clear(16640,Minecraft.ON_OSX);
        net.minecraft.client.renderer.FogRenderer.setupNoFog();
        RenderSystem.enableCull();
        mc.gameRenderer.render(partial,net.minecraft.Util.getNanos(),true);
        Path file=home.resolve("screenshots/wing-"+name+".png");
        check(!Files.exists(file),"duplicate picture");
        try(var img=Screenshot.takeScreenshot(mc.getMainRenderTarget())) { img.writeToFile(file); }
        check(Files.size(file)>1000,"empty frame");
        pictures++;
        System.out.println("CWING_WRITE "+file.getFileName()+" source=client-event-preview age="+pulse+" partial="+partial);
    }
    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent e) {
        if(ENABLED && !done && eye!=null && e.phase==TickEvent.Phase.END) frames++;
    }
    private static void finish(Minecraft mc,String state) throws IOException {
        done=true;
        mc.options.renderDistance().set(oldView);
        System.out.println("CWING_DONE "+state+" pictures="+pictures+" liveFire=false damage=false");
        Files.move(Files.writeString(home.resolve("cannonwing.tmp"),state),home.resolve("cannonwing.done"),
                StandardCopyOption.ATOMIC_MOVE);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ClientTickEvent e) throws Exception {
        if(!ENABLED || done || e.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        var server=mc.getSingleplayerServer();
        if(server==null || mc.level==null || mc.player==null || mc.getOverlay()!=null || mc.screen!=null || mc.isPaused()) return;
        try {
            check(++age<780,"timeout "+age+" mount="+mount+" target="+target);
            if(home==null) { if(age>=70) begin(mc); return; }
            if(pending!=null) {
                if(!pending.isDone()) return;
                pending.join(); pending=null;
            }
            if(mount==null) {
                if(age%7==0) pending=CompletableFuture.runAsync(CannonWingProbe::equip,server);
                return;
            }
            if(!ready(mc)) return;
            if(eye==null) { aim(mc); return; }
            if(frames<8 || age<179) return;
            if(pulse==0 || (!close && pulse==2)) preview(mc);
            else if(pulse==1) capture(mc,close?"contact":"flash",.76f);
            else if(!close && pulse==4) capture(mc,"smoke",.52f);
            if(close && pulse==2) {
                check(pictures==3,"missing picture");
                finish(mc,"PASS");
                return;
            }
            if(pulse++==16) { close=true; pulse=0; aim(mc); }
        } catch(Throwable ex) {
            ex.printStackTrace();
            if(home==null) throw ex;
            finish(mc,"FAIL "+ex);
        }
    }
}
