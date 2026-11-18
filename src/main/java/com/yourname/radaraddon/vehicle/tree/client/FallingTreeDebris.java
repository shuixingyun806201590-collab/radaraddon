package com.yourname.radaraddon.vehicle.tree.client;

import net.minecraft.world.level.block.state.BlockState;

/**
 * TC-1 树砸地时甩出去的一小块枝叶 / 木片（顶层类，客户端，纯数据）：缩小的方块模型，抛物线 + 落地弹跳 + 翻滚，几十 tick 后缩没。
 * 由 {@link FallingTreeFx} 生成、步进，{@link FallingTreeRenderer} 画（不是实体、不是粒子：每棵树至多十几块）。
 */
public final class FallingTreeDebris {
	public final BlockState state;
	public double x, y, z, px, py, pz, vx, vy, vz;
	public float angle, prevAngle, spin, scale;
	public final float ax, ay, az;
	public int life;
	public final int maxLife;

	public FallingTreeDebris(BlockState state, double x, double y, double z, double vx, double vy, double vz, float ax, float ay, float az,
			float spin, float scale, int life) {
		this.state = state;
		this.x = this.px = x;
		this.y = this.py = y;
		this.z = this.pz = z;
		this.vx = vx;
		this.vy = vy;
		this.vz = vz;
		float l = (float) Math.sqrt(ax * ax + ay * ay + az * az);
		this.ax = l > 0 ? ax / l : 0f;
		this.ay = l > 0 ? ay / l : 1f;
		this.az = l > 0 ? az / l : 0f;
		this.spin = spin;
		this.scale = scale;
		this.life = this.maxLife = life;
	}
}
