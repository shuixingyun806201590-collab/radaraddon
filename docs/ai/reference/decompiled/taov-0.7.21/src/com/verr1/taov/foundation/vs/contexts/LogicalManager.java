package com.verr1.taov.foundation.vs.contexts;

import com.verr1.taov.blocks.ai_manager.AIManagerContext;
import com.verr1.taov.blocks.ai_manager.ManagerControlProperty;

public record LogicalManager(AIManagerContext controlContext, ManagerControlProperty property) {
}
