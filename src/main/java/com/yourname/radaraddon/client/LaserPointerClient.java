package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.item.LaserPointerItem;
import com.yourname.radaraddon.item.LaserPointerOps;
import com.yourname.radaraddon.network.MiluStrikeFirePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RadioNetActionPacket;
import com.yourname.radaraddon.radionet.RadioMarkSnap;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * 手持激光指示器：倍率 FOV、距离 HUD、G 写入 RadioNet。禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class LaserPointerClient {

    private static int zoomIndex = 0;
    private static boolean gWasDown;
    private static long lastMiluFireTick;

    private LaserPointerClient() {}

    private static boolean holdingOn() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || LaserPodClientController.isActive()) return false;
        ItemStack stack = LaserPointerOps.held(mc.player);
        return stack != null && LaserPointerOps.isOn(stack);
    }

    public static boolean isLasingHeld() {
        return holdingOn();
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (!holdingOn()) return;
        double fov = switch (zoomIndex) {
            case 1 -> 15.0;
            case 2 -> 30.0;
            default -> 5.0;
        };
        event.setFOV(fov);
    }

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (!holdingOn()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) return;
        if (event.getScrollDelta() > 0) zoomIndex = (zoomIndex + 2) % 3;
        else zoomIndex = (zoomIndex + 1) % 3;
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onHud(RenderGuiEvent.Post event) {
        if (!holdingOn()) {
            gWasDown = false;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        ItemStack stack = LaserPointerOps.held(mc.player);
        if (stack == null) return;
        int iff = LaserPointerOps.iff(stack);
        int pri = LaserPointerOps.priority(stack);
        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getLookAngle();
        Vec3 end = eye.add(look.scale(LaserPointerOps.MAX_LASE_RANGE));
        long skip = 0L;
        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, mc.player.blockPosition());
        if (ship != null) skip = VS2ReflectionHelper.getShipId(ship);
        Vec3 aim = WorldShipRayClip.hitOrEnd(mc.level, eye, end, skip);
        int dist = aim == null ? 0 : (int) Math.round(eye.distanceTo(aim));
        GuiGraphics g = event.getGuiGraphics();
        int cx = g.guiWidth() / 2;
        int cy = g.guiHeight() / 2;
        String mag = switch (zoomIndex) {
            case 1 -> "x4";
            case 2 -> "x2";
            default -> "x12";
        };
        String iffS = iff == 0 ? "----" : String.format("%04d", iff);
        g.drawCenteredString(mc.font, "§cLASE  §fIFF " + iffS + "  PRI " + pri + "  " + dist + "m  " + mag,
                cx, cy + 16, 0xFFFFFF);
        String miluHint;
        if (MiluHoldClient.holding()) {
            miluHint = "§e左键开始打击  §7MARK G";
        } else if (MiluHoldClient.hot()) {
            int s = MiluHoldClient.inboundSecondsLeft();
            miluHint = s > 0 ? ("§c来袭 " + s + " 秒  §7MARK G") : "§c来袭中  §7MARK G";
        } else {
            miluHint = "§eMARK G  §7同 IFF 战术电台";
        }
        g.drawCenteredString(mc.font, miluHint, cx, cy + 26, 0xFFE8A830);
        int gap = 5;
        int arm = 9;
        int col = 0xE0FF4040;
        g.fill(cx - arm, cy, cx - gap, cy + 1, col);
        g.fill(cx + gap, cy, cx + arm, cy + 1, col);
        g.fill(cx, cy - arm, cx + 1, cy - gap, col);
        g.fill(cx, cy + gap, cx + 1, cy + arm, col);
        boolean gDown = GLFW.glfwGetKey(mc.getWindow().getWindow(), GLFW.GLFW_KEY_G) == GLFW.GLFW_PRESS;
        if (gDown && !gWasDown && mc.screen == null) {
            tryMark(mc, stack, aim);
        }
        gWasDown = gDown;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttack(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack()) return;
        if (!MiluHoldClient.holding() || !holdingOn()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        long now = mc.level.getGameTime();
        if (now - lastMiluFireTick < 8L) return;
        lastMiluFireTick = now;
        Vec3 aim = currentAim(mc);
        if (aim == null || !Double.isFinite(aim.x)) {
            mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("§c激光没有落点"), true);
            return;
        }
        RadarAddonNetwork.sendToServer(MiluStrikeFirePacket.fire(RadioNetClient.radio, aim.x, aim.y, aim.z));
    }

    private static Vec3 currentAim(Minecraft mc) {
        if (mc.player == null || mc.level == null) return null;
        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getLookAngle();
        Vec3 end = eye.add(look.scale(LaserPointerOps.MAX_LASE_RANGE));
        long skip = 0L;
        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, mc.player.blockPosition());
        if (ship != null) skip = VS2ReflectionHelper.getShipId(ship);
        return WorldShipRayClip.hitOrEnd(mc.level, eye, end, skip);
    }

    private static void tryMark(Minecraft mc, ItemStack stack, Vec3 aim) {
        if (mc.player == null) return;
        if (aim == null || !Double.isFinite(aim.x)) {
            mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("§c激光没有落点"), true);
            return;
        }
        int liff = LaserPointerOps.iff(stack);
        if (liff <= 0) {
            mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("§e先 SET 激光 IFF"), true);
            return;
        }
        int riff = RadioNetClient.iff();
        if (riff > 0 && liff != riff) {
            mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("§c激光 IFF 与电台不一致"), true);
            return;
        }
        BlockPos radio = BlockPos.ZERO;
        int meta = RadioMarkSnap.packMeta(RadioMarkSnap.AFF_UNKNOWN, RadioMarkSnap.FN_LASER, RadioMarkSnap.SRC_LASER);
        RadarAddonNetwork.sendToServer(RadioNetActionPacket.markAt(radio, aim.x, aim.y, aim.z, meta));
    }

    public static boolean isPointerItem(ItemStack stack) {
        return stack != null && stack.getItem() instanceof LaserPointerItem;
    }
}
