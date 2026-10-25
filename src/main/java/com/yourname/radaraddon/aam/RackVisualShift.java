package com.yourname.radaraddon.aam;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.block.ElectroOpticalPod2Block;
import com.yourname.radaraddon.blocks.rocket_rack.RocketRackBlock;
import com.yourname.radaraddon.bread.cannon.CountermeasureLauncherOps;
import com.yourname.radaraddon.ordnance.OrdinanceBallisticPylonBlock;
import com.yourname.radaraddon.ordnance.OrdinanceKind;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 挂架视觉平移（像素，1px=1/16 格）。挂架碰撞不变。炮镜的碰撞在方块里跟这次平移走。弹道导弹挂架除外。
 * 独立顶层类，禁止内部 record。
 */
public final class RackVisualShift {

	public static final int SHIFT_MIN = -8;
	public static final int SHIFT_MAX = 8;
	public static final String NBT_X = "rvsx";
	public static final String NBT_Y = "rvsy";
	public static final String NBT_Z = "rvsz";

	private static final ConcurrentHashMap<Long, Integer> CLIENT_PACKED = new ConcurrentHashMap<>();

	private RackVisualShift() {}

	public static boolean isTunable(@Nullable BlockState state) {
		if (state == null || state.isAir()) {
			return false;
		}
		Block b = state.getBlock();
		if (b instanceof OrdinanceBallisticPylonBlock) {
			return false;
		}
		if (b instanceof ElectroOpticalPod2Block) {
			return false;
		}
		if (b instanceof com.yourname.radaraddon.block.CannonScope1Block) {
			return true;
		}
		if (OrdinanceKind.isSeekerBlock(b)) {
			return false;
		}
		if (CountermeasureLauncherOps.isLauncher(b)) {
			return false;
		}
		if (b instanceof RocketRackBlock) {
			return true;
		}
		if (b instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock fleet) {
			return fleetShiftable(fleet.kind);
		}
		var id = ForgeRegistries.BLOCKS.getKey(b);
		if (id == null) {
			return false;
		}
		String ns = id.getNamespace();
		if (!"radaraddon".equals(ns) && !"mianbaos_modernwarfare".equals(ns)) {
			return false;
		}
		byte k = LaserPodRackScan.kindOf(state);
		if (k < 0) {
			return false;
		}
		if (k == 21 || k == 34 || k == LaserPodRackScan.KIND_ORDINANCE) {
			return false;
		}
		return true;
	}

	/** Fleet 发射架只开放单格与 1×1×3 Spike；VLS/MK41/P-15/P-800/SM-6 筒/S-400/Patriot 属大型，不微调。 */
	private static boolean fleetShiftable(com.yourname.radaraddon.fleet.FleetLauncherKind kind) {
		return switch (kind) {
			case HARPOON_RACK, MK62_RACK, KH38MT_RACK, LD10_RACK, KH58_RACK, KH31P_RACK, AIM54_RACK,
					AIM260_RACK, R37M_RACK, KH35U_RACK, KH32_RACK, VIKHR_APU6, O25,
					SPIKE_BOX, SPIKE_TWIN -> true;
			default -> false;
		};
	}

	public static int cachedPacked(@Nullable BlockPos pos) {
		if (pos == null) {
			return 0;
		}
		Integer v = CLIENT_PACKED.get(pos.asLong());
		return v == null ? 0 : v;
	}

	public static void clearClientCache() {
		CLIENT_PACKED.clear();
	}

	public static int pack(int x, int y, int z) {
		return (x & 0xFF) | ((y & 0xFF) << 8) | ((z & 0xFF) << 16);
	}

	public static int unpackX(int packed) {
		return (byte) packed;
	}

	public static int unpackY(int packed) {
		return (byte) (packed >> 8);
	}

	public static int unpackZ(int packed) {
		return (byte) (packed >> 16);
	}

	public static int readForge(@Nullable BlockEntity be) {
		if (be == null) {
			return 0;
		}
		CompoundTag tag = be.getPersistentData();
		if (!tag.contains(NBT_X) && !tag.contains(NBT_Y) && !tag.contains(NBT_Z)) {
			return 0;
		}
		int x = Mth.clamp(tag.getByte(NBT_X), SHIFT_MIN, SHIFT_MAX);
		int y = Mth.clamp(tag.getByte(NBT_Y), SHIFT_MIN, SHIFT_MAX);
		int z = Mth.clamp(tag.getByte(NBT_Z), SHIFT_MIN, SHIFT_MAX);
		return pack(x, y, z);
	}

	public static void writeForge(BlockEntity be, int packed) {
		int x = unpackX(packed);
		int y = unpackY(packed);
		int z = unpackZ(packed);
		CompoundTag tag = be.getPersistentData();
		if (packed == 0) {
			tag.remove(NBT_X);
			tag.remove(NBT_Y);
			tag.remove(NBT_Z);
		} else {
			tag.putByte(NBT_X, (byte) x);
			tag.putByte(NBT_Y, (byte) y);
			tag.putByte(NBT_Z, (byte) z);
		}
	}

	public static void remember(BlockPos pos, int packed) {
		if (pos == null) {
			return;
		}
		if (packed == 0) {
			CLIENT_PACKED.remove(pos.asLong());
		} else {
			CLIENT_PACKED.put(pos.asLong(), packed);
		}
	}

	public static void afterNbt(BlockEntity be) {
		if (be == null || !isTunable(be.getBlockState())) {
			return;
		}
		remember(be.getBlockPos(), readForge(be));
	}

