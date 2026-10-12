package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 发动机：中段 / 末端加速度。未配置时均为 1。
 */
public class OrdinanceEngineBlockEntity extends BlockEntity implements MenuProvider {

	public static final String NBT_MID = "ord_mid_acc";
	public static final String NBT_TERM = "ord_term_acc";
	public static final float MIN = 0.25F;
	public static final float MAX = 4.0F;

	private float midAccel = OrdinanceBuild.DEFAULT_ACCEL;
	private float termAccel = OrdinanceBuild.DEFAULT_ACCEL;

	public OrdinanceEngineBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.ORDINANCE_ENGINE_BE.get(), pos, state);
	}

	public float midAccel() {
		return midAccel;
	}

	public float termAccel() {
		return termAccel;
	}

	public void apply(float mid, float term) {
		this.midAccel = Mth.clamp(mid, MIN, MAX);
		this.termAccel = Mth.clamp(term, MIN, MAX);
		setChanged();
		if (level != null && !level.isClientSide()) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.putFloat(NBT_MID, midAccel);
		tag.putFloat(NBT_TERM, termAccel);
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		if (tag.contains(NBT_MID)) {
			midAccel = Mth.clamp(tag.getFloat(NBT_MID), MIN, MAX);
		}
		if (tag.contains(NBT_TERM)) {
			termAccel = Mth.clamp(tag.getFloat(NBT_TERM), MIN, MAX);
		}
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag() {
		return this.saveWithFullMetadata();
	}

	@Override
	public Component getDisplayName() {
		return Component.translatable("block.radaraddon.ordinance_thruster");
	}

	@Override
	public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
		return new com.yourname.radaraddon.menu.OrdinanceEngineMenu(id, inv, worldPosition);
	}
}
