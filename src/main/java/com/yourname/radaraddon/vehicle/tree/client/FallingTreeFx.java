package com.yourname.radaraddon.vehicle.tree.client;

import com.yourname.radaraddon.vehicle.tree.FallingTreeEntity;
import com.yourname.radaraddon.vehicle.tree.TreeFallSim;
import com.yourname.radaraddon.vehicle.tree.TreePart;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

/**
 * TC-1 倒树的客户端特效（顶层类；{@link FallingTreeEntity#clientTick} 每个客户端 tick 调一次）：
 * <ul>
 *   <li>倒的过程中：树冠按角速度掉叶子（方块碎屑粒子，倒得越快掉得越多），快倒地时一声树叶呼啸；</li>
 *   <li>砸地那一 tick（落地 tick 由服务端同步）：树冠炸开一团叶子、沿树干扬起地面同色的土粒（用户 TR-6 不要白色尘云：只用地面方块
 *       自己的碎屑），甩出十几块会弹跳翻滚的枝叶 / 木片（{@link FallingTreeDebris}）；</li>
 *   <li>碎片逐 tick 步进：重力、落到方块上弹跳（竖直 0.35、水平 0.6 衰减）、翻滚减速，寿命到了缩没。</li>
 * </ul>
 * 粒子按全局每 tick 上限（{@link #PARTICLES_PER_TICK}）发，林子里一次倒很多棵也不会刷爆粒子。
 */
public final class FallingTreeFx {
	public static final int PARTICLES_PER_TICK = 360;
	public static final int DEBRIS_LEAVES = 14, DEBRIS_LOGS = 4;
	private static long budgetTick = Long.MIN_VALUE;
	private static int budget;

	/** 每棵树自己的特效状态（存在实体的 clientFx 上）。 */
	private boolean impactDone, whoosh;
	private final List<FallingTreeDebris> debris = new ArrayList<>();

	private FallingTreeFx() {}

	public static List<FallingTreeDebris> debris(FallingTreeEntity e) {
		return e.clientFx instanceof FallingTreeFx fx ? fx.debris : List.of();
	}

	private static boolean take(ClientLevel level, int n) {
		long t = level.getGameTime();
		if (t != budgetTick) {
			budgetTick = t;
			budget = PARTICLES_PER_TICK;
		}
		if (budget < n) return false;
		budget -= n;
		return true;
	}