	public static void afterLevel(BlockEntity be) {
		if (be == null) {
			return;
		}
		Level level = be.getLevel();
		if (level == null || !isTunable(be.getBlockState())) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		int packed = readForge(be);
		if (level instanceof ServerLevel sl) {
			int stored = RackVisualShiftStorage.get(sl).get(be.getBlockPos());
			if (packed == 0 && stored != 0) {
				writeForge(be, stored);
				packed = stored;
			} else if (packed != 0) {
				RackVisualShiftStorage.get(sl).put(be.getBlockPos(), packed);
			}
		}
		remember(be.getBlockPos(), packed);
		if (level.isClientSide) {
			be.requestModelDataUpdate();
		}
	}

	public static boolean applyNudge(Level level, BlockPos pos, Direction face, @Nullable Player player) {
		if (level == null || pos == null || face == null) {
			return false;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		if (!isTunable(state)) {
			return false;
		}
		BlockEntity be = level.getBlockEntity(pos);
		int cur;
		if (be != null) {
			cur = readForge(be);
		} else if (level instanceof ServerLevel sl) {
			cur = RackVisualShiftStorage.get(sl).get(pos);
		} else {
			cur = cachedPacked(pos);
		}
		int nx = Mth.clamp(unpackX(cur) + face.getStepX(), SHIFT_MIN, SHIFT_MAX);
		int ny = Mth.clamp(unpackY(cur) + face.getStepY(), SHIFT_MIN, SHIFT_MAX);
		int nz = Mth.clamp(unpackZ(cur) + face.getStepZ(), SHIFT_MIN, SHIFT_MAX);
		int next = pack(nx, ny, nz);
		if (next == cur) {
			return false;
		}
		if (be != null) {
			writeForge(be, next);
			be.setChanged();
		}
		remember(pos, next);
		if (level instanceof ServerLevel sl) {
			RackVisualShiftStorage.get(sl).put(pos, next);
			com.yourname.radaraddon.network.RadarAddonNetwork.sendToNearbyPlayers(
					sl, pos, new com.yourname.radaraddon.network.RackVisualShiftSyncPacket(pos, next));
			if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
				com.yourname.radaraddon.network.RadarAddonNetwork.INSTANCE.send(
						net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> sp),
						new com.yourname.radaraddon.network.RackVisualShiftSyncPacket(pos, next));
			}
			if (be != null) {
				var upd = be.getUpdatePacket();
				if (upd != null) {
					sl.getChunkSource().blockChanged(pos);
					sl.sendBlockUpdated(pos, state, state, 2);
					for (net.minecraft.server.level.ServerPlayer p : sl.players()) {
						if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) < 96 * 96) {
							p.connection.send(upd);
						}
					}
				}
			} else {
				sl.sendBlockUpdated(pos, state, state, 2);
			}
		}
		if (level.isClientSide) {
			applyClient(pos, next);
		}
		if (player != null) {
			player.displayClientMessage(net.minecraft.network.chat.Component.literal(shiftHud(state, next)), true);
		}
		level.playSound(null, pos, SoundEvents.ITEM_FRAME_ROTATE_ITEM, SoundSource.BLOCKS, 0.4F, 1.2F);
		return true;
	}

	/** 客户端：写入缓存并强制重建该格网格。状态没变时原版 setBlock 不会重画。 */
	public static void applyClient(BlockPos pos, int packed) {
		remember(pos, packed);
		if (!net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient()) {
			return;
		}
		try {
			net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
			if (mc.level == null || mc.levelRenderer == null || pos == null) {
				return;
			}
			int x = pos.getX(), y = pos.getY(), z = pos.getZ();
			mc.levelRenderer.setBlocksDirty(x - 1, y - 1, z - 1, x + 1, y + 1, z + 1);
			BlockEntity be = mc.level.getBlockEntity(pos);
			if (be != null) {
				writeForge(be, packed);
				be.requestModelDataUpdate();
			}
			try {
				Class<?> wr = Class.forName("me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer");
				Object inst = wr.getMethod("instance").invoke(null);
				if (inst != null) {
					wr.getMethod("scheduleRebuildForBlockArea",
							int.class, int.class, int.class, int.class, int.class, int.class, boolean.class)
							.invoke(inst, x - 1, y - 1, z - 1, x + 1, y + 1, z + 1, true);
				}
			} catch (Throwable ignored) {
			}
		} catch (Throwable ignored) {
		}
	}

	public static void forgetWorld(Level level, BlockPos pos) {
		if (pos == null) {
			return;
		}
		remember(pos, 0);
		if (level instanceof ServerLevel sl) {
			RackVisualShiftStorage.get(sl).put(pos, 0);
		}
	}

	public static String shiftHud(@Nullable BlockState state, int packed) {
		int sx = unpackX(packed);
		int sy = unpackY(packed);
		int sz = unpackZ(packed);
		Direction facing = Direction.NORTH;
		if (state != null && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
			facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
		} else if (state != null && state.hasProperty(BlockStateProperties.FACING)) {
			Direction d = state.getValue(BlockStateProperties.FACING);
			if (d.getAxis().isHorizontal()) {
				facing = d;
			}
		}
		Direction right = facing.getClockWise();
		int along = sx * facing.getStepX() + sz * facing.getStepZ();
		int lat = sx * right.getStepX() + sz * right.getStepZ();
		String name = state != null && state.getBlock() instanceof com.yourname.radaraddon.block.CannonScope1Block
				? "炮镜" : "挂架";
		return "§a" + name + " §f前" + along + " 右" + lat + " 上" + sy + " §7px";
	}
}
