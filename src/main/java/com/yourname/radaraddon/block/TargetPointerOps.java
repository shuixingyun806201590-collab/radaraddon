package com.yourname.radaraddon.block;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.block.entity.TargetPointerBlockEntity;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.cannon.CannonScopeInteract;
import com.yourname.radaraddon.guidance.LaserIlluminationIndex;
import com.yourname.radaraddon.guidance.LaserIlluminationSnap;
import com.yourname.radaraddon.item.LaserPointerOps;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * 目标指示方块：手持激光指示器同套照射；认 radaraddon 与面包原 ID。
 * 禁止内部 record。
 */
public final class TargetPointerOps {

	public static final String NBT_ON = LaserPointerOps.NBT_ON;
	public static final String NBT_IFF = LaserPointerOps.NBT_IFF;
	public static final String NBT_PRI = LaserPointerOps.NBT_PRI;
	public static final String NBT_CHANNEL = "channel";
	public static final String PATH = "targetpointerblock";

	private static final DustParticleOptions DUST =
			new DustParticleOptions(new Vector3f(1.0f, 0.12f, 0.08f), 1.05f);

	private TargetPointerOps() {}

	public static boolean isPointer(@Nullable BlockState state) {
		return state != null && isPointer(state.getBlock());
	}

	public static boolean isPointer(@Nullable Block block) {
		if (block instanceof TargetPointerBlock) {
			return true;
		}
		if (block == null) {
			return false;
		}
		ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
		return id != null && PATH.equals(id.getPath());
	}

	public static boolean canAssemble(@Nullable BlockState state) {
		return isPointer(state);
	}

