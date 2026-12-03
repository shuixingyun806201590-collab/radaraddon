package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.lang.reflect.Field;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 远距真粒子：模拟仍在爆心（才能向上长蘑菇云），只有绘制位置拉进 GPU 远平面。
 * 渲染途中若 tick 把坐标还原到爆心，这一帧会被远平面裁掉，看起来就是闪烁。
 * tick 结束后若仍在渲染，立刻再拉近。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FarParticleCull {
	private static final Map<Particle, FarParticleCullTrack> TRACKS = new WeakHashMap<>();
	/** 反射拉近每粒子每帧；空空齐射曾把这里堆到上千导致掉帧。 */
	private static final int MAX_TRACKS = 192;
	private static final Field X = field("x", "f_107212_");
	private static final Field Y = field("y", "f_107213_");
	private static final Field Z = field("z", "f_107214_");
	private static final Field XO = field("xo", "f_107209_");
	private static final Field YO = field("yo", "f_107210_");
	private static final Field ZO = field("zo", "f_107211_");

	private static volatile boolean inRender;
	private static double lastCx, lastCy, lastCz;
	private static float lastCap = 256f;

	private static volatile int trackCount;

	private FarParticleCull() {}

	public static void mark(Particle p) {
		if (p == null) return;
		mark(p, read(p, X), read(p, Y), read(p, Z));
	}

	public static void mark(Particle p, double x, double y, double z) {
		if (p == null) return;
		synchronized (TRACKS) {
			if (!TRACKS.containsKey(p) && TRACKS.size() >= MAX_TRACKS) return;
			FarParticleCullTrack t = new FarParticleCullTrack();
			t.lx = t.lxo = x;
			t.ly = t.lyo = y;
			t.lz = t.lzo = z;
			t.display = false;
			TRACKS.put(p, t);
			trackCount = TRACKS.size();
		}
	}

	public static boolean skip(Particle p) {
		if (trackCount == 0) return false;
		synchronized (TRACKS) {
			return TRACKS.containsKey(p);
		}
	}

    /** True simulation-space range, even while the legacy draw path has pulled the sprite inward. */
    public static double trueRange(Particle p, net.minecraft.world.phys.Vec3 eye) {
        synchronized (TRACKS) {
            FarParticleCullTrack t=TRACKS.get(p);
            if(t!=null) return Math.sqrt(Math.max(eye.distanceToSqr(t.lx,t.ly,t.lz),eye.distanceToSqr(t.lxo,t.lyo,t.lzo)));
        }
        var b=p.getBoundingBox();
        return Math.sqrt(eye.distanceToSqr((b.minX+b.maxX)*.5,(b.minY+b.maxY)*.5,(b.minZ+b.maxZ)*.5));
    }

	public static boolean needDeepFar() {
		return trackCount != 0;
	}

	/** 粒子 tick 前：回到逻辑坐标，让速度/重力在爆心生效。 */
	public static void restoreForSimulate() {
		if (trackCount == 0) return;
		synchronized (TRACKS) {
			Iterator<Map.Entry<Particle, FarParticleCullTrack>> it = TRACKS.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<Particle, FarParticleCullTrack> e = it.next();
				Particle p = e.getKey();
				if (p == null || !p.isAlive()) {
					it.remove();
					continue;
				}
				restoreOneLocked(p, e.getValue());
			}
			trackCount = TRACKS.size();
		}
	}

	public static void restoreOne(Particle p) {
		if (p == null || trackCount == 0) return;
		synchronized (TRACKS) {
			FarParticleCullTrack t = TRACKS.get(p);
			if (t != null) restoreOneLocked(p, t);
		}
	}

	public static void captureOne(Particle p) {
		if (p == null || trackCount == 0) return;
		synchronized (TRACKS) {
			FarParticleCullTrack t = TRACKS.get(p);
			if (t == null) return;
			if (!p.isAlive()) {
				TRACKS.remove(p);
				trackCount = TRACKS.size();
				return;
			}
			captureOneLocked(p, t);
			if (inRender) pullOneLocked(p, t);
		}
	}

	private static void restoreOneLocked(Particle p, FarParticleCullTrack t) {
		if (!t.display) return;
		p.setPos(t.lx, t.ly, t.lz);
		snap(p, t.lxo, t.lyo, t.lzo);
		t.display = false;
	}

	private static void captureOneLocked(Particle p, FarParticleCullTrack t) {
		t.lxo = read(p, XO);
		t.lyo = read(p, YO);
		t.lzo = read(p, ZO);
		t.lx = read(p, X);
		t.ly = read(p, Y);
		t.lz = read(p, Z);
		t.display = false;
	}

	private static void pullOneLocked(Particle p, FarParticleCullTrack t) {
		double dx = t.lx - lastCx;
		double dy = t.ly - lastCy;
		double dz = t.lz - lastCz;
		double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (dist < 1.0e-4) {
			t.display = true;
			return;
		}
		double pull = dist > lastCap ? lastCap / dist : 1.0;
		p.setPos(lastCx + dx * pull, lastCy + dy * pull, lastCz + dz * pull);
		snap(p, lastCx + (t.lxo - lastCx) * pull, lastCy + (t.lyo - lastCy) * pull, lastCz + (t.lzo - lastCz) * pull);
		t.display = true;
	}

	/** 粒子 tick 后记下逻辑坐标，再按当前相机拉到远平面内供渲染。 */
	public static void captureAndPull(Minecraft mc) {
		if (trackCount == 0) return;
		refreshCamera(mc);
		synchronized (TRACKS) {
			Iterator<Map.Entry<Particle, FarParticleCullTrack>> it = TRACKS.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<Particle, FarParticleCullTrack> e = it.next();
				Particle p = e.getKey();
				if (p == null || !p.isAlive()) {
					it.remove();
					continue;
				}
				FarParticleCullTrack t = e.getValue();
				if (!t.display) captureOneLocked(p, t);
				pullOneLocked(p, t);
			}
			trackCount = TRACKS.size();
		}
	}

	private static void refreshCamera(Minecraft mc) {
		if (mc == null || mc.gameRenderer == null) return;
		var cam = mc.gameRenderer.getMainCamera();
		if (cam == null) return;
		lastCx = cam.getPosition().x;
		lastCy = cam.getPosition().y;
		lastCz = cam.getPosition().z;
		lastCap = mc.gameRenderer.getDepthFar() * 0.62f;
	}

	/** 旧名：渲染前拉进远平面。 */
	public static void pullTowardCamera(Minecraft mc) {
		captureAndPull(mc);
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.START) return;
		restoreForSimulate();
	}

	@SubscribeEvent
	public static void onRenderTick(TickEvent.RenderTickEvent event) {
		if (event.phase == TickEvent.Phase.START) {
			inRender = true;
			if (needDeepFar()) captureAndPull(Minecraft.getInstance());
		} else if (event.phase == TickEvent.Phase.END) {
			inRender = false;
		}
	}

	private static double read(Particle p, Field f) {
		if (f == null) return 0.0;
		try {
			return f.getDouble(p);
		} catch (Throwable t) {
			return 0.0;
		}
	}

	private static void snap(Particle p, double x, double y, double z) {
		try {
			if (XO != null) XO.setDouble(p, x);
			if (YO != null) YO.setDouble(p, y);
			if (ZO != null) ZO.setDouble(p, z);
		} catch (Throwable ignored) {
		}
	}

	private static Field field(String official, String srg) {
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

	public static final float DEEP_FAR = 2500f;
}
