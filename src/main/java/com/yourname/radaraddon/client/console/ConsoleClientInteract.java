package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsoleAct;
import com.yourname.radaraddon.console.ConsoleActPacket;
import com.yourname.radaraddon.console.ConsoleFaceFrame;
import com.yourname.radaraddon.console.ConsoleHit;
import com.yourname.radaraddon.console.ConsoleNetwork;
import com.yourname.radaraddon.console.ConsolePanelBlockEntity;
import com.yourname.radaraddon.console.ConsolePart;
import com.yourname.radaraddon.console.ConsolePartItem;
import com.yourname.radaraddon.console.ConsolePartType;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 站着用准星操作部件（PL-008 D0 三问②）：右键点 / 右键按住拖动 / 滚轮 / Shift+滚轮配置。
 * 只发 {@link ConsoleActPacket}（面板、格子、动作、增量/档位、seq）：拖动累计成<b>增量</b>每 tick 合并 1 包，
 * 拨杆/档位发<b>目标档位</b>（TK-007 §2 / §3.8）。租约先本地判断（{@link ConsoleClientLease}）。
 * Shift+空手右键 = 拆部件，走服务端 {@code ConsolePanelBlock.use}，这里不拦。
 */
public final class ConsoleClientInteract {

    private static final long MSG_INTERVAL_MS = 400L;

    private static int seq;
    private static long lastSentTick = Long.MIN_VALUE;
    private static long lastMsgMs;

    // 合并队列（本 tick 已发过一包时暂存；WHEEL_DELTA / 滚轮步数累加，其它后到覆盖）
    @Nullable private static BlockPos qPanel;
    private static int qCell, qAction;
    private static float qValue;
    private static boolean queued;

    // 右键按住：按钮续按 / 旋钮手轮拖动
    @Nullable private static BlockPos holdPanel;
    private static int holdCell;
    private static byte holdKind; // 0 无 1 按钮 2 旋钮 3 手轮
    private static double dragLastX, dragLastY, dragAccum;
    /** 操纵杆当前偏转（客户端累计，-1..1） */
    private static double stickX, stickY;
    private static boolean rmbWasDown;

    private ConsoleClientInteract() {}

    public static void reset() {
        seq = 0;
        lastSentTick = Long.MIN_VALUE;
        queued = false;
        qPanel = null;
        holdPanel = null;
        holdKind = 0;
        rmbWasDown = false;
    }

    // ------------------------------------------------------------------ 右键

