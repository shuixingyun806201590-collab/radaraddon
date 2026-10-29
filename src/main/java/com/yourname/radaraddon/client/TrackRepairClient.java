package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.SensorDisplayWrench;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.network.TrackNetwork;
import com.yourname.radaraddon.network.TrackRepairPacket;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * TR-4 下车修履带（客户端）：手持 Create 扳手、人不在座椅上、准星对着坏了的履带格（或履带甩掉了的那一排）按住右键 → 每 4 tick 发
 * {@link TrackRepairPacket}，屏幕中间画进度条（进度读服务端同步来的 {@link TrackBlockEntity#repairDone} / {@link TrackBlockEntity#repairNeed}）。
 * 松手进度在服务端保留 30 s。扳手右键原有的转向 / 拆走在坏履带上被 {@code TrackWrenchEvents} 拦掉。独立顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class TrackRepairClient {
	@Nullable
	private static BlockPos target;
	private static int held;

	private TrackRepairClient() {}

	@SubscribeEvent
	public static void tick(TickEvent.ClientTickEvent e) {
		if (e.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		target = null;
		if (mc.player == null || mc.level == null || mc.getConnection() == null || mc.screen != null) {
			held = 0;
			return;
		}
		BlockPos aim = aimed(mc);
		if (aim == null || !mc.options.keyUse.isDown() || !SensorDisplayWrench.held(mc.player) || mc.player.isPassenger()) {
			held = 0;
			return;
		}
		target = aim;
		if (held++ % 4 == 0) TrackNetwork.sendToServer(new TrackRepairPacket(aim));
	}

	/** 准星对着的、有损伤的履带格；没有 → null。 */
	@Nullable
	private static BlockPos aimed(Minecraft mc) {
		HitResult hr = mc.hitResult;
		if (!(hr instanceof BlockHitResult bh) || hr.getType() != HitResult.Type.BLOCK) return null;
		BlockPos p = bh.getBlockPos();
		return mc.level.getBlockEntity(p) instanceof TrackBlockEntity t && t.damaged() ? p : null;
	}

	@SubscribeEvent
	public static void overlay(RenderGuiOverlayEvent.Post e) {
		Minecraft mc = Minecraft.getInstance();
		BlockPos p = target;
		if (p == null || mc.level == null || mc.options.hideGui) return;
		if (!(mc.level.getBlockEntity(p) instanceof TrackBlockEntity t)) return;
		if (!"crosshair".equals(e.getOverlay().id().getPath())) return;
		double need = t.repairNeed();
		double frac = need > 0 ? Math.max(0.0, Math.min(1.0, t.repairDone() / need)) : 0.0;
		GuiGraphics g = e.getGuiGraphics();
		int w = 120, h = 6, x = (e.getWindow().getGuiScaledWidth() - w) / 2, y = e.getWindow().getGuiScaledHeight() / 2 + 18;
		String key = t.beltOff() ? (need > TrackBlockEntity.REPAIR_SECONDS ? "radaraddon.track.repair.hud_splice" : "radaraddon.track.repair.hud_relay")
				: t.endGone() ? (need > TrackBlockEntity.REPAIR_SECONDS ? "radaraddon.track.repair.hud_wheel_new" : "radaraddon.track.repair.hud_wheel")
				: "radaraddon.track.repair.hud";
		Component label = Component.translatable(key, (int) Math.round(frac * 100));
		g.drawCenteredString(mc.font, label, x + w / 2, y - 11, RadarWorkstationUi.MIL_PHOS);
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xC0101810);
		g.fill(x, y, x + (int) Math.round(w * frac), y + h, RadarWorkstationUi.MIL_PHOS);
	}
}
