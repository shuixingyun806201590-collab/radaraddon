package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.screen.DsAiWorkbenchScreen;
import com.yourname.radaraddon.deadlystrike.DsAssetLibraryPacket;
import com.yourname.radaraddon.deadlystrike.DsAssetResultPacket;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Applies a server workbench result only while the workshop is open. */
@OnlyIn(Dist.CLIENT)
public final class DsAssetClientHooks {

	private DsAssetClientHooks() {
	}

	public static void accept(DsAssetResultPacket pkt) {
		if (pkt == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen instanceof DsAiWorkbenchScreen screen) {
			screen.accept(pkt);
		}
	}

	public static void library(DsAssetLibraryPacket pkt) {
		if (pkt == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen instanceof DsAiWorkbenchScreen screen) {
			screen.library(pkt.names);
		}
	}
}
