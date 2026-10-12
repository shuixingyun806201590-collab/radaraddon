package com.yourname.radaraddon.munitions.big_cannon;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonProjectileBlockEntity;

import java.util.List;
import java.util.UUID;

/**
 * 登陆仓穿甲层数 + 乘座绑定 id。顶层类，禁止内部类型。
 */
public class NavalLandingPodBlockEntity extends BigCannonProjectileBlockEntity {

	private int pen = 1;
	private UUID podId;

	public NavalLandingPodBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	public int getPen() {
		return NavalLandingPodOps.clampPen(this.pen);
	}

	public void setPen(int layers) {
		this.pen = NavalLandingPodOps.clampPen(layers);
		this.notifyUpdate();
	}

	public int cyclePen() {
		int next = this.getPen() >= NavalLandingPodOps.MAX_PEN ? 1 : this.getPen() + 1;
		this.setPen(next);
		return next;
	}

	public UUID getPodId() {
		return this.ensureId();
	}

	public UUID ensureId() {
		if (this.podId == null) {
			this.podId = UUID.randomUUID();
			this.setChanged();
		}
		return this.podId;
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.putInt("PenLayers", this.getPen());
		tag.putUUID("PodId", this.ensureId());
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		this.pen = NavalLandingPodOps.clampPen(tag.getInt("PenLayers"));
		if (tag.hasUUID("PodId")) {
			this.podId = tag.getUUID("PodId");
		}
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		super.addToGoggleTooltip(tooltip, isPlayerSneaking);
		tooltip.add(Component.translatable("message.radaraddon.naval_landing_pod.pen", this.getPen()));
		return true;
	}
}
