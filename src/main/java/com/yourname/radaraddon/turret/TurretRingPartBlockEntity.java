package com.yourname.radaraddon.turret;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import javax.annotation.Nullable;

/**
 * Companion block entity for each non-master cell of a multi-size turret ring ({@code 2x2..5x5}).
 * Stores relative offset to the master {@link TurretRingBlockEntity} plus cached ring geometry for fast client/server collision.
 */
public class TurretRingPartBlockEntity extends BlockEntity {

	private int masterDx, masterDz;
	private int ringSize = 2;
	private boolean halfHeight;
	private boolean rotorPart;
	private Direction ringFacing = Direction.NORTH;

	public TurretRingPartBlockEntity(BlockPos pos, BlockState state) {
		super(TurretRegistry.RING_PART_BE.get(), pos, state);
	}

	public void configure(BlockPos masterPos, int size, boolean half, Direction facing) {
		this.masterDx = masterPos.getX() - worldPosition.getX();
		this.masterDz = masterPos.getZ() - worldPosition.getZ();
		this.ringSize = size;
		this.halfHeight = half;
		this.rotorPart = false;
		this.ringFacing = facing == null ? Direction.NORTH : facing;
		setChanged();
		if (level != null && !level.isClientSide()) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
		}
	}

	public BlockPos masterPos() {
		return worldPosition.offset(masterDx, 0, masterDz);
	}

	/** Offset of this cell relative to the master block ({@code cell - master}). */
	public int offsetXFromMaster() {
		return -masterDx;
	}

	public int offsetZFromMaster() {
		return -masterDz;
	}

	public int ringSize() {
		return ringSize;
	}

	public void bindRotor(BlockPos masterPos, int size, Direction facing) {
		this.masterDx = masterPos.getX() - worldPosition.getX();
		this.masterDz = masterPos.getZ() - worldPosition.getZ();
		this.ringSize = size;
		this.halfHeight = false;
		this.rotorPart = true;
		this.ringFacing = facing == null ? Direction.NORTH : facing;
		setChanged();
		if (level != null && !level.isClientSide()) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
		}
	}

	public boolean halfHeight() {
		return halfHeight;
	}

	public boolean isRotorPart() {
		return rotorPart;
	}

	public Direction ringFacing() {
		return ringFacing;
	}

	@Nullable
	public TurretRingBlockEntity master() {
		if (level == null) {
			return null;
		}
		BlockPos mp = masterPos();
		if (!level.isLoaded(mp)) {
			return null;
		}
		return level.getBlockEntity(mp) instanceof TurretRingBlockEntity be ? be : null;
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.putInt("MDx", masterDx);
		tag.putInt("MDz", masterDz);
		tag.putInt("RSize", ringSize);
		tag.putBoolean("RHalf", halfHeight);
		tag.putBoolean("RRot", rotorPart);
		tag.putInt("RFac", ringFacing.get2DDataValue());
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		masterDx = tag.getInt("MDx");
		masterDz = tag.getInt("MDz");
		ringSize = Math.max(2, Math.min(5, tag.contains("RSize") ? tag.getInt("RSize") : 2));
		halfHeight = tag.getBoolean("RHalf");
		rotorPart = tag.getBoolean("RRot");
		ringFacing = Direction.from2DDataValue(tag.getInt("RFac"));
	}

	@Override
	public CompoundTag getUpdateTag() {
		CompoundTag tag = super.getUpdateTag();
		saveAdditional(tag);
		return tag;
	}

	@Nullable
	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}
}