    public static void onRightClick(PlayerInteractEvent.RightClickBlock e) {
        if (!e.getLevel().isClientSide() || e.getHand() != InteractionHand.MAIN_HAND) return;
        Player player = e.getEntity();
        if (player == null || player.isShiftKeyDown()) return;              // Shift = 拆部件（服务端 use）
        if (player.getMainHandItem().getItem() instanceof ConsolePartItem) return; // 放置走 useOn
        if (!player.getMainHandItem().isEmpty()) return;
        BlockEntity be = ExistingBlockEntities.get(e.getLevel(), e.getPos());
        if (!(be instanceof ConsolePanelBlockEntity panel)) return;
        BlockHitResult bhr = e.getHitVec(); // 已是 BlockHitResult（Java 17 不许同类型 instanceof 模式）
        if (bhr == null) return;
        ConsoleHit hit = hitOf(panel, bhr);
        if (hit == null) return;
        ConsolePart part = panel.parts().at(hit.cx, hit.cy);
        if (part == null) return;
        quietCancel(e);
        Minecraft mc = Minecraft.getInstance();
        if (!panel.powered()) {
            msg(mc.player, "console.err.no_core");
            return;
        }
        BlockPos pos = e.getPos().immutable();
        ConsolePartType t = part.type;
        if (t.leased && ConsoleClientLease.blocked(pos, part.cell, player.getId(), System.currentTimeMillis())) {
            msg(mc.player, "console.err.busy");
            return;
        }
        switch (t.id) {
            case "button":
                send(pos, part.cell, ConsoleAct.PRESS, 0f);
                beginHold(pos, part.cell, (byte) 1);
                break;
            case "toggle2":
                send(pos, part.cell, ConsoleAct.TOGGLE_TO, part.state.getByte("Pos") != 0 ? 0f : 1f);
                break;
            case "toggle3":
                send(pos, part.cell, ConsoleAct.TOGGLE_TO, Math.min(1, part.state.getByte("Pos") + 1));
                break;
            case "knob":
                beginHold(pos, part.cell, (byte) 2);
                break;
            case "wheel":
                beginHold(pos, part.cell, (byte) 3);
                break;
            case "guarded_button":
                if (!part.state.getBoolean("Cover")) {
                    send(pos, part.cell, ConsoleAct.TOGGLE_TO, 1f); // 先掀盖
                } else {
                    send(pos, part.cell, ConsoleAct.PRESS, 0f);
                    beginHold(pos, part.cell, (byte) 1);
                }
                break;
            case "lit_button":
                send(pos, part.cell, ConsoleAct.PRESS, 0f);
                beginHold(pos, part.cell, (byte) 1);
                break;
            case "iff_panel": {
                // 部件内横向 texel（16 宽）：拨轮 → 那一位 +1；按钮 → 询问
                double tx = (hit.s * ConsoleFaceFrame.CELLS - part.cx()) / part.w * 16.0;
                int k = ConsolePartMesh.iffHit(tx);
                if (k == 4) {
                    send(pos, part.cell, ConsoleAct.PRESS, 0f);
                    beginHold(pos, part.cell, (byte) 1);
                } else if (k >= 0) {
                    send(pos, part.cell, ConsoleAct.KNOB_TO, ConsolePartMesh.iffBump(Math.round(part.state.getFloat("Code")), k, 1));
                }
                break;
            }
            case "ant_panel": {
                // FC-4 天线部件：选择钮 → 下一个候选碟；SHR / EXC / CLR → 按下（服务端绑到火控席的火控上）
                double tx = (hit.s * ConsoleFaceFrame.CELLS - part.cx()) / part.w * 16.0;
                double ty = (hit.t * ConsoleFaceFrame.CELLS - part.cy()) / part.h * 8.0;
                int k = ConsolePartMesh.antHit(tx, ty);
                if (k == 0) {
                    int n = Math.max(1, part.state.getByte("Count"));
                    send(pos, part.cell, ConsoleAct.KNOB_TO, (part.state.getByte("Pos") + 1) % n);
                } else if (k > 0) {
                    send(pos, part.cell, ConsoleAct.PRESS, k); // 一次性命令钮：服务端到时自动弹起，不续按
                }
                break;
            }
            case "selector": {
                int n = Math.max(2, part.state.getByte("Count"));
                send(pos, part.cell, ConsoleAct.KNOB_TO, (part.state.getByte("Pos") + 1) % n);
                break;
            }
            case "key_switch":
                send(pos, part.cell, ConsoleAct.TOGGLE_TO, part.state.getByte("Pos") != 0 ? 0f : 1f);
                break;
            case "joystick":
                stickX = 0;
                stickY = 0;
                beginHold(pos, part.cell, (byte) 4);
                break;
            case "slider":
                beginHold(pos, part.cell, (byte) 5);
                break;
            case "crt_ppi": case "crt_a": case "crt_b": case "crt_e": {
                // 部件内 u 向右、v 向上，0..1
                float pu = (hit.s * ConsoleFaceFrame.CELLS - part.cx()) / part.w;
                float pv = (hit.t * ConsoleFaceFrame.CELLS - part.cy()) / part.h;
                send(pos, part.cell, ConsoleAct.CRT_CLICK, ConsoleAct.packUv(pu, pv));
                break;
            }
            default:
                break; // 灯/表/数码/端子/铭牌：无右键动作
        }
    }

    // ------------------------------------------------------------------ 滚轮

