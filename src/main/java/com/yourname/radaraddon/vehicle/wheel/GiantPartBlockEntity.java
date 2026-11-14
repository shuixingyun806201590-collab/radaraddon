package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.Objects;

/**
 * GT-1 巨型诱导轮 / 悬挂根格（画面：没成形时自己画，成形后由主动轮整条画）。GT-1 R1：记下这条履带的主动轮主块（服务端，主块识别时挂上 / 摘下，
 * 存盘键 {@code GiantMaster}）：挨打 / 扳手修理按它找整条的损伤（{@link GiantParts#master}）。
 */
public class GiantPartBlockEntity extends BlockEntity {
	@Nullable
	private BlockPos master;

	public GiantPartBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.TRACK_GIANT_PART_BE.get(), pos, state);
	}

	@Nullable
	public BlockPos master() {
		return master;
	}

	/** 主块挂上 / 摘下（服务端）。 */
	void assign(@Nullable BlockPos m) {
		if (Objects.equals(m, master)) return;
		master = m == null ? null : m.immutable();
		setChanged();
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		if (master != null) tag.putLong("GiantMaster", master.asLong());
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		master = tag.contains("GiantMaster") ? BlockPos.of(tag.getLong("GiantMaster")) : null;
	}

	@Override
	public AABB getRenderBoundingBox() {
		return new AABB(worldPosition).inflate(4.0);
	}
}
