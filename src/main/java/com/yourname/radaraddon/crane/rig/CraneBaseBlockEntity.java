package com.yourname.radaraddon.crane.rig;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * RIG-1 crane base (吊机回转座): the one tick source of a flat crane. Holds the part table; the parts claim themselves
 * here every tick ({@link CranePartEntity}), and this block entity - ticking after the entities on both sides - poses
 * them. RIG-1: every joint at rest (identity, pivot positions); RIG-2 adds the joints. A shaft on the back is reserved
 * for RIG-3 (no stress yet). Broken (not unloaded): the parts go back into the world. Top-level class.
 */
public class CraneBaseBlockEntity extends KineticBlockEntity {

	static final String NBT_PARTS = "CraneRigParts", NBT_ASSEMBLED = "CraneRigAssembled";

	private final List<CraneRigPart> parts = new ArrayList<>();
	private final Map<UUID, WeakReference<CranePartEntity>> bound = new HashMap<>();
	private boolean assembled;

	public CraneBaseBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	public CraneBaseBlockEntity(BlockPos pos, BlockState state) {
		this(RadarAddonMod.CRANE_BASE_BE.get(), pos, state);
	}

	/** No stress until RIG-3 reads the shaft. */
	@Override
	public float calculateStressApplied() {
		this.lastStressApplied = 0.0F;
		return 0.0F;
	}

	public Direction facing() {
		BlockState st = getBlockState();
		return st.hasProperty(CraneBaseBlock.FACING) ? st.getValue(CraneBaseBlock.FACING) : Direction.UP;
	}

	public boolean assembled() {
		return assembled;
	}

	public List<CraneRigPart> parts() {
		return List.copyOf(parts);
	}

	/** A part of this crane claims its row (both sides, from the part's tick). False: not one of ours. */
	public boolean bind(CranePartEntity e) {
		if (!assembled) {
			return false;
		}
		UUID id = e.getUUID();
		for (CraneRigPart p : parts) {
			if (p.id.equals(id)) {
				bound.put(id, new WeakReference<>(e));
				return true;
			}
		}
		return false;
	}

	/** Server, empty-hand right click: assemble, or put the crane back. */
	public void toggle(ServerPlayer player) {
		if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		CraneRigAssembler.Outcome o = assembled
				? CraneRigAssembler.disassemble(sl, worldPosition, parts, boundNow(), false)
				: CraneRigAssembler.assemble(sl, worldPosition, facing());
		if (o.ok()) {
			parts.clear();
			parts.addAll(o.parts());
			assembled = !parts.isEmpty();
			bound.clear();
			setChanged();
			sendData();
		}
		player.displayClientMessage(o.message(), true);
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null || !assembled || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		// after the entities ticked (both sides): RIG-1 - every part at rest on its pivot
		for (CraneRigPart p : parts) {
			WeakReference<CranePartEntity> ref = bound.get(p.id);
			CranePartEntity e = ref == null ? null : ref.get();
			if (e != null && e.isAlive()) {
				e.setPose(Vec3.atLowerCornerOf(worldPosition.offset(p.pivotRel)), CraneRigMath.IDENTITY);
			}
		}
	}

	/** Broken (Create calls this only when not unloading the chunk): the parts go back into the world. */
	@Override
	public void remove() {
		super.remove();
		if (level instanceof ServerLevel sl && assembled && VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			CraneRigAssembler.disassemble(sl, worldPosition, parts, boundNow(), true);
			parts.clear();
			assembled = false;
			bound.clear();
		}
	}

	private Map<UUID, CranePartEntity> boundNow() {
		Map<UUID, CranePartEntity> out = new HashMap<>();
		for (Map.Entry<UUID, WeakReference<CranePartEntity>> e : bound.entrySet()) {
			CranePartEntity p = e.getValue().get();
			if (p != null) {
				out.put(e.getKey(), p);
			}
		}
		return out;
	}

	@Override
	protected void write(CompoundTag compound, boolean clientPacket) {
		super.write(compound, clientPacket);
		compound.putBoolean(NBT_ASSEMBLED, assembled);
		compound.put(NBT_PARTS, CraneRigPart.saveAll(parts));
	}

	@Override
	protected void read(CompoundTag compound, boolean clientPacket) {
		super.read(compound, clientPacket);
		assembled = compound.getBoolean(NBT_ASSEMBLED);
		List<CraneRigPart> loaded = compound.contains(NBT_PARTS, Tag.TAG_LIST)
				? CraneRigPart.loadAll(compound.getList(NBT_PARTS, Tag.TAG_COMPOUND)) : List.of();
		parts.clear();
		parts.addAll(loaded);
		bound.keySet().removeIf(id -> parts.stream().noneMatch(p -> p.id.equals(id)));
	}
}
