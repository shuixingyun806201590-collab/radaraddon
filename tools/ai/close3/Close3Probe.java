package com.yourname.radaraddon.close3probe;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.bread.block.RackBlock;
import com.yourname.radaraddon.bread.cannon.MountReload;
import com.yourname.radaraddon.bread.cannon.MountableWeaponRack;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

/** One pool world, one server-loaded rail, one registered projectile at a fixed pose. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class Close3Probe {
    private static final String[] VIEWS = {
            "01-mounted", "02-side", "03-contacts", "04-flight-side", "05-flight-front",
            "06-lens", "07-tail", "08-inventory", "09-icons"
    };
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(65536));
    private static CompletableFuture<Void> pending;
    private static boolean done = System.getProperty("tk017.slot") == null;
    private static int view = -1, ticks = -65, frames;
    private static boolean active, rendered, failed;
    private static Vec3 eye;
    private static float yaw, pitch;
    private static double fov;
    private static BlockPos rack;
    private static Entity flight;

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("CM3 " + message);
    }

    private static void stage(ServerPlayer sp) {
        var level = sp.serverLevel();
        check(sp.isSpectator() || sp.setGameMode(GameType.SPECTATOR), "spectator");
        rack = sp.blockPosition().above(24);
        for (int y = -3; y <= 8; y++) {
            for (int z = -8; z <= 10; z++) {
                BlockPos p = rack.offset(-5, y, z);
                if (level.hasChunkAt(p) && level.isEmptyBlock(p))
                    level.setBlock(p, Blocks.GRAY_CONCRETE.defaultBlockState(), 2);
            }
            for (int x = -3; x <= 3; x++) for (int z = -5; z <= 5; z += 10) {
                BlockPos p = rack.offset(x, y, z);
                if (level.hasChunkAt(p) && level.isEmptyBlock(p))
                    level.setBlock(p, Blocks.GRAY_CONCRETE.defaultBlockState(), 2);
            }
        }
        var empty = MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState();
        var round = new ItemStack(MianbaosModernwarfareModItems.CLOSEMISSILE_3.get());
        check(level.hasChunkAt(rack) && level.isEmptyBlock(rack) && level.setBlock(rack, empty, 2), "rack");
        check(MountReload.insertWorldBlock(level, rack, round.copy(), true).isEmpty()
                && level.getBlockState(rack) == empty, "simulated load");
        check(MountReload.insertWorldBlock(level, rack, round.copy(), false).isEmpty(), "actual load");
        var loaded = level.getBlockState(rack);
        check(loaded.is(MianbaosModernwarfareModBlocks.CLOSE_MISSILE_3RACK.get())
                && loaded.getValue(RackBlock.FACING) == Direction.NORTH, "wrong rack " + loaded);
        check(!MountReload.insertWorldBlock(level, rack, round.copy(), false).isEmpty(), "overflow");
        check(MountableWeaponRack.nextAfterFire(loaded).is(empty.getBlock()), "return to empty rack");
        sp.getInventory().setItem(20, round);
        sp.getInventory().setItem(24, new ItemStack(MianbaosModernwarfareModItems.CLOSE_MISSILE_3RACK.get()));
        sp.inventoryMenu.broadcastChanges();
        System.out.println("CM3_LOAD PASS " + loaded);
    }

    private static void start(Minecraft mc) throws IOException {
        var server = mc.getSingleplayerServer();
        String id = System.getProperty("tk017.clientId", "");
        Path dir = Path.of("/tmp/tk017_pool/clients").resolve(id);
        check(id.matches("[a-f0-9]{32}") && dir.equals(mc.gameDirectory.toPath().toRealPath())
                && dir.resolve("saves/tk017").equals(server.getWorldPath(LevelResource.ROOT).toRealPath()),
                "refusing non-pool world");
        System.out.println("CM3_START client=" + id + " world=tk017");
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
        mc.options.hideGui = view < 7;
        if (view >= 7) {
            if (view == 7) mc.setScreen(new InventoryScreen(mc.player));
            return;
        }
        Vec3 base = Vec3.atCenterOf(rack), air = base.add(0, 5, 0);
        switch (view) {
            case 0 -> frame(base.add(0, .10, -.21), 3.7, -.72, -2.75, 24);
            case 1 -> frame(base.add(0, .12, 0), 4.35, 0, 0, 26);
            case 2 -> frame(base.add(0, .03, -.03), 1.95, 0, 0, 17);
            case 3 -> frame(air, 4.35, 0, 0, 26);
            case 4 -> frame(air, 0, 0, -2.60, 13);
            case 5 -> frame(air, 0, 0, -2.15, 13.5);
            case 6 -> frame(air, 0, 0, 2.58, 19);
        }
        if (view == 3) {
            flight = MianbaosModernwarfareModEntities.CLOSEMISSILE_3TANSHE.get().create(mc.level);
            check(flight instanceof ItemSupplier item && item.getItem().is(MianbaosModernwarfareModItems.CLOSEMISSILE_3.get()),
                    "wrong flight item");
            flight.setPos(air);
            flight.xo = flight.xOld = air.x;
            flight.yo = flight.yOld = air.y;
            flight.zo = flight.zOld = air.z;
            flight.tickCount = 48;
            flight.setYRot(flight.yRotO = 180);
            flight.setXRot(flight.xRotO = 0);
            flight.setDeltaMovement(0, 0, -1);
            System.out.println("CM3_ENTITY " + flight.getType() + " " + mc.getEntityRenderDispatcher().getRenderer(flight));
        }
        var player = mc.player.getUUID();
        var server = mc.getSingleplayerServer();
        pending = CompletableFuture.runAsync(() -> {
            var sp = server.getPlayerList().getPlayer(player);
            sp.setDeltaMovement(Vec3.ZERO);
            sp.teleportTo(sp.serverLevel(), eye.x, eye.y - sp.getEyeHeight(), eye.z, yaw, pitch);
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
        if (view == VIEWS.length) {
            Path dir = mc.gameDirectory.toPath();
            for (String name : VIEWS)
                if (!Files.isRegularFile(dir.resolve("screenshots/" + name + ".png"))) failed = true;
            String status = failed ? "FAIL" : "PASS";
            System.out.println("CM3_DONE " + status);
            Path tmp = Files.writeString(dir.resolve("close3.tmp"), status);
            Files.move(tmp, dir.resolve("close3.done"), StandardCopyOption.ATOMIC_MOVE);
            done = true;
        } else if (!active) prepare(mc);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fov(ViewportEvent.ComputeFov e) {
        if (active && view < 7 && e.usedConfiguredFov()) e.setFOV(fov);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void flight(RenderLevelStageEvent e) {
        if (!active || view < 3 || view > 6 || e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        var mc = Minecraft.getInstance();
        Vec3 delta = flight.position().subtract(e.getCamera().getPosition());
        var pose = e.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(delta.x, delta.y, delta.z);
            int light = LevelRenderer.getLightColor(mc.level, flight.blockPosition());
            mc.getEntityRenderDispatcher().getRenderer(flight).render(flight, flight.getYRot(), e.getPartialTick(), pose, BUFFERS, light);
            BUFFERS.endBatch();
            rendered = true;
        } finally { pose.popPose(); }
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
        if (!active || view < 7 || !(e.getScreen() instanceof InventoryScreen)) return;
        var inv = Minecraft.getInstance().player.getInventory();
        if (!inv.getItem(20).is(MianbaosModernwarfareModItems.CLOSEMISSILE_3.get())
                || !inv.getItem(24).is(MianbaosModernwarfareModItems.CLOSE_MISSILE_3RACK.get())) return;
        if (view == 8) {
            GuiGraphics g = e.getGuiGraphics();
            int margin = (g.guiWidth() - 176) / 2;
            int scale = Math.min(10, (margin - 20) / 16);
            icon(g, inv.getItem(20), margin / 2, g.guiHeight() / 2, scale);
            icon(g, inv.getItem(24), g.guiWidth() - margin / 2, g.guiHeight() / 2, scale);
        }
        rendered = true;
    }

    private static boolean ready(Minecraft mc) {
        if (view >= 7) return rendered;
        var cam = mc.gameRenderer.getMainCamera();
        if (cam.getPosition().distanceTo(eye) > .09 || Math.abs(Mth.wrapDegrees(cam.getYRot() - yaw)) > .25
                || Math.abs(cam.getXRot() - pitch) > .25) return false;
        return view >= 3 ? rendered : mc.level.getBlockState(rack).is(MianbaosModernwarfareModBlocks.CLOSE_MISSILE_3RACK.get());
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
            System.err.println("CM3_FAIL " + VIEWS[view] + " did not settle");
        }
        String name = (frames == 0 ? "FAIL-" : "") + VIEWS[view++] + ".png";
        active = false;
        CompletableFuture<Void> saved = new CompletableFuture<>();
        pending = saved;
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> {
            System.out.println("CM3_WRITE " + name + " " + message.getString());
            saved.complete(null);
        });
    }
}
