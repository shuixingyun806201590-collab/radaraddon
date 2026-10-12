package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.battles.BattleType;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.workers.ShipGenerator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

/**
 * TAOV 海战默认只刷船。700 分以上的战区按约 45% 改从飞机池抽，让高强度空战能刷出。
 * 织进 taov，只引用 taov 类。
 */
@Mixin(value = ShipGenerator.class, remap = false)
public abstract class MixinTaovHighScoreAir {

	private static final int HIGH_SCORE = 700;
	private static final double AIR_CHANCE = 0.45;

	@Redirect(
			method = "battleGeneration",
			at = @At(
					value = "INVOKE",
					target = "Lcom/verr1/taov/util/TaovAISpawningUtils;filterVehicleFromBattleType(Lcom/verr1/taov/foundation/data/battles/BattleType;Ljava/util/List;)Ljava/util/List;"),
			remap = false,
			require = 0)
	private static List radaraddon$highScoreAir(
			BattleType battleType,
			List allAvailableVehicles,
			Vec3 playerPos,
			double seaLevel,
			ServerLevel sLevel,
			TaovPlayerStatsData playerData,
			TaovBattleData battle,
			int serverPlayers) {
		List vehicles = TaovAISpawningUtils.filterVehicleFromBattleType(battleType, allAvailableVehicles);
		if (battle == null || battle.strength < HIGH_SCORE) {
			return vehicles;
		}
		List air = TaovAISpawningUtils.filterVehiclesFromType(allAvailableVehicles, TaovAISpawningUtils.AIRCRAFT);
		if (air == null || air.isEmpty()) {
			return vehicles;
		}
		if (Math.random() < AIR_CHANCE) {
			return air;
		}
		return vehicles;
	}
}
