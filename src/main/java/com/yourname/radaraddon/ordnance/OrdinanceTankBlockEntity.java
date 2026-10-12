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
 * 油箱当量罐：柴油配额 + 炸药配额之和 ≤ 10000。未配置时按旧中间装药（纯当量、不需注油）。
 */
public class OrdinanceTankBlockEntity extends BlockEntity implements MenuProvider {

	public static final String NBT_CFG = "ord_tank_cfg";
	public static final String NBT_DQ = "ord_diesel_q";
	public static final String NBT_HE = "ord_he_q";
	public static final String NBT_DF = "ord_diesel_f";
	public static final int LEGACY_HE = 5000;

	private boolean configured;
	private int dieselQuota;
	private int heQuota = LEGACY_HE;
	private int dieselFilled;

	public OrdinanceTankBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.ORDINANCE_TANK_BE.get(), pos, state);
	}

	public boolean configured() {
		return configured;
	}

	public int dieselQuota() {
		return configured ? dieselQuota : 0;
	}

	public int heQuota() {
		return configured ? heQuota : LEGACY_HE;
	}

	public int dieselFilled() {
		return configured ? Mth.clamp(dieselFilled, 0, dieselQuota()) : 0;
	}

	public boolean needsFuel() {
		return configured && dieselQuota > 0 && dieselFilled < dieselQuota;
	}

	public boolean canAcceptFuel() {
		if (!configured) {
			return true;
		}
		return dieselQuota > 0 && dieselFilled < dieselQuota;
	}

	public int milli() {
		if (!configured) {
			return 0;
		}
		int q = dieselQuota();
		if (q <= 0) {
			return com.yourname.radaraddon.munition.MunitionLoad.FUEL_MILLI_MAX;
		}
		return Mth.clamp((dieselFilled() * com.yourname.radaraddon.munition.MunitionLoad.FUEL_MILLI_MAX) / q,
				0, com.yourname.radaraddon.munition.MunitionLoad.FUEL_MILLI_MAX);
	}

	public boolean addMilli(int add, int targetPct) {
		if (!configured) {
			applySplit(LEGACY_HE, LEGACY_HE);
		}
		if (dieselQuota <= 0 || add <= 0) {
			return false;
		}
		int tgt = Mth.clamp(targetPct, 0, 100);
		int cap = (dieselQuota * tgt) / 100;
		if (dieselFilled >= cap) {
			return false;
		}
		int units = Math.max(1, (add * dieselQuota) / com.yourname.radaraddon.munition.MunitionLoad.FUEL_MILLI_MAX);
		int next = Math.min(cap, dieselFilled + units);
		if (next == dieselFilled) {
			return false;
		}
		dieselFilled = next;
		setChanged();
		if (level != null && !level.isClientSide()) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
		}
		return true;
	}

	public void applySplit(int diesel, int he) {
		diesel = Mth.clamp(diesel, 0, OrdinanceBuild.TANK_CAP);
		he = Mth.clamp(he, 0, OrdinanceBuild.TANK_CAP);
		if (diesel + he > OrdinanceBuild.TANK_CAP) {
			he = OrdinanceBuild.TANK_CAP - diesel;
		}
		this.configured = true;
		this.dieselQuota = diesel;
		this.heQuota = he;
		this.dieselFilled = Math.min(this.dieselFilled, diesel);
		setChanged();
		if (level != null && !level.isClientSide()) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.putBoolean(NBT_CFG, configured);
		tag.putInt(NBT_DQ, dieselQuota);
		tag.putInt(NBT_HE, heQuota);
		tag.putInt(NBT_DF, dieselFilled);
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		configured = tag.getBoolean(NBT_CFG);
		dieselQuota = tag.getInt(NBT_DQ);
		heQuota = tag.contains(NBT_HE) ? tag.getInt(NBT_HE) : LEGACY_HE;
		dieselFilled = tag.getInt(NBT_DF);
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
		return Component.translatable("block.radaraddon.ordinance_inline_warhead");
	}

	@Override
	public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
		return new com.yourname.radaraddon.menu.OrdinanceTankMenu(id, inv, worldPosition);
	}
}
