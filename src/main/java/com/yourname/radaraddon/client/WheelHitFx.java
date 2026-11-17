package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vehicle.wheel.WheelBlockEntityBase;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * WD-1 车轮 / 汽车轮胎 / 起落架机轮中弹的坐车反馈（客户端）：同步来的轮胎 + 轮毂耐久掉了（{@code WheelBlockEntityBase.noteClientHit}）
 * → 这条船记一次脉冲（按船 id；不复用履带的 {@code TrackDriveState}，纯车轮车没有那张表），坐在这条船上的人镜头抖一下（只动镜头），
 * 每 tick 衰减 × {@link #DECAY}，幅度与频率同履带中弹（{@code TrackDriveFx.camera}）。没有世界（退出 / 换存档）清表、登出清表。独立顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class WheelHitFx {
	/** 船 id → 脉冲（1 = 刚中弹）。 */
	private static final Map<Long, Double> PULSE = new HashMap<>();
	public static final double DECAY = 0.86, GONE_BELOW = 0.01;

	private WheelHitFx() {}

	/** 同步来的耐久掉了：这只轮子所在的船记一次（不在船上的不抖）。 */
	public static void hit(WheelBlockEntityBase be) {
		Level level = be.getLevel();
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		long id = VsPhysics.shipId(VsPhysics.shipAt(level, be.getBlockPos()));
		if (id > 0) PULSE.put(id, 1.0);
	}

	@SubscribeEvent
	public static void clientTick(TickEvent.ClientTickEvent e) {
		if (e.phase != TickEvent.Phase.END) return;
		if (Minecraft.getInstance().level == null) {
			PULSE.clear();
			return;
		}
		PULSE.replaceAll((id, p) -> p * DECAY);
		PULSE.values().removeIf(p -> p < GONE_BELOW);
	}

	@SubscribeEvent
	public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
		PULSE.clear();
	}

	/** 镜头抖动：坐在中弹那条船上（同履带中弹那一份：俯仰 2.5、偏航 × 0.7、横滚 × 0.8，31 / 27 / 23 rad/s）。 */
	@SubscribeEvent
	public static void camera(ViewportEvent.ComputeCameraAngles e) {
		Minecraft mc = Minecraft.getInstance();
		if (PULSE.isEmpty() || mc.player == null || mc.level == null || mc.options.getCameraType().isMirrored()) return;
		Entity v = mc.player.getVehicle();
		if (v == null) return;
		Double p = PULSE.get(VsPhysics.shipId(VsPhysics.shipAt(mc.level, v.blockPosition())));
		if (p == null) return;
		double t = (mc.level.getGameTime() + e.getPartialTick()) * 0.05;
		double hit = p * 2.5 * com.yourname.radaraddon.client.vehcam.VehicleCamRules.HIT_SCALE;   // CAM-1: half (user 11-17)
		e.setPitch((float) (e.getPitch() + hit * Math.sin(t * 31.0)));
		e.setYaw((float) (e.getYaw() + hit * 0.7 * Math.sin(t * 27.0)));
		e.setRoll((float) (e.getRoll() + hit * 0.8 * Math.sin(t * 23.0)));
	}
}
