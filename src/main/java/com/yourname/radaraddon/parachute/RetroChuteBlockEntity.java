package com.yourname.radaraddon.parachute;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * PC-4: the retro chute pack's watch, server only. Packed and on a ship: counts the ticks its ship falls faster than
 * RetroMath.FALL_TRIGGER and, once that has gone on RetroMath.FALL_TICKS, probes the air below every
 * {@link #PROBE_EVERY} ticks (RetroCanopyEntity.airBelow) - enough of it and the canopies come out; a redstone pulse
 * pulls them at once. Deployed, it keeps its canopies' entity: one lost to a reload (it is not saved) while the ship is
 * still in the air is put back, open; down, the canopies cut themselves away and call {@link #spent}. New NBT keys of a
 * new block entity only: Deployed, Canopy, Color. Top-level class.
 */
public class RetroChuteBlockEntity extends BlockEntity {

	/** While falling fast: how often the air below is probed (ticks). */
	static final int PROBE_EVERY = 4;
	private int fastTicks, color = RetroCanopyEntity.DEFAULT_COLOR;
	private boolean deployed, pulse, onShip;
	@Nullable
	private UUID canopy;

	public RetroChuteBlockEntity(BlockPos pos, BlockState state) {
		super(ParachuteRegistry.RETRO_CHUTE_BE.get(), pos, state);
	}

	public static void tick(Level level, BlockPos pos, BlockState state, RetroChuteBlockEntity be) {
		if (level instanceof ServerLevel sl && VsPhysics.isLiveLevel(sl)) {
			be.serverTick(sl, state);
		}
	}

	private void serverTick(ServerLevel level, BlockState state) {
		Object ship = VsPhysics.shipAt(level, worldPosition);
		onShip = ship != null;
		if (state.getValue(RetroChuteBlock.PACKED)) {
			boolean go = pulse && ship != null;
			pulse = false;
			if (ship == null) {
				fastTicks = 0;
				return;
			}
			Vec3 v = VsPhysics.linearVelocity(ship);
			fastTicks = v.y < RetroMath.FALL_TRIGGER ? fastTicks + 1 : 0;
			if (!go && fastTicks >= RetroMath.FALL_TICKS && (fastTicks - RetroMath.FALL_TICKS) % PROBE_EVERY == 0) {
				go = RetroMath.shouldDeploy(fastTicks, RetroCanopyEntity.airBelow(level, ship));
			}
			if (go) {
				deploy(level, state, ship);
			}
			return;
		}
		if (!deployed) {
			return;
		}
		Entity e = canopy == null ? null : level.getEntity(canopy);
		if (e instanceof RetroCanopyEntity && e.isAlive()) {
			return;
		}
		// lost (a reload: it is not saved): still in the air - back, open; down, or no ship - spent
		if (ship != null && RetroCanopyEntity.airBelow(level, ship) > RetroMath.TOUCH + 1.0) {
			canopy = RetroCanopyEntity.deploy(level, ship, worldPosition, color, RetroMath.DEPLOY_TICKS).getUUID();
			setChanged();
		} else {
			spent();
		}
	}

    /** An AI cargo release is already clear of its carrier. Open without waiting for a redstone edge. */
    public boolean openCargo(ServerLevel world, Object ship) {
        BlockState state = getBlockState();
        if (deployed || !state.getValue(RetroChuteBlock.PACKED) || getLevel() != VsPhysics.shipLevel(world,ship)
                || VsPhysics.shipId(VsPhysics.shipAt(getLevel(),worldPosition)) != VsPhysics.shipId(ship)) return false;
        deploy(world,state,ship);
        return canopy != null && world.getEntity(canopy) instanceof RetroCanopyEntity;
    }

	private void deploy(ServerLevel level, BlockState state, Object ship) {
		getLevel().setBlock(worldPosition, state.setValue(RetroChuteBlock.PACKED, false), Block.UPDATE_ALL);
		canopy = RetroCanopyEntity.deploy(level, ship, worldPosition, color, 0).getUUID();
		deployed = true;
		fastTicks = 0;
		setChanged();
	}

	/** A redstone rising edge: pull the canopies on the next tick (packed, on a ship). */
	void pulse() {
		pulse = true;
	}

	/** The canopies are down and cut away (or lost on the ground): the tray stays empty until packed again. */
	void spent() {
		deployed = false;
		canopy = null;
		setChanged();
	}

	/** Packed again with a heavy cargo chute: its dye, if any, is the canopies' colour. */
	void repack(ItemStack chute) {
		color = chute.getItem() instanceof DyeableLeatherItem d && d.hasCustomColor(chute) ? d.getColor(chute) & 0xFFFFFF : RetroCanopyEntity.DEFAULT_COLOR;
		deployed = false;
		canopy = null;
		setChanged();
	}

	public boolean deployed() {
		return deployed;
	}

	/** Server: on a VS ship the last tick (the action-bar state). */
	boolean onShip() {
		return onShip;
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.putBoolean("Deployed", deployed);
		tag.putInt("Color", color);
		if (canopy != null) {
			tag.putUUID("Canopy", canopy);
		}
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		deployed = tag.getBoolean("Deployed");
		color = tag.contains("Color") ? tag.getInt("Color") : RetroCanopyEntity.DEFAULT_COLOR;
		canopy = tag.hasUUID("Canopy") ? tag.getUUID("Canopy") : null;
	}
}
