package com.yourname.radaraddon.cannon20probe;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.cannon.AircraftCannonBlockEntity;
import com.yourname.radaraddon.cannon.AircraftCannonRegistry;
import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import com.yourname.radaraddon.cannon.client.CannonRadarClient;
import com.yourname.radaraddon.cannon.AutocannonShellEntity;
import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.eo.EoClientSession;
import com.yourname.radaraddon.client.eo.EoKeys;
import com.yourname.radaraddon.rotor.RotorKind;
import com.yourname.radaraddon.rotor.RotorRegistry;
import com.yourname.radaraddon.testflight.craft.CraftSessions;
import com.yourname.radaraddon.testflight.craft.client.CraftClient;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Optional continuation after the twelve C20 captures, using only TK-017's private Xvfb. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class CannonSeatProbe {
    private static final boolean ENABLED = Boolean.getBoolean("cannon20.seat") && "0".equals(System.getProperty("tk017.slot"));
    private static volatile boolean finished, mounted, allowed, warmed, started;
    private static volatile int heavyShots, shots57, shots75;
    private static int before57, before75, stopped57, stopped75;
    private static int beforeHeavy, stoppedHeavy, warmFrames, attempts;
    private static long lastFrame;
    private static volatile UUID pilot;
    private static volatile String error;
    private static volatile int shots, serverTick, lastShot;
    private static volatile BlockPos pod;
    private static volatile BlockPos gun, gun40, gun57, gun75;
    private static BlockPos seat;
    private static volatile long id;
    private static int serverAge;
    private static ServerLevel level;
    private static Object hull;
    private static final String[] VIEWS = {"seat", "short", "long"};
    private static int phase, age, mode, before, released, stable, stopped;
    private static long start, press;
    private static volatile boolean written;
    private static boolean isolated, radarReady;

    private static void require(boolean condition, String why) {
        if (!condition) throw new IllegalStateException(why);
    }

    private static void build(ServerPlayer p) {
        level = p.serverLevel();
        p.setGameMode(GameType.CREATIVE);
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        // Dynamic VS hull resting on a level pad. A main rotor gives the real automatic flight lease.
        var origin = p.blockPosition().offset(13, 5, 0);
        for (int x = -6; x <= 6; x++) for (int z = -7; z <= 7; z++)
            level.setBlock(origin.offset(x, -2, z), Blocks.BEDROCK.defaultBlockState(), 2);
        for (int x = -6; x <= 6; x++) for (int y = -2; y <= 6; y++)
            level.setBlock(origin.offset(x, y, -15), Blocks.BEDROCK.defaultBlockState(), 2);
        List<BlockPos> blocks = new ArrayList<>();
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            var pos = origin.offset(x, 0, z);
            level.setBlock(pos, Blocks.IRON_BLOCK.defaultBlockState(), 2);
            blocks.add(pos);
        }
        var anchor = origin.above();
        level.setBlock(anchor, ((net.minecraft.world.level.block.Block)MianbaosModernwarfareModBlocks.SEATBLOCK.get()).defaultBlockState(), 3);
        blocks.add(anchor);
        var ship = VS2ShipOps.createShipWithBlocks(level, origin, blocks);
        id = VsPhysics.shipId(ship);
        require(ship != null && id > 0, "VS2 assembly");
        p.teleportTo(level, origin.getX()+.5, origin.getY()+2, origin.getZ()+5, 180, 0);
        System.out.println("CSEAT_BUILD ship=" + id + " origin=" + origin);
    }

    private static void board(ServerPlayer p) {
        hull = VsPhysics.loadedShipById(level, id);
        if (hull == null) return;
        var b = VsPhysics.localBounds(hull);
        if (b == null) return;
        if (seat == null) {
            for (var pos : BlockPos.betweenClosed(BlockPos.containing(b.minX,b.minY,b.minZ),
                    BlockPos.containing(b.maxX,b.maxY,b.maxZ))) {
                if (!level.getBlockState(pos).is(MianbaosModernwarfareModBlocks.SEATBLOCK.get())) continue;
                seat = pos.immutable();
                break;
            }
            if (seat == null) return;
            gun = seat.offset(2,0,-3);
            gun40 = seat.offset(-2,0,-3);
            gun57 = seat.offset(3,0,-3);
            gun75 = seat.offset(-3,0,-3);
            pod = seat.offset(0,0,-3);
            level.setBlock(gun57, ((net.minecraft.world.level.block.Block)AircraftCannonRegistry.GUN57.get()).defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.NORTH), 3);
            level.setBlock(gun75, ((net.minecraft.world.level.block.Block)AircraftCannonRegistry.GUN75.get()).defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.NORTH), 3);
            level.setBlock(gun40, ((net.minecraft.world.level.block.Block)AircraftCannonRegistry.GUN40.get()).defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.NORTH), 3);
            level.setBlock(gun, ((net.minecraft.world.level.block.Block)AircraftCannonRegistry.GUN.get()).defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.NORTH), 3);
            level.setBlock(pod, ((net.minecraft.world.level.block.Block)RadarAddonMod.LASER_TARGETING_POD_BLOCK.get()).defaultBlockState(), 3);
            require(VsPhysics.setStatic(hull, false), "release hull");
            System.out.println("CSEAT_RIG seat=" + seat + " gun=" + gun + " gun40=" + gun40
                    + " gun57=" + gun57 + " gun75=" + gun75 + " pod=" + pod);
            return;
        }
        if (p.getVehicle() == null) {
            level.getBlockState(seat).use(level, p, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(seat), Direction.UP, seat, false));
        }
        // First let the seat mount, VS chunks and the new camera render without a flight lease.
        // llvmpipe can spend multiple seconds compiling its first frame. Never synthesize a heartbeat.
        if (!warmed || !(p.getVehicle() instanceof Seat2Entity)) return;
        if (!CraftSessions.active(p)) {
            if (serverAge % 20 == 0) {
                if (!level.getBlockState(seat.south(3)).is(RotorRegistry.BLOCKS.get(RotorKind.HELI_2).get()))
                    level.setBlock(seat.south(3), ((net.minecraft.world.level.block.Block)RotorRegistry.BLOCKS.get(RotorKind.HELI_2).get()).defaultBlockState(), 3);
                CraftSessions.board(p, seat);
            }
            return;
        }
        require(p.getVehicle() instanceof Seat2Entity && VsPhysics.shipId(VsPhysics.seatedShip(p)) == id,
                "wrong seat or hull");
        require(VsPhysics.shipId(VsPhysics.shipAt(level, gun)) == id && VsPhysics.shipId(VsPhysics.shipAt(level, gun40)) == id
                && VsPhysics.shipId(VsPhysics.shipAt(level, gun57)) == id && VsPhysics.shipId(VsPhysics.shipAt(level, gun75)) == id
                && VsPhysics.shipId(VsPhysics.shipAt(level, pod)) == id,
                "devices on wrong hull");
        System.out.println("CSEAT_BOARD PASS " + CraftSessions.status(p));
        mounted = true;
    }

    @SubscribeEvent
    public static void server(TickEvent.ServerTickEvent e) {
        if (pilot == null || finished || error != null || e.phase != TickEvent.Phase.END) return;
        try {
            var p = e.getServer().getPlayerList().getPlayer(pilot);
            require(p != null, "disconnected");
            if (++serverAge == 1) build(p);
            else if (!mounted) {
                if (serverAge >= 24 && serverAge % 4 == 0) board(p);
                require(serverAge < 1500, "flight lease timeout " + p.getVehicle());
            } else {
                if (!CraftSessions.active(p) && !started && attempts++ < 3) {
                    System.out.println("CSEAT_WARMUP reconnect before input " + attempts);
                    warmed = mounted = false;
                    return;
                }
                require(CraftSessions.active(p) && p.getVehicle() instanceof Seat2Entity, "pilot lease lost at tick " + serverAge);
                require(!level.hasNeighborSignal(gun) && !level.hasNeighborSignal(gun40)
                        && !level.hasNeighborSignal(gun57) && !level.hasNeighborSignal(gun75), "redstone interference");
                var be = (AircraftCannonBlockEntity)level.getBlockEntity(gun);
                var be40 = (AircraftCannonBlockEntity)level.getBlockEntity(gun40);
                var be57 = (AircraftCannonBlockEntity)level.getBlockEntity(gun57);
                var be75 = (AircraftCannonBlockEntity)level.getBlockEntity(gun75);
                require(be != null && be.rounds() == 250 - shots, "20mm shot/ammo mismatch");
                require(be40 != null && be40.rounds() == 80 - heavyShots, "40mm shot/ammo mismatch");
                require(be57 != null && be57.rounds() == 60 - shots57, "57mm shot/ammo mismatch");
                require(be75 != null && be75.rounds() == 36 - shots75, "75mm shot/ammo mismatch");
            }
            serverTick = serverAge;
        } catch (Throwable t) { error = t.toString(); t.printStackTrace(); }
    }

    @SubscribeEvent
    public static void shot(EntityJoinLevelEvent e) {
        if (!mounted || finished || e.getLevel() != level || !(e.getEntity() instanceof AutocannonShellEntity shell)) return;
        net.minecraft.world.entity.Entity entity = shell;
        boolean heavy = entity.getType() == AircraftCannonRegistry.SHELL40.get();
        boolean is57 = entity.getType() == AircraftCannonRegistry.SHELL57.get();
        boolean is75 = entity.getType() == AircraftCannonRegistry.SHELL75.get();
        var be = (AircraftCannonBlockEntity)level.getBlockEntity(is75 ? gun75 : is57 ? gun57 : heavy ? gun40 : gun);
        if (!allowed || be == null || (!is75 && !is57 && !heavy && entity.getType() != AircraftCannonRegistry.SHELL.get())
                || entity.position().distanceTo(VsPhysics.pointToWorld(hull, be.localMuzzle(), false)) > .05)
            error = "unexpected shell " + entity.position();
        lastShot = serverAge;
        if (is75) ++shots75;
        else if (is57) ++shots57;
        else if (heavy) ++heavyShots;
        else ++shots;
    }

    @SubscribeEvent
    public static void warmup(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END || pilot == null || finished || warmed) return;
        var mc = Minecraft.getInstance();
        long now = System.nanoTime();
        if (mc.player == null || !(mc.player.getVehicle() instanceof Seat2Entity)
                || VsPhysics.shipId(VsPhysics.seatedShip(mc.player)) != id || !mc.isWindowActive()
                || mc.screen != null || now - lastFrame > 800_000_000L) warmFrames = 0;
        else if (++warmFrames >= 8) {
            System.out.println("CSEAT_WARMUP client has seat and hull, ready for flight");
            warmed = true;
            warmFrames = 0;
        }
        lastFrame = now;
    }

    // No input is issued unless the integrated server, slot, world and X display are the pool's.
    private static void input(String... args) throws Exception {
        require(isolated, "not an isolated display");
        var command = new ArrayList<>(List.of("/usr/bin/xdotool"));
        command.addAll(List.of(args));
        var proc = new ProcessBuilder(command).inheritIO().start();
        if (!proc.waitFor(2, TimeUnit.SECONDS)) {
            proc.destroyForcibly();
            throw new IOException("xdotool timeout " + command);
        }
        require(proc.exitValue() == 0, "xdotool " + command);
    }

    private static void start(Minecraft mc, Path dir) throws Exception {
        String client = System.getProperty("tk017.clientId", "");
        var server = mc.getSingleplayerServer();
        require(client.matches("[a-f0-9]{32}") && client.equals(System.getenv("TK017_CLIENT_ID"))
                && "1".equals(System.getenv("TK017_VS2")) && System.getenv("DISPLAY").matches(":[0-9]+")
                && Path.of("/tmp/tk017_pool/clients").resolve(client).equals(dir.toRealPath())
                && dir.resolve("saves/tk017").equals(server.getWorldPath(LevelResource.ROOT).toRealPath()),
                "refusing non-pool world");
        isolated = true;
        require("PASS".equals(Files.readString(dir.resolve("cannon20.done"))), "C20 failed");
        require(KeyBindings.HUD_EO.matches(GLFW.GLFW_KEY_T, 0) && mc.options.keyAttack.matchesMouse(0),
                "expected default T and left button bindings");
        mc.setScreen(null);
        mc.options.hideGui = false;
        mc.options.pauseOnLostFocus = false;
        // Preserve all full-size model captures. Reduce llvmpipe latency only for input checks.
        mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
        mc.options.graphicsMode().set(net.minecraft.client.GraphicsStatus.FAST);
        mc.options.guiScale().set(1);
        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 480, 270);
        mc.resizeDisplay();
        GLFW.glfwFocusWindow(mc.getWindow().getWindow());
        start = System.nanoTime();
        pilot = mc.player.getUUID();
        next();
    }

    private static void next() {
        phase++;
        age = stable = 0;
        System.out.println("CSEAT_STEP phase=" + phase + " mode=" + mode + " t=" + serverTick + " shots=" + shots);
    }

    private static boolean correct(Minecraft mc) {
        if (!(mc.player.getVehicle() instanceof Seat2Entity) || !mc.isWindowActive() || mc.screen != null
                || VsPhysics.shipId(VsPhysics.seatedShip(mc.player)) != id) return false;
        if (mode == 2) return !FlightPhotoView.selected() && LaserPodClientController.isActive()
                && pod.equals(LaserPodClientController.getActivePos()) && EoClientSession.ready();
        return CraftClient.ownsView() && FlightPhotoView.selected() == (mode == 1)
                && (mode == 0 || FlightPhotoView.blend() > .98);
    }

    private static void sampleRadar() {
        if (radarReady || id <= 0 || gun == null || gun40 == null || gun57 == null || gun75 == null) return;
        var data = CannonRadarClient.forShip(id);
        if (data == null || data.shipId() != id || data.cannons().size() < 4) return;
        boolean has20 = false, has40 = false, has57 = false, has75 = false;
        for (var entry : data.cannons()) {
            if (entry.pos().equals(gun) && entry.profile() == AircraftCannonProfile.SINGLE_20
                    && entry.rounds() == 250) has20 = true;
            if (entry.pos().equals(gun40) && entry.profile() == AircraftCannonProfile.SINGLE_40
                    && entry.rounds() == 80 && entry.meters() == 400) has40 = true;
            if (entry.pos().equals(gun57) && entry.profile() == AircraftCannonProfile.SINGLE_57
                    && entry.rounds() == 60 && entry.meters() == 400) has57 = true;
            if (entry.pos().equals(gun75) && entry.profile() == AircraftCannonProfile.SINGLE_75
                    && entry.rounds() == 36 && entry.meters() == 400) has75 = true;
        }
        if (has20 && has40 && has57 && has75) {
            radarReady = true;
            System.out.println("CSEAT_RADAR PASS ship=" + id + " guns=" + data.cannons().size()
                    + " 20mm=250 40mm=80 57mm=60 75mm=36");
        }
    }

    private static void advance(Minecraft mc) throws Exception {
        long now = System.nanoTime();
        require(error == null, error);
        sampleRadar();
        if (++age % 80 == 0)
            System.out.println("CSEAT_WAIT phase=" + phase + " mode=" + mode + " vehicle=" + mc.player.getVehicle()
                    + " focused=" + mc.isWindowActive() + " screen=" + mc.screen + " pilot=" + CraftClient.ownsView()
                    + " photo=" + FlightPhotoView.selected() + " pod=" + LaserPodClientController.getActivePos()
                    + " width=" + mc.getWindow().getWidth() + " fps=" + mc.getFps() + " warm=" + warmFrames
                    + " ship=" + VsPhysics.shipId(VsPhysics.seatedShip(mc.player))
                    + " session=" + EoClientSession.ready() + " t=" + serverTick + " shots=" + shots);
        require(age < 420 && now - start < 180_000_000_000L, "seat timeout");
        switch (phase) {
            case 1 -> {
                if (!mounted || !correct(mc)) { stable = 0; return; }
                if (!mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.grabMouse();
                if (++stable >= 32 && radarReady) next();
            }
            case 2 -> {
                if (!started && (!mounted || !correct(mc))) { phase = 1; stable = 0; return; }
                if (mode == 1) input("key", "t");
                if (mode == 2) { input("keydown", "t"); press = now; }
                next();
            }
            case 3 -> {
                if (mode == 2) {
                    if (!EoKeys.down(KeyBindings.HUD_EO)) return;
                    if (!LaserPodClientController.isActive()) return;
                    require(now - press >= 1_500_000_000L, "premature long T");
                    input("keyup", "t");
                }
                next();
            }
            case 4 -> {
                if (!correct(mc)) { stable = 0; return; }
                if (++stable < 8) return;
                require(!EoKeys.down(KeyBindings.HUD_EO), "T still depressed");
                written = mode == 0;
                if (!written) {
                    String name = mode == 1 ? "13-short-T.png" : "14-long-T.png";
                    Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> written = true);
                }
                next();
            }
            case 5 -> {
                if (!written) return;
                require(correct(mc), "view lost before fire");
                before = shots;
                beforeHeavy = heavyShots;
                before57 = shots57;
                before75 = shots75;
                started = allowed = true;
                input("mousedown", "1");
                next();
            }
            case 6 -> {
                require(correct(mc), "view lost while firing");
                if (shots < before + 2 || heavyShots < beforeHeavy + 2 || shots57 <= before57 || shots75 <= before75) return;
                input("mouseup", "1");
                released = -1;
                next();
            }
            case 7 -> {
                require(correct(mc), "view lost on release");
                // Several logical ticks can occur before the next GLFW poll under software rendering.
                if (EoKeys.down(mc.options.keyAttack)) return;
                if (released < 0) released = serverTick;
                if (serverTick - released < 5) return;
                allowed = false;
                stopped = shots;
                stoppedHeavy = heavyShots;
                stopped57 = shots57;
                stopped75 = shots75;
                next();
            }
            case 8 -> {
                require(correct(mc) && shots == stopped && heavyShots == stoppedHeavy
                        && shots57 == stopped57 && shots75 == stopped75 && lastShot <= released + 5, "fire persisted after release");
                // Observe longer than the slowest interval before allowing another trigger edge.
                if (serverTick - released < 34) return;
                System.out.println("CSEAT_VIEW PASS " + VIEWS[mode] + " fired=" + (shots-before)
                        + " remaining=" + (250-shots) + " fired40=" + (heavyShots-beforeHeavy)
                        + " remaining40=" + (80-heavyShots) + " fired57=" + (shots57-before57)
                        + " remaining57=" + (60-shots57) + " fired75=" + (shots75-before75)
                        + " remaining75=" + (36-shots75) + " release=quiet");
                if (++mode == 3) finish(mc, "PASS");
                else { phase = 1; next(); }
            }
        }
    }

    private static void finish(Minecraft mc, String status) throws IOException {
        finished = true;
        if (isolated) {
            try { input("keyup", "t", "mouseup", "1"); }
            catch (Exception e) { status = "FAIL cleanup " + e; }
        }
        System.out.println("CSEAT_DONE " + status + " phase=" + phase + " shots=" + shots + " shots40=" + heavyShots
                + " shots57=" + shots57 + " shots75=" + shots75);
        var dir = mc.gameDirectory.toPath();
        Files.move(Files.writeString(dir.resolve("cannonseat.tmp"), status),
                dir.resolve("cannonseat.done"), StandardCopyOption.ATOMIC_MOVE);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.ClientTickEvent e) throws IOException {
        if (!ENABLED || finished || e.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) return;
        try {
            if (phase == 0) {
                var dir = mc.gameDirectory.toPath();
                if (Files.isRegularFile(dir.resolve("cannon20.done"))) start(mc, dir);
            } else advance(mc);
        } catch (Throwable t) {
            t.printStackTrace();
            if (!isolated) throw new IOException("CSEAT setup", t);
            finish(mc, "FAIL " + t);
        }
    }
}
