package com.yourname.radaraddon.ops;

import com.yourname.radaraddon.magazine.MagazineCbcProjectileHits;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 安静丢掉已加载维里所有 CBC / CBCMS 飞行弹。不拆炮座 Contraption，不碰 radaraddon 巨炮/登陆仓。
 * 顶层类，禁止内部 record。
 */
public final class ClearCbcShellsOps {

	private ClearCbcShellsOps() {}

	public static String run(MinecraftServer server) {
		if (server == null) {
			return "server offline";
		}
		Map<String, Integer> byType = new LinkedHashMap<>();
		int total = 0;
		for (ServerLevel level : server.getAllLevels()) {
			if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
				continue;
			}
			List<Entity> hit = new ArrayList<>();
			for (Entity e : level.getAllEntities()) {
				if (isCbcOrCbcmsShell(e)) {
					hit.add(e);
				}
			}
			for (Entity e : hit) {
				if (e == null || e.isRemoved()) {
					continue;
				}
				String key = typeKey(e);
				byType.merge(key, 1, Integer::sum);
				e.discard();
				total++;
			}
		}
		if (total <= 0) {
			return "cleared 0 CBC/CBCMS shells";
		}
		StringBuilder sb = new StringBuilder();
		sb.append("cleared ").append(total).append(" CBC/CBCMS shells");
		int shown = 0;
		for (Map.Entry<String, Integer> e : byType.entrySet()) {
			if (shown >= 8) {
				sb.append(" ...");
				break;
			}
			sb.append(" | ").append(e.getKey()).append(" ").append(e.getValue());
			shown++;
		}
		return sb.toString();
	}

	public static boolean isCbcOrCbcmsShell(Entity e) {
		if (e == null || !e.isAlive() || e.isRemoved()) {
			return false;
		}
		if (e instanceof Player || e instanceof LivingEntity || e instanceof AbstractMinecart) {
			return false;
		}
		ResourceLocation id = typeId(e);
		if (id != null) {
			String ns = id.getNamespace();
			if ("radaraddon".equals(ns)) {
				return false;
			}
			String path = id.getPath();
			if (path.contains("contraption") || path.contains("carriage") || path.contains("mount")) {
				return false;
			}
			if ("createbigcannons".equals(ns) || "cbcmoreshells".equals(ns) || "cbc_at".equals(ns)) {
				return true;
			}
		}
		if (MagazineCbcProjectileHits.isCbcKineticProjectile(e)) {
			return true;
		}
		String cn = e.getClass().getName();
		if (cn.startsWith("com.yourname.radaraddon.")) {
			return false;
		}
		if (cn.contains("createbigcannons.munitions") || cn.contains("cbcmoreshells")) {
			return cn.contains("Projectile") || cn.contains("munition") || cn.contains("Munition")
					|| cn.contains("Shell") || cn.contains("Shot") || cn.contains("Rocket")
					|| cn.contains("Torpedo");
		}
		return cn.contains("dsvv.cbcat") && cn.contains("Projectile");
	}

	private static ResourceLocation typeId(Entity e) {
		EntityType<?> t = e.getType();
		if (t == null) {
			return null;
		}
		ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(t);
		if (id != null) {
			return id;
		}
		return EntityType.getKey(t);
	}

	private static String typeKey(Entity e) {
		ResourceLocation id = typeId(e);
		if (id != null) {
			return id.toString();
		}
		return e.getClass().getSimpleName();
	}
}
