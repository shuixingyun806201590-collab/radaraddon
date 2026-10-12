package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.display.SensorDisplayMode;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * 墙屏软键。3 槽：HOME(TAC) / 当前传感器模式切换 / FX。
 * 模式键随画面：搜索 SCAN|TWS、机载 TWS|SCR、声纳 ACT|PAS、跟踪 STT|TWS；TAC/分屏无模式键。
 */
public final class PpiModeButtons {

    public static final float STRIP_U0 = 0.90f;
    public static final int SLOT_COUNT = 3;
    public static final int OPT_SLOT_COUNT = 3;

    public enum Action {
        /** 非战术电脑：返回 TAC；已在 TAC：无操作 */
        RETURN_TO_TAC,
        /** 当前画面传感器模式切换（搜索/机载/声纳/跟踪各自语义） */
        TOGGLE_SENSOR_MODE,
        CYCLE_OPT_FX,
        TOGGLE_OPT_HOLD,
        /** 导弹墙屏：玩家跟飞 */
        MISSILE_FLY
    }

    public static final class Caps {
        public boolean search;
        public boolean sonar;
        public boolean tracking;
        public boolean airborne;
        public boolean split;
        public boolean periscope;
        public boolean threat;
        @Nullable
        public SearchRadarBlockEntity.RadarMode radarMode;
        @Nullable
        public SonarBlockEntity.Mode sonarMode;
        @Nullable
        public AirborneRadarBlockEntity.AirborneMode airborneMode;
        @Nullable
        public TrackingRadarBlockEntity.TrackMode trackMode;
    }

    private PpiModeButtons() {}

    public static String shortLabel(SensorDisplayMode mode) {
        if (mode == null) return "AUTO";
        return switch (mode) {
            case SEARCH, AUTO -> "SRCH";
            case SONAR -> "SONR";
            case TRACKING -> "TRK";
            case AIRBORNE -> "AIR";
            case SPLIT -> "SPLT";
            case PERISCOPE -> "OPT";
            case LASER_POD -> "LSP";
            case DESIGNATOR_SAT -> "SAT";
            case MISSILE_CHASE -> "MSL";
            case THREAT -> "TAC";
            case HELM -> "HELM";
        };
    }

    /** 当前画面是否有可切换的传感器模式键 */
    public static boolean hasModeToggle(SensorDisplayMode active, Caps caps) {
        if (caps == null || active == null) return false;
        SensorDisplayMode soft = softkeyMode(active, caps);
        return switch (soft) {
            case SEARCH -> caps.search && caps.radarMode != null;
            case AIRBORNE -> caps.airborne && caps.airborneMode != null;
            case SONAR -> caps.sonar && caps.sonarMode != null;
            case TRACKING -> caps.tracking && caps.trackMode != null;
            default -> false;
        };
    }

    /**
     * AUTO/SEARCH 若实际只有机载源，软键按机载处理。
     */
    public static SensorDisplayMode softkeyMode(SensorDisplayMode active, Caps caps) {
        if (active == null) return SensorDisplayMode.THREAT;
        if (active == SensorDisplayMode.SEARCH || active == SensorDisplayMode.AUTO) {
            boolean hasSearch = caps != null && caps.search && caps.radarMode != null;
            boolean hasAir = caps != null && caps.airborne && caps.airborneMode != null;
            if (!hasSearch && hasAir) return SensorDisplayMode.AIRBORNE;
            return SensorDisplayMode.SEARCH;
        }
        return active;
    }

    @Nullable
    public static String modeToggleLabel(SensorDisplayMode active, Caps caps) {
        if (!hasModeToggle(active, caps)) return null;
        SensorDisplayMode soft = softkeyMode(active, caps);
        return switch (soft) {
            case SEARCH -> caps.radarMode == SearchRadarBlockEntity.RadarMode.TWS ? "TWS" : "SCAN";
            case AIRBORNE -> caps.airborneMode == null ? "TWS" : caps.airborneMode.name();
            case SONAR -> caps.sonarMode == SonarBlockEntity.Mode.ACTIVE ? "ACT" : "PAS";
            case TRACKING -> caps.trackMode == TrackingRadarBlockEntity.TrackMode.TWS ? "TWS" : "STT";
            default -> null;
        };
    }

    @Nullable
    public static String modeToggleHint(SensorDisplayMode active) {
        if (active == null) return null;
        return switch (active) {
            case SEARCH, AUTO -> "MODE";
            case AIRBORNE -> "MODE";
            case SONAR -> "MODE";
            case TRACKING -> "MODE";
            default -> null;
        };
    }

    public static void paint(PixelCanvas c, SensorDisplayMode active, Caps caps) {
        paint(c, active, caps, null);
    }

