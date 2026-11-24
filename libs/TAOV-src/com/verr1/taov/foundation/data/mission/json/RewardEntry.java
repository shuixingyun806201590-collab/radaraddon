package com.verr1.taov.foundation.data.mission.json;

import com.verr1.taov.foundation.data.mission.reward.AbstractMissionReward;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

public record RewardEntry(ResourceLocation id, String typeId, int value, int weight, int requiredLevel, Set<String> tags, AbstractMissionReward template) {
}
