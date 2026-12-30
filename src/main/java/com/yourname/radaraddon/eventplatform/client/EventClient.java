package com.yourname.radaraddon.eventplatform.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.audio.RadarAudioClient;
import com.yourname.radaraddon.eventplatform.EventNetwork;
import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** One client-side match. Large panel payloads only change on explicit requests. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class EventClient {
    private static CompoundTag state = new CompoundTag();
    static int service, redeploy;
    static final EventOverlay overlay = new EventOverlay();
    static final DeploymentPreview preview = new DeploymentPreview();

    private static boolean closingList;

    private EventClient() {}
    static void closeList() { closingList=true; }

    static CompoundTag state() { return state; }
    static ListTag rows(String key) { return state.getList(key, Tag.TAG_COMPOUND); }
    static String team() { return state.getString("team"); }
    static boolean active() { return state.getBoolean("active"); }
    static boolean op() { return state.getBoolean("op"); }
    static boolean playerMode() { return !op() || state.getBoolean("playmode"); }

    static CompoundTag data(Object... args) {
        CompoundTag packet = new CompoundTag();
        for (int i = 0; i < args.length; i += 2) {
            String key = (String)args[i];
            Object v = args[i+1];
            if (v instanceof String s) packet.putString(key,s);
            else if (v instanceof Integer n) packet.putInt(key,n);
            else if (v instanceof Long n) packet.putLong(key,n);
            else if (v instanceof Boolean b) packet.putBoolean(key,b);
            else if (v instanceof Double d) packet.putDouble(key,d);
            else throw new IllegalArgumentException(key);
        }
        return packet;
    }

    static void send(String op, Object... args) {
        EventNetwork.send(op, data(args));
    }

    public static void receive(String type, CompoundTag packet) {
        Minecraft mc = Minecraft.getInstance();
        switch (type) {
            case "reset" -> clear(mc);
            case "state", "panel" -> {
                boolean panel = type.equals("panel");
                String previous = team();
                boolean priorOp = op(), wasActive = active(), wasBase = state.getBoolean("base");
                boolean accepted = state.getBoolean("submissions");
                if (panel || priorOp != packet.getBoolean("op") || wasActive != packet.getBoolean("active")
                        || !previous.equals(packet.getString("team"))) state = packet;
                else for (String key : packet.getAllKeys()) state.put(key,packet.get(key));
                boolean changed = !previous.equals(team()) || wasActive != active() || priorOp != op();
                if (changed) {
                    preview.close();
                    service = redeploy = 0;
                }
                if (mc.screen instanceof EventScreen screen) {
                    if (screen.director() && !op() || !screen.director() && !previous.equals(team()) && !team().isEmpty()) {
                        mc.setScreen(null);
                    } else if (panel || changed || wasBase!=state.getBoolean("base") || accepted!=state.getBoolean("submissions")) {
                        screen.refresh(changed);
                        if (changed && !panel) send("panel","open","");
                    }
                }
                if (panel && !packet.getString("open").isEmpty() && mc.player != null
                        && (mc.screen == null || mc.screen instanceof EventScreen)) {
                    String page = packet.getString("open");
                    preview.close();
                    if (!page.equals("ops") || op()) mc.setScreen(new EventScreen(page));
                }
            }
            case "message" -> overlay.note(packet.getString("text"));
            case "service" -> service = packet.getInt("ticks");
            case "redeploy" -> redeploy = packet.getInt("ticks");
            case "banner" -> {
                overlay.banner(packet);
                var sound = SimpleSoundInstance.forUI(ModSounds.SONAR_PING.get(),1.30f,.53f);
                if (!RadarAudioClient.play(sound,0,false)) mc.getSoundManager().play(sound);
            }
            case "kill" -> overlay.kill(packet);
            case "fleet_preview" -> {
                if (mc.screen instanceof EventScreen screen) screen.thumbnail(packet);
                else preview.geometry(packet);
            }
            case "fleet_check" -> preview.answer(packet);
        }
    }

    private static void clear(Minecraft mc) {
        if (mc.screen instanceof EventScreen) mc.setScreen(null);
        preview.close();
        overlay.reset();
        state = new CompoundTag();
        service = redeploy = 0;
    }

    public static boolean openHotkey() {
        if (!active()) return false;
        preview.close();
        send("panel","open",op() && !playerMode() ? "ops" : "player");
        return true;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { clear(Minecraft.getInstance()); }

    @SubscribeEvent public static void unload(net.minecraftforge.event.level.LevelEvent.Unload e) {
        var mc=Minecraft.getInstance();
        if (e.getLevel()==mc.level && preview.active()) preview.close();
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        closingList=false;
        if (mc.isPaused()) return;
        overlay.tick();
        if (preview.active()) preview.tick(mc);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void key(InputEvent.Key e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || !active() || e.getAction() != GLFW.GLFW_PRESS) return;
        if (preview.active() && preview.key(e.getKey())) return;
        // A modified list key retains the normal online list. No takeover between rounds.
        if (!closingList && mc.options.keyPlayerList.matches(e.getKey(),e.getScanCode()) && playerMode()
                && !Screen.hasShiftDown() && !Screen.hasAltDown() && !Screen.hasControlDown()) {
            preview.close();
            mc.options.keyPlayerList.setDown(false);
            mc.setScreen(new EventScreen(team().isEmpty() ? "teams" : "roster"));
            send("panel","open","");
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void opening(ScreenEvent.Opening event) {
        if (!preview.active() || event.getNewScreen() == null) return;
        if (event.getNewScreen() instanceof PauseScreen) event.setCanceled(true);
        preview.close();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void mouse(InputEvent.MouseButton.Pre e) {
        if (!preview.active() || Minecraft.getInstance().screen != null) return;
        if (e.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT && e.getButton() != GLFW.GLFW_MOUSE_BUTTON_RIGHT) return;
        e.setCanceled(true);
        if (e.getAction() == GLFW.GLFW_PRESS) {
            if (e.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) preview.close();
            else preview.confirm();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void scroll(InputEvent.MouseScrollingEvent e) {
        if (!preview.active() || Minecraft.getInstance().screen != null) return;
        e.setCanceled(true);
        preview.scroll(e.getScrollDelta());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void interact(InputEvent.InteractionKeyMappingTriggered e) {
        if (preview.active()) {
            e.setSwingHand(false);
            e.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hud(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.level == null || mc.screen instanceof EventScreen) return;
        overlay.draw(e.getGuiGraphics(),mc);
    }

    @SubscribeEvent public static void world(RenderLevelStageEvent e) {
        if (preview.active() && e.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS)
            preview.draw(e);
    }
}
