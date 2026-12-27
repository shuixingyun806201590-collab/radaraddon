package com.yourname.radaraddon.client.director;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.yourname.radaraddon.director.DirectorAnchor;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.CameraOwnership;
import com.yourname.radaraddon.client.CameraPositions;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.function.Supplier;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class DirectorClient {
    private static DirectorExport export;
    private DirectorClient() {}

    public static boolean ownsCamera() { return export != null && export.ownsCamera(); }
    public static boolean hideDebris(net.minecraft.world.entity.Entity entity) {
        return ownsCamera() && !CameraOwnership.feedCapturing() && export.hideLive(entity);
    }

    @SubscribeEvent public static void register(RegisterClientCommandsEvent e) {
        e.getDispatcher().register(literal("director")
            .then(literal("anchor")
                .then(literal("set").executes(c -> command(() -> DirectorAnchorClient.set(DirectorAnchor.DEFAULT_RADIUS)))
                    .then(argument("radiusChunks",IntegerArgumentType.integer())
                        .executes(c -> command(() -> DirectorAnchorClient.set(IntegerArgumentType.getInteger(c,"radiusChunks"))))))
                .then(literal("clear").executes(c -> command(() ->
                    export==null ? DirectorAnchorClient.clear() : abort()))))
            .then(literal("rec")
                .then(literal("start").executes(c -> start(""))
                    .then(argument("name", StringArgumentType.greedyString())
                        .executes(c -> start(StringArgumentType.getString(c, "name")))))
                .then(literal("stop").executes(c -> command(() -> export==null ? DirectorRecorder.stop() : abort())))
                .then(literal("status").executes(c -> command(() ->
                    (export == null ? DirectorRecorder.status() : export.status())+DirectorAnchorClient.status()))))
            .then(literal("mark").executes(c -> command(() -> DirectorRecorder.mark("")))
                .then(argument("tag", StringArgumentType.greedyString()).executes(c ->
                    command(() -> DirectorRecorder.mark(StringArgumentType.getString(c, "tag"))))))
            .then(literal("export").then(argument("plan", StringArgumentType.greedyString())
                .executes(c -> command(() -> begin(StringArgumentType.getString(c, "plan"))))))
            .then(literal("abort").executes(c -> command(DirectorClient::abort))));
    }

    private static int start(String name) {
        return command(() -> {
            if (export != null) return "请先结束导出";
            String message = DirectorRecorder.start(name);
            DirectorAudio.listen(DirectorRecorder.recording());
            return message;
        });
    }

    private static int command(Supplier<String> action) {
        try {
            tell(action.get());
            return 1;
        } catch (RuntimeException failure) {
            RadarAddonMod.LOGGER.error("[Director] command failed", failure);
            tell("操作失败，" + failure.getMessage());
            return 0;
        }
    }

    static void tell(String message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("[导演] " + message), false);
    }

    private static String begin(String file) {
        if (export != null || DirectorRecorder.busy()) return "正在录制、写入或导出，请稍候再试";
        try { export = new DirectorExport(DirectorFiles.plan(file), Minecraft.getInstance()); }
        catch(RuntimeException ex) { DirectorAnchorClient.release(); throw ex; }
        DirectorAnchorClient.begin();
        return "正在加载 " + file + "，按 Esc 或 /director abort 取消。导出时游戏仍会运行";
    }

    private static String abort() {
        if (export == null) {
            if (DirectorRecorder.recording()) return DirectorRecorder.stop();
            DirectorAnchorClient.release();
            return "无导出任务，已释放临时保活";
        }
        if (!export.cancel()) return "已完成导出";
        return "已取消导出，未完成的目录不会作为成片使用";
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        DirectorAnchorClient.tick(DirectorRecorder.recording() || export!=null);
        DirectorRecorder.tick();
        DirectorAudio.listen(DirectorRecorder.recording());
        if (export != null && export.poll()) export = null;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        DirectorAnchorClient.release();
        DirectorAudio.listen(false);
        DirectorRecorder.logout();
        if (export != null) export.cancel();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void key(InputEvent.Key e) {
        if (export != null && e.getKey() == GLFW.GLFW_KEY_ESCAPE && e.getAction() == GLFW.GLFW_PRESS)
            tell(abort());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void startFrame(TickEvent.RenderTickEvent e) {
        if (export != null && e.phase == TickEvent.Phase.START) export.startFrame();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void angles(ViewportEvent.ComputeCameraAngles e) {
        if (!ownsCamera() || CameraOwnership.feedCapturing()
                || e.getCamera() != Minecraft.getInstance().gameRenderer.getMainCamera()) return;
        DirectorPose pose = export.pose();
        if (pose == null) return;
        e.setYaw(pose.yaw());
        e.setPitch(pose.pitch());
        e.setRoll(pose.roll());
        CameraPositions.setDirector(e.getCamera(), pose.pos());
        export.cameraApplied();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fov(ViewportEvent.ComputeFov e) {
        if (ownsCamera() && !CameraOwnership.feedCapturing() && export.pose() != null
                && e.getCamera() == Minecraft.getInstance().gameRenderer.getMainCamera())
            e.setFOV(export.pose().fov());
    }

    @SubscribeEvent public static void world(RenderLevelStageEvent e) {
        if (ownsCamera() && !CameraOwnership.feedCapturing()) DirectorTrace.stage(e);
        if (ownsCamera() && e.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES
                && !CameraOwnership.feedCapturing()) export.draw(e);
    }

    @SubscribeEvent public static void living(RenderLivingEvent.Pre<?, ?> e) {
        if (ownsCamera() && !CameraOwnership.feedCapturing() &&
                (e.getEntity()==Minecraft.getInstance().player || export.hideLive(e.getEntity()))) e.setCanceled(true);
    }

    @SubscribeEvent public static void hud(RenderGuiEvent.Pre e) {
        if (ownsCamera()) e.setCanceled(true);
    }

    @SubscribeEvent public static void names(RenderNameTagEvent e) {
        if (ownsCamera()) e.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
    }

    @SubscribeEvent public static void hand(RenderHandEvent e) {
        if (ownsCamera()) e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void click(InputEvent.InteractionKeyMappingTriggered e) {
        if (ownsCamera()) { e.setCanceled(true); e.setSwingHand(false); }
    }

    @SubscribeEvent public static void movement(MovementInputUpdateEvent e) {
        if (!ownsCamera()) return;
        e.getInput().leftImpulse = e.getInput().forwardImpulse = 0;
        e.getInput().jumping = e.getInput().shiftKeyDown = false;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void endFrame(TickEvent.RenderTickEvent e) {
        if (export != null && e.phase == TickEvent.Phase.END) export.endFrame();
    }
}
