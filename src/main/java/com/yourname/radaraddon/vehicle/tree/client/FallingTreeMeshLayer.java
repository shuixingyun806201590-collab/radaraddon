package com.yourname.radaraddon.vehicle.tree.client;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;

/**
 * TC-1 一棵倒下的树的网格里同一种渲染类型的那部分（顶层类，客户端）：按格排好序的面、每面属于哪一格、每面颜色（生物群系染色）× 面明暗。
 * 建一次（{@link FallingTreeMesh#of}），每帧只按当前角度变换后整批提交。
 */
public final class FallingTreeMeshLayer {
	public final RenderType type;
	public final BakedQuad[] quads;
	public final int[] cell;
	/** 每面 4 个：r, g, b, 面明暗。 */
	public final float[] color;

	FallingTreeMeshLayer(RenderType type, BakedQuad[] quads, int[] cell, float[] color) {
		this.type = type;
		this.quads = quads;
		this.cell = cell;
		this.color = color;
	}
}
