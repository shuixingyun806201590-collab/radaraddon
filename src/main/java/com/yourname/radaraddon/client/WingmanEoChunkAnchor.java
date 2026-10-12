package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.lang.reflect.Method;

/**
 * 僚机光电：镜头必须留在吊舱。区块编译原点另算（玩家世界坐标）。
 * 禁止把主相机挪到玩家身上再交给 Embeddium {@code update}——它会把该位置存成绘制原点。
 * 顶层类，禁止做成内部类。
 */
@OnlyIn(Dist.CLIENT)
public final class WingmanEoChunkAnchor {

	private static Method setPos3;
	private static Method setPosVsVec;
	private static Method setPosVs3;

	private WingmanEoChunkAnchor() {}

	public static boolean shouldPin() {
		if (!LaserPodClientController.isActive()) return false;
		if (LaserPodClientController.wingmanEntityId == 0) return false;
		Minecraft mc = Minecraft.getInstance();
		return mc != null && mc.player != null && mc.level != null;
	}

	public static Vec3 compileOrigin() {
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.level == null) return null;
		LocalPlayer p = mc.player;
		if (p == null) return null;
		double x = p.getX();
		double y = p.getEyeY();
		double z = p.getZ();
		try {
			Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, BlockPos.containing(p.position()));
			if (ship != null) {
				Vec3 world = VS2ReflectionHelper.shipyardPosToWorld(ship, x, y, z);
				if (world != null && Double.isFinite(world.x) && Double.isFinite(world.z)) {
					return world;
				}
			}
		} catch (Throwable ignored) {
		}
		return new Vec3(x, y, z);
	}

	public static void setWorldPos(Camera camera, double x, double y, double z) {
		if (camera == null) return;
		try {
			if (setPosVsVec == null) {
				try {
					setPosVsVec = camera.getClass().getMethod("setPositionVS", Vec3.class);
				} catch (Throwable ignored) {
					setPosVsVec = null;
				}
			}
			if (setPosVsVec != null) {
				setPosVsVec.invoke(camera, new Vec3(x, y, z));
				return;
			}
		} catch (Throwable ignored) {
		}
		try {
			if (setPosVs3 == null) {
				try {
					setPosVs3 = camera.getClass().getMethod("setPositionVS", double.class, double.class, double.class);
				} catch (Throwable ignored) {
					setPosVs3 = null;
				}
			}
			if (setPosVs3 != null) {
				setPosVs3.invoke(camera, x, y, z);
				return;
			}
		} catch (Throwable ignored) {
		}
		try {
			if (setPos3 == null) {
				setPos3 = Camera.class.getDeclaredMethod("setPosition", double.class, double.class, double.class);
				setPos3.setAccessible(true);
			}
			setPos3.invoke(camera, x, y, z);
		} catch (Throwable ignored) {
		}
	}
}
