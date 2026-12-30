package com.yourname.radaraddon.eventplatform.client;

import com.yourname.radaraddon.eventplatform.*;
import com.yourname.radaraddon.eventveh.*;
import com.yourname.radaraddon.eventplatform.air.EventAir;
import com.yourname.radaraddon.fleet.FleetRegistry;
import com.yourname.radaraddon.fleet.FleetLauncherBlockEntity;
import com.yourname.radaraddon.cannon.AircraftCannonBlockEntity;
import com.yourname.radaraddon.cannon.CannonAmmo;
import com.yourname.radaraddon.fleet.FleetStructure;
import com.yourname.radaraddon.vs2.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static com.yourname.radaraddon.eventplatform.client.EventClient.*;

/** Compiled separately for a disposable integration world. Never part of the release. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class EventPlatformProbe {
    private static final boolean ENABLED=System.getProperty("tk017.slot")!=null;
    private static int step,frames,wait,age;
    private static long ticks;
    private static volatile boolean ready,done;
    private static volatile long sample;
    private static volatile int results;
    private static String id="";
    private static final List<String> failures=new ArrayList<>();
    private static void check(boolean ok,String label) {
        System.out.println("EP_PROBE "+(ok?"PASS ":"FAIL ")+label);
        if (!ok) failures.add(label);
    }
    private static void setup(ServerPlayer p) {
        try {
            var world=p.serverLevel();
            if(!p.hasPermissions(2)) p.server.getPlayerList().op(p.getGameProfile());
            var base=new BlockPos(p.getBlockX(),112,p.getBlockZ());
            world.setDayTime(5500);
            for(int z=-24;z<=15;z++) for(int x=-14;x<=14;x++)
                world.setBlockAndUpdate(base.offset(x,-1,z),(Math.abs(x)==9 || x==0 && z%5==0 ?
                        Blocks.WHITE_CONCRETE : Blocks.STONE).defaultBlockState());
            p.setGameMode(GameType.CREATIVE);
            var board=p.getScoreboard();
            board.addPlayerToTeam(p.getScoreboardName(),board.addPlayerTeam("before_match"));
            p.teleportTo(world,base.getX()+.5,112,base.getZ()+.5,180,12);
            p.getInventory().clearContent();
            p.getInventory().setItem(5,new ItemStack(Items.EMERALD,7));
            p.getEnderChestInventory().setItem(3,new ItemStack(Items.GOLD_INGOT,9));
            var at=base.offset(2,0,2);
            var cells=new ArrayList<BlockPos>();
            for(int z=-3;z<=3;z++) for(int x=-3;x<=3;x++) {
                if (x!=0 && z!=0 && !(z==2 && Math.abs(x)<=1)) continue;
                var b=at.offset(x,0,z);
                world.setBlockAndUpdate(b,Blocks.IRON_BLOCK.defaultBlockState());
                cells.add(b);
            }
            var stock=at.above();
            world.setBlockAndUpdate(stock,Blocks.BARREL.defaultBlockState());
            ((Container)world.getBlockEntity(stock)).setItem(2,new ItemStack(Items.DIAMOND,12));
            cells.add(stock);
            var weapon=at.offset(0,1,1);
            var block=net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(
                    new net.minecraft.resources.ResourceLocation("radaraddon","aircraft_cannon_20mm"));
            world.setBlockAndUpdate(weapon,Objects.requireNonNull(block).defaultBlockState());
            supply(world,weapon,6);
            cells.add(weapon);
            sample=VsPhysics.shipId(VS2ShipOps.createShipWithBlocks(world,at,cells));
            var d=EventPlatform.data(p.server);
            var b=EventPlatform.base(p.server,"blue");
            b.dim=world.dimension().location().toString();
            b.spawn=b.center=base.offset(120,0,0);
            b.hasSpawn=b.hasCenter=true;
            ((net.minecraft.world.level.saveddata.SavedData)d).setDirty();
            System.out.println("EP_PROBE server op="+p.hasPermissions(2)+" sample="+sample+" backend="+EventVehOps.BACKEND.unavailableReason());
        } catch (Throwable t) { failures.add("setup"); t.printStackTrace(); } finally { ready=true; }
    }

    private static BlockPos close,longRange,damage,gun;
    private static volatile long refillDue;
    private static void supply(net.minecraft.server.level.ServerLevel level,BlockPos pos,int amount) {
        var device=(AircraftCannonBlockEntity)level.getBlockEntity(pos);
        net.minecraft.world.level.block.entity.BlockEntity raw=device;
        var tag=raw.saveWithoutMetadata();
        tag.putInt("ammo",amount);
        byte[] rounds=new byte[amount];
        Arrays.fill(rounds,CannonAmmo.HEI.code);
        tag.putByteArray("belt",rounds);
        raw.load(tag);
        raw.setChanged();
        check(device.rounds()==amount,"set test gun rounds "+amount);
    }
    private static void nodes(ServerPlayer p) {
        var level=p.serverLevel();
        var base=p.blockPosition();
        close=base.offset(11,0,-11);
        longRange=base.offset(-10,0,-10);
        level.setBlockAndUpdate(close,com.yourname.radaraddon.RadarAddonMod.AI_CIWS_BLOCK.get().defaultBlockState());
        var rack=FleetRegistry.LAUNCHERS.entrySet().stream().filter(e->e.getKey().sam() && e.getKey().cells==4)
                .findFirst().orElseThrow().getValue().get().defaultBlockState();
        level.setBlockAndUpdate(longRange,rack);
        check(FleetStructure.fill(level,longRange,rack,p),"ground launcher footprint");
        var t=new CompoundTag();
        t.putString("team","red");
        for (var pos:List.of(close,longRange)) {
            p.teleportTo(level,pos.getX()+.5,125,pos.getZ()+.5,180,90);
            EventAir.action(p,"air_bind",t);
        }
        p.teleportTo(level,base.getX()+.5,112,base.getZ()+.5,180,12);
        EventAir.view(p,t);
        var list=t.getList("nodes",10);
        check(list.size()==2 && list.getCompound(0).getBoolean("ready") && list.getCompound(1).getBoolean("ready"),
                "ground defence nodes ready");
    }

    private static void examine(ServerPlayer p,int stage) {
        try {
            var s=p.server;
            var d=EventPlatform.data(s);
            if(stage==0) nodes(p);
            if(stage==1 || stage==5) {
                var rack=(FleetLauncherBlockEntity)p.serverLevel().getBlockEntity(longRange);
                check(rack.ammo()==(stage==1 ? 4 : 0),"launcher capacity and restore stage "+stage);
                if(stage==1) {
                    rack.campaignAmmo(3);
                    refillDue=s.getTickCount()+1210;
                }
                check(EventAir.protectedNode(p.serverLevel(),close)==(stage==1)
                        && EventAir.protectedNode(p.serverLevel(),longRange)==(stage==1),"node protection stage "+stage);
            }
            boolean original=p.getInventory().getItem(5).is(Items.EMERALD) && p.getInventory().getItem(5).getCount()==7
                    && p.getEnderChestInventory().getItem(3).is(Items.GOLD_INGOT);
            if (stage==1) check(d.active && p.getTeam()==null && p.isSpectator() && p.getInventory().isEmpty() &&
                   p.getEnderChestInventory().isEmpty(),"spectator and isolated inventory");
            if (stage==2) {
                check(EventPlatform.team(p).equals("red") && EventPlatform.atBase(p) && p.getTeam()!=null,"join and spawn");
                check(p.getInventory().countItem(Items.ARROW)==8,"whitelist issue and duplicate cap");
            }
            if(stage==3) {
                var active=EventFleet.ships(s);
                check(!active.isEmpty() && active.containsValue(p.getUUID()),"spawned ship ownership");
                check(EventAir.speedLimit(s,p.getUUID())==175 && !active.isEmpty() &&
                        active.keySet().stream().allMatch(ship->EventAir.lockedCode(p.serverLevel(),ship)==6131),"flight cap and team code");
                var row=d.fleet.getCompound("live").getCompound(p.getStringUUID());
                var parts=row.getList("hulls",10);
                boolean empty=false;
                var cells=parts.getCompound(0).getLongArray("positions");
                System.out.println("EP_PROBE snapshots="+parts.size()+" cells="+cells.length);
                check(cells.length==17,"complete deployment snapshot");
                for(long key:cells) {
                    var pos=BlockPos.of(key);
                    if (p.serverLevel().getBlockEntity(pos) instanceof AircraftCannonBlockEntity) gun=pos;
                    if (p.serverLevel().getBlockEntity(pos) instanceof Container c) empty=c.isEmpty();
                    if (!p.serverLevel().getBlockState(pos).is(Blocks.IRON_BLOCK)) continue;
                    int neighbors=0;
                    for(var f:net.minecraft.core.Direction.values())
                        if(p.serverLevel().getBlockState(pos.relative(f)).is(Blocks.IRON_BLOCK)) neighbors++;
                    if(neighbors==1) damage=pos;
                }
                check(gun!=null && ((AircraftCannonBlockEntity)p.serverLevel().getBlockEntity(gun)).rounds()==0,"empty gun on deployment");
                check(empty,"physical barrel stripped after deployment");
                check(damage!=null && p.serverLevel().setBlockAndUpdate(damage,Blocks.AIR.defaultBlockState())
                        && p.serverLevel().getBlockState(damage).isAir(),"remove an outer wing cell");
                System.out.println("EP_PROBE live="+active+" limit="+d.maxSpeed);
            }
            if(stage==6) check(damage!=null && p.serverLevel().getBlockState(damage).is(Blocks.IRON_BLOCK),
                    "service restored missing wing");
            if(stage==6 && gun!=null) {
                supply(p.serverLevel(),gun,2);
                var ship=VsPhysics.loadedShipById(p.serverLevel(),EventFleet.ships(s).keySet().iterator().next());
                check(VS2ShipOps.teleportShip(p.serverLevel(),ship,VsPhysics.worldBounds(ship).getCenter().add(0,4,0)),"lift test craft for second landing");
            }
            if(stage==7 && gun!=null) {
                check(d.fleet.getCompound("live").getCompound(p.getStringUUID()).getBoolean("away"),"record departure load");
                supply(p.serverLevel(),gun,0);
            }
            if(stage==8) {
                if(gun!=null) {
                    var device=(AircraftCannonBlockEntity)p.serverLevel().getBlockEntity(gun);
                    check(device.rounds()==device.profile.capacity && device.nextAmmo()==CannonAmmo.HEI,"restored whitelisted full belt");
                }
                check(((FleetLauncherBlockEntity)p.serverLevel().getBlockEntity(longRange)).ammo()==4,"60s defence refill");
            }
            if(stage==8) check(EventScoreProbe.hit(p),"synthetic friendly ignored and enemy hit recorded");
            if(stage==4) check(EventScoreProbe.credited(p),"one blue point for redeployment under fire");
            if(stage==4) check(EventFleet.ships(s).isEmpty() && EventPlatform.atBase(p),"redeploy and cleanup");
            if(stage==5) check(original && !d.active && !p.isSpectator() && p.isCreative() &&
                    p.getTeam()!=null && p.getTeam().getName().equals("before_match")
                    && p.getInventory().countItem(Items.ARROW)==0 && EventFleet.ships(s).isEmpty(),"end and restore inventory, mode, team");
        } catch (Throwable t) { t.printStackTrace(); failures.add("server"); }
        finally { results=stage; }
    }

    private static void test(Minecraft mc,int stage) {
        var s=mc.getSingleplayerServer();
        var id=mc.player.getUUID();
        s.execute(()->examine(s.getPlayerList().getPlayer(id),stage));
    }
    private static void shot(Minecraft mc,String name) throws Exception {
        Files.createDirectories(Path.of("screenshots"));
        try (var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(Path.of("screenshots",name+".png"));
        }
        System.out.println("EP_PROBE picture "+name);
    }
    private static void finish() throws Exception {
        System.out.println("EP_PROBE DONE failures="+failures);
        Files.writeString(Path.of("platform.tmp"),"done");
        Files.move(Path.of("platform.tmp"),Path.of("platform.done"),StandardCopyOption.ATOMIC_MOVE);
        done=true;
    }

    @SubscribeEvent public static void render(TickEvent.RenderTickEvent event) {
        if (!ENABLED || done || event.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        var s=mc.getSingleplayerServer();
        if (mc.player==null || mc.level==null || s==null || mc.getOverlay()!=null) return;
        if (step==0 && mc.screen!=null) return;
        if (mc.options.hideGui) mc.options.hideGui=false;
        if (ticks==0) ticks=s.getTickCount();
        frames++;
        age=s.getTickCount()-(int)ticks;
        // The integrated server can advance dozens of ticks between frames of the isolated renderer.
        int minFrames=switch (step) {
            case 18,19,91,92,93,97,98,20,21,95,22 -> 1;
            default -> 3;
        };
        if (age<wait || frames<minFrames) return;
        int old=step;
        try {
            switch(step) {
                case 0 -> {
                    if (age<25) return;
                    mc.options.guiScale().set(2);
                    mc.resizeDisplay();
                    mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                    mc.getToasts().clear();
                    var uuid=mc.player.getUUID();
                    s.execute(()->setup(s.getPlayerList().getPlayer(uuid)));
                }
                case 1 -> { if (!ready || age<20) return; if(sample<=0 || !failures.isEmpty())throw new IllegalStateException("sample missing"); send("base","team","red","kind","center","radius",45); }
                case 2 -> send("kit_set","id","minecraft:arrow","count",8);
                case 96 -> send("kit_set","id","radaraddon:ammo_hei","count",1);
                case 3 -> send("settings","maxspeed",175,"limit",16,"balance",true,"isolate",true,"refill",60,"submissions",true);
                case 4 -> send("fleet_capture","name","联队训练机","ship",sample,"official",false);
                case 5 -> {
                    if(rows("fleet").isEmpty() && age<140) return;
                    check(!rows("fleet").isEmpty(),"submission");
                    if (rows("fleet").isEmpty())throw new IllegalStateException("missing entry");
                    test(mc,0);
                    send("panel","open","ops");
                }
                case 6 -> {
                    if(!(mc.screen instanceof EventScreen e)) { if(age>80) throw new IllegalStateException("no director"); return; }
                    shot(mc,"01-director");
                    e.switchTo(2);
                }
                case 7 -> {
                    shot(mc,"02-review");
                    if (!rows("fleet").isEmpty()) {
                        var row=rows("fleet").getCompound(0);
                        id=row.getString("id");
                        check(row.getBoolean("pending") && row.getBoolean("clean"),"pending clean");
                        send("fleet_approve","id",id,"scope","all","quota",2,"cooldown",15);
                    }
                }
                case 8 -> ((EventScreen)mc.screen).switchTo(3);
                case 90 -> { shot(mc,"02b-air"); ((EventScreen)mc.screen).switchTo(4); }
                case 9 -> { shot(mc,"03-kit"); mc.setScreen(null); send("start"); }
                case 10 -> { if(!active() && age<60) return; send("playmode"); }
                case 11 -> { test(mc,1); send("panel","open","teams"); }
                case 12 -> {
                    if (!(mc.screen instanceof EventScreen) && age<50) return;
                    shot(mc,"04-teams");
                    send("join","team","red");
                }
                case 13 -> { if (!team().equals("red") && age<70) return; send("kit"); }
                case 14 -> send("kit");
                case 15 -> { test(mc,2); send("panel","open","player"); }
                case 16 -> {
                    if (!(mc.screen instanceof EventScreen) && age<50) return;
                    shot(mc,"05-fleet");
                    mc.setScreen(null);
                    if (!id.isEmpty()) {
                        preview.begin(id);
                        preview.scroll(-7);
                    }
                }
                case 94 -> {
                    if (age<20)return;
                    shot(mc,"05b-blocked");
                    preview.scroll(7);
                    preview.key(org.lwjgl.glfw.GLFW.GLFW_KEY_R);
                }
                case 17 -> {
                    if(age<18)return;
                    shot(mc,"06-preview");
                    if(preview.active()) preview.confirm();
                }
                case 18 -> {
                    if(state().getString("liveId").isEmpty() && age<110 || age<30)return;
                    test(mc,3);
                    send("bc","level","alert","audience","red","text","红方编队，返回机场整备","seconds",8);
                }
                case 19 -> {
                    if(age<10)return;
                    shot(mc,"07-alert");
                }
                case 91 -> {
                    if(service<20 && age<310)return;
                    check(service>0 && service<200,"service countdown");
                    System.out.println("EP_PROBE service ticks="+service);
                    shot(mc,"07b-service");
                }
                case 92 -> { if(service>0 && age<220)return; test(mc,6); }
                case 93 -> { if(results!=6 || age<48)return; test(mc,7); }
                case 97 -> { if(results!=7 || age<245 || s.getTickCount()<refillDue)return; test(mc,8); }
                case 98 -> { if(results!=8)return; send("redeploy"); }
                case 20 -> { if (age<34)return; shot(mc,"08-return"); }
                case 21 -> { if (age<85)return; test(mc,4); }
                case 95 -> { if (results!=4 || age<10)return; shot(mc,"08b-credit"); send("stop"); }
                case 22 -> { if (active() && age<60)return; test(mc,5); }
                case 23 -> { if (results!=5)return; shot(mc,"09-finish"); finish(); }
            }
            step=switch(step) { case 21->95; case 95->22; case 16->94; case 94->17; case 8->90; case 90->9; case 19->91; case 2->96; case 96->3; case 93->97; case 98->20; default->step+1; };
            wait=step==7 || step==16 ? 16 : 5;
            frames=0; ticks=s.getTickCount();
            System.out.println("EP_PROBE step="+step);
        } catch (Throwable t) {
            System.out.println("EP_PROBE FAILED step="+old);
            t.printStackTrace();
            failures.add("step"+old);
            try { finish(); } catch (Throwable write) { write.printStackTrace(); }
        }
    }
}