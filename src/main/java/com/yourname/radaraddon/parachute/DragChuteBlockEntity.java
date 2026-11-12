package com.yourname.radaraddon.parachute;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * PC-5: the drag chute housing's watch, server only. Packed, armed and on a ship: while it rolls fast enough, it probes
 * the air under the hull every {@link #PROBE_EVERY} ticks (RetroCanopyEntity.airBelow) and counts the ticks the gear is
 * down; DragChuteMath.autoDeploy - the chute comes out (DragCanopyEntity: one ribbon canopy; the twin housing, a
 * cruciform pair splayed either side). A redstone pulse deploys it, or, out, jettisons it. Out, it keeps an eye on its
 * canopies: none left open (released, torn, a reload), the housing is spent. New NBT keys of a new block entity only:
 * Deployed, Canopies, Color. Top-level class.
 */
public class DragChuteBlockEntity extends BlockEntity {

	static final int PROBE_EVERY = 2;
	private int groundTicks, color = DragCanopyEntity.DEFAULT_COLOR;
	private boolean deployed, pulse, onShip;
	private final List<UUID> canopies = new ArrayList<>();

	public DragChuteBlockEntity(BlockPos pos, BlockState state) {
		super(ParachuteRegistry.DRAG_CHUTE_BE.get(), pos, state);
	}

	public static void tick(Level level, BlockPos pos, BlockState state, DragChuteBlockEntity be) {
		if (level instanceof ServerLevel sl && VsPhysics.isLiveLevel(sl)) {
			be.serverTick(sl, state);
		}
	}

	private void serverTick(ServerLevel level, BlockState state) {
		Object ship = VsPhysics.shipAt(level, worldPosition);
		onShip = ship != null;
		boolean go = pulse;
		pulse = false;
		if (state.getValue(DragChuteBlock.PACKED)) {
			if (ship == null) {
				groundTicks = 0;
				return;
			}
			if (!go && state.getValue(DragChuteBlock.ARMED)) {
				Vec3 v = VsPhysics.linearVelocity(ship);
				double speed = v.length();
				if (speed < DragChuteMath.V_AUTO) {
					groundTicks = 0;
				} else if (level.getGameTime() % PROBE_EVERY == 0) {
					boolean down = RetroCanopyEntity.airBelow(level, ship) <= DragChuteMath.ON_GROUND;
					groundTicks = down ? groundTicks + PROBE_EVERY : 0;
				}
				go = DragChuteMath.autoDeploy(groundTicks, speed);
			}
			if (go) {
				level.setBlock(worldPosition, state.setValue(DragChuteBlock.PACKED, false).setValue(DragChuteBlock.ARMED, false), Block.UPDATE_ALL);
				canopies.clear();
				boolean twin = state.getBlock() instanceof DragChuteBlock b && b.twin();
				for (int side : twin ? new int[] {-1, 1} : new int[] {0}) {
					canopies.add(DragCanopyEntity.deploy(level, ship, worldPosition, state.getValue(DragChuteBlock.FACING), color,
							twin ? DragCanopyEntity.CROSS : DragCanopyEntity.ROUND, side).getUUID());
				}
				deployed = true;
				groundTicks = 0;
				setChanged();
			}
			return;
		}
		if (!deployed) {
			return;
		}
		List<DragCanopyEntity> open = new ArrayList<>();
		for (UUID id : canopies) {
			if (level.getEntity(id) instanceof DragCanopyEntity c && c.isAlive() && c.state() == DragCanopyEntity.OPEN) {
				open.add(c);
			}
		}
		if (open.isEmpty()) {
			spent();                                                        // released, torn, or lost to a reload
		} else if (go) {
			open.forEach(DragCanopyEntity::jettison);
		}
	}

	/** A redstone rising edge: deploy (packed, on a ship) or jettison (out), on the next tick. */
	void pulse() {
		pulse = true;
	}

	/**
	 * A canopy is gone (released, torn, lost): once none of them is open the housing stays empty until packed again. A
	 * canopy letting go calls this; the others of a pair go on until the next tick's check finds them let go too.
	 */
	void spent() {
		if (level instanceof ServerLevel sl) {
			for (UUID id : canopies) {
				if (sl.getEntity(id) instanceof DragCanopyEntity c && c.isAlive() && c.state() == DragCanopyEntity.OPEN) {
					return;
				}
			}
		}
		if (deployed || !canopies.isEmpty()) {
			deployed = false;
			canopies.clear();
			setChanged();
		}
	}

	/** Packed again with a cargo chute (the pair: a heavy one): its dye, if any, is the canopies' colour. */
	void repack(ItemStack chute) {
		color = chute.getItem() instanceof DyeableLeatherItem d && d.hasCustomColor(chute) ? d.getColor(chute) & 0xFFFFFF : DragCanopyEntity.DEFAULT_COLOR;
		deployed = false;
		canopies.clear();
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
		ListTag list = new ListTag();
		for (UUID id : canopies) {
			list.add(NbtUtils.createUUID(id));
		}
		tag.put("Canopies", list);
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		deployed = tag.getBoolean("Deployed");
		color = tag.contains("Color") ? tag.getInt("Color") : DragCanopyEntity.DEFAULT_COLOR;
		canopies.clear();
		for (Tag id : tag.getList("Canopies", Tag.TAG_INT_ARRAY)) {
			canopies.add(NbtUtils.loadUUID(id));
		}
	}
}
