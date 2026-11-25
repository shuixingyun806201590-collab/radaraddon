package com.fullbenchb.stagemark;

import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Last listener of each stage: marker + sample after every other mod's handler for that stage. */
public final class StageLast {
	private StageLast() {}

	@SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
	public static void stage(RenderLevelStageEvent e) {
		StageProbe.at(e.getStage().toString(), "last");
		MeshPix.at(e.getStage().toString());
	}
}
