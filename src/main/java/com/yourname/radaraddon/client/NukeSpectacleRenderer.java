package com.yourname.radaraddon.client;

import com.yourname.radaraddon.dhground.client.FarFxDepth;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.FlightFramePressure;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.level.LevelEvent;
import org.lwjgl.opengl.GL11;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.munitions.WeaponSpectacle;
import com.yourname.radaraddon.network.NukeSpectaclePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.joml.Vector3f;

import java.lang.reflect.Field;


/** Conventional bursts use ParticleEngine. Nuclear blasts share one mesh at all ranges, even under aggressive particle culling. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NukeSpectacleRenderer {

	public static final double VIEW_RANGE = 4000.0;
	/** Embeddium 约在数十格外就拒绝 createParticle；512 内服务端包也会被它丢掉。 */
	private static final double NEAR_PARTICLE_RANGE = 48.0;
    private static final ResourceLocation MATERIAL =
            new ResourceLocation(RadarAddonMod.MOD_ID, "textures/particle/nuclear_front.png");
    private static final Vector3f RIGHT = new Vector3f(), UP = new Vector3f();
    private static final NukeBurst[] BURSTS = new NukeBurst[8];
    private static ClientLevel level;
    private static int count;
	private static final Field PARTICLE_XO = particleField("xo", "f_107209_");
	private static final Field PARTICLE_YO = particleField("yo", "f_107210_");
	private static final Field PARTICLE_ZO = particleField("zo", "f_107211_");

	/** 不用全局 Tesselator：begin 没 end 会把 Xaero/ImmediatelyFast 的 HUD 批次卡死。 */
	private static final ImmediateMeshGuard FAR_MESH = ImmediateMeshGuard.worldColor("far-burst", 65536);

	private NukeSpectacleRenderer() {}

	public static void spawn(NukeSpectaclePacket msg) {
		Minecraft mc = Minecraft.getInstance();
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level) || mc.player == null || msg == null) return;
		double range = WeaponSpectacle.rangeOf(msg.kind);
		double distanceSquared = com.yourname.radaraddon.vs2.VsPhysics.viewerPosition(mc.player).distanceToSqr(msg.x, msg.y, msg.z);
		double dist = Math.sqrt(distanceSquared);
		if (!Double.isFinite(dist)) return;
		if (dist > range && (msg.kind == WeaponSpectacle.NUKE
				|| com.yourname.radaraddon.munition.runtime.net.MunitionSyncPolicy.interval(distanceSquared, true) == 0)) return;
        if (msg.kind == WeaponSpectacle.NUKE) {
            if (mc.level != level) clearAll();
            level = mc.level;
            if (count == BURSTS.length) {
                count--;
                System.arraycopy(BURSTS, 1, BURSTS, 0, count);
            }
            BURSTS[count++] = new NukeBurst(msg.x, msg.y, msg.z, dist, level.getGameTime(), msg.playAudio);
            return;
        }
		if (msg.playAudio && dist <= range) playBoom(mc, msg.kind, msg.x, msg.y, msg.z, dist, range);
		RandomSource rng = RandomSource.create(
				Float.floatToIntBits((float) (msg.x + msg.z)) ^ mc.level.getGameTime());
		boolean farPull = dist >= NEAR_PARTICLE_RANGE;
		// 航弹/导弹火球走粒子引擎。自绘图集云在 Embeddium/Oculus 下画不出来，看起来就像爆炸没了。
		spawnEngineParticles(mc, msg.kind, msg.x, msg.y, msg.z, rng, farPull);
		ParticleWaterDepth.noteBulky();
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

	private static void playBoom(Minecraft mc, byte kind, double x, double y, double z, double dist, double range) {
		float falloff = (float) Mth.clamp(1.4 * (1.0 - dist / Math.max(64.0, range)), 0.28, 1.45);
		switch (kind) {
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
        if (count == 0) return;
        var mc = Minecraft.getInstance();
        if (mc.level != level) { clearAll(); return; }
        if (mc.isPaused()) return;
        int live = 0;
        long now = level.getGameTime();
        for (int i = 0; i < count; i++) {
            NukeBurst b = BURSTS[i];
            long age = now - b.birth;
            if (age < 0 || age >= NukeBurst.LIFE) continue;
            BURSTS[live++] = b;
            if (b.due(age)) NukeAudio.boom(b.volume());
            if (age < 90) updateGround(b, age);
        }
        java.util.Arrays.fill(BURSTS, live, count, null);
        count = live;
    }

    private static void updateGround(NukeBurst b, long age) {
        double r = NukeBurst.radius(age+1);
        for (int i = 0; i < NukeBurst.RAYS; i++) {
            int x = Mth.floor(b.x + NukeBurst.X[i]*r);
            int z = Mth.floor(b.z + NukeBurst.Z[i]*r);
            var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            double dy = chunk == null ? 0 : chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x&15, z&15) + 1 - b.y;
            b.previous[i] = b.floor[i];
            // Bridge gaps in client terrain gradually and keep the front low across roof edges.
            b.floor[i] += Mth.clamp(Mth.clamp(dy, -24, 24) - b.floor[i], -3, 3);
        }
    }

	@SubscribeEvent
	public static void onRenderTick(TickEvent.RenderTickEvent event) {
		if (event.phase != TickEvent.Phase.START) return;
		if (!FarParticleCull.needDeepFar()) return;
		FarParticleCull.captureAndPull(Minecraft.getInstance());
	}

    public static void clearAll() {
        java.util.Arrays.fill(BURSTS, null);
        count = 0;
        level = null;
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() == level) clearAll();
    }

    @SubscribeEvent
    public static void flash(RenderGuiEvent.Post event) {
        if (count == 0) return;
        var mc = Minecraft.getInstance();
        if (mc.level != level || mc.options.hideLightningFlash().get()) return;
        long now = level.getGameTime();
        double flash = 0;
        for (int i = 0; i < count; i++) {
            NukeBurst b = BURSTS[i];
            flash = Math.max(flash, b.flash((now-b.birth) + event.getPartialTick()));
        }
        int alpha = (int) (255 * flash * mc.options.screenEffectScale().get());
        if (alpha > 0) {
            var g = event.getGuiGraphics();
            g.fill(0, 0, g.guiWidth(), g.guiHeight(), (alpha << 24) | 0xfff9e9);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void shake(ViewportEvent.ComputeCameraAngles event) {
        if (count == 0) return;
        var mc = Minecraft.getInstance();
        if (mc.level != level || ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return;
        long now = level.getGameTime();
        double strength = 0, t = 0;
        for (int i = 0; i < count; i++) {
            NukeBurst b = BURSTS[i];
            double age = (now-b.birth) + event.getPartialTick();
            double amplitude = b.shake(age);
            if (amplitude > strength) {
                strength = amplitude;
                t = age - b.arrival;
            }
        }
        if (strength == 0) return;
        strength *= mc.options.damageTiltStrength().get();
        event.setPitch(event.getPitch() + (float) (strength * Math.sin(t*1.93)));
        event.setRoll(event.getRoll() + (float) (.54 * strength * Math.sin(t*2.55)));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRender(RenderLevelStageEvent event) {
        var stage = event.getStage();
        if (stage != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS
                && stage != RenderLevelStageEvent.Stage.AFTER_PARTICLES
                && stage != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (ShaderPipelineCompat.shadowPass()) return;
        // Only the legacy conventional particle path needs a temporary far fog plane.
        if (stage == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            if (FarParticleCull.needDeepFar() && !ShaderPipelineCompat.packInUse() && Float.isNaN(savedFogStart)) {
                savedFogStart = RenderSystem.getShaderFogStart();
                savedFogEnd = RenderSystem.getShaderFogEnd();
                RenderSystem.setShaderFogStart(1.0e6f);
                RenderSystem.setShaderFogEnd(1.0e6f + 64.0f);
            }
            return;
        }
        if (stage == RenderLevelStageEvent.Stage.AFTER_PARTICLES && !Float.isNaN(savedFogStart)) {
            RenderSystem.setShaderFogStart(savedFogStart);
            RenderSystem.setShaderFogEnd(savedFogEnd);
            savedFogStart = Float.NaN;
        }
        if (count == 0 || level != Minecraft.getInstance().level || ParticleWaterDepth.skipFrame()) return;
        boolean late = !ShaderPipelineCompat.packInUse() && FarFxDepth.enabled();
        if (late) FarFxDepth.request();
        if (stage != (late ? RenderLevelStageEvent.Stage.AFTER_LEVEL : RenderLevelStageEvent.Stage.AFTER_PARTICLES)) return;
        if (!FAR_MESH.tryEnter()) return;
        if (late && !FarEffectView.begin(event)) { FAR_MESH.exit(); return; }
        try (WorldRenderState state = new WorldRenderState(false)) {
            if (!late) {
                RenderSystem.getModelViewStack().mulPoseMatrix(event.getPoseStack().last().pose());
                RenderSystem.applyModelViewMatrix();
            }
            drawBursts(event, late && FarFxDepth.available());
        } finally {
            FAR_MESH.discardQuiet();
            FAR_MESH.exit();
            if (late) FarEffectView.end();
        }
    }

    private static void drawBursts(RenderLevelStageEvent event, boolean masked) {
        Minecraft mc = Minecraft.getInstance();
        if (!ShaderPipelineCompat.packInUse()) mc.getMainRenderTarget().bindWrite(false);
        if (masked) FarFxDepth.shader(true, 0);
        else RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, MATERIAL);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShaderFogStart(1.0e6f);
        RenderSystem.setShaderFogEnd(1.0e6f + 64.0f);

        var camera = event.getCamera();
        Vec3 eye = camera.getPosition();
        RIGHT.set(1, 0, 0).rotate(camera.rotation());
        UP.set(0, 1, 0).rotate(camera.rotation());
        Vector3f look = camera.getLookVector();
        long now = level.getGameTime();
        float partial = event.getPartialTick();
        boolean lean = count > 2 || FlightFramePressure.local() > 0 || mc.options.particles().get() == ParticleStatus.MINIMAL;
        double cap = masked ? Double.POSITIVE_INFINITY : mc.gameRenderer.getDepthFar() * .9;
        for (int i = 0; i < count; i++) {
            NukeBurst b = BURSTS[i];
            double age = (now-b.birth) + partial;
            double x = b.x-eye.x, y = b.y-eye.y, z = b.z-eye.z;
            double d2 = x*x+y*y+z*z;
            if (d2 > VIEW_RANGE*VIEW_RANGE || age < 0 || age >= NukeBurst.LIFE) continue;
            if (x*look.x + y*look.y + z*look.z < -980) continue;
            b.gather(age, partial, lean || d2 > 2200*2200);
            b.sort(look.x, look.y, look.z);
            BufferBuilder out = FAR_MESH.beginWorldTexture(VertexFormat.Mode.QUADS);
            for (int k = 0; k < b.count; k++) sprite(out, b, b.order[k], x, y, z, cap, look);
            FAR_MESH.drawIfBuilding();
            if (NukeBurst.wave(age) > 0) {
                out = FAR_MESH.beginWorldTexture(VertexFormat.Mode.QUADS);
                front(out, b, age, partial, x, y, z, cap, lean ? 2 : 1);
                FAR_MESH.drawIfBuilding();
            }
        }
    }

    private static void sprite(BufferBuilder out, NukeBurst b, int k, double dx, double dy, double dz, double cap, Vector3f look) {
        double x = dx+b.px[k], y = dy+b.py[k], z = dz+b.pz[k];
        double axial = x*look.x+y*look.y+z*look.z;
        double size = b.half[k];
        if (axial <= .05) return;
        // A constant plane-depth scale preserves angular size and perspective, including camera roll.
        double scale = Math.min(1, cap/axial);
        x *= scale; y *= scale; z *= scale;
        int rgba = b.tint[k], r = (rgba>>16)&255, g = (rgba>>8)&255, blue = rgba&255;
        int alpha = (int) ((rgba>>>24) * NukeBurst.smooth(0, .45*size, axial));
        if (alpha == 0) return;
        double c = Math.cos(b.spin[k]) * size * scale, s = Math.sin(b.spin[k]) * size * scale;
        double rx = RIGHT.x*c + UP.x*s, ry = RIGHT.y*c + UP.y*s, rz = RIGHT.z*c + UP.z*s;
        double ux = UP.x*c - RIGHT.x*s, uy = UP.y*c - RIGHT.y*s, uz = UP.z*c - RIGHT.z*s;
        float u = (b.tile[k]&3)*.25f, v = (b.tile[k]>>2)*.5f;
        out.vertex(x-rx-ux, y-ry-uy, z-rz-uz).uv(u, v+.5f).color(r,g,blue,alpha).endVertex();
        out.vertex(x-rx+ux, y-ry+uy, z-rz+uz).uv(u, v).color(r,g,blue,alpha).endVertex();
        out.vertex(x+rx+ux, y+ry+uy, z+rz+uz).uv(u+.25f, v).color(r,g,blue,alpha).endVertex();
        out.vertex(x+rx-ux, y+ry-uy, z+rz-uz).uv(u+.25f, v+.5f).color(r,g,blue,alpha).endVertex();
    }

    /** Low rolling white ridge plus a separate, rim-lit hemisphere of condensed vapour. */
    private static void front(BufferBuilder out, NukeBurst b, double age, float partial,
                              double x, double y, double z, double cap, int step) {
        double wave = NukeBurst.wave(age);
        double radius = NukeBurst.radius(age), dome = radius*.59;
        double width = 3.5 + radius*.034;
        for (int i = 0; i < NukeBurst.RAYS; i+=step) {
            int j = i+step;
            for (int side = -1; side <= 1; side+=2) {
                double edge = radius + side*width;
                surface(out, x, y+b.ground(i,partial)+.4, z, i, edge, cap, 0, 0);
                surface(out, x, y+b.ground(j,partial)+.4, z, j, edge, cap, 0, 0);
                surface(out, x, y+b.ground(j,partial)+width*.72, z, j, radius, cap, wave*.91, 1);
                surface(out, x, y+b.ground(i,partial)+width*.72, z, i, radius, cap, wave*.91, 1);
            }
        }
        double opacity = wave * (1 - NukeBurst.smooth(51, 85, age));
        if (opacity <= 0) return;
        int rows = 14 / step;
        for (int row = 0; row < rows; row++) {
            double lo = row * Math.PI / (2*rows), hi = (row+1)*Math.PI / (2*rows);
            double r0 = Math.cos(lo), h0 = Math.sin(lo), r1 = Math.cos(hi), h1 = Math.sin(hi);
            for (int i = 0; i < NukeBurst.RAYS; i+=step) {
                dome(out, x, y, z, i, r0, h0, dome, cap, opacity);
                dome(out, x, y, z, i+step, r0, h0, dome, cap, opacity);
                dome(out, x, y, z, i+step, r1, h1, dome, cap, opacity);
                dome(out, x, y, z, i, r1, h1, dome, cap, opacity);
            }
        }
    }

    private static void dome(BufferBuilder out, double x, double y, double z, int i, double r, double h,
                             double radius, double cap, double opacity) {
        double nx = r*NukeBurst.X[i], nz = r*NukeBurst.Z[i];
        double px = x+radius*nx, py = y+radius*h*.86, pz = z+radius*nz;
        double facing = Math.abs(nx*px + h*py/.86 + nz*pz) / Math.max(1, Math.sqrt(px*px+py*py+pz*pz));
        double rim = 1 - Math.min(1, facing);
        double a = .032 + .37*rim*rim*rim + .145*NukeBurst.smooth(.55,.95,h);
        surface(out, x, py, z, i, r*radius, cap, opacity*a, h);
    }

    private static void surface(BufferBuilder out, double x, double y, double z, int i, double radius,
                                double cap, double opacity, double h) {
        x += radius * NukeBurst.X[i];
        z += radius * NukeBurst.Z[i];
        double p = Math.min(1, cap/Math.max(.01, Math.sqrt(x*x+y*y+z*z)));
        float u = .752f + .246f*i/NukeBurst.RAYS, v = .504f + .492f*(float) h;
        out.vertex(x*p, y*p, z*p).uv(u, v).color(255,247,231,(int)(opacity*255)).endVertex();
    }
}
