package com.fullbenchb.stagemark;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Bench-only probe (台架B). Client side only: a GL debug marker "SM>STAGE/prio" at every RenderLevelStageEvent stage (first
 * and last listener), so an apitrace dump shows where each Forge stage falls among the GL calls; and, on command, one CSV row
 * per stage with the bound frame buffers, depth state and depth/colour samples of the main target and of DH's depth texture.
 * Commands: /stagemark depth <frames> | /stagemark pt <x> <y> (extra sample point, window pixels from top-left) | /stagemark off
 */
@Mod("stagemark")
public final class StageMark {
	public StageMark() {
		if (FMLEnvironment.dist != Dist.CLIENT) return;
		MinecraftForge.EVENT_BUS.register(StageFirst.class);
		MinecraftForge.EVENT_BUS.register(StageLast.class);
		MinecraftForge.EVENT_BUS.register(StageCommands.class);
	}
}
