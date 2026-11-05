package com.yourname.radaraddon.console;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

/**
 * 部件种类（TK-007 §2；注册表 {@code radaraddon:console_part}，ID 字符串写进 NBT）。
 * 声明占格、状态字段（网络紧凑编码）、端口表、允许的动作；{@link #read} 把状态变成端口值（纯函数，给 D2b 图求值），
 * {@link #write} 把玩家动作夹限后写进状态（服务端权威）；{@link #setInput} 让图把 IN 端口值写进输出部件。
 * 顶层类；具体种类的行为按 id switch，不做子类。
 */
public final class ConsolePartType {

    public static final byte SIG_DYNAMIC = -1;

    public final String id;
    /** 默认占格 */
    public final int w, h;
    /** 允许的占格（{w,h}…），放置时按手持物品变体 */
    public final int[][] sizes;
    public final List<ConsolePartField> fields;
    public final List<ConsolePartPortSpec> ports;
    /** 拖动类部件：操作需持有 {@link ConsolePartLease}（旋钮/手轮/CRT） */
    public final boolean leased;
    private final int actionMask;
    /** CONFIG_TO 可选档数（0 = 无配置） */
    public final int configCount;

    ConsolePartType(String id, int w, int h, int[][] sizes, List<ConsolePartField> fields,
                    List<ConsolePartPortSpec> ports, boolean leased, int actionMask, int configCount) {
        this.id = id;
        this.w = w;
        this.h = h;
        this.sizes = sizes;
        this.fields = fields;
        this.ports = ports;
        this.leased = leased;
        this.actionMask = actionMask;
        this.configCount = configCount;
    }

    public boolean allowsSize(int pw, int ph) {
        for (int[] s : sizes) if (s[0] == pw && s[1] == ph) return true;
        return false;
    }

    public boolean accepts(int action) {
        return ConsoleAct.valid(action) && (actionMask & (1 << action)) != 0;
    }

    public boolean isCrt() {
        return id.startsWith("crt_");
    }

    @Nullable
    public ConsolePartPortSpec port(String portId) {
        for (ConsolePartPortSpec p : ports) if (p.id().equals(portId)) return p;
        return null;
    }

    /** 端口信号类型；接线端子按状态 {@code Type} 决定。 */
    public byte portSignal(CompoundTag state, ConsolePartPortSpec spec) {
        if (spec.signal() != SIG_DYNAMIC) return spec.signal();
        int t = state == null ? 0 : state.getByte("Type");
        return ConsolePartPortSpec.validSignal(t) ? (byte) t : ConsolePartPortSpec.SIG_B;
    }

    // ------------------------------------------------------------------ 状态初始化

    /** 放置时的默认状态。 */
    public void initState(CompoundTag s) {
        switch (id) {
            case "button": s.putBoolean("Down", false); break;
            case "toggle2": s.putByte("Pos", (byte) 0); break;
            case "toggle3": s.putByte("Pos", (byte) 0); break;
            case "knob": s.putFloat("Val", 0f); s.putByte("Detents", (byte) 0); break;
            case "wheel": s.putFloat("Ang", 0f); break;
            case "lamp": s.putBoolean("On", false); s.putByte("Color", (byte) 2); break;
            case "meter": s.putFloat("Val", 0f); s.putFloat("Min", 0f); s.putFloat("Max", 1f); break;
            case "digits": s.putFloat("Val", 0f); s.putByte("Fmt", (byte) 0); break;
            case "terminal": s.putByte("Type", ConsolePartPortSpec.SIG_B); s.putFloat("Val", 0f); break;
            case "crt_ppi": case "crt_a": case "crt_b":
                s.putFloat("Bright", 0.8f); s.putByte("Zoom", (byte) 0); s.putByte("Video", (byte) 0);
                s.putFloat("AzMark", 0f); s.putFloat("RngMark", 0f); s.putBoolean("Mti", false); s.putBoolean("Iff", false); break;
            case "label": s.putString("Text", ""); break;
            case "guarded_button": s.putBoolean("Cover", false); s.putBoolean("Down", false); break;
            case "iff_panel": s.putFloat("Code", 0f); s.putBoolean("Down", false); s.putBoolean("Friend", false); s.putBoolean("Unknown", false); break;
            case "ant_panel":
                s.putByte("Pos", (byte) 0); s.putByte("Count", (byte) 0); s.putByte("Btn", (byte) 0); s.putByte("Msg", (byte) 0);
                s.putString("Name", ""); s.putString("Bound", ""); s.putBoolean("Remote", false);
                s.putBoolean("Ctl", true); break; // 火控完全控制天线（IN ctl，不接线 = 控制）
            case "lit_button": s.putBoolean("Down", false); s.putBoolean("On", false); s.putByte("Color", (byte) 0); break;
            case "selector": s.putByte("Pos", (byte) 0); s.putByte("Count", (byte) 3); break;
            case "key_switch": s.putByte("Pos", (byte) 0); break;
            case "annunciator": s.putBoolean("On", false); s.putBoolean("Blink", false); s.putByte("Color", (byte) 0); s.putString("Text", ""); break;
            case "buzzer": s.putBoolean("On", false); s.putByte("Tone", (byte) 0); break;
            case "joystick": s.putFloat("X", 0f); s.putFloat("Y", 0f); break;
            case "slider": s.putFloat("Val", 0f); break;
            case "lamp_row": s.putByte("Bits", (byte) 0); s.putByte("Color", (byte) 0); break;
            case "crt_e":
                s.putFloat("Bright", 0.8f); s.putByte("Zoom", (byte) 0); s.putByte("Video", (byte) 0);
                s.putFloat("AzMark", 0f); s.putFloat("RngMark", 0f); s.putBoolean("Mti", false); s.putBoolean("Iff", false); break;
            default: break;
        }
    }

