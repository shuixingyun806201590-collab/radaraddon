package com.yourname.radaraddon.cannon20probe;

import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import static com.yourname.radaraddon.tank.TankContent.*;
import com.yourname.radaraddon.client.CameraPositions;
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
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;

/** TK-017 private item gallery. Standard inventory and first-person rendering, no replacement models. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CannonItemsProbe {
    private static final boolean ENABLED=Boolean.getBoolean("cannon20.items") && System.getProperty("tk017.slot")!=null;
    private static final String[] ITEMS={"cannonturret","heavycannonweaponstation","heavycannonweaponstationbarrel"};
    private static final String[] NAMES={"apfsds","heatfs","hefrag","atgm"};
    private static Path home;
    private static ServerLevel level;
    private static ServerPlayer player;
    private static BlockPos base;
    private static Vec3 eye;
    private static float yaw,pitch;
    private static double fov;
    private static int age,frames,pictures,oldView,index,ticks;
    private static boolean done;
    private static CompletableFuture<Void> pending;
    private enum Phase { ROUNDS, COMPONENTS, PREPARE, INVENTORY, HAND }
    private static Phase phase;
    private static void phase(Phase next) {
        phase=next;
        frames=ticks=0;
        System.out.println("CITEMS_STEP "+phase+" index="+index);
    }
    private static void task(Runnable r) {
        check(pending==null,"busy");
        pending=CompletableFuture.runAsync(r,Minecraft.getInstance().getSingleplayerServer());
    }
    private static void check(boolean ok,String what) {
        if(!ok) throw new IllegalStateException("CITEMS "+what);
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
        mc.options.pauseOnLostFocus=false;
        mc.options.hideGui=true;
        mc.options.particles().set(net.minecraft.client.ParticleStatus.MINIMAL);
        mc.options.guiScale().set(3);
        mc.options.mainHand().set(net.minecraft.world.entity.HumanoidArm.RIGHT);
        mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
        mc.options.damageTiltStrength().set(0d);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);
        mc.resizeDisplay();
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,CannonItemsProbe::camera);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,CannonItemsProbe::lens);
        var pilot=mc.player.getUUID();
        task(()->stage(server.getPlayerList().getPlayer(pilot)));
        phase(Phase.ROUNDS);
        System.out.println("CITEMS_BEGIN private="+id);
    }

    private static Item round(int i) {
        return switch(i) {
            case 0 -> APFSDS.get();
            case 1 -> HEATFS.get();
            case 2 -> HEFRAG.get();
            case 3 -> ATGM.get();
            default -> throw new IllegalArgumentException();
        };
    }
    private static Item component(int i) {
        return Objects.requireNonNull(ForgeRegistries.ITEMS.getValue(new ResourceLocation("radaraddon",ITEMS[i])));
    }
    private static void stage(ServerPlayer p) {
        player=p;
        level=p.serverLevel();
        base=p.blockPosition().above(23);
        check(level.hasChunksAt(base.offset(-19,-3,-12),base.offset(12,9,16)),"loaded set");
        check(p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL || p.setGameMode(GameType.SURVIVAL),"survival");
        level.setDayTime(6000);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,level.getServer());
        for(int z=-12;z<=16;z++) for(int x=-19;x<=12;x++) {
            var floor=x<=-4 && z>=-1?Blocks.LIGHT_GRAY_CONCRETE:Blocks.GRASS_BLOCK;
            level.setBlock(base.offset(x,-2,z),floor.defaultBlockState(),2);
        }
        // A pale, joint-free surface behind the hand leaves the outlines and display transforms legible.
        for(int x=-19;x<=1;x++) for(int y=-1;y<=8;y++)
            level.setBlock(base.offset(x,y,8),Blocks.WHITE_CONCRETE.defaultBlockState(),2);
        p.teleportTo(level,base.getX()+.5,base.getY()-1,base.getZ()-9,0,8);
        p.removeAllEffects();
        p.getInventory().clearContent();
        for(int i=0;i<4;i++) {
            frameItem(i-2,0,round(i));
            p.getInventory().setItem(i,new ItemStack(round(i)));
            p.getInventory().setItem(10+2*i,new ItemStack(round(i)));
        }
        for(int i=0;i<3;i++) {
            frameItem(i-1,2,component(i));
            p.getInventory().setItem(29+2*i,new ItemStack(component(i)));
        }
        p.getInventory().selected=0;
        p.inventoryMenu.sendAllDataToRemote();
    }
    private static void frameItem(int x,int y,Item item) {
        var pos=base.offset(x,y,-4);
        level.setBlock(pos.south(),Blocks.POLISHED_ANDESITE.defaultBlockState(),3);
        var frame=new ItemFrame(level,pos,Direction.NORTH);
        frame.setItem(new ItemStack(item));
        check(level.addFreshEntity(frame),"frame "+x+"/"+y);
    }
    private static void view(Vec3 point,double dx,double dy,double dz,double lens) {
        eye=point.add(dx,dy,dz);
        yaw=(float)Math.toDegrees(Math.atan2(dx,-dz));
        pitch=(float)Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz)));
        fov=lens;
        frames=0;
    }
    private static void camera(ViewportEvent.ComputeCameraAngles e) {
        if(done || eye==null) return;
        CameraPositions.setDirector(e.getCamera(),eye);
        e.setYaw(yaw); e.setPitch(pitch); e.setRoll(0);
    }
    private static void lens(ViewportEvent.ComputeFov e) {
        if(!done && eye!=null && e.usedConfiguredFov()) e.setFOV(fov);
    }

    private static void shot(int number,String name) throws IOException {
        Minecraft mc=Minecraft.getInstance();
        var file=home.resolve("screenshots").resolve(String.format(Locale.ROOT,"%02d-%s.png",number,name));
        check(!Files.exists(file),"duplicate frame "+name);
        try(var img=Screenshot.takeScreenshot(mc.getMainRenderTarget())) { img.writeToFile(file); }
        check(Files.size(file)>1000,"empty frame");
        pictures++;
        System.out.println("CITEMS_WRITE "+file.getFileName()+" count="+pictures
                +" eye="+mc.gameRenderer.getMainCamera().getPosition()+" fov="+(eye==null?"native":Double.toString(fov)));
    }
    private static void advance(Minecraft mc) throws IOException {
        if(frames<3) return;
        var l=mc.level;
        var client=mc.player;
        switch(phase) {
            case ROUNDS -> {
                if(eye==null) {
                    view(Vec3.atCenterOf(base).add(-.5,0,-3.55),0,.22,-4.8,31);
                    return;
                }
                if(ticks<56 || frames<9) return;
                var list=l.getEntitiesOfClass(ItemFrame.class,new AABB(base).inflate(6));
                if(list.size()!=7 || list.stream().anyMatch(it->it.getItem().isEmpty())) return;
                for(int i=0;i<4;i++) if(!client.getInventory().getItem(i).is(round(i))) return;
                shot(15,"frame-rounds");
                view(Vec3.atCenterOf(base).add(0,2,-3.55),0,.1,-4.8,27);
                phase(Phase.COMPONENTS);
            }
            case COMPONENTS -> {
                shot(16,"frame-extra");
                eye=null;
                mc.options.hideGui=false;
                task(()->{
                    player.removeAllEffects();
                    player.teleportTo(level,base.getX()-8.5,base.getY()-1,base.getZ()+1,0,14);
                });
                phase(Phase.PREPARE);
            }
            case PREPARE -> {
                if(ticks<10 || Math.abs(client.getX()-(base.getX()-8.5))>.5) return;
                check(client.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT,"right hand");
                mc.setScreen(new InventoryScreen(client));
                phase(Phase.INVENTORY);
            }
            case INVENTORY -> {
                check(mc.screen instanceof InventoryScreen,"inventory");
                shot(17,"inventory");
                mc.setScreen(null);
                client.getInventory().selected=0;
                phase(Phase.HAND);
            }
            case HAND -> {
                if(ticks<46 || frames<5 || !client.getMainHandItem().is(round(index))) return;
                check(mc.options.getCameraType()==CameraType.FIRST_PERSON && !mc.options.hideGui
                        && mc.getCameraEntity()==client && eye==null,"native hand");
                System.out.println("CITEMS_HAND "+NAMES[index]+" slot="+client.getInventory().selected
                        +" eye="+mc.gameRenderer.getMainCamera().getPosition());
                shot(18+index,"hand-"+NAMES[index]);
                if(++index<4) {
                    client.getInventory().selected=index;
                    phase(Phase.HAND);
                } else {
                    check(pictures==7,"coverage");
                    finish(mc,"PASS");
                }
            }
        }
    }
    private static void finish(Minecraft mc,String state) throws IOException {
        done=true;
        mc.options.renderDistance().set(oldView);
        System.out.println("CITEMS_DONE "+state+" pictures="+pictures);
        Files.move(Files.writeString(home.resolve("cannonitems.tmp"),state),home.resolve("cannonitems.done"),
                StandardCopyOption.ATOMIC_MOVE);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void frame(TickEvent.RenderTickEvent e) throws Exception {
        if(!ENABLED || done || home==null || e.phase!=TickEvent.Phase.END) return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null || mc.getOverlay()!=null || (mc.screen!=null && phase!=Phase.INVENTORY) || mc.isPaused()) return;
        try {
            check(age<7000,"timeout "+phase+" index="+index);
            if(pending!=null){
                if(!pending.isDone()) return;
                pending.join();
                pending=null;
            }
            frames++;
            advance(mc);
        } catch(Throwable ex) {
            ex.printStackTrace();
            finish(mc,"FAIL "+ex);
        }
    }
    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) throws Exception {
        if(!ENABLED || done || e.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if(mc.getSingleplayerServer()==null || mc.level==null || mc.player==null ||
                mc.getOverlay()!=null || (mc.screen!=null && phase!=Phase.INVENTORY) || mc.isPaused()) return;
        ticks++;
        if(++age==70) begin(mc);
    }
}
