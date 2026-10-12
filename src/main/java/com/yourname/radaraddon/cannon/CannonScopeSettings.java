package com.yourname.radaraddon.cannon;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 炮镜物品 NBT：倍率 + 准星样式。
 * 内置五套二战风格（德×2 / 苏×1 / 美×2），另支持 {@code tex:ns:path} 自定义贴图。
 */
public final class CannonScopeSettings {

    public static final float MAG_MIN = 1f;
    public static final float MAG_MAX = 10f;
    public static final float MAG_STEP = 0.5f;

    public static final String TAG = "CannonScope";
    public static final String KEY_DEFAULT = "DefaultMag";
    public static final String KEY_MAX = "MaxMag";
    public static final String KEY_RETICLE = "Reticle";
    public static final String KEY_RANGE_ZERO = "RangeZero";

    /** 德 · TZF 系：中央密位三角 + 弹种射程环（Pz IV / Tiger 一类） */
    public static final String RETICLE_DE_TZF = "de_tzf";
    /** 德 · 88 系：多弹种弧尺 + 底部测距尺（虎/豹炮镜观感） */
    public static final String RETICLE_DE_88 = "de_88";
    /** 苏 · TSh 系：中央竖线阶梯射程尺（T-34 一类） */
    public static final String RETICLE_SU_TSH = "su_tsh";
    /** 美 · M70 系：十字 + 水平密位尺 + 上弧 */
    public static final String RETICLE_US_M70 = "us_m70";
    /** 美 · 望远十字：细十字 + 侧向提前量刻度（谢尔曼望远镜观感） */
    public static final String RETICLE_US_TEL = "us_tel";

    /** @deprecated 旧 id，读入时映射到新样式 */
    public static final String RETICLE_BASIC = "basic";
    public static final String RETICLE_MIL = "mil";
    public static final String RETICLE_CROSS = "cross";

    public record Data(float defaultMag, float maxMag, String reticle) {
        public Data sanitized() {
            float d = snap(Mth.clamp(defaultMag, MAG_MIN, MAG_MAX));
            float m = snap(Mth.clamp(maxMag, MAG_MIN, MAG_MAX));
            if (m < d) m = d;
            String r = normalizeReticle(reticle);
            return new Data(d, m, r);
        }

        public float fovMulFor(float mag) {
            return 1f / Math.max(MAG_MIN, mag);
        }

        public List<Float> zoomSteps() {
            Data s = sanitized();
            List<Float> out = new ArrayList<>();
            for (float v = s.defaultMag; v <= s.maxMag + 1e-3f; v += MAG_STEP) {
                out.add(snap(v));
            }
            if (out.isEmpty()) out.add(s.defaultMag);
            float last = out.get(out.size() - 1);
            if (Math.abs(last - s.maxMag) > 1e-3f) out.add(s.maxMag);
            return out;
        }
    }

    private CannonScopeSettings() {}

    public static Data defaults() {
        return new Data(2.5f, 5f, RETICLE_DE_TZF);
    }

    public static String normalizeReticle(String id) {
        if (id == null || id.isBlank()) return RETICLE_DE_TZF;
        if (id.startsWith("tex:")) return id;
        return switch (id) {
            case RETICLE_BASIC, RETICLE_CROSS -> RETICLE_US_TEL;
            case RETICLE_MIL -> RETICLE_US_M70;
            case RETICLE_DE_TZF, RETICLE_DE_88, RETICLE_SU_TSH, RETICLE_US_M70, RETICLE_US_TEL -> id;
            default -> RETICLE_DE_TZF;
        };
    }

    public static Data read(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return defaults();
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(TAG)) return defaults();
        CompoundTag t = root.getCompound(TAG);
        return new Data(
                t.contains(KEY_DEFAULT) ? t.getFloat(KEY_DEFAULT) : 2.5f,
                t.contains(KEY_MAX) ? t.getFloat(KEY_MAX) : 5f,
                t.contains(KEY_RETICLE) ? t.getString(KEY_RETICLE) : RETICLE_DE_TZF
        ).sanitized();
    }

    public static void write(ItemStack stack, Data data) {
        if (stack == null || stack.isEmpty()) return;
        Data s = data.sanitized();
        CompoundTag root = stack.getOrCreateTag();
        CompoundTag t = root.getCompound(TAG);
        t.putFloat(KEY_DEFAULT, s.defaultMag());
        t.putFloat(KEY_MAX, s.maxMag());
        t.putString(KEY_RETICLE, s.reticle());
        root.put(TAG, t);
    }

    public static int readRangeZero(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(TAG)) return 0;
        CompoundTag t = root.getCompound(TAG);
        if (!t.contains(KEY_RANGE_ZERO)) return 0;
        return CannonScopeBallistics.clampRange(t.getInt(KEY_RANGE_ZERO));
    }

    public static void writeRangeZero(ItemStack stack, int rangeZero) {
        if (stack == null || stack.isEmpty()) return;
        CompoundTag root = stack.getOrCreateTag();
        CompoundTag t = root.getCompound(TAG);
        t.putInt(KEY_RANGE_ZERO, CannonScopeBallistics.clampRange(rangeZero));
        root.put(TAG, t);
    }

    public static float snap(float v) {
        return Math.round(v / MAG_STEP) * MAG_STEP;
    }

    public static String[] builtinReticles() {
        return new String[]{
                RETICLE_DE_TZF, RETICLE_DE_88,
                RETICLE_SU_TSH,
                RETICLE_US_M70, RETICLE_US_TEL
        };
    }

    public static String reticleLabel(String id) {
        if (id != null && id.startsWith("tex:")) return "自定义贴图";
        return switch (normalizeReticle(id)) {
            case RETICLE_DE_TZF -> "德·TZF三角";
            case RETICLE_DE_88 -> "德·弹种环";
            case RETICLE_SU_TSH -> "苏·TSh阶梯";
            case RETICLE_US_M70 -> "美·M70密位";
            case RETICLE_US_TEL -> "美·望远十字";
            default -> "德·TZF三角";
        };
    }

    public static String reticleHint(String id) {
        return switch (normalizeReticle(id)) {
            case RETICLE_DE_TZF -> "密位三角测宽 + 弹种射程环（百米）";
            case RETICLE_DE_88 -> "多弹种弧尺 + 底部测距尺";
            case RETICLE_SU_TSH -> "竖线阶梯射程 + 两侧密位";
            case RETICLE_US_M70 -> "十字 + 水平密位 + 上弧射程";
            case RETICLE_US_TEL -> "细十字 + 提前量侧刻";
            default -> "";
        };
    }
}