    // ------------------------------------------------------------------ 玩家动作（服务端夹限）

    /**
     * 把一个已通过类型/距离/租约检查的动作写进状态。
     *
     * @return 状态有变化（需要同步）。动作不被该类型接受、值非法 → false，不改状态。
     */
    public boolean write(CompoundTag s, int action, float value, long tick) {
        if (!accepts(action) || !Float.isFinite(value)) return false;
        switch (id) {
            case "guarded_button":
                if (action == ConsoleAct.TOGGLE_TO) {
                    int v = Math.round(value);
                    if (v < 0 || v > 1) return false;
                    boolean was = s.getBoolean("Cover");
                    s.putBoolean("Cover", v == 1);
                    if (v == 0) s.putBoolean("Down", false); // 合盖即松开
                    return was != (v == 1);
                }
                if (action == ConsoleAct.PRESS && !s.getBoolean("Cover")) return false; // 盖着按不下
                // 掀盖后同按钮
            case "iff_panel":
                if (action == ConsoleAct.KNOB_TO) {
                    int code = Math.round(value);
                    if (code < 0 || code > 9999) return false;
                    return setFloat(s, "Code", code);
                }
                // 询问按钮同普通按钮
            case "lit_button":
                if (action == ConsoleAct.CONFIG_TO) return setByteIfValid(s, "Color", Math.round(value), 0, configCount - 1);
                // 按下 / 松开同按钮
            case "button":
                if (action == ConsoleAct.PRESS) {
                    boolean was = s.getBoolean("Down");
                    s.putBoolean("Down", true);
                    s.putLong("DownAt", tick);
                    return !was;
                }
                if (action == ConsoleAct.RELEASE) {
                    boolean was = s.getBoolean("Down");
                    s.putBoolean("Down", false);
                    return was;
                }
                return false;
            case "ant_panel":
                if (action == ConsoleAct.KNOB_TO) {
                    // 档位上限按候选数（服务端写 Count）；没有候选时只有 0 档
                    return setByteIfValid(s, "Pos", Math.round(value), 0, Math.max(0, Math.min(ConsoleAntMsg.MAX_CHOICES, s.getByte("Count")) - 1));
                }
                if (action == ConsoleAct.PRESS) {
                    int btn = Math.round(value);
                    if (btn < ConsoleAntMsg.BTN_SHR || btn > ConsoleAntMsg.BTN_CLR || s.getByte("Btn") != 0) return false;
                    s.putByte("Btn", (byte) btn);
                    s.putLong("DownAt", tick);
                    return true;
                }
                if (action == ConsoleAct.RELEASE) {
                    boolean was = s.getByte("Btn") != 0;
                    s.putByte("Btn", (byte) 0);
                    return was;
                }
                return false;
            case "toggle2": case "key_switch":
                return setByteIfValid(s, "Pos", Math.round(value), 0, 1);
            case "selector":
                if (action == ConsoleAct.CONFIG_TO) {
                    int idx = Math.round(value);
                    if (idx < 0 || idx >= configCount) return false;
                    int n = idx + 2;
                    boolean changed = s.getByte("Count") != n;
                    s.putByte("Count", (byte) n);
                    if (s.getByte("Pos") > n - 1) s.putByte("Pos", (byte) (n - 1));
                    return changed;
                }
                return action == ConsoleAct.KNOB_TO && setByteIfValid(s, "Pos", Math.round(value), 0, Math.max(2, s.getByte("Count")) - 1);
            case "annunciator": case "lamp_row":
                return action == ConsoleAct.CONFIG_TO && setByteIfValid(s, "Color", Math.round(value), 0, configCount - 1);
            case "buzzer":
                return action == ConsoleAct.CONFIG_TO && setByteIfValid(s, "Tone", Math.round(value), 0, configCount - 1);
            case "joystick": {
                if (action != ConsoleAct.STICK_TO) return false;
                float[] uv = ConsoleAct.unpackUv(value);
                if (uv == null) return false;
                float x = clamp(uv[0] * 2f - 1f, -1f, 1f), y = clamp(uv[1] * 2f - 1f, -1f, 1f);
                if (Math.abs(x) < 0.02f) x = 0f;
                if (Math.abs(y) < 0.02f) y = 0f;
                s.putLong("StickAt", tick);
                boolean changed = s.getFloat("X") != x || s.getFloat("Y") != y;
                s.putFloat("X", x);
                s.putFloat("Y", y);
                return changed;
            }
            case "slider": {
                if (action != ConsoleAct.WHEEL_DELTA) return false;
                float d = clamp(value, -ConsoleAct.KNOB_DELTA_MAX, ConsoleAct.KNOB_DELTA_MAX);
                return setFloat(s, "Val", clamp(s.getFloat("Val") + d, 0f, 1f));
            }
            case "toggle3":
                return setByteIfValid(s, "Pos", Math.round(value), -1, 1);
            case "knob": {
                int det = s.getByte("Detents");
                if (action == ConsoleAct.CONFIG_TO) {
                    int idx = Math.round(value);
                    if (idx < 0 || idx >= configCount) return false;
                    int nd = idx == 0 ? 0 : idx + 1; // 0 连续，1→2 档 … 11→12 档
                    boolean changed = det != nd;
                    s.putByte("Detents", (byte) nd);
                    if (nd > 0) s.putFloat("Val", Math.round(s.getFloat("Val") * (nd - 1)) / (float) (nd - 1));
                    return changed;
                }
                if (action == ConsoleAct.KNOB_TO) {
                    if (det <= 1) return false;
                    int target = Math.round(value);
                    if (target < 0 || target > det - 1) return false;
                    float nv = target / (float) (det - 1);
                    return setFloat(s, "Val", nv);
                }
                if (action == ConsoleAct.WHEEL_DELTA) {
                    if (det > 1) return false;
                    float d = clamp(value, -ConsoleAct.KNOB_DELTA_MAX, ConsoleAct.KNOB_DELTA_MAX);
                    return setFloat(s, "Val", clamp(s.getFloat("Val") + d, 0f, 1f));
                }
                return false;
            }
            case "wheel": {
                if (action != ConsoleAct.WHEEL_DELTA) return false;
                float d = clamp(value, -ConsoleAct.WHEEL_DELTA_MAX_DEG, ConsoleAct.WHEEL_DELTA_MAX_DEG);
                if (d == 0f) return false;
                float ang = wrap360(s.getFloat("Ang") + d);
                s.putFloat("Ang", ang);
                s.putFloat("Rate", d);
                s.putLong("RateAt", tick);
                return true;
            }
            case "lamp":
                return action == ConsoleAct.CONFIG_TO && setByteIfValid(s, "Color", Math.round(value), 0, configCount - 1);
            case "digits":
                return action == ConsoleAct.CONFIG_TO && setByteIfValid(s, "Fmt", Math.round(value), 0, configCount - 1);
            case "terminal":
                return action == ConsoleAct.CONFIG_TO && setByteIfValid(s, "Type", Math.round(value), 0, configCount - 1);
            case "crt_ppi": case "crt_a": case "crt_b": case "crt_e": {
                if (action == ConsoleAct.CRT_SCROLL) {
                    float dir = value > 0 ? 1f : (value < 0 ? -1f : 0f);
                    if (dir == 0f) return false;
                    return setFloat(s, "Bright", clamp(s.getFloat("Bright") + dir * ConsoleAct.CRT_BRIGHT_STEP, 0f, 1f));
                }
                if (action == ConsoleAct.CRT_CLICK) {
                    float[] uv = ConsoleAct.unpackUv(value);
                    if (uv == null) return false;
                    s.putFloat("ClickU", uv[0]);
                    s.putFloat("ClickV", uv[1]);
                    s.putLong("ClickAt", tick);
                    return true;
                }
                if (action == ConsoleAct.CONFIG_TO) {
                    return setByteIfValid(s, "Zoom", Math.round(value), 0, configCount - 1);
                }
                return false;
            }
            default:
                return false;
        }
    }

