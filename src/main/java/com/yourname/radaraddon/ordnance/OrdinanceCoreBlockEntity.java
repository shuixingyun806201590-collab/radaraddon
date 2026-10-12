package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.navalfc.NavalFcSlewBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 空 BE：让坐标设置器写的 Forge persistent NBT 能随方块保存。
 */
public class OrdinanceCoreBlockEntity extends BlockEntity {

	public OrdinanceCoreBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.ORDINANCE_CORE_BE.get(), pos, state);
	}

	@Override
	public void onLoad() {
		super.onLoad();
		if (this.level instanceof ServerLevel sl) {
			NavalFcSlewBridge.noteOrdnance(sl, this.worldPosition);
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
}
