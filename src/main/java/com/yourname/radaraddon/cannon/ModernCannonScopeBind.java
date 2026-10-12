package com.yourname.radaraddon.cannon;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

/**
 * 现代炮镜物品 NBT：绑定炮座 + 镜头偏移（格）。
 * 工具类，禁止塞进 EventBus / Screen。
 */
public final class ModernCannonScopeBind {

    public static final String TAG = "ModernCannonScope";
    public static final String KEY_DIM = "Dim";
    public static final String KEY_X = "X";
    public static final String KEY_Y = "Y";
    public static final String KEY_Z = "Z";
    public static final String KEY_FWD = "Fwd";
    public static final String KEY_SIDE = "Side";
    public static final String KEY_RCWS = "Rcws";
    public static final String KEY_SENS = "Sens";

    public static final float DEFAULT_MAG = 3f;
    public static final float DEFAULT_MAX_MAG = 10f;
    public static final int OFFSET_MIN = -1;
    public static final int OFFSET_MAX = 1;

    private ModernCannonScopeBind() {}

    public static boolean isScopeItem(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (stack.getItem() instanceof com.yourname.radaraddon.item.ModernCannonScopeItem) return true;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null) return false;
        String path = id.getPath();
        if (!"cannonscope_1".equals(path) && !"cannonscope_2".equals(path)) return false;
        String ns = id.getNamespace();
        return "radaraddon".equals(ns) || "mianbaos_modernwarfare".equals(ns);
    }

    public static CannonScopeSettings.Data magOrDefault(@Nullable ItemStack stack) {
        CannonScopeSettings.Data d = CannonScopeSettings.read(stack);
        CompoundTag root = stack == null || stack.isEmpty() ? null : stack.getTag();
        if (root == null || !root.contains(CannonScopeSettings.TAG)) {
            return new CannonScopeSettings.Data(DEFAULT_MAG, DEFAULT_MAX_MAG, CannonScopeSettings.RETICLE_US_M70)
                    .sanitized();
        }
        return d;
    }

    public static boolean isBound(@Nullable ItemStack stack) {
        return mountOf(stack) != null;
    }

    @Nullable
    public static BlockPos mountOf(@Nullable ItemStack stack) {
        CompoundTag t = tag(stack);
        if (t == null || !t.contains(KEY_X)) return null;
        return new BlockPos(t.getInt(KEY_X), t.getInt(KEY_Y), t.getInt(KEY_Z));
    }

    @Nullable
    public static String dimOf(@Nullable ItemStack stack) {
        CompoundTag t = tag(stack);
        if (t == null) return null;
        String d = t.getString(KEY_DIM);
        return d == null || d.isBlank() ? null : d;
    }

    public static boolean dimMatches(@Nullable ItemStack stack, @Nullable Level level) {
        if (level == null) return false;
        String dim = dimOf(stack);
        return dim != null && dim.equals(level.dimension().location().toString());
    }

    public static int camFwd(@Nullable ItemStack stack) {
        CompoundTag t = tag(stack);
        if (t == null) return 0;
        return clampOff(t.getByte(KEY_FWD));
    }

    public static int camSide(@Nullable ItemStack stack) {
        CompoundTag t = tag(stack);
        if (t == null) return 1;
        return clampOff(t.contains(KEY_SIDE) ? t.getByte(KEY_SIDE) : 1);
    }

    public static void writeBind(ItemStack stack, Level level, BlockPos mount, int camSide, int camFwd) {
        if (stack == null || stack.isEmpty() || level == null || mount == null) return;
        CompoundTag root = stack.getOrCreateTag();
        CompoundTag t = root.getCompound(TAG);
        t.putString(KEY_DIM, level.dimension().location().toString());
        t.putInt(KEY_X, mount.getX());
        t.putInt(KEY_Y, mount.getY());
        t.putInt(KEY_Z, mount.getZ());
        t.putByte(KEY_SIDE, (byte) clampOff(camSide));
        t.putByte(KEY_FWD, (byte) clampOff(camFwd));
        t.putBoolean(KEY_RCWS, false);
        root.put(TAG, t);
        CannonScopeSettings.Data mag = magOrDefault(stack);
        CannonScopeSettings.write(stack, mag);
    }

    public static void writeOffset(ItemStack stack, int camSide, int camFwd) {
        if (stack == null || stack.isEmpty()) return;
        CompoundTag root = stack.getOrCreateTag();
        CompoundTag t = root.getCompound(TAG);
        t.putByte(KEY_SIDE, (byte) clampOff(camSide));
        t.putByte(KEY_FWD, (byte) clampOff(camFwd));
        root.put(TAG, t);
    }

    public static void clear(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        CompoundTag root = stack.getTag();
        if (root == null) return;
        root.remove(TAG);
        if (root.isEmpty()) stack.setTag(null);
    }

    public static boolean isRcws(@Nullable ItemStack stack) {
        CompoundTag t = tag(stack);
        return t != null && t.getBoolean(KEY_RCWS);
    }

    public static void writeRcws(ItemStack stack, Level level, BlockPos mount) {
        if (stack == null || stack.isEmpty() || level == null || mount == null) return;
        CompoundTag root = stack.getOrCreateTag();
        CompoundTag t = root.getCompound(TAG);
        t.putString(KEY_DIM, level.dimension().location().toString());
        t.putInt(KEY_X, mount.getX());
        t.putInt(KEY_Y, mount.getY());
        t.putInt(KEY_Z, mount.getZ());
        t.putBoolean(KEY_RCWS, true);
        if (!t.contains(KEY_SENS)) t.putFloat(KEY_SENS, 0.4F);
        root.put(TAG, t);
    }

    public static float sensitivity(@Nullable ItemStack stack) {
        CompoundTag t = tag(stack);
        if (t == null || !t.contains(KEY_SENS)) return 0.4F;
        return Mth.clamp(t.getFloat(KEY_SENS), 0.05F, 4.0F);
    }

    public static void writeSensitivity(ItemStack stack, float sens) {
        if (stack == null || stack.isEmpty()) return;
        CompoundTag root = stack.getOrCreateTag();
        CompoundTag t = root.getCompound(TAG);
        t.putFloat(KEY_SENS, Mth.clamp(sens, 0.05F, 4.0F));
        root.put(TAG, t);
    }

    public static int clampOff(int v) {
        return Mth.clamp(v, OFFSET_MIN, OFFSET_MAX);
    }

    @Nullable
    private static CompoundTag tag(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(TAG)) return null;
        return root.getCompound(TAG);
    }
}
