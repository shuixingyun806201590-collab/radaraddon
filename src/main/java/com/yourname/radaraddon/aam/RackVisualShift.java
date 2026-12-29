package com.yourname.radaraddon.aam;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ConcurrentHashMap;

/** The same translation feeds baked meshes, BERs, scope/cannon collision and launch anchors. */
public final class RackVisualShift {
    public static final String NBT_X = "rvsx", NBT_Y = "rvsy", NBT_Z = "rvsz";
    private static final String NBT_HALF = "rvss";
    private static final ConcurrentHashMap<Long, Integer> CLIENT_PACKED = new ConcurrentHashMap<>();

    private RackVisualShift() {}

    @Nullable public static IWrenchTunableMount mount(@Nullable BlockState state) {
        if (state == null || state.isAir()) return null;
        return state.getBlock() instanceof IWrenchTunableMount mount ? mount : LegacyRackMount.resolve(state);
    }

    public static boolean isTunable(@Nullable BlockState state) { return mount(state) != null; }

    public static int cachedPacked(@Nullable BlockPos pos) {
        return pos == null ? 0 : CLIENT_PACKED.getOrDefault(pos.asLong(), 0);
    }

    public static void clearClientCache() { CLIENT_PACKED.clear(); }

    public static void remember(BlockPos pos, int packed) {
        if (pos == null) return;
        if (packed == 0) CLIENT_PACKED.remove(pos.asLong());
        else CLIENT_PACKED.put(pos.asLong(), packed);
    }

    public static int pack(int x, int y, int z) { return MountShiftMath.pack(2*x, 2*y, 2*z); }
    public static float unpackX(int packed) { return MountShiftMath.half(packed, 0) * .5f; }
    public static float unpackY(int packed) { return MountShiftMath.half(packed, 1) * .5f; }
    public static float unpackZ(int packed) { return MountShiftMath.half(packed, 2) * .5f; }

    public static Vec3 offset(int packed) {
        return packed == 0 ? Vec3.ZERO : new Vec3(unpackX(packed)/16d, unpackY(packed)/16d, unpackZ(packed)/16d);
    }

    public static Vec3 offset(@Nullable BlockEntity be) { return offset(readForge(be)); }

    public static Vec3 offset(BlockGetter level, BlockPos pos) { return offset(packed(level, pos)); }

    public static int packed(BlockGetter world, BlockPos pos) {
        if (pos == null) return 0;
        if (world instanceof net.minecraft.world.level.chunk.LevelChunk chunk)
            return readForge(chunk.getBlockEntities().get(pos));
        if (world instanceof Level level) {
            if (!VsPhysics.isLiveLevel(level)) return 0;
            BlockEntity be = ExistingBlockEntities.get(level, pos);
            if (be != null) return readForge(be);
            if (level instanceof ServerLevel sl) return RackVisualShiftStorage.get(sl).get(pos);
        }
        return cachedPacked(pos);
    }

    public static int clamp(BlockState state, IWrenchTunableMount mount, int packed) {
        int result = 0;
        for (Direction.Axis axis : Direction.Axis.values()) {
            int i = axis.ordinal();
            result = MountShiftMath.set(result, i, MountShiftMath.half(packed, i), mount.range(state, axis));
        }
        return result;
    }

    public static int readForge(@Nullable BlockEntity be) {
        if (be == null) return 0;
        CompoundTag tag = be.getPersistentData();
        int packed = pack(tag.getByte(NBT_X), tag.getByte(NBT_Y), tag.getByte(NBT_Z))
                | (tag.getByte(NBT_HALF) & 7) << 24;
        if (packed == 0) return 0;
        BlockState state = be.getBlockState();
        IWrenchTunableMount mount = mount(state);
        return mount == null ? 0 : clamp(state, mount, packed);
    }

    public static void writeForge(BlockEntity be, int packed) { writeTag(be.getPersistentData(), packed); }

    public static void writeTag(CompoundTag tag, int packed) {
        if (packed == 0) {
            tag.remove(NBT_X);
            tag.remove(NBT_Y);
            tag.remove(NBT_Z);
        } else {
            tag.putByte(NBT_X, (byte)packed);
            tag.putByte(NBT_Y, (byte)(packed >> 8));
            tag.putByte(NBT_Z, (byte)(packed >> 16));
        }
        if ((packed & 0x7000000) == 0) tag.remove(NBT_HALF);
        else tag.putByte(NBT_HALF, (byte)(packed >> 24 & 7));
    }

    public static void afterNbt(BlockEntity be) {
        if (be != null && be.getLevel() != null && be.getLevel().isClientSide && isTunable(be.getBlockState())) {
            remember(be.getBlockPos(), readForge(be));
        }
    }

    public static void afterLevel(BlockEntity be) {
        Level level = be.getLevel();
        if (!VsPhysics.isLiveLevel(level) || !isTunable(be.getBlockState())) return;
        int packed = readForge(be);
        if (level instanceof ServerLevel sl) {
            RackVisualShiftStorage stored = RackVisualShiftStorage.get(sl);
            int saved = stored.get(be.getBlockPos());
            if (packed == 0 && saved != 0) writeForge(be, saved);
            else if (packed != 0 && packed != saved) stored.put(be.getBlockPos(), packed);
        } else if (level.isClientSide) {
            remember(be.getBlockPos(), packed);
            be.requestModelDataUpdate();
        }
    }

    public static void forgetWorld(Level level, BlockPos pos) {
        if (level instanceof ServerLevel sl) RackVisualShiftStorage.get(sl).put(pos, 0);
        else if (level.isClientSide) remember(pos, 0);
    }

    public static Component shiftHud(BlockState state, int packed) {
        Direction facing = IWrenchTunableMount.facing(state);
        Vec3 front = Vec3.atLowerCornerOf(facing.getNormal());
        Vec3 right = Vec3.atLowerCornerOf(IWrenchTunableMount.right(facing).getNormal());
        Vec3 px = offset(packed).scale(16);
        return Component.translatable("hud.radaraddon.mount_shift", number(px.dot(front)), number(px.dot(right)),
                number(px.dot(right.cross(front))));
    }

    private static String number(double x) { return x == (int)x ? Integer.toString((int)x) : Double.toString(x); }
}
