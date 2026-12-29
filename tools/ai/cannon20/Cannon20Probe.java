package com.yourname.radaraddon.cannon20probe;

import com.yourname.radaraddon.cannon.AircraftCannonBlockEntity;
import com.yourname.radaraddon.cannon.AircraftCannonShell;
import static com.yourname.radaraddon.cannon.AircraftCannonRegistry.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.CompletableFuture;

/** Integrated server, live redstone and a short belt. Never install in a player profile. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class Cannon20Probe {
    private static final String[] VIEWS = {"01-receiver", "02-30mm", "03-rotary", "04-embedded", "05-supply", "06-icons"};
    private static final String[] AMMO = {"MIXED", "HEI", "API", "APDS"};
    private static CompletableFuture<Void> pending;
    private static boolean done = System.getProperty("tk017.slot") == null;
    private static int view = -1, ticks = -65, frames;
    private static boolean active, rendered, failed;
    private static Vec3 eye;
    private static float yaw, pitch;
    private static double fov;
    private static BlockPos gun;
    private static final int TEST_BELT = 4;
    private static ServerPlayer tester;
    private static int test, fired, impacts;
    private static long startTick, lastShot;
    private static volatile boolean readyToShoot, completed;

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("C20 " + message);
    }

    private static AircraftCannonBlockEntity feed() {
        return (AircraftCannonBlockEntity) tester.serverLevel().getBlockEntity(gun);
    }

    private static void stage(ServerPlayer sp) {
        var level = sp.serverLevel();
        check(sp.isSpectator() || sp.setGameMode(GameType.SPECTATOR), "spectator");
        tester = sp;
        gun = sp.blockPosition().above(24);
        for (int x = -5; x <= 5; x++) for (int z = -6; z <= 5; z++) {
            BlockPos p = gun.offset(x, -2, z);
            check(level.hasChunkAt(p) && level.isEmptyBlock(p), "floor " + p);
            level.setBlock(p, Blocks.GRAY_CONCRETE.defaultBlockState(), 2);
        }
        for (int y = -1; y <= 4; y++) for (int z = -6; z <= 5; z++)
            level.setBlock(gun.offset(-5, y, z), Blocks.GRAY_CONCRETE.defaultBlockState(), 2);
        check(level.isEmptyBlock(gun) && SHELL.isPresent(), "registry / gun position");
        check(level.setBlock(gun.north(6), Blocks.BEDROCK.defaultBlockState(), 3), "stop plate");
        begin();
    }

    private static Block weapon(int n) {
        return switch (n) {
            case 0 -> GUN.get();
            case 1 -> GUN30.get();
            case 2 -> GUN_ROTARY.get();
            default -> throw new IllegalArgumentException("weapon " + n);
        };
    }

    private static Item supply(int n) {
        return switch (n) {
            case 1 -> HEI.get();
            case 2 -> API.get();
            case 3 -> APDS.get();
            default -> throw new IllegalArgumentException("supply " + n);
        };
    }

    private static void install(int n) {
        var level = tester.serverLevel();
        if (!level.isEmptyBlock(gun)) level.removeBlock(gun, false);
        check(level.setBlock(gun, weapon(n).defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH), 3),
                "cannot place " + weapon(n));
        check(feed() != null && feed().rounds() == 250, "default fill " + weapon(n));
    }

    private static int model() { return test / 4; }
    private static int loadout() { return test % 4; }
    private static double size() { return model() == 1 ? 1.2 : 1; }
    private static int interval() { return model() == 2 ? 1 : 2; }
    private static Vec3 muzzle() { return Vec3.atCenterOf(gun).add(0, 0, -18.0 / 16 * size()); }

    private static void geometry() {
        var level = tester.serverLevel();
        double length = 18.0 / 16 * size();
        double diameter = (model() == 2 ? 4.5 : 3.0) / 16 * size();
        for (Direction d : Direction.values()) {
            var state = level.getBlockState(gun).setValue(BlockStateProperties.FACING, d);
            var shape = state.getCollisionShape(level, gun);
            var axis = d.getAxis();
            check(!shape.isEmpty() && Math.abs(shape.max(axis) - (0.5 + length)) < 1e-5
                    && Math.abs(shape.min(axis) - (0.5 - length)) < 1e-5, "barrel " + d + " " + shape);
            if (model() != 2) check(shape.toAabbs().size() >= 3, "missing barrel sections " + d + " " + shape);
            for (Direction.Axis other : Direction.Axis.values()) if (other != axis) {
                double thickness = shape.max(other) - shape.min(other);
                check(Math.abs(thickness - diameter) < 1e-5, "diameter " + d + " " + thickness);
            }
        }
        check(feed().localMuzzle().distanceTo(muzzle()) < 1e-6, "unshifted muzzle");
        var collision = level.getBlockState(gun).getCollisionShape(level, gun);
        for (int step : new int[]{-1, 1}) {
            feed().getPersistentData().putByte("rvsz", (byte)(16 * step));
            check(feed().localMuzzle().distanceTo(muzzle().add(0, 0, step)) < 1e-6, "shifted muzzle");
            var moved = level.getBlockState(gun).getCollisionShape(level, gun);
            check(Math.abs(moved.min(Direction.Axis.Z) - step - collision.min(Direction.Axis.Z)) < 1e-6
                    && Math.abs(moved.max(Direction.Axis.Z) - step - collision.max(Direction.Axis.Z)) < 1e-6,
                    "shifted barrel");
        }
        feed().getPersistentData().remove("rvsz");
        System.out.println("C20_GEOMETRY PASS " + weapon(model()) + " faces=6 feed=250 shift=+/-16px");
    }

    private static void begin() {
        var level = tester.serverLevel();
        fired = impacts = 0;
        if (loadout() == 0) {
            install(model());
            geometry();
        }
        var tag = feed().saveWithoutMetadata();
        tag.putInt("ammo", loadout() == 0 ? TEST_BELT : 0);
        feed().load(tag);
        if (loadout() != 0) {
            check(feed().rounds() == 0 && tester.setGameMode(GameType.SURVIVAL), "empty before refill");
            tester.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(supply(loadout())));
            var hit = new BlockHitResult(Vec3.atCenterOf(gun), Direction.EAST, gun, false);
            var result = level.getBlockState(gun).use(level, tester, InteractionHand.MAIN_HAND, hit);
            check(result.consumesAction() && feed().rounds() == 250 && tester.getMainHandItem().isEmpty(),
                    "resupply " + weapon(model()) + " " + supply(loadout()));
            check(tester.setGameMode(GameType.SPECTATOR), "spectator restore");
        } else check(feed().rounds() == TEST_BELT, "load short belt");
        var sequence = feed().saveWithoutMetadata().getByteArray("belt");
        check(sequence.length == feed().rounds(), "saved belt length");
        for (int i = 0; i < sequence.length; i++)
            check(sequence[i] == (loadout() == 0 ? 1 + (i & 1) : loadout()), "saved round #" + i);
        startTick = level.getGameTime();
        readyToShoot = true;
        check(level.setBlock(gun.below(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3), "redstone");
    }

    @SubscribeEvent
    public static void shot(EntityJoinLevelEvent e) {
        if (!readyToShoot || e.getLevel() != tester.serverLevel() || !(e.getEntity() instanceof AircraftCannonShell shell)) return;
        long now = tester.serverLevel().getGameTime();
        check(shell.position().distanceTo(muzzle()) < .001, "spawn " + shell.position() + " vs " + muzzle());
        check(Math.abs(shell.getDeltaMovement().length() - 8.5) < .001, "speed");
        check(fired < (loadout() == 0 ? TEST_BELT : 1) && (fired == 0 || now - lastShot == interval()),
                "cadence or dry fire");
        String expected = AMMO[loadout() == 0 ? 1 + (fired & 1) : loadout()];
        check(shell.getType() == SHELL.get() && expected.equals(shell.ammoType().name()),
                "expected " + expected + ", got " + shell.ammoType());
        check(new Vec3(shell.xo, shell.yo, shell.zo).distanceTo(muzzle()) < .001, "tracer origin");
        lastShot = now;
        fired++;
        System.out.println("C20_SHOT test=" + test + " #" + fired + " t=" + now + " " + expected
                + " muzzle=" + shell.position());
    }

    @SubscribeEvent
    public static void impact(EntityLeaveLevelEvent e) {
        if (!readyToShoot || e.getLevel() != tester.serverLevel() || !(e.getEntity() instanceof AircraftCannonShell)) return;
        var at = e.getEntity().position();
        double distance = at.distanceTo(muzzle());
        check(Math.abs(at.z - (gun.getZ() - 5)) < .005 && distance <= 5, "wall " + at);
        impacts++;
        System.out.println("C20_STOP test=" + test + " #" + impacts + " hit=" + at + " travel=" + distance);
    }

    @SubscribeEvent
    public static void monitor(TickEvent.ServerTickEvent e) {
        if (!readyToShoot || e.phase != TickEvent.Phase.END) return;
        var level = tester.serverLevel();
        long elapsed = level.getGameTime() - startTick;
        check(elapsed < 100, "timeout test=" + test + " shots=" + fired + " impacts=" + impacts);
        boolean mixed = loadout() == 0;
        check(feed().rounds() == (mixed ? TEST_BELT : 250) - fired, "rounds " + feed().rounds());
        if (fired != (mixed ? TEST_BELT : 1)) return;
        if (!mixed && level.hasNeighborSignal(gun)) level.removeBlock(gun.below(), false);
        if (impacts != fired || level.getGameTime() - lastShot < (mixed ? 8 : 2)) return;
        if (mixed) {
            check(level.hasNeighborSignal(gun) && feed().rounds() == 0, "empty under power");
            level.removeBlock(gun.below(), false);
        }
        readyToShoot = false;
        System.out.println("C20_FIRE PASS " + weapon(model()) + " " + AMMO[loadout()] + " rounds=" + fired
                + " hit=" + impacts + " left=" + feed().rounds()
                + (mixed ? " interval=" + interval() + " dryTicks=8" : " reload=250 consumed=true"));
        if (++test < 12) { begin(); return; }
        level.removeBlock(gun.north(6), false);
        install(0);
        completed = true;
    }

    private static void start(Minecraft mc) throws IOException {
        var server = mc.getSingleplayerServer();
        String id = System.getProperty("tk017.clientId", "");
        Path dir = Path.of("/tmp/tk017_pool/clients").resolve(id);
        check(id.matches("[a-f0-9]{32}") && dir.equals(mc.gameDirectory.toPath().toRealPath())
                && dir.resolve("saves/tk017").equals(server.getWorldPath(LevelResource.ROOT).toRealPath()),
                "refusing non-pool world");
        System.out.println("C20_START client=" + id + " world=tk017");
        mc.options.guiScale().set(2);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        var player = mc.player.getUUID();
        pending = CompletableFuture.runAsync(() -> stage(server.getPlayerList().getPlayer(player)), server);
        view = 0;
    }

    private static void frame(Vec3 focus, double dx, double dy, double dz, double degrees) {
        eye = focus.add(dx, dy, dz);
        yaw = (float)Math.toDegrees(Math.atan2(dx, -dz));
        pitch = (float)Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        fov = degrees;
    }

    private static void prepare(Minecraft mc) {
        frames = ticks = 0;
        active = true;
        mc.options.hideGui = view < 4;
        if (view == 5) {
            mc.setScreen(new InventoryScreen(mc.player));
            return;
        }
        Vec3 base = Vec3.atCenterOf(gun);
        switch (view) {
            case 0 -> frame(base.add(0, .02, .56), 5.25, .95, -.45, 25);
            case 1 -> frame(base.add(0, .02, .67), 5.9, 1.13, -1.85, 25);
            case 2 -> frame(base.add(0, .02, .56), 4.2, 1.0, -3.3, 25);
            case 3 -> frame(base.add(0, .03, -.1), 2.55, 1.03, -3.2, 28);
            case 4 -> frame(base.add(0, 0, -.12), 2, .12, -2.38, 53);
        }
        var server = mc.getSingleplayerServer();
        pending = CompletableFuture.runAsync(() -> {
            var level = tester.serverLevel();
            if (view == 1 || view == 2) install(view);
            if (view == 3) {
                install(0);
                for (int x = -3; x <= 3; x++) for (int z = 1; z <= 3; z++)
                    level.setBlock(gun.offset(x, 0, z), (x == 0 ? Blocks.IRON_BLOCK : Blocks.LIGHT_GRAY_CONCRETE)
                            .defaultBlockState(), 3);
                check(level.getBlockState(gun.south()).is(Blocks.IRON_BLOCK) && feed().rounds() == 250, "embedded");
            } else if (view == 4) {
                check(tester.setGameMode(GameType.SURVIVAL), "held supply");
                tester.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(HEI.get()));
                for (int i = 0; i < 3; i++) {
                    tester.getInventory().setItem(18 + i, new ItemStack(weapon(i)));
                    tester.getInventory().setItem(24 + i, new ItemStack(supply(i + 1)));
                }
                tester.inventoryMenu.broadcastChanges();
            }
            tester.setDeltaMovement(Vec3.ZERO);
            tester.teleportTo(level, eye.x, eye.y - tester.getEyeHeight(), eye.z, yaw, pitch);
        }, server);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.ClientTickEvent e) throws IOException {
        Minecraft mc = Minecraft.getInstance();
        if (done || e.phase != TickEvent.Phase.END || mc.level == null || mc.player == null
                || mc.getSingleplayerServer() == null || mc.getOverlay() != null || mc.isPaused()
                || (mc.screen != null && !(mc.screen instanceof InventoryScreen))) return;
        if (pending != null) {
            if (!pending.isDone()) return;
            pending.join();
            pending = null;
        }
        if (++ticks < 0) return;
        if (view == -1) { start(mc); return; }
        if (!completed) return;
        if (view == VIEWS.length) {
            Path dir = mc.gameDirectory.toPath();
            for (String name : VIEWS)
                if (!Files.isRegularFile(dir.resolve("screenshots/" + name + ".png"))) failed = true;
            String status = failed ? "FAIL" : "PASS";
            System.out.println("C20_DONE " + status);
            Path tmp = Files.writeString(dir.resolve("cannon20.tmp"), status);
            Files.move(tmp, dir.resolve("cannon20.done"), StandardCopyOption.ATOMIC_MOVE);
            done = true;
        } else if (!active) prepare(mc);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fov(ViewportEvent.ComputeFov e) {
        if (active && view < 5 && e.usedConfiguredFov()) e.setFOV(fov);
    }

    private static void icon(GuiGraphics g, ItemStack stack, int cx, int cy, int scale) {
        int r = scale * 8;
        g.fill(cx - r - 6, cy - r - 6, cx + r + 6, cy + r + 6, 0xff575e65);
        g.pose().pushPose();
        try {
            g.pose().translate(cx - r, cy - r, 100);
            g.pose().scale(scale, scale, 1);
            g.renderItem(stack, 0, 0);
        } finally { g.pose().popPose(); }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void inventory(ScreenEvent.Render.Post e) {
        if (!active || view != 5 || !(e.getScreen() instanceof InventoryScreen)) return;
        var inv = Minecraft.getInstance().player.getInventory();
        GuiGraphics g = e.getGuiGraphics();
        int margin = (g.guiWidth() - 176) / 2;
        int scale = Math.min((g.guiHeight() / 3 - 16) / 16, (margin - 20) / 16);
        for (int i = 0; i < 3; i++) {
            if (!inv.getItem(18 + i).is(weapon(i).asItem()) || !inv.getItem(24 + i).is(supply(i + 1))) return;
            int y = g.guiHeight() * (2 * i + 1) / 6;
            icon(g, inv.getItem(18 + i), margin / 2, y, scale);
            icon(g, inv.getItem(24 + i), g.guiWidth() - margin / 2, y, scale);
        }
        rendered = true;
    }

    private static boolean ready(Minecraft mc) {
        if (view == 5) return rendered;
        var cam = mc.gameRenderer.getMainCamera();
        if (cam.getPosition().distanceTo(eye) > .09 || Math.abs(Mth.wrapDegrees(cam.getYRot() - yaw)) > .25
                || Math.abs(cam.getXRot() - pitch) > .25) return false;
        return mc.level.getBlockState(gun).is(weapon(view < 3 ? view : 0))
                && mc.level.getBlockEntity(gun) instanceof AircraftCannonBlockEntity
                && (view < 3 || mc.level.getBlockState(gun.south()).is(Blocks.IRON_BLOCK))
                && (view != 4 || mc.player.getMainHandItem().is(HEI.get()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(TickEvent.RenderTickEvent e) {
        if (!active || pending != null) return;
        if (e.phase == TickEvent.Phase.START) { rendered = false; return; }
        Minecraft mc = Minecraft.getInstance();
        if (ticks < 8 || mc.getOverlay() != null) return;
        if (ready(mc)) {
            if (++frames < (view == 0 ? 14 : 5)) return;
        } else {
            frames = 0;
            if (ticks < 120) return;
            failed = true;
            System.err.println("C20_FAIL " + VIEWS[view] + " did not settle");
        }
        String name = (frames == 0 ? "FAIL-" : "") + VIEWS[view++] + ".png";
        active = false;
        CompletableFuture<Void> saved = new CompletableFuture<>();
        pending = saved;
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> {
            System.out.println("C20_WRITE " + name + " " + message.getString());
            saved.complete(null);
        });
    }
}
