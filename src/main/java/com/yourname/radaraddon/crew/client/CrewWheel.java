package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.client.GuiShaderSafeMesh;
import com.yourname.radaraddon.client.RadioRoseModel;
import com.yourname.radaraddon.client.RadioWheelChrome;
import com.yourname.radaraddon.crew.CrewCommandRules;
import com.yourname.radaraddon.crew.CrewMember;
import com.yourname.radaraddon.crew.CrewNetwork;
import com.yourname.radaraddon.crew.CrewOrderPacket;
import com.yourname.radaraddon.crew.CrewRosterItem;
import com.yourname.radaraddon.crew.CrewWheelModel;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.UUID;

/**
 * CREW-UI1 (user 11-17: "like the support radio's walkie-talkie"; "hold right click on an NPC to call up the wheel"): the crew
 * command wheel. Hold right click with the crosshair on one of your own crew members (not sneaking) → after
 * {@link RadioRoseModel#TAP_TICKS} the wheel opens - look frozen, the mouse moves a cursor (through the {@code EoMouseInput}
 * chain), letting go runs the item under the cursor, the centre cancels, left click enters a layer / confirms a dismissal. While
 * the right button is held for this, every use-key trigger is cancelled (the held item is never used by accident). Holding the
 * crew roster in the air opens the "whole crew" layer. "Point" items close the wheel and wait for a right click on the ground
 * (go there and hold) or a vehicle (board it); left click cancels. Items and rules: {@link CrewWheelModel}; drawing: the radio
 * wheel's {@link RadioWheelChrome}. Client only; top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class CrewWheel {
    private CrewWheel() {}

    private static boolean tracking, open, armed, armedAll, fromRoster;
    private static int held, layer, hover = -1, targetId = -1;
    private static UUID targetUuid, armedTarget;
    private static int[] items = new int[0];
    private static double stickX, stickY;
    private static float holdYaw, holdPitch;
    private static long enterAt, lastClickMs;

    public static boolean isOpen() {
        return open;
    }

    public static boolean isArmed() {
        return armed;
    }

    /** The wheel's current items and the one under the cursor (test drivers / the HUD). */
    public static int hovered() {
        return hover >= 0 && hover < items.length ? items[hover] : 0;
    }

    private static boolean mine(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        return e instanceof CrewMember m && m.isAlive() && mc.player != null && mc.player.getUUID().equals(m.syncedOwner());
    }

    // ------------------------------------------------------------------ input

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onInteract(InputEvent.InteractionKeyMappingTriggered e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (e.isAttack()) {
            if (open || armed) {
                e.setCanceled(true);
                e.setSwingHand(false);
            }
            return;
        }
        if (!e.isUseItem()) return;
        // CREW-DES-1 (CREW 11-24): in the commander's seat the right button is the commander's override - never the wheel
        if (CrewDesignateClient.commander(mc)) return;
        if (armed) {
            e.setCanceled(true);
            e.setSwingHand(false);
            sendPoint(mc);
            return;
        }
        if (tracking || open) {                                         // still held: never use the held item meanwhile
            e.setCanceled(true);
            e.setSwingHand(false);
            return;
        }
        if (mc.player.isShiftKeyDown()) return;                         // sneak + right click keeps its old meaning (dismiss)
        if (mc.hitResult instanceof EntityHitResult eh && mine(eh.getEntity())) {
            e.setCanceled(true);
            e.setSwingHand(false);
            tracking = true;
            fromRoster = false;
            held = 0;
            targetId = eh.getEntity().getId();
            targetUuid = eh.getEntity().getUUID();
        }
    }

    /** The roster held in the air: the same wheel, "whole crew" layer (a short click recruits on the server). */
    @SubscribeEvent
    public static void onUseStart(LivingEntityUseItemEvent.Start e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || e.getEntity() != mc.player || !(e.getItem().getItem() instanceof CrewRosterItem)) return;
        if (tracking || open) return;
        tracking = true;
        fromRoster = true;
        held = 0;
        targetId = -1;
        targetUuid = null;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMouse(InputEvent.MouseButton.Pre e) {
        if (e.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT || !(open || armed)) return;
        e.setCanceled(true);
        if (e.getAction() != GLFW.GLFW_PRESS) return;
        Minecraft mc = Minecraft.getInstance();
        if (armed) {
            armed = false;
            if (mc.player != null) mc.player.displayClientMessage(Component.literal("已取消指定位置"), true);
            return;
        }
        long now = Util.getMillis();
        if (now - lastClickMs < 80L) return;
        lastClickMs = now;
        pickHover(mc);
        int k = hovered();
        if (k == 0) return;
        int to = CrewWheelModel.enters(k);
        if (to >= 0) {
            layer = to;
            rebuild(mc);
            enterAt = Util.getMillis();
        } else if (k == CrewWheelModel.K_DISMISS) {
            send(CrewCommandRules.OP_DISMISS, targetUuid, null);
            close();
        } else {
            run(mc, k);
        }
        if (mc.getSoundManager() != null) mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.15f));
    }

    /** The mouse moves the cursor while the wheel is open (EoMouseInput chain, first). */
    public static boolean captureMouse(double dYawDeg, double dPitchDeg) {
        if (!open) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) return true;
        double cap = Math.min(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()) * RadioRoseModel.CURSOR_CAP;
        double[] c = RadioRoseModel.cursor(stickX, stickY, dYawDeg, dPitchDeg, cap);
        stickX = c[0];
        stickY = c[1];
        return true;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            tracking = open = armed = false;
            return;
        }
        if (open) {
            driveFreeze(mc);
            Entity t = targetId < 0 ? null : mc.level.getEntity(targetId);
            if (targetId >= 0 && (t == null || !t.isAlive())) close();
        }
        if (!tracking) return;
        if (mc.options.keyUse.isDown()) {
            held++;
            if (!open && held >= RadioRoseModel.TAP_TICKS) openWheel(mc);
            return;
        }
        // let go
        tracking = false;
        if (open) {
            pickHover(mc);
            int k = hovered();
            if (k != 0 && CrewWheelModel.releaseExecutes(k)) run(mc, k);
            else close();
        } else if (!fromRoster) {
            mc.player.displayClientMessage(Component.literal("长按右键打开车组指挥"), true);
        }
    }

    private static void openWheel(Minecraft mc) {
        open = true;
        Entity t = targetId < 0 ? null : mc.level.getEntity(targetId);
        layer = t == null ? CrewWheelModel.LAYER_ALL : CrewWheelModel.LAYER_ONE;
        stickX = stickY = 0;
        holdYaw = mc.player.getYRot();
        holdPitch = mc.player.getXRot();
        rebuild(mc);
        enterAt = Util.getMillis();
    }

    private static void rebuild(Minecraft mc) {
        Entity t = targetId < 0 ? null : mc.level.getEntity(targetId);
        items = CrewWheelModel.items(layer, t != null, t != null && t.isPassenger());
        hover = -1;
    }

    private static void close() {
        open = false;
        hover = -1;
    }

    private static void run(Minecraft mc, int k) {
        boolean all = CrewWheelModel.forAll(k);
        if (CrewWheelModel.arms(k)) {
            armed = true;
            armedAll = all;
            armedTarget = targetUuid;
            close();
            mc.player.displayClientMessage(Component.literal(all ? "全体：对准地面或车辆，右键确定 · 左键取消" : "对准地面或车辆，右键确定 · 左键取消"), true);
            return;
        }
        byte op = CrewWheelModel.op(k);
        if (op != 0) send(op, all ? null : targetUuid, null);
        close();
    }

    private static void sendPoint(Minecraft mc) {
        armed = false;
        HitResult h = mc.hitResult;
        BlockPos pos = null;
        if (h instanceof BlockHitResult b && h.getType() == HitResult.Type.BLOCK) pos = b.getBlockPos();
        else {
            HitResult far = mc.player.pick(CrewCommandRules.POINT_MAX, 1f, false);
            if (far instanceof BlockHitResult b && far.getType() == HitResult.Type.BLOCK) pos = b.getBlockPos();
        }
        if (pos == null) {
            mc.player.displayClientMessage(Component.literal("没对准地面或车辆，已取消"), true);
            return;
        }
        send(CrewCommandRules.OP_POINT, armedAll ? null : armedTarget, pos);
    }

    private static void send(byte op, UUID target, BlockPos pos) {
        CrewNetwork.sendToServer(new CrewOrderPacket(op, target, pos));
    }

    // ------------------------------------------------------------------ look freeze (as the radio wheel)

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCamera(ViewportEvent.ComputeCameraAngles e) {
        if (!open) return;
        pinLook(Minecraft.getInstance());
        e.setYaw(holdYaw);
        e.setPitch(holdPitch);
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent e) {
        if (open && e.phase == TickEvent.Phase.START) pinLook(Minecraft.getInstance());
    }

    private static void pinLook(Minecraft mc) {
        if (mc.player == null) return;
        mc.player.setYRot(holdYaw);
        mc.player.setXRot(holdPitch);
        mc.player.yRotO = holdYaw;
        mc.player.xRotO = holdPitch;
        mc.player.yHeadRot = holdYaw;
        mc.player.yHeadRotO = holdYaw;
    }

    /** Fallback when the mouse was not captured (another mod owns the mouse handler): the view turn moves the cursor. */
    private static void driveFreeze(Minecraft mc) {
        float dyaw = mc.player.getYRot() - holdYaw, dpitch = mc.player.getXRot() - holdPitch;
        pinLook(mc);
        if (dyaw == 0f && dpitch == 0f) return;
        captureMouse(dyaw, dpitch);
    }

    private static void pickHover(Minecraft mc) {
        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        hover = RadioRoseModel.sector(stickX, stickY, items.length, inner(w, h));
    }

    // ------------------------------------------------------------------ drawing

    private static int outer(int w, int h) {
        return (int) (Math.min(w, h) * 0.36);
    }

    private static int inner(int w, int h) {
        return (int) (Math.min(w, h) * 0.16);
    }

    @SubscribeEvent
    public static void onHud(RenderGuiOverlayEvent.Post e) {
        if (e.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        GuiGraphics g = e.getGuiGraphics();
        Font font = mc.font;
        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        int cx = w / 2, cy = h / 2;
        if (armed) {
            g.drawCenteredString(font, armedAll ? "全体：对准地面（前往并待命）或车辆（上车），右键确定 · 左键取消"
                    : "对准地面（前往并待命）或车辆（上车），右键确定 · 左键取消", cx, h - 64, 0xFFE8C14A);
            return;
        }
        if (!open) return;
        driveFreeze(mc);
        pickHover(mc);
        float t = Mth.clamp((Util.getMillis() - enterAt) / (float) RadioRoseModel.ENTER_MS, 0f, 1f);
        t = 1f - (1f - t) * (1f - t);
        int n = Math.max(1, items.length);
        float ro = outer(w, h), ri = inner(w, h);
        RadioWheelChrome.annulus(g, cx, cy, ri, ro, a(0x66000000, t));
        if (hover >= 0) {
            double a0 = -Math.PI / 2 + hover * (Math.PI * 2 / n), a1 = a0 + Math.PI * 2 / n;
            RadioWheelChrome.wedge(g, cx, cy, ri, ro, a0, a1, a(0x99FFFFFF, t));
        }
        RadioWheelChrome.ring(g, cx, cy, ro, 1.4f, a(0x88FFFFFF, t));
        RadioWheelChrome.ring(g, cx, cy, ri, 1.4f, a(0x66FFFFFF, t));
        for (int i = 0; i < n; i++) RadioWheelChrome.spoke(g, cx, cy, ri, ro, -Math.PI / 2 + i * (Math.PI * 2 / n), a(i == hover ? 0xAAFFFFFF : 0x44FFFFFF, t));
        GuiShaderSafeMesh.restoreAfterGuiMesh();
        g.flush();
        float rl = (ri + ro) * 0.5f;
        for (int i = 0; i < items.length; i++) {
            double ang = -Math.PI / 2 + (i + 0.5) * (Math.PI * 2 / n);
            int lx = cx + (int) (Math.cos(ang) * rl), ly = cy + (int) (Math.sin(ang) * rl);
            String s = CrewWheelModel.label(items[i]);
            int tw = font.width(s);
            boolean hi = i == hover;
            g.fill(lx - tw / 2 - 4, ly - 1, lx + tw / 2 + 4, ly + 11, a(hi ? 0xCC000000 : 0x66000000, t));
            int ink = items[i] == CrewWheelModel.K_DISMISS ? (hi ? 0xFFFF8080 : 0xFFC08080) : hi ? 0xFFFFFFFF : 0xFFB8B8B8;
            g.drawCenteredString(font, s, lx, ly, a(ink, t));
        }
        // centre: who and what he is doing, or the layer title
        Entity te = targetId < 0 ? null : mc.level.getEntity(targetId);
        String head, sub;
        if (te instanceof CrewMember m && layer == CrewWheelModel.LAYER_ONE) {
            head = m.getDisplayName().getString() + String.format(java.util.Locale.ROOT, "  %.0f/%.0f", m.getHealth(), m.getMaxHealth());
            sub = CrewWheelModel.status(m.order(), m.isPassenger(), m.routeAct() != 0);
        } else {
            head = CrewWheelModel.title(layer);
            sub = "";
        }
        String hint = CrewWheelModel.hint(hovered());
        int bw = Math.max(Math.max(font.width(head), font.width(sub)), font.width(hint)) + 16;
        g.fill(cx - bw / 2, cy - 22, cx + bw / 2, cy + 24, a(0xAA000000, t));
        g.drawCenteredString(font, head, cx, cy - 18, a(0xFFFFFFFF, t));
        if (!sub.isEmpty()) g.drawCenteredString(font, sub, cx, cy - 6, a(0xFFE8C14A, t));
        g.drawCenteredString(font, hint, cx, cy + 8, a(0xFFB0B0B0, t));
        int px = cx + (int) Math.round(stickX), py = cy + (int) Math.round(stickY);
        g.fill(px - 3, py - 3, px + 4, py + 4, a(0xCCFFFFFF, t));
        g.fill(px - 1, py - 1, px + 2, py + 2, a(0xFF000000, t));
        g.drawCenteredString(font, "松开执行 · 回中心取消 · 左键进入 / 确认", cx, cy + (int) ro + 8, a(0xFF888888, t));
    }

    private static int a(int argb, float f) {
        int al = (argb >>> 24) & 255;
        return (Mth.clamp((int) (al * Mth.clamp(f, 0f, 1f)), 0, 255) << 24) | (argb & 0x00FFFFFF);
    }
}