    public static void onScroll(InputEvent.MouseScrollingEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;
        if (!(mc.hitResult instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) return;
        BlockEntity be = ExistingBlockEntities.get(mc.level, bhr.getBlockPos());
        if (!(be instanceof ConsolePanelBlockEntity panel)) return;
        ConsoleHit hit = hitOf(panel, bhr);
        if (hit == null) return;
        ConsolePart part = panel.parts().at(hit.cx, hit.cy);
        if (part == null) return;
        double delta = e.getScrollDelta();
        if (Math.abs(delta) < 1e-4) return;
        int dir = delta > 0 ? 1 : -1;
        BlockPos pos = bhr.getBlockPos().immutable();
        ConsolePartType t = part.type;
        boolean shift = mc.player.isShiftKeyDown();
        boolean handled = false;
        if (shift) {
            if (t.configCount > 0) {
                int cur = configIndex(part);
                int next = Math.floorMod(cur + dir, t.configCount);
                handled = guarded(panel, pos, part, mc) && send(pos, part.cell, ConsoleAct.CONFIG_TO, next);
            }
        } else {
            switch (t.id) {
                case "knob": {
                    int det = part.state.getByte("Detents");
                    if (det > 1) {
                        int cur = Math.round(part.state.getFloat("Val") * (det - 1));
                        int next = Math.max(0, Math.min(det - 1, cur + dir));
                        handled = guarded(panel, pos, part, mc) && (next == cur || send(pos, part.cell, ConsoleAct.KNOB_TO, next));
                    } else {
                        handled = guarded(panel, pos, part, mc) && send(pos, part.cell, ConsoleAct.WHEEL_DELTA, dir * ConsoleAct.KNOB_SCROLL_STEP);
                    }
                    break;
                }
                case "wheel":
                    handled = guarded(panel, pos, part, mc) && send(pos, part.cell, ConsoleAct.WHEEL_DELTA, dir);
                    break;
                case "toggle2":
                    handled = guarded(panel, pos, part, mc) && send(pos, part.cell, ConsoleAct.TOGGLE_TO, dir > 0 ? 1f : 0f);
                    break;
                case "toggle3": {
                    int next = Math.max(-1, Math.min(1, part.state.getByte("Pos") + dir));
                    handled = guarded(panel, pos, part, mc) && send(pos, part.cell, ConsoleAct.TOGGLE_TO, next);
                    break;
                }
                case "crt_ppi": case "crt_a": case "crt_b": case "crt_e":
                    handled = guarded(panel, pos, part, mc) && send(pos, part.cell, ConsoleAct.CRT_SCROLL, dir);
                    break;
                case "guarded_button": case "key_switch":
                    handled = guarded(panel, pos, part, mc) && send(pos, part.cell, ConsoleAct.TOGGLE_TO, dir > 0 ? 1f : 0f);
                    break;
                case "selector": {
                    int n = Math.max(2, part.state.getByte("Count"));
                    int next = Math.max(0, Math.min(n - 1, part.state.getByte("Pos") + dir));
                    handled = guarded(panel, pos, part, mc) && send(pos, part.cell, ConsoleAct.KNOB_TO, next);
                    break;
                }
                case "slider":
                    handled = guarded(panel, pos, part, mc) && send(pos, part.cell, ConsoleAct.WHEEL_DELTA, dir * ConsoleAct.KNOB_SCROLL_STEP);
                    break;
                case "ant_panel": {
                    int n = Math.max(1, part.state.getByte("Count"));
                    int next = Math.max(0, Math.min(n - 1, part.state.getByte("Pos") + dir));
                    handled = guarded(panel, pos, part, mc) && send(pos, part.cell, ConsoleAct.KNOB_TO, next);
                    break;
                }
                case "iff_panel": {
                    double tx = (hit.s * ConsoleFaceFrame.CELLS - part.cx()) / part.w * 16.0;
                    int k = ConsolePartMesh.iffHit(tx);
                    if (k >= 0 && k < 4) handled = guarded(panel, pos, part, mc)
                            && send(pos, part.cell, ConsoleAct.KNOB_TO, ConsolePartMesh.iffBump(Math.round(part.state.getFloat("Code")), k, dir));
                    break;
                }
                default:
                    break;
            }
        }
        boolean scrollable = t.accepts(ConsoleAct.WHEEL_DELTA) || t.accepts(ConsoleAct.KNOB_TO)
                || t.accepts(ConsoleAct.TOGGLE_TO) || t.accepts(ConsoleAct.CRT_SCROLL);
        if (handled || (shift ? t.configCount > 0 : scrollable)) {
            e.setCanceled(true); // 对着可滚动部件时不切换物品栏
        }
    }

    /** 未通电 / 被人租着 → 提示并返回 false。 */
    private static boolean guarded(ConsolePanelBlockEntity panel, BlockPos pos, ConsolePart part, Minecraft mc) {
        if (!panel.powered()) {
            msg(mc.player, "console.err.no_core");
            return false;
        }
        if (part.type.leased && mc.player != null
                && ConsoleClientLease.blocked(pos, part.cell, mc.player.getId(), System.currentTimeMillis())) {
            msg(mc.player, "console.err.busy");
            return false;
        }
        return true;
    }

    /** 当前配置档序号（与 {@code ConsolePartType.write(CONFIG_TO)} 的档位定义一致）。 */
    static int configIndex(ConsolePart part) {
        switch (part.type.id) {
            case "knob": {
                int det = part.state.getByte("Detents");
                return det <= 1 ? 0 : det - 1;
            }
            case "lamp": return part.state.getByte("Color");
            case "digits": return part.state.getByte("Fmt");
            case "terminal": return part.state.getByte("Type");
            case "crt_ppi": case "crt_a": case "crt_b": case "crt_e": return part.state.getByte("Zoom");
            case "lit_button": case "annunciator": case "lamp_row": return part.state.getByte("Color");
            case "selector": return Math.max(0, part.state.getByte("Count") - 2);
            case "buzzer": return part.state.getByte("Tone");
            default: return 0;
        }
    }

    // ------------------------------------------------------------------ 按住 / 拖动

    private static void beginHold(BlockPos pos, int cell, byte kind) {
        holdPanel = pos;
        holdCell = cell;
        holdKind = kind;
        dragAccum = 0;
        dragLastX = cursorX();
        dragLastY = cursorY();
        rmbWasDown = true;
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            holdKind = 0;
            queued = false;
            return;
        }
        long tick = mc.level.getGameTime();
        if (holdKind != 0 && holdPanel != null) {
            boolean rmb = mc.screen == null
                    && GLFW.glfwGetMouseButton(mc.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
            BlockEntity be = ExistingBlockEntities.get(mc.level, holdPanel);
            ConsolePart part = be instanceof ConsolePanelBlockEntity panel ? panel.parts().anchored(holdCell) : null;
            if (!rmb || part == null) {
                if (holdKind == 1 && part != null) send(holdPanel, holdCell, ConsoleAct.RELEASE, 0f);
                if (holdKind == 4 && part != null) send(holdPanel, holdCell, ConsoleAct.STICK_TO, ConsoleAct.packUv(0.5f, 0.5f)); // 松手回中
                holdKind = 0;
                holdPanel = null;
            } else {
                // 按住期间不挥手
                mc.player.swinging = false;
                mc.player.swingTime = 0;
                mc.player.attackAnim = 0f;
                mc.player.oAttackAnim = 0f;
                if (holdKind == 1) {
                    send(holdPanel, holdCell, ConsoleAct.PRESS, 0f); // 续按（≤ 1 包/tick）
                } else if (holdKind == 4) {
                    // 操纵杆：鼠标位移 → 偏转（右 / 上为正），每 tick 续发，服务端 6 tick 无包回中
                    double x = cursorX(), y = cursorY();
                    float sens = mc.options.sensitivity().get().floatValue() * 0.6f + 0.2f;
                    stickX = Math.max(-1, Math.min(1, stickX + (x - dragLastX) * sens * 0.008));
                    stickY = Math.max(-1, Math.min(1, stickY - (y - dragLastY) * sens * 0.008));
                    dragLastX = x;
                    dragLastY = y;
                    send(holdPanel, holdCell, ConsoleAct.STICK_TO, ConsoleAct.packUv((float) (stickX + 1) / 2f, (float) (stickY + 1) / 2f));
                } else if (holdKind == 5) {
                    // 推子：鼠标上下
                    double y = cursorY();
                    float sens = mc.options.sensitivity().get().floatValue() * 0.6f + 0.2f;
                    dragAccum += -(y - dragLastY) * sens * 0.004;
                    dragLastY = y;
                    if (Math.abs(dragAccum) > 1e-4) {
                        float d = (float) Math.max(-ConsoleAct.KNOB_DELTA_MAX, Math.min(ConsoleAct.KNOB_DELTA_MAX, dragAccum));
                        dragAccum = 0;
                        send(holdPanel, holdCell, ConsoleAct.WHEEL_DELTA, d);
                    }
                } else {
                    double x = cursorX();
                    double dx = x - dragLastX;
                    dragLastX = x;
                    float sens = mc.options.sensitivity().get().floatValue() * 0.6f + 0.2f;
                    if (holdKind == 2) {
                        int det = part.state.getByte("Detents");
                        dragAccum += dx * sens * 0.004; // 像素 → 0..1
                        if (det > 1) {
                            double step = 0.08;
                            if (Math.abs(dragAccum) >= step) {
                                int cur = Math.round(part.state.getFloat("Val") * (det - 1));
                                int next = Math.max(0, Math.min(det - 1, cur + (dragAccum > 0 ? 1 : -1)));
                                dragAccum = 0;
                                if (next != cur) send(holdPanel, holdCell, ConsoleAct.KNOB_TO, next);
                            }
                        } else if (Math.abs(dragAccum) > 1e-4) {
                            float d = (float) Math.max(-ConsoleAct.KNOB_DELTA_MAX, Math.min(ConsoleAct.KNOB_DELTA_MAX, dragAccum));
                            dragAccum = 0;
                            send(holdPanel, holdCell, ConsoleAct.WHEEL_DELTA, d);
                        }
                    } else {
                        dragAccum += dx * sens * 0.6; // 像素 → 度
                        if (Math.abs(dragAccum) >= 0.5) {
                            float d = (float) Math.max(-ConsoleAct.WHEEL_DELTA_MAX_DEG, Math.min(ConsoleAct.WHEEL_DELTA_MAX_DEG, dragAccum));
                            dragAccum = 0;
                            send(holdPanel, holdCell, ConsoleAct.WHEEL_DELTA, d);
                        }
                    }
                }
            }
        }
        flushQueue(tick);
    }

    // ------------------------------------------------------------------ 发包（≤ 1/tick，合并）

    /** @return true 已发或已入队 */
    static boolean send(BlockPos panel, int cell, int action, float value) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return false;
        long tick = mc.level.getGameTime();
        if (lastSentTick != tick && !queued) {
            emit(panel, cell, action, value, tick);
            return true;
        }
        if (queued && qPanel != null && qPanel.equals(panel) && qCell == cell && qAction == action
                && (action == ConsoleAct.WHEEL_DELTA || action == ConsoleAct.CRT_SCROLL)) {
            qValue += value; // 增量累加
        } else {
            qPanel = panel;
            qCell = cell;
            qAction = action;
            qValue = value;
        }
        queued = true;
        return true;
    }