    public static void paint(PixelCanvas c, SensorDisplayMode active, Caps caps,
                             @Nullable BlockPos display) {
        if (c == null || caps == null) return;
        PpiText.begin(c);
        int size = c.size;
        int x0 = (int) (size * STRIP_U0);
        int pad = 1;
        c.fill(x0, 0, size, size, 0xCC010806);

        boolean opt = active == SensorDisplayMode.PERISCOPE;
        boolean msl = active == SensorDisplayMode.MISSILE_CHASE;
        int n = (opt || msl) ? OPT_SLOT_COUNT : SLOT_COUNT;

        boolean canHome = caps.threat || caps.search || caps.sonar || caps.tracking
                || caps.airborne || caps.periscope || caps.split;
        boolean onTac = active == SensorDisplayMode.THREAT;
        boolean canMode = hasModeToggle(active, caps);
        String modeLabel = canMode ? modeToggleLabel(active, caps) : "—";
        if (modeLabel == null) modeLabel = "—";
        SensorDisplayMode soft = softkeyMode(active, caps);
        boolean modeLit = canMode && switch (soft) {
            case SEARCH -> caps.radarMode == SearchRadarBlockEntity.RadarMode.TWS;
            case AIRBORNE -> caps.airborneMode != null && caps.airborneMode != AirborneRadarBlockEntity.AirborneMode.TWS;
            case SONAR -> caps.sonarMode == SonarBlockEntity.Mode.ACTIVE;
            case TRACKING -> caps.trackMode == TrackingRadarBlockEntity.TrackMode.TWS;
            default -> false;
        };

        String[] labels;
        boolean[] enabled;
        boolean[] on;
        String[] hints;

        if (opt) {
            boolean frz = OptClientSettings.frozen(display);
            labels = new String[]{
                    "TAC",
                    OptClientSettings.fxShortLabel(),
                    frz ? "HOLD" : "LIVE"
            };
            enabled = new boolean[]{canHome, true, true};
            on = new boolean[]{false, true, frz};
            hints = new String[]{"HOME", "FX", "FRZ"};
        } else if (msl) {
            labels = new String[]{"TAC", "FLY", "CRT" + OptClientSettings.crt().zh.charAt(0)};
            enabled = new boolean[]{canHome, true, true};
            on = new boolean[]{false, false, OptClientSettings.crt() != OptClientSettings.Crt.OFF};
            hints = new String[]{"HOME", "CHASE", "FX"};
        } else {
            labels = new String[]{
                    "TAC",
                    modeLabel,
                    "CRT" + OptClientSettings.crt().zh.charAt(0)
            };
            enabled = new boolean[]{canHome && !onTac, canMode, true};
            on = new boolean[]{
                    !onTac && canHome,
                    modeLit,
                    OptClientSettings.crt() != OptClientSettings.Crt.OFF
            };
            hints = new String[]{"HOME", canMode ? modeToggleHint(soft) : null, "FX"};
        }

        int slotH = size / n;
        int[] yBreaks = null;
        if (!opt && !msl) {
            yBreaks = new int[]{0, (int) (size * 0.42f), (int) (size * 0.70f), size};
        }
        for (int i = 0; i < n; i++) {
            int y0 = (yBreaks != null ? yBreaks[i] : i * slotH) + pad;
            int y1 = (yBreaks != null ? yBreaks[i + 1] : (i + 1) * slotH) - pad;
            boolean en = enabled[i];
            boolean lit = on[i] && en;
            int bg = !en ? 0xFF0A1210 : (lit ? 0xFF1A4030 : 0xFF0C1C14);
            int border = !en ? 0xFF2A3830 : (lit ? 0xFF3CFF9A : 0xFF2A6050);
            int text = !en ? 0xFF3A5048 : (lit ? 0xFFB8FFE0 : 0xFF7AAC90);
            c.fill(x0 + pad, y0, size - pad, y1, bg);
            c.fill(x0 + pad, y0, x0 + pad + 2, y1, border);
            if (lit) {
                c.hLine(x0 + pad, size - pad - 1, y0, border);
                c.hLine(x0 + pad, size - pad - 1, y1 - 1, border);
            }
            int tw = labels[i].length() * 4 - 1;
            int tx = x0 + (size - x0 - tw) / 2;
            int ty = (y0 + y1 - 5) / 2;
            PpiText.drawTiny(c, labels[i], Math.max(x0 + 3, tx), ty, text);
            if (hints[i] != null && en) {
                PpiText.drawTiny(c, hints[i], Math.max(x0 + 3, x0 + 4), y0 + 2, 0xFF4A7060);
            }
        }
    }

    @Nullable
    public static Action hit(float u, float v, SensorDisplayMode mode) {
        if (u < STRIP_U0) return null;
        if (v < 0f || v > 1f) return null;
        boolean opt = mode == SensorDisplayMode.PERISCOPE;
        boolean msl = mode == SensorDisplayMode.MISSILE_CHASE;
        if (opt || msl) {
            int n = OPT_SLOT_COUNT;
            int slot = Math.min(n - 1, (int) (v * n));
            return switch (slot) {
                case 0 -> Action.RETURN_TO_TAC;
                case 1 -> msl ? Action.MISSILE_FLY : Action.CYCLE_OPT_FX;
                default -> msl ? Action.CYCLE_OPT_FX : Action.TOGGLE_OPT_HOLD;
            };
        }
        if (v < 0.42f) return Action.RETURN_TO_TAC;
        if (v < 0.70f) return Action.TOGGLE_SENSOR_MODE;
        return Action.CYCLE_OPT_FX;
    }

    /** @deprecated use {@link #hit(float, float, SensorDisplayMode)} */
    @Nullable
    public static Action hit(float u, float v) {
        return hit(u, v, SensorDisplayMode.SEARCH);
    }

    /** 软键不再轮转模式；保留方法以免旧调用编译失败，等同返回 TAC。 */
    public static SensorDisplayMode nextMode(SensorDisplayMode current, Caps caps) {
        return SensorDisplayMode.THREAT;
    }
}
