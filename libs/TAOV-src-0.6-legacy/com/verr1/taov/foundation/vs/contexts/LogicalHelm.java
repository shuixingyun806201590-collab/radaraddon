package com.verr1.taov.foundation.vs.contexts;

import com.verr1.taov.blocks.ai_helm.HelmControlContext;
import com.verr1.taov.blocks.ai_helm.HelmControlProperty;
import org.joml.Vector3dc;

public record LogicalHelm(Vector3dc direction, double thrust, double pivot, HelmControlContext controlContext, HelmControlProperty property) {
}
