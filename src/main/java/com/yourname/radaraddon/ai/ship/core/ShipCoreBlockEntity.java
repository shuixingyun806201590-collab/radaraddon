package com.yourname.radaraddon.ai.ship.core;

import com.yourname.radaraddon.ai.ship.ShipOrder;
import com.yourname.radaraddon.ai.ship.ShipRoe;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

/**
 * The ship AI core's block entity (SH-2): tells {@link ShipCores} where the cores are (no ticking). SH-3 (user 10-29 "玩家放上就能当 AI
 * 舰"): it also carries the owner's settings, all optional NBT keys (a core without them is a campaign blueprint's, as before):
 * owner (the placer, "ShipAiOwner"), order ("ShipAiOrder"), rules of engagement ("ShipAiRoe"), patrol radius ("ShipAiRadius", m), the
 * patrol centre ("ShipAiCX/CZ", set when the AI first takes the hull or by the owner), the GOTO point ("ShipAiGoalX/Z"), the
 * engage-unset-IFF switch ("ShipAiUnset"), the on/off switch ("ShipAiOn", default on) and SH-4 the draft ("ShipAiDraft", per cent). Top-level class.
 */
public class ShipCoreBlockEntity extends BlockEntity {
	public static final int RADIUS_DEFAULT = 400, RADIUS_MIN = 100, RADIUS_MAX = 5000;
	/** SH-4: the wanted draft, per cent of the hull's height under water ("ShipAiDraft"). */
	public static final int DRAFT_DEFAULT = 45, DRAFT_MIN = 10, DRAFT_MAX = 90;

	private UUID owner;
	private ShipOrder order = ShipOrder.PATROL;
	private ShipRoe roe = ShipRoe.FREE;
	private int radius = RADIUS_DEFAULT, draft = DRAFT_DEFAULT;
	private boolean centreSet, goalSet, engageUnset, on = true;
	private int centreX, centreZ, goalX, goalZ;

	public ShipCoreBlockEntity(BlockPos pos, BlockState state) {
		super(ShipCoreRegistry.CORE_BE.get(), pos, state);
	}

	@Override
	public void onLoad() {
		super.onLoad();
		if (level != null && !level.isClientSide) ShipCores.loaded(level, worldPosition);
	}

	@Override
	public void setRemoved() {
		if (level != null && !level.isClientSide) ShipCores.removed(level, worldPosition);
		super.setRemoved();
	}

	@Override
	public void onChunkUnloaded() {
		if (level != null && !level.isClientSide) ShipCores.removed(level, worldPosition);
		super.onChunkUnloaded();
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		if (owner != null) tag.putUUID("ShipAiOwner", owner);
		tag.putByte("ShipAiOrder", (byte) order.ordinal());
		tag.putByte("ShipAiRoe", (byte) roe.ordinal());
		tag.putInt("ShipAiRadius", radius);
		tag.putInt("ShipAiDraft", draft);
		if (centreSet) {
			tag.putInt("ShipAiCX", centreX);
			tag.putInt("ShipAiCZ", centreZ);
		}
		if (goalSet) {
			tag.putInt("ShipAiGoalX", goalX);
			tag.putInt("ShipAiGoalZ", goalZ);
		}
		tag.putBoolean("ShipAiUnset", engageUnset);
		tag.putBoolean("ShipAiOn", on);
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		owner = tag.hasUUID("ShipAiOwner") ? tag.getUUID("ShipAiOwner") : null;
		order = tag.contains("ShipAiOrder") ? ShipOrder.of(tag.getByte("ShipAiOrder")) : ShipOrder.PATROL;
		roe = tag.contains("ShipAiRoe") ? ShipRoe.of(tag.getByte("ShipAiRoe")) : ShipRoe.FREE;
		radius = tag.contains("ShipAiRadius") ? clampRadius(tag.getInt("ShipAiRadius")) : RADIUS_DEFAULT;
		draft = tag.contains("ShipAiDraft") ? clampDraft(tag.getInt("ShipAiDraft")) : DRAFT_DEFAULT;
		centreSet = tag.contains("ShipAiCX") && tag.contains("ShipAiCZ");
		centreX = tag.getInt("ShipAiCX");
		centreZ = tag.getInt("ShipAiCZ");
		goalSet = tag.contains("ShipAiGoalX") && tag.contains("ShipAiGoalZ");
		goalX = tag.getInt("ShipAiGoalX");
		goalZ = tag.getInt("ShipAiGoalZ");
		engageUnset = tag.getBoolean("ShipAiUnset");
		on = !tag.contains("ShipAiOn") || tag.getBoolean("ShipAiOn");
	}

	public static int clampDraft(int d) {
		return Math.max(DRAFT_MIN, Math.min(DRAFT_MAX, d));
	}

	public int draft() {
		return draft;
	}

	public void setDraft(int d) {
		draft = clampDraft(d);
		setChanged();
	}

	public static int clampRadius(int r) {
		return Math.max(RADIUS_MIN, Math.min(RADIUS_MAX, r));
	}

	public UUID owner() {
		return owner;
	}

	public void setOwner(UUID id) {
		owner = id;
		setChanged();
	}

	public ShipOrder order() {
		return order;
	}

	public void setOrder(ShipOrder o) {
		order = o == null ? ShipOrder.PATROL : o;
		setChanged();
	}

	public ShipRoe roe() {
		return roe;
	}

	public void setRoe(ShipRoe r) {
		roe = r == null ? ShipRoe.FREE : r;
		setChanged();
	}

	public int radius() {
		return radius;
	}

	public void setRadius(int r) {
		radius = clampRadius(r);
		setChanged();
	}

	public boolean centreSet() {
		return centreSet;
	}

	public int centreX() {
		return centreX;
	}

	public int centreZ() {
		return centreZ;
	}

	public void setCentre(int x, int z) {
		centreSet = true;
		centreX = x;
		centreZ = z;
		setChanged();
	}

	public boolean goalSet() {
		return goalSet;
	}

	public int goalX() {
		return goalX;
	}

	public int goalZ() {
		return goalZ;
	}

	public void setGoal(int x, int z) {
		goalSet = true;
		goalX = x;
		goalZ = z;
		setChanged();
	}

	public boolean engageUnset() {
		return engageUnset;
	}

	public void setEngageUnset(boolean v) {
		engageUnset = v;
		setChanged();
	}

	public boolean on() {
		return on;
	}

	public void setOn(boolean v) {
		on = v;
		setChanged();
	}
}