    /** 服务端每 tick：按钮无续按自动弹起、手轮 rate 归零。返回是否改了需要同步的字段。 */
    public boolean serverSettle(CompoundTag s, long tick) {
        switch (id) {
            case "joystick":
                if ((s.getFloat("X") != 0f || s.getFloat("Y") != 0f) && tick - s.getLong("StickAt") > ConsoleAct.STICK_HOLD_TICKS) {
                    s.putFloat("X", 0f);
                    s.putFloat("Y", 0f);
                    return true;
                }
                return false;
            case "ant_panel":
                if (s.getByte("Btn") != 0 && tick - s.getLong("DownAt") > ConsoleAct.BUTTON_HOLD_TICKS) {
                    s.putByte("Btn", (byte) 0);
                    return true;
                }
                return false;
            case "button": case "guarded_button": case "lit_button": case "iff_panel":
                if (s.getBoolean("Down") && tick - s.getLong("DownAt") > ConsoleAct.BUTTON_HOLD_TICKS) {
                    s.putBoolean("Down", false);
                    return true;
                }
                return false;
            case "wheel":
                if (s.getFloat("Rate") != 0f && tick - s.getLong("RateAt") >= 1) s.putFloat("Rate", 0f);
                return false;
            default:
                return false;
        }
    }

