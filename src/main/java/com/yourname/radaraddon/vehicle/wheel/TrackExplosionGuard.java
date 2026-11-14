package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.RadarAddonMod;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * TR-4 履带不吃爆炸（用户 10-29；WD-1 车轮 / 汽车轮胎 / 起落架机轮同样）：原版 / CBC 爆炸的待拆方块列表里剔除履带格（CBC 不发 Detonate 的旧版本由
 * {@code CbcExplosionHooks.afterExplodeCalculated} 调 {@link #filter}）。本模组自己的爆炸（{@code DestructionExplosion}）不在这里剔：
 * 那边逐格提交时跳过履带格，破甲射流打穿的格按破甲扣履带耐久（{@code WeaponDestructionService.commit}）。GT-1 R1 巨型履带部件格也在
 * {@link TrackArmor#isTrack} 里（拆一格整个部件就没了，永远剔掉）。独立顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class TrackExplosionGuard {
	private TrackExplosionGuard() {}

	@SubscribeEvent(priority = EventPriority.LOW)
	public static void onDetonate(ExplosionEvent.Detonate event) {
		if (event.getExplosion() instanceof com.yourname.radaraddon.destruction.DestructionExplosion) return;
		filter(event.getLevel(), event.getAffectedBlocks());
	}

	/** 从待拆列表里去掉履带格；WD-1 再去掉受保护的车轮格（{@link WheelArmor#protects}；轮子打飞后剩下的支柱照常拆）。 */
	public static void filter(Level level, List<BlockPos> blocks) {
		if (level == null || level.isClientSide || blocks == null || blocks.isEmpty()) return;
		blocks.removeIf(p -> TrackArmor.isTrack(level.getBlockState(p)));
		blocks.removeIf(p -> WheelArmor.protects(level, p));
	}
}
