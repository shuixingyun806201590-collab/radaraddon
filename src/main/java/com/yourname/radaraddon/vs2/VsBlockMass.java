package com.yourname.radaraddon.vs2;

import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import kotlin.Triple;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import org.valkyrienskies.core.apigame.world.chunks.BlockType;
import org.valkyrienskies.mod.common.BlockStateInfo;
import org.valkyrienskies.mod.common.BlockStateInfoProvider;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.physics_api.voxel.Lod1LiquidBlockState;
import org.valkyrienskies.physics_api.voxel.Lod1SolidBlockState;

/**
 * IB-1 VS 方块质量提供器（顶层类，只由 {@link VsPhysics#registerBlockMass} 注册）：按方块<b>状态</b>给质量（VS 数据包 {@code vs_mass}
 * 只能按方块 / 标签）。优先级 {@link #PRIORITY} 高过 VS 数据包（100）：认得的状态给质量，其余 null 交给数据包 / 默认；方块类型默认不管（null）。
 * VS 在 {@code registriesCompleted} 时才排序注册表，模组构造时注册即可（同 VS 自己的 FracturedBlockStateInfoProvider）。
 * GT-1 R3：可选 {@code noShipCollision}——命中的状态在 VS 物理里当空气（船体不拿它跟地形 / 别的船碰；原版实体碰撞照旧），
 * 给"由车轮物理托着"的方块用（巨型负重轮整格、端轮最下一排：方块底贴地，VS 方块碰撞会把 1 格台阶当墙顶死）。
 */
final class VsBlockMass implements BlockStateInfoProvider {
	static final int PRIORITY = 150;
	private final Function<BlockState, Double> mass;
	@Nullable
	private final Predicate<BlockState> noShipCollision;

	private VsBlockMass(Function<BlockState, Double> mass, @Nullable Predicate<BlockState> noShipCollision) {
		this.mass = mass;
		this.noShipCollision = noShipCollision;
	}

	static void register(String id, Function<BlockState, Double> mass) {
		register(id, mass, null);
	}

	static void register(String id, Function<BlockState, Double> mass, @Nullable Predicate<BlockState> noShipCollision) {
		Registry.register(BlockStateInfo.INSTANCE.getREGISTRY(), new ResourceLocation("radaraddon", "mass_" + id), new VsBlockMass(mass, noShipCollision));
	}

	@Override
	public int getPriority() {
		return PRIORITY;
	}

	@Nullable
	@Override
	public Double getBlockStateMass(BlockState state) {
		return mass.apply(state);
	}

	@Nullable
	@Override
	public BlockType getBlockStateType(BlockState state) {
		return noShipCollision != null && noShipCollision.test(state) ? VSGameUtilsKt.getVsCore().getBlockTypes().getAir() : null;
	}

	@Override
	public List<Lod1SolidBlockState> getSolidBlockStates() {
		return List.of();
	}

	@Override
	public List<Lod1LiquidBlockState> getLiquidBlockStates() {
		return List.of();
	}

	@Override
	public List<Triple<Integer, Integer, Integer>> getBlockStateData() {
		return List.of();
	}
}
