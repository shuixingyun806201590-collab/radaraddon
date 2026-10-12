package com.yourname.radaraddon.aam;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 空空挂架冷发射设置：点火延迟（tick）+ 抛射俯仰角（度，负=下抛）。
 * 存于手持挂架物品 NBT，放置时写入方块实体。
 */
public final class AamRackSettings {

    public static final String TAG = "AamRack";
    public static final String KEY_IGNITE = "IgniteTicks";
    public static final String KEY_PITCH = "PitchDeg";
    public static final String KEY_FUSE = "FuseTicks";
    public static final String KEY_AGL = "ScatterAgl";
    public static final String KEY_UNCAGE = "UncageTicks";
    public static final String KEY_FINAL_FOV = "FinalFovDeg";
    public static final String KEY_CALL = "Call";
    public static final int CALL_MAX = 12;

    /** 默认 0.5s，与历史 FREEFALL_TICKS=10 一致 */
    public static final int IGNITE_DEFAULT = 10;
    public static final int IGNITE_MIN = 0;
    public static final int IGNITE_MAX = 40; // 2.0s

    public static final float PITCH_DEFAULT = -15f;
    public static final float PITCH_MIN = -30f;
    public static final float PITCH_MAX = 0f;

    /** 炸弹引信安全时间，默认 2.0s */
    public static final int FUSE_DEFAULT = 40;
    public static final int FUSE_MIN = 0;
    public static final int FUSE_MAX = 100;
    /** 机载火箭巢默认 0.4s：出膛离开本机后就能打敌舰，GUI 可改 0～5s */
    public static final int ROCKET_FUSE_DEFAULT = 8;

    /** FOX-2 出膛后多久开始缩圈，默认 3.0s */
    public static final int UNCAGE_DEFAULT = 60;
    public static final int UNCAGE_MIN = 10;
    public static final int UNCAGE_MAX = 160;
    /** 最终全视场，默认 12°（半锥 6°） */
    public static final float FINAL_FOV_DEFAULT = 12f;
    public static final float FINAL_FOV_MIN = 6f;
    public static final float FINAL_FOV_MAX = 40f;

    public record Data(int igniteTicks, float pitchDeg, int fuseTicks, int scatterAgl,
                       int uncageTicks, float finalFovDeg) {
        public Data(int igniteTicks, float pitchDeg) {
            this(igniteTicks, pitchDeg, FUSE_DEFAULT, com.yourname.radaraddon.minefield.GhostMineServer.AGL_DEFAULT,
                    UNCAGE_DEFAULT, FINAL_FOV_DEFAULT);
        }

        public Data(int igniteTicks, float pitchDeg, int fuseTicks) {
            this(igniteTicks, pitchDeg, fuseTicks, com.yourname.radaraddon.minefield.GhostMineServer.AGL_DEFAULT,
                    UNCAGE_DEFAULT, FINAL_FOV_DEFAULT);
        }

        public Data(int igniteTicks, float pitchDeg, int fuseTicks, int scatterAgl) {
            this(igniteTicks, pitchDeg, fuseTicks, scatterAgl, UNCAGE_DEFAULT, FINAL_FOV_DEFAULT);
        }

        public Data sanitized() {
            int ig = Mth.clamp(igniteTicks, IGNITE_MIN, IGNITE_MAX);
            float p = snapPitch(Mth.clamp(pitchDeg, PITCH_MIN, PITCH_MAX));
            int fu = Mth.clamp(fuseTicks, FUSE_MIN, FUSE_MAX);
            int ag = com.yourname.radaraddon.minefield.GhostMineServer.clampAgl(scatterAgl);
            int u = Mth.clamp(uncageTicks, UNCAGE_MIN, UNCAGE_MAX);
            float fv = Mth.clamp(finalFovDeg, FINAL_FOV_MIN, FINAL_FOV_MAX);
            return new Data(ig, p, fu, ag, u, fv);
        }
    }

    private AamRackSettings() {}

    public static Data defaults() {
        return new Data(IGNITE_DEFAULT, PITCH_DEFAULT, FUSE_DEFAULT);
    }

    public static Data rocketDefaults() {
        return new Data(IGNITE_DEFAULT, PITCH_DEFAULT, ROCKET_FUSE_DEFAULT);
    }

    public static boolean fuseStored(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        CompoundTag root = stack.getTag();
        return root != null && root.contains(TAG) && root.getCompound(TAG).contains(KEY_FUSE);
    }

    public static Data readRocket(ItemStack stack) {
        if (!fuseStored(stack)) return rocketDefaults();
        return read(stack);
    }

    public static Data readTagPublic(CompoundTag t) {
        return readTag(t);
    }

    public static float snapPitch(float deg) {
        return Math.round(deg);
    }

    /** tan(俯仰) 作为 facing 的 Y 偏置；水平挂架归一化后即目标俯仰角 */
    public static double pitchBiasFromDeg(float pitchDeg) {
        float p = Mth.clamp(pitchDeg, PITCH_MIN, PITCH_MAX);
        return Math.tan(Math.toRadians(p));
    }