    // ------------------------------------------------------------------ 端口值（给 D2b 图）

    /** OUT 端口当前电平/数值（E 上升沿由图按上一 tick 值判定）；IN 端口返回已写入值。未知端口 0。 */
    public float read(CompoundTag s, String port) {
        switch (id) {
            case "button":
                return s.getBoolean("Down") ? 1f : 0f; // press / held
            case "guarded_button":
                if ("armed".equals(port)) return s.getBoolean("Cover") ? 1f : 0f;
                return s.getBoolean("Down") ? 1f : 0f;
            case "lit_button":
                if ("lamp".equals(port)) return s.getBoolean("On") ? 1f : 0f;
                return s.getBoolean("Down") ? 1f : 0f;
            case "iff_panel":
                if ("code".equals(port)) return s.getFloat("Code");
                if ("friend".equals(port)) return s.getBoolean("Friend") ? 1f : 0f;
                if ("unknown".equals(port)) return s.getBoolean("Unknown") ? 1f : 0f;
                return s.getBoolean("Down") ? 1f : 0f;
            case "ant_panel":
                if ("remote".equals(port)) return s.getBoolean("Remote") ? 1f : 0f;
                return s.getString("Bound").isEmpty() ? 0f : 1f;
            case "selector":
                return s.getByte("Pos");
            case "key_switch":
                return s.getByte("Pos") != 0 ? 1f : 0f;
            case "annunciator":
                return "blink".equals(port) ? (s.getBoolean("Blink") ? 1f : 0f) : (s.getBoolean("On") ? 1f : 0f);
            case "buzzer":
                return s.getBoolean("On") ? 1f : 0f;
            case "joystick":
                return "y".equals(port) ? s.getFloat("Y") : s.getFloat("X");
            case "slider":
                return s.getFloat("Val");
            case "lamp_row": {
                int bit = lampRowBit(port);
                return bit >= 0 && (s.getByte("Bits") & (1 << bit)) != 0 ? 1f : 0f;
            }
            case "toggle2":
                return s.getByte("Pos") != 0 ? 1f : 0f;
            case "toggle3":
                return s.getByte("Pos");
            case "knob": {
                int det = s.getByte("Detents");
                float v = s.getFloat("Val");
                return det > 1 ? Math.round(v * (det - 1)) : v;
            }
            case "wheel":
                return "rate".equals(port) ? s.getFloat("Rate") : s.getFloat("Ang");
            case "lamp":
                return "dim".equals(port) ? s.getFloat("Dim") : (s.getBoolean("On") ? 1f : 0f);
            case "meter": case "digits": case "terminal":
                return s.getFloat("Val");
            case "crt_ppi": case "crt_a": case "crt_b": case "crt_e":
                switch (port) {
                    case "video": return s.getByte("Video");
                    case "az_mark": return s.getFloat("AzMark");
                    case "rng_mark": return s.getFloat("RngMark");
                    case "bright": return s.getFloat("Bright");
                    case "mti": return s.getBoolean("Mti") ? 1f : 0f;
                    case "iff": return s.getBoolean("Iff") ? 1f : 0f;
                    default: return 0f;
                }
            default:
                return 0f;
        }
    }

