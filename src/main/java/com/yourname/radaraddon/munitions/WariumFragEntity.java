package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.PlayMessages;

@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class WariumFragEntity extends AbstractArrow implements ItemSupplier {
	private static ItemStack CACHED_ITEM = ItemStack.EMPTY;
	private boolean debris;

	public WariumFragEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(RadarAddonMod.WARIUM_FRAG_ENTITY.get(), world);
		this.pickup = Pickup.DISALLOWED;
	}

	public WariumFragEntity(EntityType<? extends WariumFragEntity> type, Level world) {
		super(type, world);
		this.pickup = Pickup.DISALLOWED;
	}

	public WariumFragEntity(EntityType<? extends WariumFragEntity> type, double x, double y, double z, Level world) {
		super(type, x, y, z, world);
		this.pickup = Pickup.DISALLOWED;
	}

	public WariumFragEntity(EntityType<? extends WariumFragEntity> type, LivingEntity owner, Level world) {
		super(type, owner, world);
		this.pickup = Pickup.DISALLOWED;
	}

	public void setDebris(boolean debris) {
		this.debris = debris;
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public ItemStack getItem() {
		if (CACHED_ITEM.isEmpty()) {
			CACHED_ITEM = new ItemStack(RadarAddonMod.WARIUM_FRAG.get());
		}
		return CACHED_ITEM;
	}

	@Override
	protected ItemStack getPickupItem() {
		return ItemStack.EMPTY;
	}

	@Override
	protected void doPostHurtEffects(LivingEntity entity) {
		super.doPostHurtEffects(entity);
		entity.setArrowCount(entity.getArrowCount() - 1);
	}

	@Override
	public void playerTouch(Player entity) {
	}

	@Override
	protected SoundEvent getDefaultHitGroundSoundEvent() {
		return SoundEvents.DEEPSLATE_BREAK;
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		super.onHitEntity(hit);
		playCrack();
		if (!this.level().isClientSide()) {
			this.discard();
		}
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		super.onHitBlock(hit);
		playCrack();
		if (!this.level().isClientSide()) {
			this.discard();
		}
	}

	private void playCrack() {
		if (this.random.nextInt(6) != 0) return;
		SoundEvent snd = switch (this.random.nextInt(3)) {
			case 0 -> ModSounds.WARIUM_CRACK1.get();
			case 1 -> ModSounds.WARIUM_CRACK2.get();
			default -> ModSounds.WARIUM_CRACK3.get();
		};
		this.level().playSound(null, this.getX(), this.getY(), this.getZ(), snd, SoundSource.NEUTRAL, 0.85F,
				0.85F + this.random.nextFloat() * 0.3F);
	}

	@Override
	public void tick() {
		if (!this.level().isClientSide()) {
			this.discard();
			return;
		}
		super.tick();
		if (this.inGround || this.tickCount > 80) {
			this.discard();
		}
	}

	@Override
	public void addAdditionalSaveData(CompoundTag tag) {
		super.addAdditionalSaveData(tag);
		tag.putBoolean("radar_debris", this.debris);
	}

	@Override
	public void readAdditionalSaveData(CompoundTag tag) {
		super.readAdditionalSaveData(tag);
		this.debris = tag.getBoolean("radar_debris");
	}
}
