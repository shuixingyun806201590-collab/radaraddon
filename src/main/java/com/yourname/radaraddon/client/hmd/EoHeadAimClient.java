package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.network.LockAirborneTargetPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SetAirborneModePacket;
import com.yourname.radaraddon.radar.EoHeadAimRules;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * AR-1 光电头瞄（客户端）：头瞄开着时准星从十字换成四角方框；每 tick 找准星锥内、400 格内、视线不挡的非友方船，
 * 方框吸附到它上面；按 F 方框闪烁 {@link EoHeadAimRules#LOCK_FLASH_MS} 后发光电锁定请求（服务端复核）。
 * 锁定后在机载雷达 HUD 上画绿色锁定框（不进光电吊舱画面）。
 */
public final class EoHeadAimClient {
    /** 光电锁定框颜色（绿）。不跟 HUD 调色走，跟雷达锁区分开。 */
    public static final int EO_GREEN = 0xFF3CFF6A;
    private static long candidate;
    private static long lockingId;
    private static long lockStartMs;

    private EoHeadAimClient() {}

    public static boolean active(SensorFeedCache.AirborneFeed feed) {
        return feed != null && feed.scan != null && feed.scan.eoAim;
    }

    /** Only the confirmed head lock qualifies, never a highlighted candidate or a radar track. */
    static String lmurStatus(SensorFeedCache.AirborneFeed feed) {
        return active(feed) && feed.scan.eoLockId != 0L ? "LOBL EO" : "LOAL DL";
    }

    public static long candidate() {
        return candidate;
    }

    public static boolean locking() {
        return lockingId != 0L;
    }

    public static void reset() {
        candidate = 0L;
        lockingId = 0L;
    }

    /** 客户端 tick：刷新吸附候选，闪烁时间到就发锁定请求。 */
    public static void tick(Minecraft mc, BlockPos radarPos) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        if (mc == null || mc.level == null || mc.player == null || !active(feed)) {
            reset();
            return;
        }
        candidate = pick(mc, radarPos, feed);
        if (lockingId == 0L) return;
        if (candidate != lockingId) {
            lockingId = 0L; // 闪烁中准星离开目标：放弃这次锁定
            return;
        }
        if (System.currentTimeMillis() - lockStartMs >= EoHeadAimRules.LOCK_FLASH_MS) {
            RadarAddonNetwork.INSTANCE.sendToServer(new LockAirborneTargetPacket(radarPos, lockingId, false,
                    LockAirborneTargetPacket.SOURCE_EO));
            lockingId = 0L;
        }
    }

    /** F：对准候选开始锁定（闪烁）；对着已锁的目标或准星下没东西时解除光电锁。 */
    public static void press(Minecraft mc, BlockPos radarPos) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        if (!active(feed) || mc.player == null) return;
        long locked = feed.scan.eoLockId;
        if (candidate != 0L && candidate != locked) {
            lockingId = candidate;
            lockStartMs = System.currentTimeMillis();
            return;
        }
        if (locked != 0L) {
            lockingId = 0L;
            RadarAddonNetwork.INSTANCE.sendToServer(new LockAirborneTargetPacket(radarPos, locked, false,
                    LockAirborneTargetPacket.SOURCE_EO));
            return;
        }
        mc.player.displayClientMessage(Component.literal(EoHeadAimRules.message(EoHeadAimRules.NO_TARGET)), true);
    }

    /** 头瞄开关键 / HUD 按钮。没有吊舱直接提示，不发包。 */
    public static void toggle(Minecraft mc, BlockPos radarPos) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(radarPos);
        if (feed == null || mc.player == null) return;
        boolean on = !active(feed);
        if (on && !feed.hasLinkedLaserPod) {
            mc.player.displayClientMessage(Component.literal(EoHeadAimRules.message(EoHeadAimRules.NO_POD)), true);
            return;
        }
        reset();
        RadarAddonNetwork.INSTANCE.sendToServer(new SetAirborneModePacket(radarPos, on ? "EO_AIM_ON" : "EO_AIM_OFF",
                feed.scrScanAngle, feed.scrScanEl, true));
    }

    /** 准星锥内最近（角度最小）的可锁目标；0 = 没有。 */
    static long pick(Minecraft mc, BlockPos radarPos, SensorFeedCache.AirborneFeed feed) {
        if (mc.level == null || !VS2ReflectionHelper.isVS2Present()) return 0L;
        Object ownShip = VS2ReflectionHelper.getShipManagingPos(mc.level, radarPos);
        long own = ownShip != null ? VS2ReflectionHelper.getShipId(ownShip) : 0L;
        // 客户端读不到伺服/铰接连接：和本机包围盒贴着的船按本机部件处理（服务端按连接图再拒一次）。
        AABB ownBox = ownShip != null ? VS2ReflectionHelper.getShipAABB(ownShip) : null;
        if (ownBox != null) ownBox = ownBox.inflate(2.0);
        Vec3 cam = com.yourname.radaraddon.client.ControlCraftCameraCompat.eyePos(mc);
        Vec3 look = com.yourname.radaraddon.client.ControlCraftCameraCompat.lookVec(mc);
        if (cam == null || look == null) return 0L;
        long best = 0L;
        double bestCone = EoHeadAimRules.CLIENT_CONE_DEG;
        for (Object ship : VS2ReflectionHelper.getAllShips(mc.level)) {
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id == 0L || id == own) continue;
            if (ownBox != null) {
                AABB box = VS2ReflectionHelper.getShipAABB(ship);
                if (box != null && ownBox.intersects(box)) continue;
            }
            if (isFriend(feed, id)) continue;
            Vec3 pin = AirborneHmdHud.visorCenter(mc, id, null);
            if (pin == null) continue;
            double dist = pin.distanceTo(cam);
            if (dist < EoHeadAimRules.MIN_RANGE || dist > EoHeadAimRules.RANGE) continue;
            double cone = EoHeadAimRules.coneDeg(cam.x, cam.y, cam.z, look.x, look.y, look.z, pin.x, pin.y, pin.z);
            if (cone > bestCone) continue;
            if (!clear(mc, cam, pin, own, id)) continue;
            bestCone = cone;
            best = id;
        }
        return best;
    }

    private static boolean isFriend(SensorFeedCache.AirborneFeed feed, long id) {
        if (feed == null || feed.targets == null) return false;
        for (AirborneRadarTarget t : feed.targets) {
            if (t.shipId() == id && t.iffFriend()) return true;
        }
        return false;
    }

    /** 与服务端同一条射线规则：未加载区块当空气，打到目标船本身或贴着目标算看得见。 */
    private static boolean clear(Minecraft mc, Vec3 from, Vec3 to, long own, long target) {
        WorldShipRayHit hit = WorldShipRayClip.clip(mc.level, from, to, own);
        if (hit == null || hit.miss()) return true;
        if (hit.shipId() != 0L && hit.shipId() == target) return true;
        return hit.location().distanceTo(from) + 12.0 >= from.distanceTo(to);
    }

    /** 准星四角框 + 吸附框 + 光电锁定绿框。头瞄开着时代替十字准星画。 */
    public static void draw(GuiGraphics g, Font font, Minecraft mc, SensorFeedCache.AirborneFeed feed,
                            int cx, int cy, int sw, int sh, float alpha) {
        int half = Math.max(10, Math.round(18 * HudLayoutPrefs.cross()));
        long now = System.currentTimeMillis();
        int col = HmdSymbology.withAlpha(EO_GREEN, alpha);
        HmdSymbology.drawBox(g, cx, cy, half, col, true);
        g.fill(cx, cy, cx + 1, cy + 1, col);
        HmdSymbology.text(g, font, "EO HMS", cx - half, cy + half + 3, HmdSymbology.withAlpha(EO_GREEN, alpha * 0.8f));
        long locked = feed != null && feed.scan != null ? feed.scan.eoLockId : 0L;
        if (candidate != 0L && candidate != locked) {
            Vec3 pin = AirborneHmdHud.visorCenter(mc, candidate, null);
            if (pin != null) {
                int[] p = HudWorldProjector.project(mc, pin, cx, cy, sw, sh);
                boolean show = lockingId == 0L || (now / 90L) % 2L == 0L; // 锁定过程中闪烁
                if (p[2] != 0 && show) {
                    int c = HmdSymbology.withAlpha(lockingId != 0L ? HmdSymbology.WHITE : EO_GREEN, alpha);
                    HmdSymbology.drawBox(g, p[0], p[1], half - 4, c, true);
                    if (lockingId != 0L) HmdSymbology.text(g, font, "EO...", p[0] + half, p[1] - 4, c);
                }
            }
        }
        if (locked != 0L) {
            Vec3 fallback = null;
            if (feed.targets != null) {
                for (AirborneRadarTarget t : feed.targets) {
                    if (t.shipId() == locked) {
                        fallback = t.pos();
                        break;
                    }
                }
            }
            Vec3 pin = AirborneHmdHud.visorCenter(mc, locked, fallback);
            if (pin != null) {
                int[] p = HudWorldProjector.project(mc, pin, cx, cy, sw, sh);
                int lockHalf = half + 2;
                if (p[2] != 0) {
                    HmdSymbology.drawBox(g, p[0], p[1], lockHalf, col, false);
                    HmdSymbology.drawBox(g, p[0], p[1], lockHalf - 2, col, false);
                    HmdSymbology.text(g, font, "EO LCK", p[0] + lockHalf + 2, p[1] - 4, col);
                    Vec3 cam = com.yourname.radaraddon.client.ControlCraftCameraCompat.eyePos(mc);
                    if (cam != null) {
                        HmdSymbology.textCentered(g, font, String.format("R %.2f", pin.distanceTo(cam) / 1000.0),
                                p[0], p[1] + lockHalf + 2, col);
                    }
                } else {
                    HmdSymbology.drawCaret(g, p[0], p[1], p[0] - cx, p[1] - cy, col);
                }
            }
        }
    }
}
