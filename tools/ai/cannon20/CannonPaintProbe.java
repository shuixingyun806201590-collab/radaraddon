package com.yourname.radaraddon.cannon20probe;

import com.yourname.radaraddon.tank.TankCannonBlock;
import com.yourname.radaraddon.tank.TankCannonBlockEntity;
import static com.yourname.radaraddon.tank.TankContent.*;
import com.yourname.radaraddon.cannon.*;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;

/** TK-017 disposable gallery. Preserve the original two item-frame cameras and full-length views. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CannonPaintProbe {
    private static final boolean ENABLED=Boolean.getBoolean("cannon20.paint") && System.getProperty("tk017.slot")!=null;
    private static final AircraftCannonProfile[] GUNS=AircraftCannonProfile.values();
    private static final String[] NAMES={"single20","single30","rotary20","heavy30","twin30","single40",
            "single57","single75","hmg127","belly30"};
    // Rear and muzzle in block units, then the feed bay centre and width of the detail view.
    private static final double[][] BOUNDS={
        {-2.25,1.12,-1.48,1.95}, {-2.62,1.25,-1.63,2.30}, {-2.25,1.12,-1.49,2.01},
        {-4.62,1.38,-3.27,3.32}, {-3.38,1.25,-2.09,2.88}, {-3.44,1.44,-2.22,2.85},
        {-3.88,2.5,-2.65,2.94}, {-4.06,2.31,-2.83,3.04}, {-1.72,.78,-1.03,1.72}, {-.54,2.11,.08,2.11}};
    private static final String[] ITEMS={"cannonturret","heavycannonweaponstation","heavycannonweaponstationbarrel"};
    private static final int[] BORES={105,120,125};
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
    private enum Phase { GRID, SIDE, BREECH, INSTALL, LOAD, AIR, DETAIL, ROUNDS, CLOSE, COMPONENTS }
    private static Phase phase;
    private static void phase(Phase next) {
        phase=next;
        frames=ticks=0;
        System.out.println("CPAINT_STEP "+phase+" index="+index);
    }
    private static void task(Runnable r) {
        check(pending==null,"busy");
        pending=CompletableFuture.runAsync(r,Minecraft.getInstance().getSingleplayerServer());
    }
    private static void check(boolean ok,String what) {
        if(!ok) throw new IllegalStateException("CPAINT "+what);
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
        mc.options.particles().set(net.minecraft.client.ParticleStatus.ALL);
        mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
        mc.options.damageTiltStrength().set(0d);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);
        mc.resizeDisplay();
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,CannonPaintProbe::camera);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,CannonPaintProbe::lens);
        check(GUNS.length==NAMES.length,"aircraft profile coverage");
        var pilot=mc.player.getUUID();
        task(()->stage(server.getPlayerList().getPlayer(pilot)));
        phase(Phase.GRID);
        System.out.println("CPAINT_BEGIN private="+id);
    }

    private static BlockPos mainGun(int i){ return base.offset(5*(i-1),0,0); }
    private static BlockPos stand(){ return base.offset(-1,3,15); }
    private static void stage(ServerPlayer p) {
        player=p;
        level=p.serverLevel();
        check(p.isSpectator() || p.setGameMode(GameType.SPECTATOR),"spectator");
        base=p.blockPosition().above(23);
        check(level.hasChunksAt(base.offset(-13,-3,-10),base.offset(13,8,38)),"loaded set");
        level.setDayTime(6000);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,level.getServer());
        for(int d=-10;d<=38;d++) for(int x=-13;x<=13;x++) {
            level.setBlock(base.offset(x,-2,d),Blocks.GRASS_BLOCK.defaultBlockState(),2);
            if(((x+d)&1)==0) level.setBlock(base.offset(x,-1,d),Blocks.MOSS_CARPET.defaultBlockState(),2);
        }
        for(int i=0;i<3;i++){
            Block block=i==0?GUN105.get():i==1?GUN120.get():GUN125.get();
            var at=mainGun(i);
            level.setBlock(at.below(),Blocks.POLISHED_DEEPSLATE.defaultBlockState(),2);
            check(level.setBlock(at,block.defaultBlockState().setValue(TankCannonBlock.FACING,Direction.SOUTH),3),"main "+i);
        }
        p.teleportTo(level,base.getX()+.5,base.getY()+3,base.getZ()-4,0,0);
    }
    private static void install(){
        if(index==0) {
            for(int z=-9;z<=9;z++) for(int y=-4;y<=5;y++)
                level.setBlock(stand().offset(3,y,z),Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState(),2);
            check(player.setGameMode(GameType.CREATIVE),"load permission");
        }
        var id=new ResourceLocation("radaraddon",GUNS[index].id);
        var block=Objects.requireNonNull(ForgeRegistries.BLOCKS.getValue(id));
        check(level.setBlock(stand(),block.defaultBlockState().setValue(AircraftCannonBlock.FACING,Direction.SOUTH),3),"install "+id);
    }
    private static void load() {
        var gun=(AircraftCannonBlockEntity)level.getBlockEntity(stand());
        if(gun.rounds()==0) {
            player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(AircraftCannonRegistry.HEI.get()));
            var hit=new BlockHitResult(Vec3.atCenterOf(stand()),Direction.EAST,stand(),false);
            check(level.getBlockState(stand()).use(level,player,InteractionHand.MAIN_HAND,hit).consumesAction(),"feed");
            player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        }
        check(gun.rounds()>0 && gun.profile==GUNS[index],"loaded gun");
    }
    private static void frameItem(int x,int y,Item item) {
        var pos=base.offset(x,y,-4);
        level.setBlock(pos.south(),Blocks.POLISHED_ANDESITE.defaultBlockState(),3);
        var frame=new ItemFrame(level,pos,Direction.NORTH);
        frame.setItem(new ItemStack(item));
        check(level.addFreshEntity(frame),"frame "+x+"/"+y);
    }
    private static void gallery() {
        player.teleportTo(level,base.getX()+.5,base.getY()-.9,base.getZ()-9,0,8);
        var ammo=List.of(APFSDS.get(),HEATFS.get(),HEFRAG.get(),ATGM.get());
        for(int i=0;i<4;i++) frameItem(1-i,0,ammo.get(i));
        for(int i=0;i<3;i++) frameItem(i-1,2,
                Objects.requireNonNull(ForgeRegistries.ITEMS.getValue(new ResourceLocation("radaraddon",ITEMS[i]))));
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

    private static void airView(boolean detail) {
        var r=BOUNDS[index];
        double width=detail?r[3]:Math.max(2.8,r[1]-r[0]);
        double z=detail?r[2]:(r[0]+r[1])*.5;
        double lens=Math.toDegrees(2*Math.atan(width*(detail?.54:.65)/(9.15*1.77777)));
        view(Vec3.atCenterOf(stand()).add(0,0,z),-8.4,index==7||index==9?-2.4:2.9,-2.55,lens);
    }
    private static void roundView() {
        view(Vec3.atCenterOf(base).add(1-index,0,-3.55),0,0,-4.8,8.5);
        phase(Phase.CLOSE);
    }
    private static void side(){
        view(Vec3.atCenterOf(mainGun(index)).add(0,0,2.7),-8,2.6,0,35);
        phase(Phase.SIDE);
    }
    private static void shot(int number,String name) throws IOException {
        Minecraft mc=Minecraft.getInstance();
        var file=home.resolve("screenshots").resolve(String.format(Locale.ROOT,"%02d-%s.png",number,name));
        check(!Files.exists(file),"duplicate frame "+name);
        try(var img=Screenshot.takeScreenshot(mc.getMainRenderTarget())) { img.writeToFile(file); }
        check(Files.size(file)>1000,"empty frame");
        pictures++;
        System.out.println("CPAINT_WRITE "+file.getFileName()+" count="+pictures+" eye="+eye+" fov="+fov);
    }
    private static void advance(Minecraft mc) throws IOException {
        var l=mc.level;
        if(frames<3) return;
        switch(phase) {
            case GRID -> {
                if(eye==null) {
                    view(Vec3.atCenterOf(base).add(0,-.32,2.8),-21,20,0,22);
                    return;
                }
                if(ticks<120 || frames<14) return;
                for(int i=0;i<3;i++) if(!(l.getBlockEntity(mainGun(i)) instanceof TankCannonBlockEntity be)
                        || be.caliber()!=BORES[i]) return;
                shot(1,"three-grid");
                side();
            }
            case SIDE -> {
                shot(2+index,"side-"+BORES[index]);
                view(Vec3.atCenterOf(mainGun(index)).add(0,.08,.28),-3.96,1.22,-1.21,25.5);
                phase(Phase.BREECH);
            }
            case BREECH -> {
                shot(17+index,"breech-"+BORES[index]);
                if(++index<3) side();
                else {
                    index=0;
                    task(CannonPaintProbe::install);
                    phase(Phase.INSTALL);
                }
            }
            case INSTALL -> {
                if(!(l.getBlockEntity(stand()) instanceof AircraftCannonBlockEntity be) || be.profile!=GUNS[index]) return;
                task(CannonPaintProbe::load);
                phase(Phase.LOAD);
            }
            case LOAD -> {
                if(!(l.getBlockEntity(stand()) instanceof AircraftCannonBlockEntity be) || be.profile!=GUNS[index]) return;
                be.beltAdvance(0);
                if(be.beltRound(0)==null) return;
                System.out.println("CPAINT_BELT "+be.profile.id+" first="+be.beltRound(0));
                airView(false);
                phase(Phase.AIR);
            }
            case AIR -> {
                shot(5+index,NAMES[index]);
                airView(true);
                phase(Phase.DETAIL);
            }
            case DETAIL -> {
                shot(20+index,"detail-"+NAMES[index]);
                if(++index<GUNS.length) {
                    task(CannonPaintProbe::install);
                    phase(Phase.INSTALL);
                } else {
                    task(CannonPaintProbe::gallery);
                    view(Vec3.atCenterOf(base).add(-.5,0,-3.55),0,.22,-4.8,31);
                    phase(Phase.ROUNDS);
                }
            }
            case ROUNDS -> {
                if(ticks<20 || frames<8) return;
                var list=l.getEntitiesOfClass(ItemFrame.class,new AABB(base).inflate(6));
                if(list.size()!=7 || list.stream().anyMatch(it->it.getItem().isEmpty())) return;
                shot(15,"frame-rounds");
                index=0;
                roundView();
            }
            case CLOSE -> {
                shot(30+index,"round-"+List.of("apfsds","heatfs","hefrag","atgm").get(index));
                if(++index<4) { roundView(); return; }
                view(Vec3.atCenterOf(base).add(0,2,-3.55),0,.1,-4.8,27);
                phase(Phase.COMPONENTS);
            }
            case COMPONENTS -> {
                shot(16,"frame-extra");
                check(pictures==33,"coverage");
                finish(mc,"PASS");
            }
        }
    }
    private static void finish(Minecraft mc,String state) throws IOException {
        done=true;
        mc.options.renderDistance().set(oldView);
        System.out.println("CPAINT_DONE "+state+" pictures="+pictures);
        Files.move(Files.writeString(home.resolve("cannonpaint.tmp"),state),home.resolve("cannonpaint.done"),
                StandardCopyOption.ATOMIC_MOVE);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void frame(TickEvent.RenderTickEvent e) throws Exception {
        if(!ENABLED || done || home==null || e.phase!=TickEvent.Phase.END) return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null || mc.getOverlay()!=null || mc.screen!=null || mc.isPaused()) return;
        try {
            check(age<11000,"timeout "+phase+" index="+index);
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
                mc.getOverlay()!=null || mc.screen!=null || mc.isPaused()) return;
        ticks++;
        if(++age==70) begin(mc);
    }
}
