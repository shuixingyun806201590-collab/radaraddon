package com.yourname.radaraddon.bread.entity;

import com.yourname.radaraddon.bread.block.BreadHmgAim;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.block.BreadHmgBlock;
import com.yourname.radaraddon.bread.block.BreadHmgGun;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;

/** Invisible seat behind a heavy machine gun. Not saved. */
public class BreadHmgSeatEntity extends Entity implements IEntityAdditionalSpawnData {
	private BlockPos gun = BlockPos.ZERO;

	public BreadHmgSeatEntity(EntityType<? extends BreadHmgSeatEntity> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
	}

	public void setGun(BlockPos pos) { gun = pos.immutable(); }
	public BlockPos gun() { return gun; }

	@Override public void writeSpawnData(FriendlyByteBuf buf) { buf.writeBlockPos(gun); }
	@Override public void readSpawnData(FriendlyByteBuf buf) { gun = buf.readBlockPos(); }

	@Override public void tick() {
		super.tick();
		boolean present = level().getBlockState(gun).getBlock() instanceof BreadHmgBlock;
		if (!level().isClientSide && (getPassengers().isEmpty() || !present)) {
			if (level().getBlockEntity(gun) instanceof BreadHmgGun g) g.setOperator(null);
			discard();
			return;
		}
		if (!present) return;
		Direction facing = level().getBlockState(gun).getValue(BreadHmgBlock.FACING);
		Vec3 built = new Vec3(gun.getX() + 0.5 - facing.getStepX() * 0.9, gun.getY() + com.yourname.radaraddon.bread.block.BreadHmgRules.seatHeight(BreadHmgAim.kind(level(),gun)), gun.getZ() + 0.5 - facing.getStepZ() * 0.9);
		Vec3 at = BreadHmgAim.toWorld(level(), gun, built);
		setPos(at.x, at.y, at.z);
		setDeltaMovement(Vec3.ZERO);
	}

	@Override public boolean shouldBeSaved() { return false; }
	@Override protected void defineSynchedData() {}
	@Override protected void readAdditionalSaveData(CompoundTag tag) { if (tag.contains("Gun")) gun = BlockPos.of(tag.getLong("Gun")); }
	@Override protected void addAdditionalSaveData(CompoundTag tag) { tag.putLong("Gun", gun.asLong()); }
	@Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
	@Override public void move(MoverType type, Vec3 motion) {}
	@Override public boolean isPickable() { return false; }
}