    /** 图求值把 IN 端口值写进输出部件（灯/表/数码/端子/CRT 显示参数）。返回状态是否变化。 */
    public boolean setInput(CompoundTag s, String port, float value) {
        if (!Float.isFinite(value)) return false;
        ConsolePartPortSpec spec = port(port);
        if (spec == null || spec.output()) return false;
        switch (id) {
            case "lamp":
                if ("on".equals(port)) return setBool(s, "On", value != 0f);
                return setFloat(s, "Dim", clamp(value, 0f, 1f));
            case "meter": {
                float mn = s.getFloat("Min"), mx = s.getFloat("Max");
                if (mx <= mn) { mn = 0f; mx = 1f; }
                return setFloat(s, "Val", clamp(value, mn, mx));
            }
            case "digits":
                return setFloat(s, "Val", value);
            case "terminal":
                return setFloat(s, "Val", value);
            case "lit_button":
                return setBool(s, "On", value != 0f);
            case "annunciator":
                if ("blink".equals(port)) return setBool(s, "Blink", value != 0f);
                return setBool(s, "On", value != 0f);
            case "buzzer":
                return setBool(s, "On", value != 0f);
            case "ant_panel":
                return setBool(s, "Ctl", value != 0f);
            case "iff_panel":
                if ("friend".equals(port)) return setBool(s, "Friend", value != 0f);
                if ("unknown".equals(port)) return setBool(s, "Unknown", value != 0f);
                return false;
            case "lamp_row": {
                int bit = lampRowBit(port);
                if (bit < 0) return false;
                int bits = s.getByte("Bits") & 0x0F;
                int nb = value != 0f ? (bits | (1 << bit)) : (bits & ~(1 << bit));
                if (nb == bits) return false;
                s.putByte("Bits", (byte) nb);
                return true;
            }
            case "crt_ppi": case "crt_a": case "crt_b": case "crt_e":
                switch (port) {
                    case "video": return setByteIfValid(s, "Video", Math.round(value), 0, 5); // ConsoleCorePorts.VIDEO_FC（FC-2）
                    case "az_mark": return setFloat(s, "AzMark", wrap360(value));
                    case "rng_mark": return setFloat(s, "RngMark", clamp(value, 0f, 1f));
                    case "bright": return setFloat(s, "Bright", clamp(value, 0f, 1f));
                    case "mti": return setBool(s, "Mti", value != 0f);
                    case "iff": return setBool(s, "Iff", value != 0f);
                    default: return false;
                }
            default:
                return false;
        }
    }

    /**
     * 句柄类信号（T：目标 shipId）在部件里存 {@code Ref}(long)，不经 float（精度）。
     * 第一期只有接线端子能承载 T。返回状态是否变化。
     */
    public boolean setHandle(CompoundTag s, String port, long ref) {
        ConsolePartPortSpec spec = port(port);
        if (spec == null || spec.output() || !"terminal".equals(id)) return false;
        boolean changed = s.getLong("Ref") != ref;
        s.putLong("Ref", ref);
        return changed;
    }

    public long readHandle(CompoundTag s, String port) {
        return "terminal".equals(id) ? s.getLong("Ref") : 0L;
    }

    // ------------------------------------------------------------------ 网络紧凑编码

