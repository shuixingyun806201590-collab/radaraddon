package com.verr1.taov.foundation.data.mission.json;

import com.verr1.taov.foundation.data.mission.task.AbstractMissionTask;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

public record TaskEntry(ResourceLocation id, String typeId, int value, int weight, int requiredLevel, Set<String> tags, AbstractMissionTask template) {
}
