package com.yourname.radaraddon.medprobe;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.cannon.MountReload;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.guidance.aam.AamKind;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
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
import java.util.concurrent.atomic.AtomicInteger;

/** Test copy only. One integrated world, no command dispatch, no second launch. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class MediumProbe {
    private static final String[] VIEWS = {
            "01-racks-side", "02-racks-oblique", "03-racks-front", "04-racks-detail",
            "05-flight-side", "06-flight-front-a", "07-flight-front-d", "08-flight-rear",
            "09-inventory", "10-inventory-detail"
    };
    private static final int[] SLOTS = {21, 23};
    private static final AtomicInteger WRITES = new AtomicInteger();
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(65536));
    private static final Entity[] ROUNDS = new Entity[2];
    private static boolean done = System.getProperty("tk017.slot") == null;
    private static boolean active, rendered, failed;
    private static int view = -1, delay = 70, elapsed, frames;
    private static CompletableFuture<Void> pending;
    private static BlockPos origin;
    private static Vec3 eye;
    private static float yaw, pitch;
    private static double fov;

    private static ItemStack stack(int index) {
        return new ItemStack(index == 0 ? MianbaosModernwarfareModItems.MEDIUM_RADAR_A.get()
                : MianbaosModernwarfareModItems.MEDIUM_RADAR_D.get());
    }

    private static void fail(String reason) {
        failed = true;
        System.err.println("MEDPROBE_FAIL view=" + view + " " + reason);
    }

    private static void setup(Minecraft mc) throws IOException {
        String id = System.getProperty("tk017.clientId", "");
        Path dir = Path.of("/tmp/tk017_pool/clients").resolve(id);
        var server = mc.getSingleplayerServer();
        if (!id.matches("[a-f0-9]{32}") || !dir.equals(mc.gameDirectory.toPath().toRealPath())
                || !dir.resolve("saves/tk017").equals(server.getWorldPath(LevelResource.ROOT).toRealPath())) {
            throw new IllegalStateException("Refusing non-TK-017 save");
        }
        System.out.println("MEDPROBE_START client=" + id + " world=tk017");
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        var uuid = mc.player.getUUID();
        pending = CompletableFuture.runAsync(() -> arrange(server.getPlayerList().getPlayer(uuid)), server);
    }

    private static void backdrop(ServerLevel level, BlockPos pos) {
        if (level.hasChunkAt(pos) && level.isEmptyBlock(pos))
            level.setBlock(pos, Blocks.GRAY_CONCRETE.defaultBlockState(), 2);
    }

    private static void arrange(ServerPlayer player) {
        var level = player.serverLevel();
        if (!player.isSpectator()) player.setGameMode(GameType.SPECTATOR);
        origin = player.blockPosition().above(24);
        // Two pairs. Stacked for an unobstructed side comparison, adjacent for the front view.
        for (int y = -3; y <= 9; y++) {
            for (int z = -6; z <= 9; z++) backdrop(level, origin.offset(-4, y, z));
            for (int x = -3; x <= 4; x++) {
                if (y >= 3) {
                    backdrop(level, origin.offset(x, y, -8));
                    backdrop(level, origin.offset(x, y, 8));
                } else backdrop(level, origin.offset(x, y, 12));
            }
        }
        for (int i = 0; i < 2; i++) {
            for (var pos : new BlockPos[]{origin.above(1 - i), origin.offset(1 - i, 0, 8)}) {
                if (!level.hasChunkAt(pos) || !level.isEmptyBlock(pos))
                    throw new IllegalStateException("Unavailable test position " + pos);
                level.setBlock(pos, MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState(), 2);
                var left = MountReload.insertWorldBlock(level, pos, stack(i), false);
                var state = level.getBlockState(pos);
                int kind = LaserPodRackScan.kindOf(state);
                System.out.println("MEDPROBE_LOAD " + pos + " kind=" + kind + " state=" + state);
                if (!left.isEmpty() || kind != (i == 0 ? 83 : 87)) fail("unexpected load " + state);
            }
            player.getInventory().setItem(SLOTS[i], stack(i));
        }
        player.inventoryMenu.broadcastChanges();
    }

    private static void camera(Vec3 center, double x, double y, double z, double angle) {
        eye = center.add(x, y, z);
        yaw = (float)Math.toDegrees(Math.atan2(x, -z));
        pitch = (float)Math.toDegrees(Math.atan2(y, Math.hypot(x, z)));
        fov = angle;
    }

    private static void place(Minecraft mc, int i, Vec3 point) {
        // Use the registered entity and renderer with a fixed pose, outside the physics tick.
        Entity e = i == 0 ? MianbaosModernwarfareModEntities.MEDIUM_RADAR_A.get().create(mc.level)
                : MianbaosModernwarfareModEntities.MEDIUM_RADAR_D.get().create(mc.level);
        if (e == null) { fail("missing entity " + i); return; }
        e.setPos(point);
        e.xo = e.xOld = point.x;
        e.yo = e.yOld = point.y;
        e.zo = e.zOld = point.z;
        e.tickCount = 48;
        e.setYRot(e.yRotO = 180);
        e.setXRot(e.xRotO = 0);
        e.setDeltaMovement(0, 0, -1);
        ROUNDS[i] = e;
        if (view == 4) {
            var kind = AamKind.fromEntity(e);
            System.out.println("MEDPROBE_ENTITY index=" + i + " type=" + e.getType() + " kind=" + kind);
            if (kind != (i == 0 ? AamKind.ARH_FOX3_MED : AamKind.ARH_FOX3_MED_2)
                    || !(e instanceof ItemSupplier supplier) || !supplier.getItem().is(stack(i).getItem()))
                fail("wrong entity mapping " + i);
        }
    }

    private static void prepare(Minecraft mc) {
        ROUNDS[0] = ROUNDS[1] = null;
        frames = elapsed = 0;
        mc.options.hideGui = true;
        mc.setCameraEntity(mc.player);
        Vec3 base = Vec3.atCenterOf(origin), flight = base.add(0, 5, 0);
        switch (view) {
            case 0 -> camera(base.add(0, .61, 0), 6.1, 0, 0, 22.5);
            case 1 -> camera(base.add(0, .57, -.25), 4.8, -1.40, -3.1, 23);
            case 2 -> camera(base.add(.5, .08, 8), 0, 0, -5.5, 12);
            case 3 -> camera(base.add(0, .52, -.21), 3.5, -.56, -.7, 29);
            case 4 -> {
                place(mc, 0, flight.add(0, .41, 0));
                place(mc, 1, flight.add(0, -.41, 0));
                camera(flight, 6.5, 0, 0, 20);
            }
            case 5, 6 -> {
                place(mc, view - 5, flight);
                camera(flight, 0, 0, -6.3, 5.2);
            }
            case 7 -> {
                place(mc, 0, flight.add(-.34, 0, 0));
                place(mc, 1, flight.add(.34, 0, 0));
                camera(flight, 0, 0, 6.3, 9.4);
            }
            case 8, 9 -> {
                if (!(mc.screen instanceof InventoryScreen)) {
                    mc.options.guiScale().set(3);
                    mc.resizeDisplay();
                    mc.setScreen(new InventoryScreen(mc.player));
                }
                active = true;
                return;
            }
        }
        var server = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        pending = CompletableFuture.runAsync(() -> {
            var p = server.getPlayerList().getPlayer(uuid);
            p.setDeltaMovement(Vec3.ZERO);
            p.teleportTo(p.serverLevel(), eye.x, eye.y - p.getEyeHeight(), eye.z, yaw, pitch);
        }, server);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.ClientTickEvent event) throws IOException {
        if (done || event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null || mc.getOverlay() != null
                || (view < 8 && mc.screen != null) || delay-- > 0) return;
        if (pending != null) {
            if (!pending.isDone()) return;
            try { pending.join(); }
            catch (RuntimeException e) { fail("server: " + e); view = VIEWS.length; }
            pending = null;
            if (view < 0) view = 0;
            else active = true;
        }
        if (view < 0) { setup(mc); return; }
        if (view == VIEWS.length) {
            if (WRITES.get() != 0) return;
            Path dir = mc.gameDirectory.toPath();
            for (String name : VIEWS) {
                if (!Files.isRegularFile(dir.resolve("screenshots/" + name + ".png"))) fail("missing " + name);
            }
            String result = failed ? "FAIL" : "PASS";
            System.out.println("MEDPROBE_DONE " + result);
            Path tmp = Files.writeString(dir.resolve("aammed.tmp"), result);
            Files.move(tmp, dir.resolve("aammed.done"), StandardCopyOption.ATOMIC_MOVE);
            done = true;
            return;
        }
        if (!active) prepare(mc);
        else elapsed++;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fov(ViewportEvent.ComputeFov event) {
        if (active && !done && event.usedConfiguredFov()) event.setFOV(fov);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void entities(RenderLevelStageEvent event) {
        if (done || !active || view < 4 || view > 7 || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        var mc = Minecraft.getInstance();
        var pose = event.getPoseStack();
        for (Entity round : ROUNDS) {
            if (round == null) continue;
            Vec3 delta = round.position().subtract(event.getCamera().getPosition());
            pose.pushPose();
            try {
                pose.translate(delta.x, delta.y, delta.z);
                int light = LevelRenderer.getLightColor(mc.level, round.blockPosition());
                mc.getEntityRenderDispatcher().getRenderer(round).render(round, round.getYRot(), event.getPartialTick(), pose, BUFFERS, light);
            } finally { pose.popPose(); }
        }
        BUFFERS.endBatch();
        rendered = true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void icons(ScreenEvent.Render.Post event) {
        if (done || !active || view < 8 || !(event.getScreen() instanceof InventoryScreen)) return;
        rendered = true;
        if (view != 9) return; // Keep the original screenshot without any callouts.
        var mc = Minecraft.getInstance();
        var gui = event.getGuiGraphics();
        int w = gui.guiWidth(), y = gui.guiHeight() / 2;
        for (int i = 0; i < 2; i++) {
            int x = (w / 2 - 88) / 2;
            if (i == 1) x = w - x;
            gui.fill(x - 52, y - 55, x + 52, y + 55, 0xff262d34);
            gui.drawCenteredString(mc.font, i == 0 ? "medium_radar_a" : "medium_radar_d", x, y + 32, 0xffffffff);
            gui.pose().pushPose();
            gui.pose().translate(x - 48, y - 54, 0);
            gui.pose().scale(6, 6, 1);
            gui.renderItem(mc.player.getInventory().getItem(SLOTS[i]), 0, 0);
            gui.pose().popPose();
        }
    }

    private static boolean ready(Minecraft mc) {
        if (view >= 8) return rendered && mc.player.getInventory().getItem(SLOTS[0]).is(stack(0).getItem())
                && mc.player.getInventory().getItem(SLOTS[1]).is(stack(1).getItem());
        var cam = mc.gameRenderer.getMainCamera();
        if (cam.getPosition().distanceTo(eye) > .12 || Math.abs(Mth.wrapDegrees(cam.getYRot() - yaw)) > .35
                || Math.abs(cam.getXRot() - pitch) > .35) return false;
        if (view >= 4) return rendered;
        BlockPos first = view == 2 ? origin.offset(1, 0, 8) : origin.above();
        BlockPos second = view == 2 ? origin.south(8) : origin;
        return LaserPodRackScan.kindOf(mc.level.getBlockState(first)) == 83
                && LaserPodRackScan.kindOf(mc.level.getBlockState(second)) == 87;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void frame(TickEvent.RenderTickEvent event) {
        if (done || !active || view >= VIEWS.length) return;
        var mc = Minecraft.getInstance();
        if (event.phase == TickEvent.Phase.START) { rendered = false; return; }
        if (mc.level == null || mc.player == null || mc.getOverlay() != null || elapsed < 8) return;
        if (ready(mc)) {
            if (++frames < (view == 0 ? 14 : 6)) return;
        } else {
            frames = 0;
            if (elapsed < 100) return;
            fail("saving unsettled diagnostic frame " + VIEWS[view]);
        }
        String filename = VIEWS[view] + ".png";
        WRITES.incrementAndGet();
        System.out.println("MEDPROBE_SHOT " + filename);
        Screenshot.grab(mc.gameDirectory, filename, mc.getMainRenderTarget(), message -> WRITES.decrementAndGet());
        active = false;
        if (++view == VIEWS.length) mc.setScreen(null);
    }
}
