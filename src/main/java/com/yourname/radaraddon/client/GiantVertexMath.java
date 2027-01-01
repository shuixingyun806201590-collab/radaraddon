package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraftforge.client.model.pipeline.VertexConsumerWrapper;
import org.joml.Matrix4f;

/** The active vertex consumer can use unfused matrix arithmetic even when JOML enables FMA. */
final class GiantVertexMath extends VertexConsumerWrapper {
	private boolean fused;

	private GiantVertexMath() {
		super(LightOnlySink.INSTANCE);
	}

	static boolean fused() {
		// (1 + 2^-13) * (1 - 2^-13) rounds to 1 before the subtraction only if unfused.
		var probe = new GiantVertexMath();
		probe.vertex(new Matrix4f().m00(1f + 0x1p-13f).m30(-1f), 1f - 0x1p-13f, 0, 0);
		return probe.fused;
	}

	@Override
	public VertexConsumer vertex(double x, double y, double z) {
		fused = x != 0;
		return this;
	}
}
