package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.TargetPointerOps;
import com.yourname.radaraddon.item.LaserPointerOps;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 目标指示方块：IFF / 火力频道 / 照射开关。顶层类，禁止内部 record。
 */
public class TargetPointerBlockEntity extends BlockEntity {

	private int iffCode;
	private int pri = 1;
	private boolean lase;

	public TargetPointerBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.TARGET_POINTER_BE.get(), pos, state);
	}

	public int iffCode() {
		return iffCode;
	}

	public int priority() {
		return TargetPointerOps.clampPri(pri);
	}

	public boolean lase() {
		return lase;
	}

	public void setConfig(int iff, int nextPri, boolean on) {
		this.iffCode = IffRegistry.clamp(iff);
		this.pri = TargetPointerOps.clampPri(nextPri);
		this.lase = on;
		setChanged();
		sync();
	}

	public static void tick(Level level, BlockPos pos, BlockState state, TargetPointerBlockEntity be) {
		if (!(level instanceof ServerLevel sl)) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		boolean powered = sl.hasNeighborSignal(pos);
		TargetPointerOps.laseWorld(sl, pos, state, be, powered);
	}

	private void sync() {
		if (level instanceof ServerLevel sl) {
			sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
		}
	}

	@Override
	public void setRemoved() {
		if (level instanceof ServerLevel sl) {
			TargetPointerOps.stopWorld(sl, worldPosition);
		}
		super.setRemoved();
	}

	@Override
	public CompoundTag getUpdateTag() {
		return saveWithoutMetadata();
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt) {
		CompoundTag tag = pkt.getTag();
		if (tag != null) {
			load(tag);
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.putInt("iff", iffCode);
		tag.putInt("pri", pri);
		tag.putBoolean("lase", lase);
		tag.putInt(LaserPointerOps.NBT_IFF, iffCode);
		tag.putInt(LaserPointerOps.NBT_PRI, pri);
		tag.putBoolean(LaserPointerOps.NBT_ON, lase);
		tag.putString(TargetPointerOps.NBT_CHANNEL, Integer.toString(priority()));
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		if (tag.contains("iff")) {
			iffCode = IffRegistry.clamp(tag.getInt("iff"));
		} else {
			iffCode = IffRegistry.clamp(tag.getInt(LaserPointerOps.NBT_IFF));
		}
		if (tag.contains("pri")) {
			pri = TargetPointerOps.clampPri(tag.getInt("pri"));
		} else if (tag.contains(LaserPointerOps.NBT_PRI)) {
			pri = TargetPointerOps.clampPri(tag.getInt(LaserPointerOps.NBT_PRI));
		} else {
			String ch = tag.getString(TargetPointerOps.NBT_CHANNEL);
			try {
				pri = ch == null || ch.isEmpty() ? 1 : TargetPointerOps.clampPri(Integer.parseInt(ch.trim()));
			} catch (NumberFormatException ignored) {
				pri = 1;
			}
		}
		if (tag.contains("lase")) {
			lase = tag.getBoolean("lase");
		} else {
			lase = tag.getBoolean(LaserPointerOps.NBT_ON);
		}
	}
}
