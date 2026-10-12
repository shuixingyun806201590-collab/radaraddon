package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.screen.DsConsoleScreen;
import com.yourname.radaraddon.client.screen.DsLibraryScreen;
import com.yourname.radaraddon.deadlystrike.DsLibraryListPacket;
import com.yourname.radaraddon.deadlystrike.DsPolicySyncPacket;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** 指挥台面板。只在客户端反射进来。 */
@OnlyIn(Dist.CLIENT)
public final class DsConsoleClientHooks {

	private DsConsoleClientHooks() {
	}

	public static void open(DsPolicySyncPacket pkt) {
		if (pkt == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen instanceof DsConsoleScreen open && open.samePos(pkt.pos)) {
			open.refreshLive(pkt);
			return;
		}
		mc.setScreen(new DsConsoleScreen(pkt));
	}

	public static void openLibrary(DsLibraryListPacket pkt) {
		if (pkt == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen instanceof DsLibraryScreen lib && lib.samePos(pkt.pos)) {
			lib.refresh(pkt);
			return;
		}
		mc.setScreen(new DsLibraryScreen(pkt));
	}
}