    private static void flushQueue(long tick) {
        if (!queued || qPanel == null) return;
        if (lastSentTick == tick) return;
        BlockPos p = qPanel;
        queued = false;
        qPanel = null;
        emit(p, qCell, qAction, qValue, tick);
    }

    private static void emit(BlockPos panel, int cell, int action, float value, long tick) {
        if (action == ConsoleAct.WHEEL_DELTA) {
            // 按部件类型夹限（手轮 60° / 旋钮 0.25），与服务端 ConsolePartType.write 同值
            Minecraft mc = Minecraft.getInstance();
            BlockEntity be = mc.level == null ? null : ExistingBlockEntities.get(mc.level, panel);
            ConsolePart part = be instanceof ConsolePanelBlockEntity pb ? pb.parts().anchored(cell) : null;
            float lim = part != null && "wheel".equals(part.type.id) ? ConsoleAct.WHEEL_DELTA_MAX_DEG : ConsoleAct.KNOB_DELTA_MAX;
            value = Math.max(-lim, Math.min(lim, value));
        }
        if (!Float.isFinite(value)) return;
        seq++;
        lastSentTick = tick;
        ConsoleNetwork.sendToServer(new ConsoleActPacket(panel, cell, action, value, seq));
    }

    // ------------------------------------------------------------------ 工具