    public static Data read(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return defaults();
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(TAG)) return defaults();
        return readTag(root.getCompound(TAG));
    }

    public static void write(ItemStack stack, Data data) {
        if (stack == null || stack.isEmpty()) return;
        Data s = data.sanitized();
        CompoundTag root = stack.getOrCreateTag();
        CompoundTag t = root.getCompound(TAG);
        t.putInt(KEY_IGNITE, s.igniteTicks());
        t.putFloat(KEY_PITCH, s.pitchDeg());
        t.putInt(KEY_FUSE, s.fuseTicks());
        t.putInt(KEY_AGL, s.scatterAgl());
        t.putInt(KEY_UNCAGE, s.uncageTicks());
        t.putFloat(KEY_FINAL_FOV, s.finalFovDeg());
        root.put(TAG, t);
    }

    public static Data readFromBlock(LevelAccessor world, BlockPos pos) {
        if (world == null || pos == null) return defaults();
        BlockEntity be = world.getBlockEntity(pos);
        if (be == null) return defaults();
        CompoundTag pd = be.getPersistentData();
        if (!pd.contains(TAG)) return defaults();
        return readTag(pd.getCompound(TAG));
    }

    public static void writeToBlock(BlockEntity be, Data data) {
        if (be == null) return;
        Data s = data.sanitized();
        String keep = readCallTag(be.getPersistentData().getCompound(TAG));
        CompoundTag t = new CompoundTag();
        t.putInt(KEY_IGNITE, s.igniteTicks());
        t.putFloat(KEY_PITCH, s.pitchDeg());
        t.putInt(KEY_FUSE, s.fuseTicks());
        t.putInt(KEY_AGL, s.scatterAgl());
        t.putInt(KEY_UNCAGE, s.uncageTicks());
        t.putFloat(KEY_FINAL_FOV, s.finalFovDeg());
        if (!keep.isEmpty()) t.putString(KEY_CALL, keep);
        be.getPersistentData().put(TAG, t);
        be.setChanged();
    }

    public static String sanitizeCall(String raw) {
        if (raw == null) return "";
        String s = raw.replace('\r', ' ').replace('\n', ' ').trim();
        if (s.length() > CALL_MAX) s = s.substring(0, CALL_MAX);
        return s;
    }

    public static String readCall(ItemStack stack) {
        if (stack == null || stack.isEmpty() || stack.getTag() == null || !stack.getTag().contains(TAG)) return "";
        return readCallTag(stack.getTag().getCompound(TAG));
    }

    public static void writeCall(ItemStack stack, String call) {
        if (stack == null || stack.isEmpty()) return;
        String s = sanitizeCall(call);
        CompoundTag root = stack.getOrCreateTag();
        CompoundTag t = root.getCompound(TAG);
        if (s.isEmpty()) t.remove(KEY_CALL);
        else t.putString(KEY_CALL, s);
        root.put(TAG, t);
    }

    public static String readCall(LevelAccessor world, BlockPos pos) {
        if (world == null || pos == null) return "";
        BlockEntity be = world.getBlockEntity(pos);
        if (be != null) {
            String s = readCallTag(be.getPersistentData().getCompound(TAG));
            if (!s.isEmpty()) return s;
        }
        if (world instanceof net.minecraft.server.level.ServerLevel sl) {
            return RackTuneStorage.get(sl).callOf(pos);
        }
        return "";
    }

    /**
     * 机载雷达包用。只读已经在 chunk 里的方块实体，不调用 {@code Level#getBlockEntity}
     * （会新建 BE，武器吊舱在船上时会把整包编码打崩）。
     */
    public static String readCallLoaded(LevelAccessor world, BlockPos pos) {
        if (world == null || pos == null) return "";
        if (world instanceof net.minecraft.world.level.Level lv) {
            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.get(lv, pos);
            if (be != null) {
                String s = readCallTag(be.getPersistentData().getCompound(TAG));
                if (!s.isEmpty()) return s;
            }
        }
        if (world instanceof net.minecraft.server.level.ServerLevel sl) {
            return RackTuneStorage.get(sl).callOf(pos);
        }
        return "";
    }

    public static void writeCall(LevelAccessor world, BlockPos pos, String call) {
        if (world == null || pos == null) return;
        String s = sanitizeCall(call);
        BlockEntity be = world.getBlockEntity(pos);
        if (be != null) {
            CompoundTag t = be.getPersistentData().getCompound(TAG);
            if (s.isEmpty()) t.remove(KEY_CALL);
            else t.putString(KEY_CALL, s);
            be.getPersistentData().put(TAG, t);
            be.setChanged();
        }
        if (world instanceof net.minecraft.server.level.ServerLevel sl) {
            RackTuneStorage.get(sl).putCall(pos, s);
        }
    }

    private static String readCallTag(CompoundTag t) {
        if (t == null || !t.contains(KEY_CALL)) return "";
        return sanitizeCall(t.getString(KEY_CALL));
    }

    private static Data readTag(CompoundTag t) {
        return new Data(
                t.contains(KEY_IGNITE) ? t.getInt(KEY_IGNITE) : IGNITE_DEFAULT,
                t.contains(KEY_PITCH) ? t.getFloat(KEY_PITCH) : PITCH_DEFAULT,
                t.contains(KEY_FUSE) ? t.getInt(KEY_FUSE) : FUSE_DEFAULT,
                t.contains(KEY_AGL) ? t.getInt(KEY_AGL) : com.yourname.radaraddon.minefield.GhostMineServer.AGL_DEFAULT,
                t.contains(KEY_UNCAGE) ? t.getInt(KEY_UNCAGE) : UNCAGE_DEFAULT,
                t.contains(KEY_FINAL_FOV) ? t.getFloat(KEY_FINAL_FOV) : FINAL_FOV_DEFAULT
        ).sanitized();
    }
}
