package com.yourname.radaraddon.lmurprobe;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.bread.block.Lmur305RackBlock;
import net.minecraft.world.entity.Entity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.hmd.LmurCockpit;
import com.yourname.radaraddon.eo.LmurWorld;
import com.yourname.radaraddon.munition.MunitionLoad;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.util.Mth;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/** One TK-017 client / one private integrated level. Each transition waits for game frames. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class LmurProbe {
    private static final String[] VIEWS = {
            "01-single-side", "02-single-front", "03-single-rear", "04-quad-side", "05-quad-front", "06-quad-rear",
            "07-release", "08-flight", "09-hmd-lobl", "10-hmd-loal", "11-pod-orange", "12-pod-cyan", "13-quad-three"
    };
    private static final AtomicInteger WRITES = new AtomicInteger();
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(65536));
    private static boolean done = System.getProperty("tk017.slot") == null;
    private static boolean active, rendered, failed;
    private static int view = -1, delay = 70, elapsed, frames, shots;
    private static LmurWorld world;
    private static List<AirbornePylonSnap> rows;
    private static CompletableFuture<Void> pending;
    private static Vec3 eye;
    private static float yaw, pitch;
    private static double fov;
    // The fixture renamer maps vanilla members against Forge, not the addon subclass.
    private static Entity flight;

    private static boolean inGame(Minecraft mc) {
        return mc.player != null && mc.level != null && mc.getSingleplayerServer() != null
                && mc.screen == null && mc.getOverlay() == null && !mc.isPaused();
    }

    private static boolean pod() { return view == 10 || view == 11; }
    private static boolean hmd() { return view == 8 || view == 9; }

    private static void setup(Minecraft mc) throws IOException {
        String id = System.getProperty("tk017.clientId", "");
        Path dir = Path.of("/tmp/tk017_pool/clients").resolve(id);
        var server = mc.getSingleplayerServer();
        if (!id.matches("[a-f0-9]{32}") || !dir.equals(mc.gameDirectory.toPath().toRealPath())
                || !dir.resolve("saves/tk017").equals(server.getWorldPath(LevelResource.ROOT).toRealPath())) {
            throw new IllegalStateException("Refusing non-TK-017 save");
        }
        System.out.println("LMUR305_START " + id + " world=tk017");
        mc.options.guiScale().set(2);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        var playerId = mc.player.getUUID();
        pending = CompletableFuture.runAsync(() -> world = new LmurWorld(server.getPlayerList().getPlayer(playerId)), server);
    }

    private static void camera(Vec3 focus, double dx, double dy, double dz, double degrees) {
        eye = focus.add(dx, dy, dz);
        yaw = (float)Math.toDegrees(Math.atan2(dx, -dz));
        pitch = (float)Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        fov = degrees;
    }

    private static void frameShot(Minecraft mc) {
        boolean released = view == 6;
        flight = MianbaosModernwarfareModEntities.LMUR_305.get().create(mc.level);
        var base = Vec3.atCenterOf(world.origin);
        Vec3 center = released ? base.add(0, -.38, -1.32) : base.add(0, 8, 0);
        flight.setPos(center);
        flight.xo = flight.xOld = center.x;
        flight.yo = flight.yOld = center.y;
        flight.zo = flight.zOld = center.z;
        flight.tickCount = released ? 1 : 48;
        flight.setYRot(flight.yRotO = 180);
        flight.setXRot(flight.xRotO = released ? 0 : 9);
        flight.setDeltaMovement(Vec3.directionFromRotation(-flight.getXRot(), -flight.getYRot()));
        if (released) camera(base.add(0, -.10, -.90), 4.5, -.32, -1.15, 24);
        else camera(center, 3.9, .66, -2.3, 18);
    }

    private static void prepare(Minecraft mc) {
        mc.options.hideGui = !hmd() && !pod();
        mc.setCameraEntity(mc.player);
        flight = null;
        frames = elapsed = 0;
        if (view < 6 || view == 12) {
            boolean single = view < 3;
            Vec3 focus = Vec3.atCenterOf(single ? world.single : world.quad).add(0, single ? .08 : -.22, -.015625);
            switch (view == 12 ? 1 : view % 3) {
                case 0 -> camera(focus, 4.35, 0, 0, single ? 18 : 23);
                case 1 -> camera(focus, 2.98, -.86, -3.45, single ? 18 : 25);
                case 2 -> camera(focus, 2.45, 1.02, 3.90, single ? 18 : 25);
            }
        } else if (view < 8) {
            frameShot(mc);
        } else {
            if (pod()) {
                // The head-camera location is directly in the orange target's ray. Stand aft of the
                // gimbal while operating it so the player's own bounding box cannot become the track.
                camera(Vec3.atCenterOf(world.pod), 4, 1, 4, 50);
            } else {
                camera(Vec3.atCenterOf(world.orange).add(7.2, -3.3, 0), 0, 7.25, 21, 50);
            }
        }
        final int stage = view;
        final Vec3 pos = eye;
        final float y = yaw, x = pitch;
        var playerId = mc.player.getUUID();
        var server = mc.getSingleplayerServer();
        pending = CompletableFuture.runAsync(() -> {
            var sp = server.getPlayerList().getPlayer(playerId);
            sp.setDeltaMovement(Vec3.ZERO);
            sp.teleportTo(sp.serverLevel(), pos.x, pos.y - sp.getEyeHeight(), pos.z, y, x);
            if (stage == 8 || stage == 9) rows = world.readPylons(sp.serverLevel());
            if (stage == 10 || stage == 11) world.select(sp, stage == 11);
            if (stage == 12) world.release(sp);
        }, server);
    }

    private static void fail(String why, Throwable error) {
        failed = true;
        System.err.println("LMUR305_FAIL view=" + view + " " + why);
        if (error != null) error.printStackTrace();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void client(TickEvent.ClientTickEvent event) throws IOException {
        Minecraft mc = Minecraft.getInstance();
        if (done || event.phase != TickEvent.Phase.END || !inGame(mc) || delay-- > 0) return;
        if (pending != null) {
            if (!pending.isDone()) return;
            try { pending.join(); }
            catch (RuntimeException ex) { fail("server", ex); }
            pending = null;
            if (view < 0) view = world == null ? VIEWS.length : 0;
            else {
                try {
                    if (hmd()) LmurCockpit.feed(world, rows, view == 8);
                    if (pod()) LmurCockpit.enter(world, view == 11);
                } catch (RuntimeException ex) { fail("view initialization", ex); }
                active = true;
                System.out.println("LMUR305_VIEW " + VIEWS[view]);
            }
        }
        if (view < 0) { setup(mc); return; }
        if (view == VIEWS.length) {
            if (WRITES.get() != 0) return;
            Path dir = mc.gameDirectory.toPath();
            for (String name : VIEWS) {
                if (!Files.isRegularFile(dir.resolve("screenshots/" + name + ".png"))) fail("missing " + name, null);
            }
            String result = (failed ? "FAIL" : "PASS") + " shots=" + shots;
            System.out.println("LMUR305_DONE " + result);
            Path tmp = Files.writeString(dir.resolve("lmur305.tmp"), result);
            Files.move(tmp, dir.resolve("lmur305.done"), StandardCopyOption.ATOMIC_MOVE);
            done = true;
            return;
        }
        if (!active) {
            if (view == 8 && mc.level.getGameTime() < world.loadedAt + MunitionLoad.RACK_ARM_TICKS + 5) return;
            prepare(mc);
            return;
        }
        elapsed++;
        if (pod()) LmurCockpit.tick();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void hand(RenderHandEvent e) { if (!done && active) e.setCanceled(true); }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void overlay(RenderGuiOverlayEvent.Pre e) { if (!done && active) e.setCanceled(true); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fov(ViewportEvent.ComputeFov e) {
        if (!done && active && !pod() && e.usedConfiguredFov()) e.setFOV(fov);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void renderWorld(RenderLevelStageEvent e) {
        if (!active || done || flight == null || e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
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

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void gui(RenderGuiEvent.Post event) {
        if (done || !active || (!hmd() && !pod())) return;
        if (hmd()) {
            LmurCockpit.hmd(Minecraft.getInstance(), event.getGuiGraphics(), view - 8);
            rendered = LmurCockpit.storesReady(view - 8);
        } else rendered = LaserPodClientController.isActive();
    }

    private static boolean ready(Minecraft mc) {
        if (elapsed < 8) return false;
        if (pod()) return rendered && LmurCockpit.observed(world, view == 11);
        var cam = mc.gameRenderer.getMainCamera();
        if (cam.getPosition().distanceTo(eye) > .12 || Math.abs(Mth.wrapDegrees(cam.getYRot() - yaw)) > .35
                || Math.abs(cam.getXRot() - pitch) > .35) return false;
        if (flight != null || hmd()) return rendered;
        if (view < 3) return mc.level.getBlockState(world.single).is(MianbaosModernwarfareModBlocks.LMUR_305_RACK.get());
        var state = mc.level.getBlockState(world.quad);
        return state.is(MianbaosModernwarfareModBlocks.LMUR_305_QUAD_RACK.get())
                && Lmur305RackBlock.rounds(state) == (view == 12 ? 3 : 4);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(TickEvent.RenderTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (done || !active || !inGame(mc)) return;
        if (event.phase == TickEvent.Phase.START) { rendered = false; return; }
        if (elapsed >= 8) frames++;
        if (ready(mc)) {
            if (frames < (view == 0 ? 10 : 5)) return;
            if (pod()) System.out.println("LMUR305_POD PASS " + LmurCockpit.status());
            if (hmd()) System.out.println("LMUR305_HMD PASS selected=" + (view - 8) + " amounts=1,4 status="
                    + (view == 8 ? "LOBL EO" : "LOAL DL"));
        } else {
            // The pod observation expires in 500 ms. On llvmpipe, accept a fresh frame
            // once the view is settled without requiring five consecutive fresh packets.
            if (!pod()) frames = 0;
            if (elapsed < (pod() ? 200 : 100)) return;
            fail("view did not settle, saving diagnostic image. " + (pod() ? LmurCockpit.status()
                    : "camera=" + mc.gameRenderer.getMainCamera().getPosition() + " expected=" + eye), null);
        }
        String filename = VIEWS[view] + ".png";
        WRITES.incrementAndGet();
        shots++;
        Screenshot.grab(mc.gameDirectory, filename, mc.getMainRenderTarget(), message -> {
            System.out.println("LMUR305_IMAGE " + filename + " " + message.getString());
            WRITES.decrementAndGet();
        });
        if (pod()) LmurCockpit.leave();
        delay = pod() ? 12 : 0;
        active = false;
        view++;
    }
}
