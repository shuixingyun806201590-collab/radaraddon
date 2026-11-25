package com.fullbenchb.stagemark;

import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** First listener of each stage: marker + sample before any other mod's handler for that stage. */
public final class StageFirst {
	private StageFirst() {}

	@SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
	public static void stage(RenderLevelStageEvent e) {
		StageProbe.at(e.getStage().toString(), "first");
	}
}
