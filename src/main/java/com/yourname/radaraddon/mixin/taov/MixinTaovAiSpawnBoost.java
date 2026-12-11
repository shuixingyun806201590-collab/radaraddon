package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.unstable.management.AIPool;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.workers.ShipGenerator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.lang.reflect.Method;
import java.util.List;

/**
 * TAOV 战区自然生成关闭；区外沿用 generationGap / playersPerAI 调整。
 * 织进 taov 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = ShipGenerator.class, remap = false)
public abstract class MixinTaovAiSpawnBoost {

	@Unique
	private static Method radar$gapM;
	@Unique
	private static Method radar$playersM;

	@Redirect(method = "onServerTick",
			at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC,
					target = "Lcom/verr1/taov/workers/ShipGenerator;generationGap:I"),
			remap = false, require = 0)
	private static int radaraddon$boostGap() {
		int base = ShipGenerator.generationGap;
		try {
			Object r = radar$gapMethod().invoke(null, base);
			if (r instanceof Integer i) return i;
		} catch (Throwable ignored) {
		}
		return base;
	}

	@Redirect(method = "onServerTick",
			at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC,
					target = "Lcom/verr1/taov/workers/ShipGenerator;playersPerAI:I"),
			remap = false, require = 0)
	private static int radaraddon$morePlayers() {
		int base = ShipGenerator.playersPerAI;
		try {
			Object r = radar$playersMethod().invoke(null, base);
			if (r instanceof Integer i) return i;
		} catch (Throwable ignored) {
		}
		return base;
	}

	/**
	 * SP-1 (user 10-26 "两套独立运行"): the 12-AI world cap must not count the campaign's hulls (CampaignBodies.taovFreeAiWithoutCampaign);
	 * any reflection failure leaves TAOV's own list.
	 */
	@Redirect(method = "onServerTick",
			at = @At(value = "INVOKE", target = "Lcom/verr1/taov/unstable/management/AIPool;listFreeAI()Ljava/util/List;"),
			remap = false, require = 0)
	private static List<Long> radaraddon$freeAiNotCampaign(AIPool pool) {
		List<Long> base = pool.listFreeAI();
		try {
			if (radar$freeM == null) radar$freeM = radar$campaign().getMethod("taovFreeAiWithoutCampaign", List.class);
			Object r = radar$freeM.invoke(null, base);
			if (r instanceof List<?> l) {
				@SuppressWarnings("unchecked") List<Long> out = (List<Long>) l;
				return out;
			}
		} catch (Throwable ignored) {
		}
		return base;
	}

	/** SP-1: the per-player "AI around" caps (1600 blocks Manhattan) do not count campaign hulls (CampaignBodies.campaignHullsAround). */
	@Redirect(method = {"commonGeneration", "bomberGeneration"},
			at = @At(value = "INVOKE", target = "Lcom/verr1/taov/util/TaovAISpawningUtils;getAIShipsAroundCount(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;)I"),
			remap = false, require = 0)
	private static int radaraddon$naturalSpawnCount(ServerLevel level, Vec3 playerPos) {
        if (radaraddon$blocksNatural(level, playerPos)) return Integer.MAX_VALUE;
        return radaraddon$aroundNotCampaign(level, playerPos);
    }

    /** Also check the actual spawn point: a player outside the border can roll a point inside. */
    @Redirect(method = {"commonGeneration", "bomberGeneration"},
            at = @At(value = "INVOKE", target = "Lcom/verr1/taov/util/TaovAISpawningUtils;spawnVehicleFromUnit(Lcom/verr1/taov/blocks/ai_spawner/AIVehicleUnit;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/server/level/ServerLevel;Lcom/verr1/taov/foundation/data/battles/AIVehicleBlackboard;)Lcom/verr1/taov/unstable/management/AISpawnResult;"),
            remap = false, require = 1)
    private static com.verr1.taov.unstable.management.AISpawnResult radaraddon$naturalSpawn(
            com.verr1.taov.blocks.ai_spawner.AIVehicleUnit unit, Vec3 at, ServerLevel level,
            com.verr1.taov.foundation.data.battles.AIVehicleBlackboard board) {
        if (radaraddon$blocksNatural(level, at)) return com.verr1.taov.unstable.management.AISpawnResult.NOT_AVAILABLE;
        return TaovAISpawningUtils.spawnVehicleFromUnit(unit, at, level, board);
    }

    @Unique
    private static boolean radaraddon$blocksNatural(ServerLevel level, Vec3 playerPos) {
        try {
            if (radar$ambientM == null) radar$ambientM = Class.forName(
                    "com.yourname.radaraddon.campaign.CampaignRuntime", true, radar$cl())
                    .getMethod("blocksAmbientSpawn", ServerLevel.class, double.class, double.class);
            return Boolean.TRUE.equals(radar$ambientM.invoke(null, level, playerPos.x, playerPos.z));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot resolve campaign natural-spawn policy", e);
        }
    }

    @Redirect(method = "battleGeneration",
            at = @At(value = "INVOKE", target = "Lcom/verr1/taov/util/TaovAISpawningUtils;getAIShipsAroundCount(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;)I"),
            remap = false, require = 0)
    private static int radaraddon$battleSpawnCount(ServerLevel level, Vec3 playerPos) {
        return radaraddon$aroundNotCampaign(level, playerPos);
    }

    @Unique
    private static int radaraddon$aroundNotCampaign(ServerLevel level, Vec3 playerPos) {
		int base = TaovAISpawningUtils.getAIShipsAroundCount(level, playerPos);
		try {
			if (radar$aroundM == null) radar$aroundM = radar$campaign().getMethod("campaignHullsAround", ServerLevel.class, double.class, double.class);
			Object r = radar$aroundM.invoke(null, level, playerPos.x, playerPos.z);
			if (r instanceof Integer n) return Math.max(0, base - n);
		} catch (Throwable ignored) {
		}
		return base;
	}

	@Unique
	private static Method radar$freeM, radar$aroundM, radar$ambientM;

	@Unique
	private static Class<?> radar$campaign() throws Exception {
		return Class.forName("com.yourname.radaraddon.campaign.CampaignBodies", true, radar$cl());
	}

	@Unique
	private static Method radar$gapMethod() throws Exception {
		if (radar$gapM == null) {
			radar$gapM = radar$ops().getMethod("effectiveGenerationGap", int.class);
		}
		return radar$gapM;
	}

	@Unique
	private static Method radar$playersMethod() throws Exception {
		if (radar$playersM == null) {
			radar$playersM = radar$ops().getMethod("effectivePlayersPerAi", int.class);
		}
		return radar$playersM;
	}

	@Unique
	private static Class<?> radar$ops() throws Exception {
		return Class.forName("com.yourname.radaraddon.ops.ServerOpsControl", true, radar$cl());
	}

	@Unique
	private static ClassLoader radar$cl() {
		try {
			Object inst = net.minecraftforge.fml.ModList.get()
					.getModContainerById("radaraddon")
					.map(net.minecraftforge.fml.ModContainer::getMod)
					.orElse(null);
			if (inst != null) {
				return inst.getClass().getClassLoader();
			}
		} catch (Throwable ignored) {
		}
		return Thread.currentThread().getContextClassLoader();
	}
}