	public static Direction facing(@Nullable BlockState state) {
		if (state == null) {
			return Direction.NORTH;
		}
		if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
			return state.getValue(BlockStateProperties.HORIZONTAL_FACING);
		}
		if (state.hasProperty(BlockStateProperties.FACING)) {
			return state.getValue(BlockStateProperties.FACING);
		}
		return Direction.NORTH;
	}

	public static int clampPri(int pri) {
		return Mth.clamp(pri, 1, 3);
	}

	public static UUID keyFor(ResourceKey<Level> dim, BlockPos pos) {
		String s = "radaraddon:tp:" + (dim == null ? "_" : dim.location()) + ":" + (pos == null ? 0L : pos.asLong());
		return UUID.nameUUIDFromBytes(s.getBytes(StandardCharsets.UTF_8));
	}

	public static UUID keyFor(UUID entityId) {
		String s = "radaraddon:tp:e:" + (entityId == null ? "0" : entityId);
		return UUID.nameUUIDFromBytes(s.getBytes(StandardCharsets.UTF_8));
	}

	public static int iff(@Nullable BlockEntity be) {
		if (be instanceof TargetPointerBlockEntity tp) {
			return tp.iffCode();
		}
		if (be == null) {
			return 0;
		}
		return IffRegistry.clamp(be.getPersistentData().getInt(NBT_IFF));
	}

	public static int pri(@Nullable BlockEntity be) {
		if (be instanceof TargetPointerBlockEntity tp) {
			return tp.priority();
		}
		if (be == null) {
			return 1;
		}
		CompoundTag t = be.getPersistentData();
		if (t.contains(NBT_PRI)) {
			return clampPri(t.getInt(NBT_PRI));
		}
		String ch = t.getString(NBT_CHANNEL);
		if (ch != null && !ch.isEmpty()) {
			try {
				return clampPri(Integer.parseInt(ch.trim()));
			} catch (NumberFormatException ignored) {
				return 1;
			}
		}
		return 1;
	}

	public static boolean isOn(@Nullable BlockEntity be) {
		if (be instanceof TargetPointerBlockEntity tp) {
			return tp.lase();
		}
		return be != null && be.getPersistentData().getBoolean(NBT_ON);
	}

	public static void write(@Nullable BlockEntity be, int iff, int pri, boolean lase) {
		if (be == null) {
			return;
		}
		int code = IffRegistry.clamp(iff);
		int p = clampPri(pri);
		if (be instanceof TargetPointerBlockEntity tp) {
			tp.setConfig(code, p, lase);
			return;
		}
		CompoundTag t = be.getPersistentData();
		t.putInt(NBT_IFF, code);
		t.putInt(NBT_PRI, p);
		t.putBoolean(NBT_ON, lase);
		t.putString(NBT_CHANNEL, Integer.toString(p));
		be.setChanged();
	}

	public static boolean fillMounted(Contraption contraption, Level level, BlockPos origin,
			BiFunction<Level, BlockPos, CompoundTag> nbtGetter) {
		if (level == null || origin == null || contraption == null) {
			return false;
		}
		BlockState start = level.getBlockState(origin);
		if (!isPointer(start)) {
			return false;
		}
		contraption.getBlocks().clear();
		contraption.presentBlockEntities.clear();
		CompoundTag nbt = nbtGetter == null ? null : nbtGetter.apply(level, origin);
		BlockPos local = BlockPos.ZERO;
		contraption.getBlocks().put(local, new StructureBlockInfo(local, start, nbt));
		if (nbt != null) {
			BlockEntity be = BlockEntity.loadStatic(local, start, nbt);
			if (be != null) {
				be.setLevel(level);
				contraption.presentBlockEntities.put(local, be);
			}
		}
		return !contraption.getBlocks().isEmpty();
	}

	public static AABB boundsOf(Contraption contraption) {
		AABB bb = new AABB(BlockPos.ZERO);
		if (contraption == null || contraption.getBlocks() == null) {
			return bb;
		}
		for (BlockPos p : contraption.getBlocks().keySet()) {
			bb = bb.minmax(new AABB(p));
		}
		return bb;
	}

	@Nullable
	public static BlockEntity mountedBe(Contraption c) {
		if (c == null || c.presentBlockEntities == null || c.presentBlockEntities.isEmpty()) {
			return null;
		}
		BlockEntity be = c.presentBlockEntities.get(BlockPos.ZERO);
		if (be != null) {
			return be;
		}
		return c.presentBlockEntities.values().iterator().next();
	}

	public static void persistMounted(PitchOrientedContraptionEntity poce, Contraption c, BlockEntity be) {
		if (poce == null || c == null || be == null || c.getBlocks() == null) {
			return;
		}
		BlockPos local = BlockPos.ZERO;
		if (!c.presentBlockEntities.containsKey(local)) {
			for (BlockPos p : c.presentBlockEntities.keySet()) {
				if (c.presentBlockEntities.get(p) == be) {
					local = p;
					break;
				}
			}
		}
		StructureBlockInfo info = c.getBlocks().get(local);
		if (info == null) {
			return;
		}
		CompoundTag nbt = be.saveWithFullMetadata();
		poce.setBlock(local, new StructureBlockInfo(local, info.state(), nbt));
	}

	public static void laseWorld(ServerLevel sl, BlockPos pos, BlockState state, BlockEntity be, boolean extraOn) {
		if (sl == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		UUID key = keyFor(sl.dimension(), pos);
		boolean on = extraOn || isOn(be);
		int iff = iff(be);
		int pri = pri(be);
		if (!on || iff <= 0) {
			LaserIlluminationIndex.removeHandheld(sl, key);
			return;
		}
		Direction face = facing(state);
		Vec3 center = VsShipCache.getBlockWorldPos(sl, pos);
		Vec3 localDir = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
		long skip = 0L;
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, pos);
		if (ship != null) {
			skip = VS2ReflectionHelper.getShipId(ship);
			Vec3 wdir = VS2ReflectionHelper.transformDirectionToWorld(ship, localDir);
			if (wdir != null && wdir.lengthSqr() > 1.0e-8) {
				localDir = wdir.normalize();
			}
		}
		Vec3 origin = center.add(localDir.scale(0.52));
		publish(sl, key, iff, pri, origin, localDir, skip);
	}

	public static void laseMounted(ServerLevel sl, PitchOrientedContraptionEntity poce, Contraption c,
			boolean extraOn) {
		if (sl == null || poce == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		UUID key = keyFor(poce.getUUID());
		BlockEntity be = mountedBe(c);
		boolean on = extraOn || isOn(be);
		int iff = iff(be);
		int pri = pri(be);
		if (!on || iff <= 0) {
			LaserIlluminationIndex.removeHandheld(sl, key);
			return;
		}
		Direction face = poce.getInitialOrientation();
		if (face == null) {
			face = Direction.NORTH;
		}
		if (c != null && c.getBlocks() != null) {
			StructureBlockInfo info = c.getBlocks().get(BlockPos.ZERO);
			if (info == null && !c.getBlocks().isEmpty()) {
				info = c.getBlocks().values().iterator().next();
			}
			if (info != null) {
				face = facing(info.state());
			}
		}
		BlockPos local = BlockPos.ZERO;
		Vec3 localBase = Vec3.atCenterOf(local);
		Vec3 localAlong = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
		Vec3 localTip = localBase.add(localAlong);
		BlockPos mountHint = CannonScopeInteract.mountFromPoce(poce);
		Vec3 base = CannonScopeAttachments.ensureWorldCoords(sl, mountHint, poce.toGlobalVector(localBase, 0.0F));
		Vec3 tip = CannonScopeAttachments.ensureWorldCoords(sl, mountHint, poce.toGlobalVector(localTip, 0.0F));
		Vec3 look = tip.subtract(base);
		if (look.lengthSqr() < 1.0e-8) {
			look = localAlong;
		} else {
			look = look.normalize();
		}
		Vec3 origin = base.add(look.scale(0.52));
		long skip = 0L;
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, poce.blockPosition());
		if (ship == null && mountHint != null) {
			ship = VS2ReflectionHelper.getShipManagingPos(sl, mountHint);
		}
		if (ship != null) {
			skip = VS2ReflectionHelper.getShipId(ship);
		}
		publish(sl, key, iff, pri, origin, look, skip);
	}

	public static void stopWorld(ServerLevel sl, BlockPos pos) {
		if (sl == null || pos == null) {
			return;
		}
		LaserIlluminationIndex.removeHandheld(sl, keyFor(sl.dimension(), pos));
	}

	public static void stopEntity(ServerLevel sl, UUID entityId) {
		if (sl == null || entityId == null) {
			return;
		}
		LaserIlluminationIndex.removeHandheld(sl, keyFor(entityId));
	}

	private static void publish(ServerLevel sl, UUID key, int iff, int pri, Vec3 origin, Vec3 dir, long skipShip) {
		if (origin == null || dir == null || dir.lengthSqr() < 1.0e-12) {
			LaserIlluminationIndex.removeHandheld(sl, key);
			return;
		}
		Vec3 look = dir.normalize();
		Vec3 end = origin.add(look.scale(LaserPointerOps.MAX_LASE_RANGE));
		Vec3 aim = WorldShipRayClip.hitOrEnd(sl, origin, end, skipShip);
		if (aim == null) {
			LaserIlluminationIndex.removeHandheld(sl, key);
			return;
		}
		LaserIlluminationIndex.putHandheld(sl, key, new LaserIlluminationSnap(
				LaserIlluminationSnap.HANDHELD,
				clampPri(pri),
				IffRegistry.clamp(iff),
				aim,
				origin,
				null,
				null,
				skipShip));
		long t = sl.getGameTime();
		if ((t & 1L) == 0L) {
			sl.sendParticles(DUST, aim.x, aim.y + 0.12, aim.z, 2, 0.03, 0.03, 0.03, 0.0);
		}
		if ((t & 3L) == 0L) {
			double len = origin.distanceTo(aim);
			double vis = Math.min(len, 64.0);
			int n = Math.max(2, (int) (vis / 8.0));
			for (int i = 1; i <= n; i++) {
				Vec3 p = origin.add(look.scale(vis * i / (n + 1)));
				sl.sendParticles(DUST, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
			}
		}
	}
}