	public static void tick(FallingTreeEntity e) {
		Minecraft mc = Minecraft.getInstance();
		if (!(e.level() instanceof ClientLevel level) || e.cellCount() == 0) return;
		FallingTreeFx fx = e.clientFx instanceof FallingTreeFx f ? f : new FallingTreeFx();
		e.clientFx = fx;
		TreeFallSim sim = e.sim();
		RandomSource r = level.random;
		int land = e.landTick();
		double[] p = new double[3];
		BlockPos o = e.origin();
		if (land < 0 || e.age() < land) {
			double w = sim.omegaAt(e.age());
			int shed = (int) Math.min(6, Math.floor(w * 2.0 + r.nextFloat()));
			double th = sim.thetaAt(e.age());
			for (int k = 0; k < shed && take(level, 1); k++) {
				int i = r.nextInt(e.cellCount());
				if (e.part(i) != TreePart.LEAF) continue;
				sim.at(i, th, p);
				level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, e.state(i)), o.getX() + p[0], o.getY() + p[1], o.getZ() + p[2],
						(r.nextDouble() - 0.5) * 0.2, -0.05, (r.nextDouble() - 0.5) * 0.2);
			}
			if (!fx.whoosh && th > Math.toRadians(45)) {
				fx.whoosh = true;
				BlockState leaf = firstLeaf(e);
				if (leaf != null) {
					double[] c = topPoint(e, th);
					level.playLocalSound(c[0], c[1], c[2], leaf.getSoundType().getStepSound(), SoundSource.BLOCKS, 1.2f, 0.5f, false);
				}
			}
		} else if (!fx.impactDone) {
			fx.impactDone = true;
			impact(e, fx, level, r);
		}
		stepDebris(fx, level);
	}

	private static BlockState firstLeaf(FallingTreeEntity e) {
		for (int i = 0; i < e.cellCount(); i++) if (e.part(i) == TreePart.LEAF) return e.state(i);
		return null;
	}

	private static double[] topPoint(FallingTreeEntity e, double th) {
		int best = 0;
		for (int i = 0; i < e.cellCount(); i++) if (e.relY(i) > e.relY(best)) best = i;
		double[] p = e.sim().at(best, th, new double[3]);
		BlockPos o = e.origin();
		return new double[]{o.getX() + p[0], o.getY() + p[1], o.getZ() + p[2]};
	}

	private static void impact(FallingTreeEntity e, FallingTreeFx fx, ClientLevel level, RandomSource r) {
		TreeFallSim sim = e.sim();
		double th = e.landAngle(), w = sim.omegaAt(e.landTick());
		BlockPos o = e.origin();
		double[] p = new double[3];
		int n = e.cellCount();
		// 树冠炸开：外层叶子等距抽样
		int leaves = 0, logs = 0;
		for (int i = 0; i < n; i++) {
			if (e.part(i) == TreePart.LEAF) leaves++;
			else if (e.part(i) == TreePart.LOG) logs++;
		}
		int burst = Math.min(140, leaves), stride = Math.max(1, leaves / Math.max(1, burst)), seen = 0;
		for (int i = 0; i < n && burst > 0; i++) {
			if (e.part(i) != TreePart.LEAF || (seen++ % stride) != 0) continue;
			if (!take(level, 1)) break;
			burst--;
			sim.at(i, th, p);
			level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, e.state(i)), o.getX() + p[0], o.getY() + p[1] + 0.3, o.getZ() + p[2],
					(r.nextDouble() - 0.5) * 0.6, 0.25 + r.nextDouble() * 0.35, (r.nextDouble() - 0.5) * 0.6);
		}
		// 沿树干扬起地面同色的土粒
		int dust = Math.min(80, logs * 4), lstride = Math.max(1, logs / Math.max(1, dust / 4)), ls = 0;
		BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
		for (int i = 0; i < n && dust > 0; i++) {
			if (e.part(i) != TreePart.LOG || (ls++ % lstride) != 0) continue;
			sim.at(i, th, p);
			q.set(o.getX() + p[0], o.getY() + p[1] - 1.0, o.getZ() + p[2]);
			BlockState ground = level.getBlockState(q);
			if (ground.isAir()) ground = level.getBlockState(q.move(0, -1, 0));
			if (ground.isAir()) continue;
			for (int k = 0; k < 4 && dust > 0 && take(level, 1); k++, dust--) {
				level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, ground), o.getX() + p[0] + (r.nextDouble() - 0.5) * 1.6,
						o.getY() + p[1] - 0.3, o.getZ() + p[2] + (r.nextDouble() - 0.5) * 1.6,
						(r.nextDouble() - 0.5) * 0.5, 0.2 + r.nextDouble() * 0.3, (r.nextDouble() - 0.5) * 0.5);
			}
		}
		// 甩出去的枝叶 / 木片：沿倒向的切向速度（ω × 半径）的一部分 + 往上蹦
		double dx = e.dirX(), dz = e.dirZ();
		int wantLeaves = Math.min(DEBRIS_LEAVES, leaves / 6), wantLogs = Math.min(DEBRIS_LOGS, logs / 3);
		for (int k = 0, tries = 0; (wantLeaves > 0 || wantLogs > 0) && tries < 400; tries++) {
			int i = r.nextInt(n);
			int part = e.part(i);
			if (part == TreePart.LEAF ? wantLeaves <= 0 : part != TreePart.LOG || wantLogs <= 0) continue;
			sim.at(i, th, p);
			double rad = Math.sqrt((p[0] - e.pivotX()) * (p[0] - e.pivotX()) + (p[1] - e.pivotY()) * (p[1] - e.pivotY())
					+ (p[2] - e.pivotZ()) * (p[2] - e.pivotZ()));
			double v = Math.min(0.6, Math.abs(w) * rad * 0.05 * 0.35);   // m/s → 格/tick
			double side = (r.nextDouble() - 0.5) * 0.35;
			boolean log = part == TreePart.LOG;
			fx.debris.add(new FallingTreeDebris(e.state(i), o.getX() + p[0], o.getY() + p[1] + 0.4, o.getZ() + p[2],
					dx * v - dz * side, 0.18 + r.nextDouble() * (log ? 0.12 : 0.25), dz * v + dx * side,
					r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, r.nextFloat() - 0.5f,
					(r.nextFloat() - 0.5f) * (log ? 25f : 50f), log ? 0.3f + r.nextFloat() * 0.15f : 0.35f + r.nextFloat() * 0.25f,
					40 + r.nextInt(30)));
			if (log) wantLogs--;
			else wantLeaves--;
			k++;
		}
	}

	private static void stepDebris(FallingTreeFx fx, ClientLevel level) {
		BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
		for (int k = fx.debris.size() - 1; k >= 0; k--) {
			FallingTreeDebris d = fx.debris.get(k);
			d.px = d.x;
			d.py = d.y;
			d.pz = d.z;
			d.prevAngle = d.angle;
			if (--d.life <= 0) {
				fx.debris.remove(k);
				continue;
			}
			d.vy -= 0.06;
			d.vx *= 0.98;
			d.vz *= 0.98;
			double ny = d.y + d.vy;
			q.set(d.x + d.vx, ny - d.scale * 0.5, d.z + d.vz);
			if (d.vy < 0 && !level.getBlockState(q).getCollisionShape(level, q).isEmpty()) {
				ny = q.getY() + 1.0 + d.scale * 0.5;
				d.vy = -d.vy * 0.35;
				if (d.vy < 0.04) d.vy = 0;
				d.vx *= 0.6;
				d.vz *= 0.6;
				d.spin *= 0.6f;
			}
			d.x += d.vx;
			d.y = ny;
			d.z += d.vz;
			d.angle += d.spin;
		}
	}
}
