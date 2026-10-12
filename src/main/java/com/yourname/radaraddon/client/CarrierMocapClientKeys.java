package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.carrier.CarrierMocapStudio;
import com.yourname.radaraddon.client.screen.CarrierMocapStudioScreen;
import com.yourname.radaraddon.network.CarrierMocapActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class CarrierMocapClientKeys {

    private static boolean wasSpace, wasO, wasG, wasLeft, wasRight, wasLb, wasRb;
    private static boolean hotkeysArmed;
    /** /carrier studio 后 C 才打开动画帧编辑；关掉工作室后交还给 /myship */
    private static boolean studioKeysArmed;

    private CarrierMocapClientKeys() {}

    public static void setHotkeysArmed(boolean armed) {
        hotkeysArmed = armed;
    }

    public static void setStudioKeysArmed(boolean armed) {
        studioKeysArmed = armed;
    }

    public static boolean mocapHotkeysArmed() {
        return hotkeysArmed;
    }

    public static boolean studioKeysArmed() {
        return studioKeysArmed;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        hotkeysArmed = false;
        studioKeysArmed = false;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        CarrierMocapStudio studio = CarrierMocapStudio.get();
        boolean studioUi = mc.screen instanceof CarrierMocapStudioScreen;
        boolean studioBusy = studio.isActive();

        if (!studioBusy) {
            while (KeyBindings.MOCAP_TAG.consumeClick()) {
                if (hotkeysArmed) {
                    RadarAddonNetwork.sendToServer(new CarrierMocapActionPacket(CarrierMocapActionPacket.CYCLE_TAG, ""));
                }
            }
            boolean hudOwnsF = HeadTrackRenderer.activeRadarPos != null && !hotkeysArmed;
            while (KeyBindings.MOCAP_MARK.consumeClick()) {
                if (hudOwnsF) continue;
                if (hotkeysArmed) {
                    RadarAddonNetwork.sendToServer(new CarrierMocapActionPacket(CarrierMocapActionPacket.MARK, ""));
                }
            }
        } else {
            // 工作室占用时吞掉标记热键，避免误标录制
            while (KeyBindings.MOCAP_TAG.consumeClick()) {}
            while (KeyBindings.MOCAP_MARK.consumeClick()) {}
        }

        boolean studioClick = false;
        while (KeyBindings.MOCAP_STUDIO.consumeClick()) {
            if (studioKeysArmed) studioClick = true;
        }
        while (KeyBindings.MYSHIP.consumeClick()) {
            if (studioKeysArmed) {
                studioClick = true;
            } else if (mc.screen instanceof com.yourname.radaraddon.client.screen.ShipYardScreen) {
                mc.setScreen(null);
            } else if (mc.screen == null && mc.player != null) {
                RadarAddonNetwork.sendToServer(new com.yourname.radaraddon.network.ShipYardActionPacket(
                        com.yourname.radaraddon.network.ShipYardActionPacket.Action.REFRESH,
                        null, "", "", com.yourname.radaraddon.network.ShipYardActionPacket.OPEN_GUI));
            }
        }
        if (studioClick) {
            toggleStudio(mc, studio, studioUi);
        }

        if (!studio.isActive()) {
            resetEdges();
            return;
        }

        // 面板已 tick；自由相机 / 无屏时在这里 tick
        if (!studioUi) {
            studio.clientTick();
        }

        if (studio.isFreeCam() && !studioUi && mc.screen == null) {
            tickFreeCamKeys(studio);
        } else {
            resetEdges();
        }
    }

    private static void tickFreeCamKeys(CarrierMocapStudio studio) {
        long win = Minecraft.getInstance().getWindow().getWindow();
        boolean space = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_SPACE) == GLFW.GLFW_PRESS;
        boolean o = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_O) == GLFW.GLFW_PRESS;
        boolean g = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_G) == GLFW.GLFW_PRESS;
        boolean left = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT) == GLFW.GLFW_PRESS;
        boolean right = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT) == GLFW.GLFW_PRESS;
        boolean lb = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_BRACKET) == GLFW.GLFW_PRESS;
        boolean rb = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_BRACKET) == GLFW.GLFW_PRESS;

        if (space && !wasSpace) studio.togglePlay();
        if (o && !wasO) studio.toggleOnionSkin();
        if (g && !wasG) studio.teleportPlayerToCurrent(true);
        if (left && !wasLeft) studio.setPlayhead(studio.playhead() - 1);
        if (right && !wasRight) studio.setPlayhead(studio.playhead() + 1);
        if (lb && !wasLb) studio.jumpKey(-1);
        if (rb && !wasRb) studio.jumpKey(1);

        wasSpace = space;
        wasO = o;
        wasG = g;
        wasLeft = left;
        wasRight = right;
        wasLb = lb;
        wasRb = rb;
    }

    private static void toggleStudio(Minecraft mc, CarrierMocapStudio studio, boolean studioUi) {
        if (studioUi) {
            studio.close();
            studioKeysArmed = false;
            mc.setScreen(null);
        } else if (studio.isActive() && studio.isFreeCam()) {
            studio.setFreeCam(false);
            mc.setScreen(new CarrierMocapStudioScreen());
        } else {
            if (!studio.isActive()) {
                studio.open(CarrierMocapStudio.ClipKind.ATTACK);
            }
            studio.setFreeCam(false);
            mc.setScreen(new CarrierMocapStudioScreen());
        }
    }

    private static void resetEdges() {
        wasSpace = wasO = wasG = wasLeft = wasRight = wasLb = wasRb = false;
    }

    @SubscribeEvent
    public static void onHud(RenderGuiEvent.Post event) {
        CarrierMocapStudio studio = CarrierMocapStudio.get();
        if (!studio.isActive() || !studio.isFreeCam()) return;
        if (Minecraft.getInstance().screen instanceof CarrierMocapStudioScreen) return;

        GuiGraphics g = event.getGuiGraphics();
        var font = Minecraft.getInstance().font;
        String line = String.format("Studio 自由相机 · 帧 %d/%d%s · C回面板 · O洋葱(%s) · G飞到帧 · ←→步进 · [ ]关键帧 · 空格播放",
                studio.playhead(), studio.length(),
                studio.isPlaying() ? " ▶" : "",
                studio.isOnionSkin() ? "开" : "关");
        g.fill(4, 4, 4 + font.width(line) + 8, 18, 0xAA101418);
        g.drawString(font, line, 8, 7, 0xFF7DFFB0, false);
    }
}