    @Nullable
    private static ConsoleHit hitOf(ConsolePanelBlockEntity panel, BlockHitResult bhr) {
        Vec3 loc = bhr.getLocation();
        BlockPos p = bhr.getBlockPos();
        return ConsoleHit.of(panel.frame(), bhr.getDirection(), loc.x - p.getX(), loc.y - p.getY(), loc.z - p.getZ());
    }

    private static double cursorX() {
        double[] cx = new double[1], cy = new double[1];
        GLFW.glfwGetCursorPos(Minecraft.getInstance().getWindow().getWindow(), cx, cy);
        return cx[0];
    }

    private static double cursorY() {
        double[] cx = new double[1], cy = new double[1];
        GLFW.glfwGetCursorPos(Minecraft.getInstance().getWindow().getWindow(), cx, cy);
        return cy[0];
    }

    private static void quietCancel(PlayerInteractEvent.RightClickBlock e) {
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.FAIL);
        Player p = e.getEntity();
        if (p != null) {
            p.swinging = false;
            p.swingTime = 0;
            p.attackAnim = 0f;
            p.oAttackAnim = 0f;
        }
    }

    private static void msg(@Nullable Player player, String key) {
        if (player == null) return;
        long now = System.currentTimeMillis();
        if (now - lastMsgMs < MSG_INTERVAL_MS) return;
        lastMsgMs = now;
        player.displayClientMessage(Component.translatable(key), true);
    }
}
