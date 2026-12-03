package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.munitions.WeaponSpectacle;
import com.yourname.radaraddon.network.NukeSpectaclePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.reflect.Field;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 远距演出：贴图/尺寸与近处粒子相同，绕开服务端 512 格发包上限、远裁切，
 * 以及 Embeddium/Oculus 对远处 ParticleEngine 的裁剪。近处不叠画。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NukeSpectacleRenderer {

	public static final double VIEW_RANGE = 4000.0;
	/** Embeddium 约在数十格外就拒绝 createParticle；512 内服务端包也会被它丢掉。 */
	private static final double NEAR_PARTICLE_RANGE = 48.0;
	private static final int LARGE_FRAMES = 123;
	private static final int SMALL_FRAMES = 123;
	private static final ResourceLocation LARGE_ATLAS =
			new ResourceLocation(RadarAddonMod.MOD_ID, "textures/particle/explosionlarge_atlas.png");
	private static final ResourceLocation SMALL_ATLAS =
			new ResourceLocation(RadarAddonMod.MOD_ID, "textures/particle/explosionsmall_atlas.png");
	private static final Field PARTICLE_XO = particleField("xo", "f_107209_");
	private static final Field PARTICLE_YO = particleField("yo", "f_107210_");
	private static final Field PARTICLE_ZO = particleField("zo", "f_107211_");

	private static final List<Burst> BURSTS = new ArrayList<>();
	/** 不用全局 Tesselator：begin 没 end 会把 Xaero/ImmediatelyFast 的 HUD 批次卡死。 */
	private static final ImmediateMeshGuard FAR_MESH = ImmediateMeshGuard.worldColor("far-burst", 65536);

	private NukeSpectacleRenderer() {}

	private static final class Puff {
		float ox, oy, oz;
		float vx, vy, vz;
		final float half;
		final String prefix;
		final int frames;
		final int ageDiv;
		final int life;
		final int frameOff;
		final boolean drift;

		Puff(float ox, float oy, float oz, float half, int life, String prefix, int frames, int ageDiv, int frameOff) {
			this(ox, oy, oz, half, life, prefix, frames, ageDiv, frameOff, 0f, 0f, 0f, false);
		}

		Puff(float ox, float oy, float oz, float half, int life, String prefix, int frames, int ageDiv, int frameOff,
		     float vx, float vy, float vz, boolean drift) {
			this.ox = ox;
			this.oy = oy;
			this.oz = oz;
			this.half = half;
			this.life = life;
			this.prefix = prefix;
			this.frames = frames;
			this.ageDiv = Math.max(1, ageDiv);
			this.frameOff = Math.max(0, frameOff);
			this.vx = vx;
			this.vy = vy;
			this.vz = vz;
			this.drift = drift;
		}
	}

	private static final class Burst {
		final double x, y, z;
		final long startGameTime;
		final byte kind;
		final int life;
		final Puff[] puffs;
		/** 产生时所在维度；换维/换档后 gameTime 不可比，必须按维度丢弃 */
		final ResourceKey<Level> dim;

		Burst(double x, double y, double z, byte kind, long start, int life, Puff[] puffs, ResourceKey<Level> dim) {
			this.dim = dim;
			this.x = x;
			this.y = y;
			this.z = z;
			this.kind = kind;
			this.startGameTime = start;
			this.life = life;
			this.puffs = puffs;
		}
	}

	public static void spawn(NukeSpectaclePacket msg) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || msg == null) return;
		double range = WeaponSpectacle.rangeOf(msg.kind);
		double distanceSquared = com.yourname.radaraddon.vs2.VsPhysics.viewerPosition(mc.player).distanceToSqr(msg.x, msg.y, msg.z);
		double dist = Math.sqrt(distanceSquared);
		if (dist > range && (msg.kind == WeaponSpectacle.NUKE
				|| com.yourname.radaraddon.munition.runtime.net.MunitionSyncPolicy.interval(distanceSquared, true) == 0)) return;
		if (msg.playAudio && dist <= range) playBoom(mc, msg.kind, msg.x, msg.y, msg.z, dist, range);
		RandomSource rng = RandomSource.create(
				Float.floatToIntBits((float) (msg.x + msg.z)) ^ mc.level.getGameTime());
		boolean farPull = dist >= NEAR_PARTICLE_RANGE;
		if (msg.kind == WeaponSpectacle.NUKE) {
			if (farPull) {
				spawnNukeEngineParticles(mc, msg.x, msg.y, msg.z, rng);
			} else {
				spawnNukeNearParticles(mc, msg.x, msg.y, msg.z, rng);
			}
			Puff[] puffs = sampleNukePuffs(rng);
			int life = 1;
			for (Puff p : puffs) life = Math.max(life, p.life);
			BURSTS.add(new Burst(msg.x, msg.y, msg.z, msg.kind, mc.level.getGameTime(), life, puffs, mc.level.dimension()));
			return;
		}
		// 航弹/导弹火球走粒子引擎。自绘图集云在 Embeddium/Oculus 下画不出来，看起来就像爆炸没了。
		spawnEngineParticles(mc, msg.kind, msg.x, msg.y, msg.z, rng, farPull);
		ParticleWaterDepth.noteBulky();
	}

	private static float farClip(Minecraft mc) {
		return mc.gameRenderer.getDepthFar() * 0.72f;
	}

	private static Field particleField(String official, String srg) {
		try {
			Field f = Particle.class.getDeclaredField(official);
			f.setAccessible(true);
			return f;
		} catch (Throwable ignored) {
		}
		try {
			Field f = ObfuscationReflectionHelper.findField(Particle.class, srg);
			f.setAccessible(true);
			return f;
		} catch (Throwable t) {
			return null;
		}
	}

	/**
	 * 直接在爆心 createParticle（createParticle 本身不按距离拒绝）。
	 * 禁止再对碰撞箱做一次 move：setPos 已经把盒子放到爆心，再 move 会裁到视线外，
	 * 正视看不见、低头才扫到脚边残留。
	 */
	private static Particle spawnFarParticle(Minecraft mc, ParticleOptions type,
	                                         double x, double y, double z, double vx, double vy, double vz) {
		return spawnEngineParticle(mc, type, x, y, z, vx, vy, vz, true);
	}

	private static Particle spawnEngineParticle(Minecraft mc, ParticleOptions type,
	                                            double x, double y, double z, double vx, double vy, double vz,
	                                            boolean farPull) {
		return spawnEngineParticle(mc, type, x, y, z, vx, vy, vz, farPull, 0);
	}

	private static Particle spawnEngineParticle(Minecraft mc, ParticleOptions type,
	                                            double x, double y, double z, double vx, double vy, double vz,
	                                            boolean farPull, int lifeCap) {
		if (type == null || mc.particleEngine == null) return null;
		ParticleEngine engine = mc.particleEngine;
		Particle p = engine.createParticle(type, x, y, z, vx, vy, vz);
		if (p == null && mc.player != null) {
			p = engine.createParticle(type, mc.player.getX(), mc.player.getY(), mc.player.getZ(), vx, vy, vz);
			if (p == null) return null;
			p.setPos(x, y, z);
		}
		if (p == null) return null;
		WeatherParticlePass.mark(p);
		if (lifeCap > 0) {
			p.setLifetime(lifeCap);
		}
		if (farPull) {
			p.setBoundingBox(new AABB(x - 2.0, y - 2.0, z - 2.0, x + 2.0, y + 2.0, z + 2.0));
			snapPrevPos(p, x, y, z);
			FarParticleCull.mark(p, x, y, z);
		}
		return p;
	}

	private static void snapPrevPos(Particle p, double x, double y, double z) {
		try {
			if (PARTICLE_XO != null) PARTICLE_XO.setDouble(p, x);
			if (PARTICLE_YO != null) PARTICLE_YO.setDouble(p, y);
			if (PARTICLE_ZO != null) PARTICLE_ZO.setDouble(p, z);
		} catch (Throwable ignored) {
		}
	}

	/**
	 * 原版 {@code /particle ... dx dy dz speed count force}：
	 * count=0 时速度 = delta×speed；count&gt;0 时位置高斯散布、速度为高斯×speed。
	 */
	private static int cmdParticle(Minecraft mc, ParticleOptions type, RandomSource rng,
	                               double x, double y, double z,
	                               double dx, double dy, double dz, double speed, int count) {
		return cmdParticle(mc, type, rng, x, y, z, dx, dy, dz, speed, count, true);
	}

	private static int cmdParticle(Minecraft mc, ParticleOptions type, RandomSource rng,
	                               double x, double y, double z,
	                               double dx, double dy, double dz, double speed, int count, boolean farPull) {
		return cmdParticle(mc, type, rng, x, y, z, dx, dy, dz, speed, count, farPull, 0);
	}

	private static int cmdParticle(Minecraft mc, ParticleOptions type, RandomSource rng,
	                               double x, double y, double z,
	                               double dx, double dy, double dz, double speed, int count, boolean farPull,
	                               int lifeCap) {
		if (type == null) return 0;
		int n = 0;
		if (count == 0) {
			if (spawnEngineParticle(mc, type, x, y, z, dx * speed, dy * speed, dz * speed, farPull, lifeCap) != null) n++;
			return n;
		}
		for (int i = 0; i < count; i++) {
			if (spawnEngineParticle(mc, type,
					x + rng.nextGaussian() * dx,
					y + rng.nextGaussian() * dy,
					z + rng.nextGaussian() * dz,
					rng.nextGaussian() * speed,
					rng.nextGaussian() * speed,
					rng.nextGaussian() * speed, farPull, lifeCap) != null) {
				n++;
			}
		}
		return n;
	}

	private static int spawnEngineParticles(Minecraft mc, byte kind, double x, double y, double z, RandomSource rng) {
		return spawnEngineParticles(mc, kind, x, y, z, rng, true);
	}

	private static int spawnEngineParticles(Minecraft mc, byte kind, double x, double y, double z, RandomSource rng,
	                                        boolean farPull) {
		SimpleParticleType large = MianbaosModernwarfareModParticleTypes.EXPLOSIONLARGE.get();
		SimpleParticleType small = MianbaosModernwarfareModParticleTypes.EXPLOSIONSMALL.get();
		if (large == null || small == null) return 0;
		int hR;
		int vR;
		double inner;
		double lDx, lDy, lDz, lSp, sDx, sDy, sDz, sSp;
		if (kind == WeaponSpectacle.LARGE || kind == WeaponSpectacle.HANGDAN) {
			hR = 7;
			vR = 12;
			inner = 4;
			lDx = 0;
			lDy = 1;
			lDz = 0;
			lSp = 0.5;
			sDx = 0.5;
			sDy = 0.5;
			sDz = 0.5;
			sSp = 0.25;
		} else if (kind == WeaponSpectacle.MEDIUM || kind == WeaponSpectacle.JDAM) {
			hR = 6;
			vR = 9;
			inner = 2;
			lDx = 0;
			lDy = 0.5;
			lDz = 0;
			lSp = 0.5;
			sDx = 0;
			sDy = 1;
			sDz = 0;
			sSp = 0.5;
		} else {
			hR = 2;
			vR = 3;
			inner = 0;
			lDx = 0;
			lDy = 0.5;
			lDz = 0;
			lSp = 0.25;
			sDx = 0;
			sDy = 0.5;
			sDz = 0;
			sSp = 0.25;
		}
		boolean aamBurst = kind == WeaponSpectacle.SMALL;
		int cap;
		int lifeCap;
		if (aamBurst) {
			double dist = mc.player == null ? 0.0 : Math.sqrt(mc.player.distanceToSqr(x, y, z));
			cap = dist > 220.0 ? 8 : 18;
			lifeCap = 28;
		} else if (kind == WeaponSpectacle.MEDIUM || kind == WeaponSpectacle.JDAM) {
			cap = 80;
			lifeCap = 0;
		} else {
			cap = 120;
			lifeCap = 0;
		}
		int n = 0;
		double h2 = (double) (hR * hR);
		double v2 = (double) (vR * vR);
		for (int i = 0; i < vR; i++) {
			for (int xi = -hR; xi <= hR; xi++) {
				for (int zi = -hR; zi <= hR; zi++) {
					double distanceSq = (xi * xi) / h2 + (i * i) / v2 + (zi * zi) / h2;
					if (distanceSq > 1.0) continue;
					if (inner > 0 && Math.sqrt((double) (xi * xi + zi * zi)) < inner) continue;
					if (n >= cap) return n;
					if (aamBurst && n > 6 && rng.nextFloat() > 0.62f) continue;
					double px = x + xi + Mth.nextInt(rng, -1, 1);
					double py = y + i + Mth.nextInt(rng, -1, 1);
					double pz = z + zi + Mth.nextInt(rng, -1, 1);
					boolean useLarge = aamBurst ? rng.nextFloat() < 0.35f : rng.nextFloat() < 0.7f;
					if (useLarge) {
						n += cmdParticle(mc, large, rng, px, py, pz, lDx, lDy, lDz, lSp, 1, farPull, lifeCap);
					} else {
						n += cmdParticle(mc, small, rng, px, py, pz, sDx, sDy, sDz, sSp, 1, farPull, lifeCap);
					}
				}
			}
		}
		return n;
	}

	/** 近处核弹：不走 FarParticleCull，也不刷上千远距粒子，避免贴脸什么都看不见。 */
	private static int spawnNukeNearParticles(Minecraft mc, double x, double y, double z, RandomSource rng) {
		int n = 0;
		SimpleParticleType p1 = MianbaosModernwarfareModParticleTypes.NUKEEXPLOSION_1.get();
		SimpleParticleType p2 = MianbaosModernwarfareModParticleTypes.NUKEEXPLOSION_2.get();
		SimpleParticleType p3 = MianbaosModernwarfareModParticleTypes.NUKEEXPLOSION_3.get();
		SimpleParticleType smoke2 = MianbaosModernwarfareModParticleTypes.NUKESMOKE_2.get();
		SimpleParticleType smoke3 = MianbaosModernwarfareModParticleTypes.NUKESMOKE_3.get();
		SimpleParticleType scorched = MianbaosModernwarfareModParticleTypes.SCORCHEDSTONESMOKEPARTICLE.get();
		n += cmdParticle(mc, ParticleTypes.EXPLOSION_EMITTER, rng, x, y + 1.0, z, 1.5, 0.8, 1.5, 0, 4, false);
		n += cmdParticle(mc, p1, rng, x, y + 1.0, z, 4.0, 6.0, 4.0, 0.12, 14, false);
		n += cmdParticle(mc, p2, rng, x, y + 3.0, z, 3.0, 5.0, 3.0, 0.1, 10, false);
		n += cmdParticle(mc, p3, rng, x, y + 2.0, z, 3.0, 5.0, 3.0, 0.1, 10, false);
		n += cmdParticle(mc, smoke2, rng, x, y + 8.0, z, 8.0, 10.0, 8.0, 0.06, 22, false);
		n += cmdParticle(mc, smoke3, rng, x, y + 18.0, z, 10.0, 6.0, 10.0, 0.05, 16, false);
		n += cmdParticle(mc, scorched, rng, x, y + 1.0, z, 8.0, 1.0, 8.0, 0.15, 18, false);
		for (int i = 0; i < 18; i++) {
			n += cmdParticle(mc, p1, rng,
					x + Mth.nextDouble(rng, -1, 1) * 12,
					y + Mth.nextDouble(rng, 0, 16),
					z + Mth.nextDouble(rng, -1, 1) * 12,
					0, 8, 0, 0.1, 0, false);
		}
		return n;
	}

	/** 复刻 {@code Nuke_dynamite_explodeProcedure} 的 /particle 语义（含 speed/count）。 */
	private static int spawnNukeEngineParticles(Minecraft mc, double x, double y, double z, RandomSource rng) {
		int n = 0;
		SimpleParticleType p1 = MianbaosModernwarfareModParticleTypes.NUKEEXPLOSION_1.get();
		SimpleParticleType p2 = MianbaosModernwarfareModParticleTypes.NUKEEXPLOSION_2.get();
		SimpleParticleType p3 = MianbaosModernwarfareModParticleTypes.NUKEEXPLOSION_3.get();
		SimpleParticleType smoke1 = MianbaosModernwarfareModParticleTypes.NUKESMOKE_1.get();
		SimpleParticleType smoke2 = MianbaosModernwarfareModParticleTypes.NUKESMOKE_2.get();
		SimpleParticleType smoke3 = MianbaosModernwarfareModParticleTypes.NUKESMOKE_3.get();
		SimpleParticleType rotor = ModParticles.ROTOR_DUST.get();
		SimpleParticleType scorched = MianbaosModernwarfareModParticleTypes.SCORCHEDSTONESMOKEPARTICLE.get();
		n += cmdParticle(mc, ParticleTypes.EXPLOSION_EMITTER, rng, x, y + 1.0, z, 1.5, 0.8, 1.5, 0, 3);
		n += cmdParticle(mc, p1, rng, x, y + 1.0, z, 5.0, 8.0, 5.0, 0.12, 10);
		n += cmdParticle(mc, p2, rng, x, y + 3.0, z, 4.0, 6.0, 4.0, 0.1, 8);
		n += cmdParticle(mc, p3, rng, x, y + 2.0, z, 4.0, 6.0, 4.0, 0.1, 8);
		n += cmdParticle(mc, smoke2, rng, x, y + 10.0, z, 10.0, 12.0, 10.0, 0.06, 18);
		for (int i = 0; i < 110; i++) {
			n += cmdParticle(mc, p1, rng,
					x + Mth.nextDouble(rng, -1, 1) * 28,
					y - 5 + Mth.nextDouble(rng, -0.5, 0.8) * 28,
					z + Mth.nextDouble(rng, -1, 1) * 28,
					0, 15, 0, 0.1, 0);
			n += cmdParticle(mc, p3, rng,
					x + Mth.nextDouble(rng, -1, 1) * 16,
					y - 5 + Mth.nextDouble(rng, -0.5, 0.7) * 15,
					z + Mth.nextDouble(rng, -1, 1) * 16,
					0, 13, 0, 0.1, 0);
			n += cmdParticle(mc, p2, rng,
					x + Mth.nextDouble(rng, -1, 1) * 22,
					y + Mth.nextDouble(rng, -2, 8),
					z + Mth.nextDouble(rng, -1, 1) * 22,
					0, 8, 0, 0.12, 0);
		}
		double t = 0;
		for (int i = 0; i < 18; i++) {
			n += cmdParticle(mc, p3, rng,
					x + Mth.nextDouble(rng, -2, 2), y, z + Mth.nextDouble(rng, -2, 2),
					0, t, 0, 0.1, 0);
			t += 1;
		}
		double t2 = 0;
		double t3 = 0;
		for (int i = 0; i < 80; i++) {
			n += cmdParticle(mc, p1, rng,
					x + Mth.nextDouble(rng, -1, 1) * t3,
					(y + 20) - t2,
					z + Mth.nextDouble(rng, -1, 1) * t3,
					0, -1, 0, 0.1, 0);
			t2 += 0.45;
			t3 += 0.55;
		}
		n += cmdParticle(mc, smoke2, rng, x, y + Mth.nextInt(rng, 0, 5), z, 36, -6, 36, 0.12, 120);
		n += cmdParticle(mc, smoke2, rng, x, y + 18, z, 22, -3, 22, 0.08, 80);
		n += cmdParticle(mc, smoke3, rng, x, y + 40, z, 18, 4, 18, 0.06, 70);
		n += cmdParticle(mc, rotor, rng, x, y + 2, z, 28, 2, 28, 0.08, 90);
		n += cmdParticle(mc, scorched, rng, x, y + 1, z, 20, 1, 20, 0.2, 50);
		double angle = 0;
		for (int i = 0; i < 96; i++) {
			double rad = Mth.nextInt(rng, 40, 70);
			double fromX = x + Math.cos(angle) * rad;
			double fromZ = z + Math.sin(angle) * rad;
			n += cmdParticle(mc, smoke1, rng,
					fromX + Mth.nextInt(rng, -8, 8),
					y + 50 + Mth.nextInt(rng, -5, 8),
					fromZ + Mth.nextInt(rng, -8, 8),
					Math.cos(angle) * 12, Mth.nextDouble(rng, -0.25, 0.25), Math.sin(angle) * 12, 0.8, 0);
			n += cmdParticle(mc, smoke1, rng,
					fromX + Mth.nextInt(rng, -8, 8),
					y + 5 + Mth.nextInt(rng, -5, 5),
					fromZ + Mth.nextInt(rng, -8, 8),
					Math.cos(angle) * 18, Mth.nextDouble(rng, -0.25, 0.25), Math.sin(angle) * 18, 0.8, 0);
			n += cmdParticle(mc, smoke3, rng,
					fromX + Mth.nextInt(rng, -6, 6),
					y + 2,
					fromZ + Mth.nextInt(rng, -6, 6),
					Math.cos(angle) * 8, 0.4, Math.sin(angle) * 8, 0.5, 0);
			n += cmdParticle(mc, rotor, rng, fromX, y + 1, fromZ,
					Math.cos(angle) * 6, 0.8, Math.sin(angle) * 6, 0.35, 2);
			angle += 0.06544985;
		}
		return n;
	}

	/** 与近处 ParticleEngine 同数量/同贴图前缀：nukeexplosion_1/2/3 + nukesmoke_2/3。 */
	private static Puff[] sampleNukePuffs(RandomSource rng) {
		List<Puff> out = new ArrayList<>(118);
		for (int i = 0; i < 28; i++) {
			out.add(nukePuff(rng, (rng.nextFloat() * 2f - 1f) * 28f, -5f + rng.nextFloat() * 22f,
					(rng.nextFloat() * 2f - 1f) * 28f, 50f, 1200, "nukeexplosion_1_", 85, 15));
		}
		for (int i = 0; i < 24; i++) {
			out.add(nukePuff(rng, (rng.nextFloat() * 2f - 1f) * 18f, 8f + rng.nextFloat() * 28f,
					(rng.nextFloat() * 2f - 1f) * 18f, 50f, 1200, "nukeexplosion_1_", 85, 15));
		}
		for (int i = 0; i < 16; i++) {
			out.add(nukePuff(rng, (rng.nextFloat() * 2f - 1f) * 22f, rng.nextFloat() * 8f,
					(rng.nextFloat() * 2f - 1f) * 22f, 15f, 400, "nukeexplosion_2_", 85, 5));
		}
		for (int i = 0; i < 18; i++) {
			out.add(nukePuff(rng, (rng.nextFloat() * 2f - 1f) * 16f, -5f + rng.nextFloat() * 12f,
					(rng.nextFloat() * 2f - 1f) * 16f, 50f, 1400, "nukeexplosion_3_", 85, 20));
		}
		for (int i = 0; i < 20; i++) {
			out.add(nukePuff(rng, (rng.nextFloat() * 2f - 1f) * 22f, 8f + rng.nextFloat() * 18f,
					(rng.nextFloat() * 2f - 1f) * 22f, 100f, 1500, "nukesmoke_2_", 30, 50));
		}
		for (int i = 0; i < 12; i++) {
			out.add(nukePuff(rng, (rng.nextFloat() * 2f - 1f) * 18f, 28f + rng.nextFloat() * 16f,
					(rng.nextFloat() * 2f - 1f) * 18f, 25f, 600, "nukesmoke_3_", 53, 20));
		}
		double angle = 0;
		for (int i = 0; i < 48; i++) {
			float rad = 40f + rng.nextInt(31);
			float fx = (float) (Math.cos(angle) * rad);
			float fz = (float) (Math.sin(angle) * rad);
			out.add(nukePuff(rng, fx + rng.nextInt(17) - 8, 5f + rng.nextInt(11) - 5,
					fz + rng.nextInt(17) - 8, 40f, 1500, "nukesmoke_1_", 30, 50));
			out.add(nukePuff(rng, fx + rng.nextInt(13) - 6, 2f,
					fz + rng.nextInt(13) - 6, 25f, 600, "nukesmoke_3_", 53, 20));
			angle += 0.1308997;
		}
		return out.toArray(Puff[]::new);
	}

	private static Puff nukePuff(RandomSource rng, float ox, float oy, float oz, float half, int life,
	                             String prefix, int frames, int ageDiv) {
		return new Puff(ox, oy, oz, half, life, prefix, frames, ageDiv, rng.nextInt(Math.max(1, frames)));
	}

	/** 椭球（原粒子引擎）叠半球（原命令粒子），只采样一次。 */
	private static Puff[] sampleFireCloud(byte kind, RandomSource rng) {
		List<Puff> out = new ArrayList<>(1400);
		int hR;
		int vR;
		double inner;
		double lSp;
		double sSp;
		if (kind == WeaponSpectacle.LARGE || kind == WeaponSpectacle.HANGDAN) {
			hR = 7;
			vR = 12;
			inner = 4;
			lSp = 0.5;
			sSp = 0.25;
		} else if (kind == WeaponSpectacle.MEDIUM) {
			hR = 6;
			vR = 9;
			inner = 2;
			lSp = 0.5;
			sSp = 0.5;
		} else {
			hR = 3;
			vR = 5;
			inner = 0;
			lSp = 0.25;
			sSp = 0.25;
		}
		double h2 = (double) (hR * hR);
		double v2 = (double) (vR * vR);
		for (int i = 0; i < vR; i++) {
			for (int xi = -hR; xi <= hR; xi++) {
				for (int zi = -hR; zi <= hR; zi++) {
					double distanceSq = (xi * xi) / h2 + (i * i) / v2 + (zi * zi) / h2;
					if (distanceSq > 1.0) continue;
					if (inner > 0 && Math.sqrt((double) (xi * xi + zi * zi)) < inner) continue;
					float ox = xi + Mth.nextInt(rng, -1, 1);
					float oy = i + Mth.nextInt(rng, -1, 1);
					float oz = zi + Mth.nextInt(rng, -1, 1);
					boolean large = rng.nextFloat() < 0.7f;
					addFirePuff(out, rng, ox, oy, oz, large, large ? lSp : sSp);
				}
			}
		}
		int hemiH = kind == WeaponSpectacle.LARGE || kind == WeaponSpectacle.HANGDAN ? 4 : kind == WeaponSpectacle.MEDIUM ? 3 : 2;
		int hemiV = kind == WeaponSpectacle.LARGE || kind == WeaponSpectacle.HANGDAN ? 5 : kind == WeaponSpectacle.MEDIUM ? 4 : 3;
		if (hemiH > 0 && hemiV > 0) {
			double hh = (double) (hemiH * hemiH);
			double hv = (double) (hemiV * hemiV);
			for (int i = 0; i < hemiV; i++) {
				for (int xi = -hemiH; xi <= hemiH; xi++) {
					for (int zi = -hemiH; zi <= hemiH; zi++) {
						double distanceSq = (xi * xi) / hh + (i * i) / hv + (zi * zi) / hh;
						if (distanceSq > 1.0) continue;
						float ox = xi + (float) Mth.nextDouble(rng, -1, 1);
						float oy = i + (float) Mth.nextDouble(rng, -1, 1);
						float oz = zi + (float) Mth.nextDouble(rng, -1, 1);
						double roll = rng.nextDouble();
						if (roll < 0.35) {
							addFirePuff(out, rng, ox, oy, oz, true, 0.5);
						} else if (roll < 0.675) {
							addFirePuff(out, rng, ox, oy, oz, false, 0.5);
						}
					}
				}
			}
		}
		return out.toArray(Puff[]::new);
	}

	private static void addFirePuff(List<Puff> out, RandomSource rng, float ox, float oy, float oz,
	                                boolean large, double speed) {
		float vx = (float) (rng.nextGaussian() * speed * 0.25);
		float vy = (float) (rng.nextGaussian() * speed * 0.25);
		float vz = (float) (rng.nextGaussian() * speed * 0.25);
		float half = (large ? 2.2f : 1.7f) * (0.85f + rng.nextFloat() * 0.3f);
		int life = large
				? Math.max(40, 340 + rng.nextInt(41) - 20)
				: Math.max(40, 110 + rng.nextInt(21) - 10);
		int frames = large ? LARGE_FRAMES : SMALL_FRAMES;
		out.add(new Puff(ox, oy, oz, half, life,
				large ? "explosionlarge_" : "explosionsmall_",
				frames, large ? 3 : 1, rng.nextInt(frames), vx, vy, vz, true));
	}

	private static Puff[] samplePuffs(byte kind, RandomSource rng, int cap) {
		float rH;
		float rV;
		float inner;
		float largeChance;
		if (kind == WeaponSpectacle.LARGE || kind == WeaponSpectacle.HANGDAN) {
			rH = 8f;
			rV = 12f;
			inner = 2.5f;
			largeChance = 0.7f;
		} else if (kind == WeaponSpectacle.MEDIUM) {
			rH = 5f;
			rV = 8f;
			inner = 1.4f;
			largeChance = 0.55f;
		} else {
			rH = 3.2f;
			rV = 4.5f;
			inner = 0.7f;
			largeChance = 0.28f;
		}
		List<Puff> out = new ArrayList<>(cap);
		int guard = 0;
		while (out.size() < cap && guard++ < cap * 8) {
			float xi = (rng.nextFloat() * 2f - 1f) * rH;
			float zi = (rng.nextFloat() * 2f - 1f) * rH;
			float yi = rng.nextFloat() * rV;
			float nx = xi / rH;
			float ny = yi / rV;
			float nz = zi / rH;
			if (nx * nx + ny * ny + nz * nz > 1f) continue;
			if (Math.sqrt(xi * xi + zi * zi) < inner) continue;
			boolean large = rng.nextFloat() < largeChance;
			float base = large ? 0.2f * 22f : 0.2f * 17f;
			float jitter = 0.85f + rng.nextFloat() * 0.3f;
			int life = large
					? 320 + rng.nextInt(41) - 20
					: 100 + rng.nextInt(21) - 10;
			int frames = large ? LARGE_FRAMES : SMALL_FRAMES;
			out.add(new Puff(xi, yi, zi, base * jitter, Math.max(40, life),
					large ? "explosionlarge_" : "explosionsmall_",
					frames, large ? 3 : 1, rng.nextInt(frames)));
		}
		return out.toArray(Puff[]::new);
	}

	private static void playBoom(Minecraft mc, byte kind, double x, double y, double z, double dist, double range) {
		float falloff = (float) Mth.clamp(1.4 * (1.0 - dist / Math.max(64.0, range)), 0.28, 1.45);
		switch (kind) {
			case WeaponSpectacle.NUKE -> {
				playAttenNone(mc, MianbaosModernwarfareModSounds.NUKE_EXPLODE.get(), falloff, 0.82f, x, y, z);
				playAttenNone(mc, MianbaosModernwarfareModSounds.EXPLODE_FAR_SOUND4.get(),
						falloff * 0.95f, 0.75f, x, y, z);
			}
			case WeaponSpectacle.LARGE, WeaponSpectacle.HANGDAN -> {
				playAttenNone(mc, MianbaosModernwarfareModSounds.BOMB_EXPLODE_3.get(), falloff, 0.88f, x, y, z);
				playAttenNone(mc, MianbaosModernwarfareModSounds.EXPLODE_FAR_SOUND4.get(),
						falloff * 1.05f, 0.72f, x, y, z);
			}
			case WeaponSpectacle.JDAM -> playAttenNone(mc,
					dist < 128 ? ModSounds.JDAM_EXPLODE_NEAR.get() : ModSounds.JDAM_EXPLODE_FAR.get(),
					falloff, 1.0f, x, y, z);
			case WeaponSpectacle.MEDIUM -> {
				playAttenNone(mc, ModSounds.MISSILE_EXPLODE.get(), falloff, 0.92f, x, y, z);
				playAttenNone(mc, ModSounds.JDAM_EXPLODE_FAR.get(), falloff * 1.1f, 0.85f, x, y, z);
				playAttenNone(mc, MianbaosModernwarfareModSounds.EXPLODE_FAR_SOUND3.get(),
						falloff * 0.9f, 0.78f, x, y, z);
			}
			default -> {
				playAttenNone(mc, ModSounds.MISSILE_EXPLODE.get(), falloff * 0.92f, 1.05f, x, y, z);
				playAttenNone(mc, MianbaosModernwarfareModSounds.EXPLODE_FAR_SOUND3.get(),
						falloff, 0.88f, x, y, z);
			}
		}
	}

	private static void playAttenNone(Minecraft mc, SoundEvent snd, float vol, float pitch,
	                                  double x, double y, double z) {
		if (snd == null || mc.getSoundManager() == null) return;
		mc.getSoundManager().play(new SimpleSoundInstance(
				snd.getLocation(),
				SoundSource.WEATHER,
				vol,
				pitch,
				RandomSource.create(),
				false,
				0,
				net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE,
				x, y, z,
				false
		));
	}

	private static float savedFogStart = Float.NaN;
	private static float savedFogEnd;

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase == TickEvent.Phase.START) {
			FarParticleCull.restoreForSimulate();
			return;
		}
		if (Minecraft.getInstance().isPaused()) return;
		stepFireClouds();
	}

	private static void stepFireClouds() {
		for (int i = 0; i < BURSTS.size(); i++) {
			Burst b = BURSTS.get(i);
			if (b.kind == WeaponSpectacle.NUKE || b.puffs == null) continue;
			for (Puff p : b.puffs) {
				if (!p.drift) continue;
				p.vy += 0.0004f;
				p.ox += p.vx;
				p.oy += p.vy;
				p.oz += p.vz;
				p.vx *= 0.98f;
				p.vy *= 0.98f;
				p.vz *= 0.98f;
			}
		}
	}

	@SubscribeEvent
	public static void onRenderTick(TickEvent.RenderTickEvent event) {
		if (event.phase != TickEvent.Phase.START) return;
		if (!FarParticleCull.needDeepFar()) return;
		FarParticleCull.captureAndPull(Minecraft.getInstance());
	}

	/** 断线/退档：丢弃全部蘑菇云，避免远雾被强制拉远到新存档。 */
	public static void clearAll() {
		BURSTS.clear();
	}

	/** 丢弃过期、他维度、或 gameTime 倒退（换档）的爆点；否则永不过期且远雾一直被拉到 1e6。 */
	private static void pruneBursts(Minecraft mc) {
		if (BURSTS.isEmpty()) return;
		if (mc.level == null) {
			BURSTS.clear();
			return;
		}
		long now = mc.level.getGameTime();
		ResourceKey<Level> dim = mc.level.dimension();
		Iterator<Burst> it = BURSTS.iterator();
		while (it.hasNext()) {
			Burst b = it.next();
			if (b.dim != dim || now < b.startGameTime || now - b.startGameTime > b.life) it.remove();
		}
	}

	@SubscribeEvent(priority = EventPriority.LOW)
	public static void onRender(RenderLevelStageEvent event) {
		if (ShaderPipelineCompat.shadowPass()) return;
		if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
			pruneBursts(Minecraft.getInstance());
		}
		boolean deep = FarParticleCull.needDeepFar() || !BURSTS.isEmpty();
		if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS && deep && !ShaderPipelineCompat.packInUse()) {
			savedFogStart = RenderSystem.getShaderFogStart();
			savedFogEnd = RenderSystem.getShaderFogEnd();
			RenderSystem.setShaderFogStart(1.0e6f);
			RenderSystem.setShaderFogEnd(1.0e6f + 64.0f);
			return;
		}
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
		if (!BURSTS.isEmpty() && FAR_MESH.tryEnter()) {
            try (WorldRenderState state = new WorldRenderState(false)) {
                drawFarBursts(event);
            } finally {
                FAR_MESH.exit();
            }
        }
		if (!Float.isNaN(savedFogStart)) {
			RenderSystem.setShaderFogStart(savedFogStart);
			RenderSystem.setShaderFogEnd(savedFogEnd);
			savedFogStart = Float.NaN;
		}
	}

	/**
	 * 粒子通道刚结束：主 FBO 深度里已有地形和 VS 船体。
	 * 必须跟世界同一套投影并开深度测试，否则会透过甲板看见爆心贴图。
	 * 仍用自有 {@link #FAR_MESH}，禁止全局 Tesselator。
	 */
	private static void drawFarBursts(RenderLevelStageEvent event) {
		if (BURSTS.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;

		long now = mc.level.getGameTime();
		pruneBursts(mc);
		if (BURSTS.isEmpty()) return;

		Vec3 camPos = event.getCamera().getPosition();
		float far = farClip(mc);
		drawCloudBursts(event, camPos, now, far);

		if (FarParticleCull.needDeepFar() || WeatherParticlePass.active()) return;

		camPos = event.getCamera().getPosition();
		boolean anyFar = false;
		for (Burst b : BURSTS) {
			if (b.kind != WeaponSpectacle.NUKE) continue;
			double dx = b.x - camPos.x;
			double dy = b.y - camPos.y;
			double dz = b.z - camPos.z;
			double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (d > far * 0.70 && d <= WeaponSpectacle.rangeOf(b.kind)) {
				anyFar = true;
				break;
			}
		}
		if (!anyFar) return;

		if (!ShaderPipelineCompat.packInUse()) mc.getMainRenderTarget().bindWrite(false);

		PoseStack view = new PoseStack();
		view.mulPose(Axis.XP.rotationDegrees(event.getCamera().getXRot()));
		view.mulPose(Axis.YP.rotationDegrees(event.getCamera().getYRot() + 180.0F));
		var mv = RenderSystem.getModelViewStack();
		mv.pushPose();
		mv.setIdentity();
		mv.mulPoseMatrix(view.last().pose());
		RenderSystem.applyModelViewMatrix();

		float fogStart = RenderSystem.getShaderFogStart();
		float fogEnd = RenderSystem.getShaderFogEnd();
		RenderSystem.setShaderFogStart(1.0e6f);
		RenderSystem.setShaderFogEnd(1.0e6f + 64.0f);
		RenderSystem.enableBlend();
		RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

		try {
			Quaternionf camRot = event.getCamera().rotation();
			for (Burst b : BURSTS) {
				drawBurst(camRot, camPos, b, now, far);
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("[NukeSpectacle] far draw skipped: {}", t.toString());
		} finally {
			FAR_MESH.discardQuiet();
			RenderSystem.depthMask(true);
			RenderSystem.enableDepthTest();
			RenderSystem.enableCull();
			RenderSystem.defaultBlendFunc();
			RenderSystem.setShaderFogStart(fogStart);
			RenderSystem.setShaderFogEnd(fogEnd);
			mv.popPose();
			RenderSystem.applyModelViewMatrix();
		}
	}

	private static void drawCloudBursts(RenderLevelStageEvent event, Vec3 camPos, long now, float far) {
		boolean any = false;
		for (Burst b : BURSTS) {
			if (b.kind != WeaponSpectacle.NUKE) {
				any = true;
				break;
			}
		}
		if (!any) return;
		Minecraft mc = Minecraft.getInstance();
		if (!ShaderPipelineCompat.packInUse()) mc.getMainRenderTarget().bindWrite(false);
		PoseStack view = new PoseStack();
		view.mulPose(Axis.XP.rotationDegrees(event.getCamera().getXRot()));
		view.mulPose(Axis.YP.rotationDegrees(event.getCamera().getYRot() + 180.0F));
		var mv = RenderSystem.getModelViewStack();
		mv.pushPose();
		mv.setIdentity();
		mv.mulPoseMatrix(view.last().pose());
		RenderSystem.applyModelViewMatrix();
		RenderSystem.enableBlend();
		RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		Vector3f right = new Vector3f(1f, 0f, 0f);
		Vector3f up = new Vector3f(0f, 1f, 0f);
		Quaternionf camRot = event.getCamera().rotation();
		right.rotate(camRot);
		up.rotate(camRot);
		Vector3f look = event.getCamera().getLookVector();
		float fov = mc.options.fov().get().floatValue();
		float tanV = (float) Math.tan(Math.toRadians(fov) * 0.5);
		float tanH = tanV * (mc.getWindow().getWidth() / (float) Math.max(1, mc.getWindow().getHeight()));
		try {
			for (Burst b : BURSTS) {
				if (b.kind == WeaponSpectacle.NUKE || b.puffs == null) continue;
				int age = (int) Math.max(0, now - b.startGameTime);
				drawOneCloud(b, camPos, age, far, right, up, look, tanH, tanV);
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("[NukeSpectacle] cloud draw skipped: {}", t.toString());
		} finally {
			FAR_MESH.discardQuiet();
			RenderSystem.depthMask(true);
			RenderSystem.enableDepthTest();
			RenderSystem.enableCull();
			RenderSystem.defaultBlendFunc();
			mv.popPose();
			RenderSystem.applyModelViewMatrix();
		}
	}

	private static void drawOneCloud(Burst b, Vec3 cam, int age, float far,
	                                 Vector3f right, Vector3f up, Vector3f look, float tanH, float tanV) {
		BufferBuilder buf = null;
		for (int pass = 0; pass < 2; pass++) {
			boolean large = pass == 0;
			ResourceLocation tex = large ? LARGE_ATLAS : SMALL_ATLAS;
			String prefix = large ? "explosionlarge_" : "explosionsmall_";
			boolean began = false;
			for (Puff p : b.puffs) {
				if (age >= p.life || !prefix.equals(p.prefix)) continue;
				float wx = (float) (b.x + p.ox - cam.x);
				float wy = (float) (b.y + p.oy - cam.y);
				float wz = (float) (b.z + p.oz - cam.z);
				float fwd = wx * look.x() + wy * look.y() + wz * look.z();
				if (fwd < -p.half) continue;
				float rx = wx * right.x() + wy * right.y() + wz * right.z();
				float uy = wx * up.x() + wy * up.y() + wz * up.z();
				if (Math.abs(rx) > fwd * tanH + p.half) continue;
				if (Math.abs(uy) > fwd * tanV + p.half) continue;
				double dist = Math.sqrt((double) wx * wx + (double) wy * wy + (double) wz * wz);
				if (dist < 0.05 || dist > WeaponSpectacle.rangeOf(b.kind)) continue;
				double pull = dist > far ? Math.min(1.0, (double) far / dist) : 1.0;
				float half = (float) (p.half * pull);
				if (half <= 0.01f) continue;
				int frames = Math.max(1, p.frames);
				int frame = (age / p.ageDiv + p.frameOff) % frames;
				float u0 = frame / (float) frames;
				float u1 = (frame + 1) / (float) frames;
				if (!began) {
					RenderSystem.setShaderTexture(0, tex);
					buf = FAR_MESH.beginWorldTexture(VertexFormat.Mode.QUADS);
					began = true;
				}
				emitBillboard(buf, right, up,
						(float) (wx * pull), (float) (wy * pull), (float) (wz * pull), half, u0, u1);
			}
			if (!began) continue;
			try {
				FAR_MESH.drawIfBuilding();
			} catch (Throwable t) {
				FAR_MESH.discardQuiet();
				throw t;
			}
		}
	}

	private static void emitBillboard(BufferBuilder buf, Vector3f right, Vector3f up,
	                                  float x, float y, float z, float half, float u0, float u1) {
		float rx = right.x() * half;
		float ry = right.y() * half;
		float rz = right.z() * half;
		float ux = up.x() * half;
		float uy = up.y() * half;
		float uz = up.z() * half;
		buf.vertex(x - rx - ux, y - ry - uy, z - rz - uz).uv(u1, 1f).color(255, 255, 255, 255).endVertex();
		buf.vertex(x - rx + ux, y - ry + uy, z - rz + uz).uv(u1, 0f).color(255, 255, 255, 255).endVertex();
		buf.vertex(x + rx + ux, y + ry + uy, z + rz + uz).uv(u0, 0f).color(255, 255, 255, 255).endVertex();
		buf.vertex(x + rx - ux, y + ry - uy, z + rz - uz).uv(u0, 1f).color(255, 255, 255, 255).endVertex();
	}

	private static void drawBurst(Quaternionf camRot, Vec3 cam, Burst b, long now, float far) {
		if (b.kind != WeaponSpectacle.NUKE) return;
		double dx = b.x - cam.x;
		double dy = b.y - cam.y;
		double dz = b.z - cam.z;
		double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
		double range = WeaponSpectacle.rangeOf(b.kind);
		if (dist < 0.05 || dist > range) return;
		if (dist <= far * 0.70) return;
		double pull = Math.min(1.0, (double) far / dist);
		int age = (int) Math.max(0, now - b.startGameTime);
		drawPuffs(camRot, b.puffs, age, pull, (float) (dx * pull), (float) (dy * pull), (float) (dz * pull));
	}

	private static void drawPuffs(Quaternionf camRot, Puff[] puffs, int age, double pull,
	                              float bx, float by, float bz) {
		if (puffs == null || puffs.length == 0) return;
		Map<ResourceLocation, List<Billboard>> byTex = new LinkedHashMap<>();
		for (Puff p : puffs) {
			if (age >= p.life) continue;
			int frames = Math.max(1, p.frames);
			int frame = (age / p.ageDiv + p.frameOff) % frames;
			float half = (float) (p.half * pull);
			if (half <= 0.01f) continue;
			ResourceLocation tex = new ResourceLocation("radaraddon",
					"textures/particle/" + p.prefix + (frame + 1) + ".png");
			byTex.computeIfAbsent(tex, k -> new ArrayList<>())
					.add(new Billboard(bx + (float) (p.ox * pull), by + (float) (p.oy * pull),
							bz + (float) (p.oz * pull), half));
		}
		BufferBuilder buf;
		for (Map.Entry<ResourceLocation, List<Billboard>> e : byTex.entrySet()) {
			if (e.getValue().isEmpty()) continue;
			RenderSystem.setShaderTexture(0, e.getKey());
			buf = FAR_MESH.beginWorldTexture(VertexFormat.Mode.QUADS);
			try {
				for (Billboard q : e.getValue()) {
					emitQuad(buf, camRot, q.ox, q.oy, q.oz, q.half);
				}
				FAR_MESH.drawIfBuilding();
			} catch (Throwable t) {
				FAR_MESH.discardQuiet();
				throw t;
			}
		}
	}

	private static void emitQuad(BufferBuilder buf, Quaternionf camRot, float x, float y, float z, float half) {
		Vector3f[] c = new Vector3f[]{
				new Vector3f(-1f, -1f, 0f),
				new Vector3f(-1f, 1f, 0f),
				new Vector3f(1f, 1f, 0f),
				new Vector3f(1f, -1f, 0f)
		};
		float[] u = {1f, 1f, 0f, 0f};
		float[] v = {1f, 0f, 0f, 1f};
		for (int i = 0; i < 4; i++) {
			c[i].rotate(camRot);
			c[i].mul(half);
			c[i].add(x, y, z);
			buf.vertex(c[i].x(), c[i].y(), c[i].z()).uv(u[i], v[i]).color(255, 255, 255, 255).endVertex();
		}
	}

	private static final class Billboard {
		final float ox, oy, oz, half;

		Billboard(float ox, float oy, float oz, float half) {
			this.ox = ox;
			this.oy = oy;
			this.oz = oz;
			this.half = half;
		}
	}
}
