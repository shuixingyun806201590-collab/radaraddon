package com.yourname.radaraddon.client;

import com.yourname.radaraddon.deadlystrike.DsFigurineBakePacket;
import com.yourname.radaraddon.deadlystrike.DsFigurineBlockEntity;
import com.yourname.radaraddon.deadlystrike.DsFigurineYawPacket;
import com.yourname.radaraddon.deadlystrike.DsFigurineZoomPacket;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.entity.BlockEntity;

/** 手办包的客户端入口。由 {@code SafeClientDispatch} 反射调用，专用服不加载。 */
public final class DsFigurineClientHooks {

	private DsFigurineClientHooks() {
	}

	public static void bake(DsFigurineBakePacket pkt) {
		if (pkt == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		BlockEntity be = ExistingBlockEntities.get(mc.level, pkt.pos);
		// #region agent log
		com.yourname.radaraddon.deadlystrike.DsNdjson.log("C", "DsFigurineClientHooks.bake",
				be instanceof DsFigurineBlockEntity ? "pkt-be" : "pkt-miss",
				"{\"part\":" + pkt.part + ",\"parts\":" + pkt.parts + ",\"total\":" + pkt.total
						+ ",\"gen\":" + pkt.gen + ",\"n\":" + pkt.n + "}");
		// #endregion
		if (be instanceof DsFigurineBlockEntity fig) {
			fig.accept(pkt);
		}
	}

	public static void zoom(DsFigurineZoomPacket pkt) {
		if (pkt == null || pkt.pos == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		BlockEntity be = ExistingBlockEntities.get(mc.level, pkt.pos);
		if (be instanceof DsFigurineBlockEntity fig) {
			fig.zoom = DsFigurineZoomPacket.clamp(pkt.zoom);
		}
		// #region agent log
		com.yourname.radaraddon.deadlystrike.DsNdjson.log("G", "DsFigurineClientHooks.zoom",
				be instanceof DsFigurineBlockEntity ? "zoom-apply" : "zoom-miss",
				"{\"zoom\":" + pkt.zoom + "}");
		// #endregion
	}

	public static void yaw(DsFigurineYawPacket pkt) {
		if (pkt == null || pkt.pos == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		BlockEntity be = ExistingBlockEntities.get(mc.level, pkt.pos);
		if (be instanceof DsFigurineBlockEntity fig) {
			fig.yawDeg = DsFigurineYawPacket.wrap(pkt.yaw);
		}
		// #region agent log
		com.yourname.radaraddon.deadlystrike.DsNdjson.log("G", "DsFigurineClientHooks.yaw",
				be instanceof DsFigurineBlockEntity ? "yaw-apply" : "yaw-miss",
				"{\"yaw\":" + pkt.yaw + "}");
		// #endregion
	}
}
