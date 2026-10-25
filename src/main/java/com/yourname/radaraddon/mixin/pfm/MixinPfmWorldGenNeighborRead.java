package com.yourname.radaraddon.mixin.pfm;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 专用服 2026-10-24/25 四次崩溃（同一区块 [575,1355]）：Paladin's Furniture 1.2.1 的桌/柜/沙发等
 * 在 {@code getShape} 里现读邻格方块来算拼接外形。区块生成 SPAWN 阶段刷怪做碰撞检查时，
 * 传进来的是半径 0 的 {@link WorldGenRegion}，区块边上的家具去读隔壁区块 → Canary 抛
 * {@code NullPointerException: No chunk exists}（原版同处抛 "chunk out of bound"），区块永远生成不完，
 * 玩家一上线就再崩。
 * <p>
 * 只在“读的是 WorldGenRegion 且该格不在区域内”这一种原本必崩的情况下当空气返回，
 * 其余调用原样转发：家具在生成期碰撞里按“边上没连接”算一次外形，落地后正常世界里外形照旧。
 * 外部 Mixin：不引用 radaraddon 实现类。目标列表来自 1.2.1 字节码中所有调用
 * {@code BlockGetter.getBlockState} 的类（子类继承这些方法，同样覆盖）。
 * <p>
 * 两个 @Redirect 处理方法<b>必须是实例方法</b>：@Redirect 的处理方法与目标方法的 static 必须一致，1.2.1 里 24 处调用全在
 * 实例方法（getShape、canConnect、isTable 等，无静态调用者，javap 核过），而 {@code method = "*"} 遇到不一致是硬错误，
 * {@code require = 0} 也挡不住。10-25 第一版写成 static，装了 PFM 的客户端在注册方块时
 * {@code InvalidInjectionException: 'static' modifier of handler method does not match target} 启动即崩
 * （FreezerBlock / KitchenCounterBlock）。PFM 升级后若出现静态调用者，要单独给它写一个 static 版并按方法名列出。
 */
@Pseudo
@Mixin(targets = {
		"com.unlikepaladin.pfm.blocks.ArmChairColoredBlock",
		"com.unlikepaladin.pfm.blocks.BasicLampBlock",
		"com.unlikepaladin.pfm.blocks.BasicTableBlock",
		"com.unlikepaladin.pfm.blocks.ClassicNightstandBlock",
		"com.unlikepaladin.pfm.blocks.ClassicTableBlock",
		"com.unlikepaladin.pfm.blocks.DinnerTableBlock",
		"com.unlikepaladin.pfm.blocks.FreezerBlock",
		"com.unlikepaladin.pfm.blocks.FridgeBlock",
		"com.unlikepaladin.pfm.blocks.IronFridgeBlock",
		"com.unlikepaladin.pfm.blocks.KitchenCabinetBlock",
		"com.unlikepaladin.pfm.blocks.KitchenCounterBlock",
		"com.unlikepaladin.pfm.blocks.KitchenCounterOvenBlock",
		"com.unlikepaladin.pfm.blocks.KitchenDrawerBlock",
		"com.unlikepaladin.pfm.blocks.KitchenWallCounterBlock",
		"com.unlikepaladin.pfm.blocks.KitchenWallDrawerBlock",
		"com.unlikepaladin.pfm.blocks.LogTableBlock",
		"com.unlikepaladin.pfm.blocks.ModernDinnerTableBlock",
		"com.unlikepaladin.pfm.blocks.SimpleBunkLadderBlock",
		"com.unlikepaladin.pfm.blocks.SimpleSofaBlock"
}, remap = false)
public abstract class MixinPfmWorldGenNeighborRead {

	@Redirect(method = "*", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/BlockGetter;m_8055_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
			require = 0, remap = false)
	private BlockState radaraddon$srg(BlockGetter getter, BlockPos pos) {
		return radaraddon$read(getter, pos);
	}

	@Redirect(method = "*", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/BlockGetter;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
			require = 0, remap = false)
	private BlockState radaraddon$dev(BlockGetter getter, BlockPos pos) {
		return radaraddon$read(getter, pos);
	}

	@Unique
	private static BlockState radaraddon$read(BlockGetter getter, BlockPos pos) {
		if (getter instanceof WorldGenRegion region
				&& !region.hasChunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()))) {
			return Blocks.AIR.defaultBlockState();
		}
		return getter.getBlockState(pos);
	}
}
