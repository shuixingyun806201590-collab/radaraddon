package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import com.yourname.radaraddon.client.worldmap.RadioNatoSymbology;
import com.yourname.radaraddon.radionet.RadioMarkSnap;
import com.yourname.radaraddon.radionet.RadioNatoCatalog;
import com.yourname.radaraddon.radionet.RadioNatoType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 屏幕上的电台标记（RW-2，用户 11-05："像战术小队 / 战争附言一样的目标点标记"）：本网每个还活着的标记在它的世界位置画北约符号，
 * 上方写距离（"20.4m"）；准星附近的那个放大并写代号 / 类型 / 谁标的。只画在屏幕内（{@link HudWorldProjector#projectOnScreen}，
 * 与 HMD 同一投影，变焦 / 光影下也对得上）。我刚标出的标记从服务端回来时响一声"ta"（只给自己，{@link RadioMarkHudModel#cue}）。
 * 数据只读 {@link RadioNetClient}，不发包。客户端。顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class RadioMarkHud {

    private static final Set<Long> CUED = new HashSet<>();

    private RadioMarkHud() {}

    @SubscribeEvent
    public static void onHud(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.CROSSHAIR.type()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;
        int iff = RadioNetClient.iff();
        if (iff <= 0) return;
        List<RadioMarkSnap> marks = RadioNetClient.liveMarks();
        if (marks.isEmpty()) return;
        GuiGraphics g = event.getGuiGraphics();
        Font font = mc.font;
        int sw = g.guiWidth(), sh = g.guiHeight(), cx = sw / 2, cy = sh / 2;
        Vec3 eye = mc.player.getEyePosition(event.getPartialTick());
        RadioMarkSnap focus = null;
        int fx = 0, fy = 0;
        for (RadioMarkSnap m : marks) {
            Vec3 at = new Vec3(m.x, m.y, m.z);
            double d = eye.distanceTo(at);
            if (!RadioMarkHudModel.visible(m, iff, d)) continue;
            int[] p = HudWorldProjector.projectOnScreen(mc, at, sw, sh);
            if (p == null) continue;
            boolean near = RadioMarkHudModel.focused(p[0], p[1], cx, cy);
            int r = near ? 6 : 4;
            RadioNatoSymbology.drawSymbol(g, font, p[0], p[1], m.affiliation, m.function, "", null, r);
            g.drawCenteredString(font, RadioMarkHudModel.distanceText(d), p[0], p[1] - r - 11, 0xFFFFFFFF);
            if (near && focus == null) {
                focus = m;
                fx = p[0];
                fy = p[1];
            }
        }
        if (focus != null) {
            RadioNatoType ty = RadioNatoCatalog.byFn(focus.function);
            String text = RadioMarkHudModel.focusText(focus, affZh(focus.affiliation), ty == null ? "" : ty.zh);
            g.drawCenteredString(font, text, fx, fy + 10, RadioNatoSymbology.color(focus.affiliation));
        }
    }

    /** 我刚标出的标记一回来就"ta"一声（每 tick 最多一声；旧标记、别人的标记不响）。 */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (CUED.size() > 512) CUED.clear();
        UUID me = mc.player.getUUID();
        long now = mc.level.getGameTime();
        boolean ta = false;
        for (RadioMarkSnap m : RadioNetClient.marks) ta |= RadioMarkHudModel.cue(m, me, now, CUED);
        if (ta && mc.getSoundManager() != null) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.STONE_BUTTON_CLICK_ON,
                    RadioMarkHudModel.CUE_PITCH, RadioMarkHudModel.CUE_VOLUME));
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        CUED.clear();
    }

    private static String affZh(byte aff) {
        return switch (aff) {
            case RadioMarkSnap.AFF_FRIEND -> "友";
            case RadioMarkSnap.AFF_NEUTRAL -> "中立";
            case RadioMarkSnap.AFF_UNKNOWN -> "未知";
            default -> "敌";
        };
    }
}