    public void encodeState(FriendlyByteBuf buf, CompoundTag s) {
        for (ConsolePartField f : fields) {
            switch (f.kind()) {
                case BOOL: buf.writeBoolean(s.getBoolean(f.key())); break;
                case BYTE: buf.writeByte(s.getByte(f.key())); break;
                case UNIT: buf.writeShort(Math.round(clamp(s.getFloat(f.key()), 0f, 1f) * 65535f) & 0xFFFF); break;
                case ANGLE: buf.writeShort(Math.round(wrap360(s.getFloat(f.key())) / 360f * 65535f) & 0xFFFF); break;
                case FLOAT: {
                    float v = s.getFloat(f.key());
                    buf.writeFloat(Float.isFinite(v) ? v : 0f);
                    break;
                }
                case TEXT12: buf.writeUtf(clampText(s.getString(f.key())), ConsolePartField.TEXT_MAX * 4); break;
            }
        }
    }

    /** 解出的状态只含同步字段；解码失败（非有限 float）抛 {@link IllegalArgumentException}，由包解码器拒收。 */
    public CompoundTag decodeState(FriendlyByteBuf buf) {
        CompoundTag s = new CompoundTag();
        for (ConsolePartField f : fields) {
            switch (f.kind()) {
                case BOOL: s.putBoolean(f.key(), buf.readBoolean()); break;
                case BYTE: s.putByte(f.key(), buf.readByte()); break;
                case UNIT: s.putFloat(f.key(), (buf.readShort() & 0xFFFF) / 65535f); break;
                case ANGLE: s.putFloat(f.key(), (buf.readShort() & 0xFFFF) / 65535f * 360f); break;
                case FLOAT: {
                    float v = buf.readFloat();
                    if (!Float.isFinite(v)) throw new IllegalArgumentException("console part " + id + "." + f.key() + " not finite");
                    s.putFloat(f.key(), v);
                    break;
                }
                case TEXT12: s.putString(f.key(), clampText(buf.readUtf(ConsolePartField.TEXT_MAX * 4))); break;
            }
        }
        return s;
    }

    /** 客户端收到同步后：只覆盖同步字段，保留本地其它键。 */
    public void applySynced(CompoundTag target, CompoundTag synced) {
        for (ConsolePartField f : fields) {
            String k = f.key();
            if (!synced.contains(k)) continue;
            switch (f.kind()) {
                case BOOL: target.putBoolean(k, synced.getBoolean(k)); break;
                case BYTE: target.putByte(k, synced.getByte(k)); break;
                case UNIT: case ANGLE: case FLOAT: target.putFloat(k, synced.getFloat(k)); break;
                case TEXT12: target.putString(k, synced.getString(k)); break;
            }
        }
    }

    /** 同步字段编码后的最大字节数（容量预算用）。 */
    public int wireBytes() {
        int n = 0;
        for (ConsolePartField f : fields) {
            switch (f.kind()) {
                case BOOL: case BYTE: n += 1; break;
                case UNIT: case ANGLE: n += 2; break;
                case FLOAT: n += 4; break;
                case TEXT12: n += 1 + ConsolePartField.TEXT_MAX * 4; break;
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ 工具

    /** 四灯条端口 on1..on4 → 位 0..3；其它 -1。 */
    static int lampRowBit(String port) {
        if (port == null || port.length() != 3 || !port.startsWith("on")) return -1;
        int b = port.charAt(2) - '1';
        return b >= 0 && b < 4 ? b : -1;
    }

    public static String clampText(@Nullable String t) {
        if (t == null) return "";
        String s = t.replace('\n', ' ').replace('\r', ' ');
        return s.length() <= ConsolePartField.TEXT_MAX ? s : s.substring(0, ConsolePartField.TEXT_MAX);
    }

    public static float wrap360(float a) {
        if (!Float.isFinite(a)) return 0f;
        float r = a % 360f;
        return r < 0 ? r + 360f : r;
    }

    public static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static boolean setByteIfValid(CompoundTag s, String key, int v, int lo, int hi) {
        if (v < lo || v > hi) return false;
        boolean changed = s.getByte(key) != v;
        s.putByte(key, (byte) v);
        return changed;
    }

    private static boolean setFloat(CompoundTag s, String key, float v) {
        boolean changed = s.getFloat(key) != v;
        s.putFloat(key, v);
        return changed;
    }

    private static boolean setBool(CompoundTag s, String key, boolean v) {
        boolean changed = s.getBoolean(key) != v;
        s.putBoolean(key, v);
        return changed;
    }

    @Override
    public String toString() {
        return "ConsolePartType[" + id + " " + w + "x" + h + "]";
    }
}
