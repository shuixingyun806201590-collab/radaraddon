package com.yourname.radaraddon.arena;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 全服唯一对战房间（内存态） */
public final class ArenaRoom {

    private static final ArenaRoom INSTANCE = new ArenaRoom();

    public static ArenaRoom get() {
        return INSTANCE;
    }

    public ArenaState state = ArenaState.OPEN;
    public UUID hostId;
    public int countdownTicks;
    public int matchTicksLeft;
    public String statusLine = "等待玩家加入";
    public String lastResult = "";
    /** 单人开发局：不要求红方，不因空队秒判胜负 */
    public boolean devMatch = false;
    /** 单人开发测试总开关（需 OP3 /vsphys arena devmode on） */
    public boolean devToolsEnabled = false;
    /** PVE：玩家只能 BLUE/SPEC；RED 仅 AI */
    public boolean pveMode = false;
    /** 战斗员情报下次刷新剩余 tick */
    public int intelTicksLeft;
    public boolean intelReady;
    public double intelBlueX, intelBlueZ;
    public double intelRedX, intelRedZ;
    /** 剩余完整度低于该百分比判负，范围 10~50 */
    public int loseHpPercent = ArenaConfig.LOSE_HP_DEFAULT;
    /** 本场已进行 tick（倒计时+交战累计，用于结算时长） */
    public int elapsedTicks;

    private final ArenaParticipant[] blue = new ArenaParticipant[ArenaConfig.TEAM_SIZE];
    private final ArenaParticipant[] red = new ArenaParticipant[ArenaConfig.TEAM_SIZE];
    private final ArenaParticipant[] spec = new ArenaParticipant[ArenaConfig.SPEC_SIZE];
    private final Map<UUID, ArenaParticipant> byId = new LinkedHashMap<>();

    public double loseHpRatio() {
        int p = Math.max(ArenaConfig.LOSE_HP_MIN, Math.min(ArenaConfig.LOSE_HP_MAX, loseHpPercent));
        return p / 100.0;
    }

    public void setLoseHpPercent(int percent) {
        int step = 5;
        int v = Math.round(percent / (float) step) * step;
        loseHpPercent = Math.max(ArenaConfig.LOSE_HP_MIN, Math.min(ArenaConfig.LOSE_HP_MAX, v));
    }

    private ArenaRoom() {}

    public Collection<ArenaParticipant> all() {
        return byId.values();
    }

    public ArenaParticipant get(UUID id) {
        return byId.get(id);
    }

    public ArenaParticipant[] blueSlots() { return blue; }
    public ArenaParticipant[] redSlots() { return red; }
    public ArenaParticipant[] specSlots() { return spec; }

    public boolean isBusyState() {
        return state != ArenaState.OPEN;
    }

    public boolean isParticipant(UUID id) {
        return byId.containsKey(id);
    }

    public boolean isInMatch(UUID id) {
        ArenaParticipant p = byId.get(id);
        if (p == null) return false;
        return state == ArenaState.LOCKING || state == ArenaState.COUNTDOWN
                || state == ArenaState.LIVE || state == ArenaState.ENDING
                || state == ArenaState.RESTORE;
    }

    public List<ArenaParticipant> fighters(ArenaSide side) {
        List<ArenaParticipant> out = new ArrayList<>();
        ArenaParticipant[] arr = side == ArenaSide.BLUE ? blue : red;
        for (ArenaParticipant p : arr) {
            if (p != null) out.add(p);
        }
        return out;
    }

    public boolean sideHasReady(ArenaSide side) {
        for (ArenaParticipant p : fighters(side)) {
            if (p.ready && !p.isDevBot) return true;
            if (p.ready && p.isDevBot) return true;
        }
        return false;
    }

    public boolean canStartNormal() {
        if (state != ArenaState.OPEN) return false;
        if (pveMode) return canStartPve();
        boolean b = !fighters(ArenaSide.BLUE).isEmpty() && sideHasReady(ArenaSide.BLUE);
        boolean r = !fighters(ArenaSide.RED).isEmpty() && sideHasReady(ArenaSide.RED);
        return b && r;
    }

    /** PVE：蓝方有准备，红方至少 1 个 AI */
    public boolean canStartPve() {
        if (state != ArenaState.OPEN || !pveMode) return false;
        boolean blueReady = false;
        for (ArenaParticipant p : fighters(ArenaSide.BLUE)) {
            if (p.ready && !p.isDevBot) {
                blueReady = true;
                break;
            }
        }
        boolean redAi = false;
        for (ArenaParticipant p : fighters(ArenaSide.RED)) {
            if (p.isDevBot && p.ready) {
                redAi = true;
                break;
            }
        }
        return blueReady && redAi;
    }

    public void clearSlotArrays() {
        for (int i = 0; i < blue.length; i++) blue[i] = null;
        for (int i = 0; i < red.length; i++) red[i] = null;
        for (int i = 0; i < spec.length; i++) spec[i] = null;
    }

    public void rematerializeSlots() {
        clearSlotArrays();
        for (ArenaParticipant p : byId.values()) {
            if (p.side == ArenaSide.BLUE && p.slotIndex >= 0 && p.slotIndex < blue.length) {
                blue[p.slotIndex] = p;
            } else if (p.side == ArenaSide.RED && p.slotIndex >= 0 && p.slotIndex < red.length) {
                red[p.slotIndex] = p;
            } else if (p.side == ArenaSide.SPEC && p.slotIndex >= 0 && p.slotIndex < spec.length) {
                spec[p.slotIndex] = p;
            }
        }
    }

    public String join(ArenaParticipant p, ArenaSide side) {
        if (state != ArenaState.OPEN) return "§c对战进行中，无法加入";
        if (pveMode && side == ArenaSide.RED && !p.isDevBot) {
            return "§cPVE 模式：玩家只能加入 BLUE 或观战；RED 仅可添加 AI";
        }
        leaveInternal(p.playerId, false);
        ArenaParticipant[] arr = switch (side) {
            case BLUE -> blue;
            case RED -> red;
            case SPEC -> spec;
            default -> null;
        };
        if (arr == null) return "§c无效阵营";
        int idx = -1;
        for (int i = 0; i < arr.length; i++) {
            if (arr[i] == null) { idx = i; break; }
        }
        if (idx < 0) return "§c该侧已满";
        p.side = side;
        p.slotIndex = idx;
        p.ready = false;
        // 观战席不带船；切阵营时取消准备
        if (side == ArenaSide.SPEC) {
            p.shipStorageId = null;
            p.shipName = "";
        }
        byId.put(p.playerId, p);
        rematerializeSlots();
        // 房主必须是战斗席真人；机器人不当房主
        if (!p.isDevBot) {
            if (hostId == null || hostId.equals(p.playerId) || !byId.containsKey(hostId)
                    || isBotHost()) {
                hostId = p.isFighter() ? p.playerId : null;
                if (hostId == null) {
                    for (ArenaParticipant o : byId.values()) {
                        if (o.isFighter() && !o.isDevBot) { hostId = o.playerId; break; }
                    }
                }
            }
        } else if (hostId == null || isBotHost()) {
            for (ArenaParticipant o : byId.values()) {
                if (o.isFighter() && !o.isDevBot) { hostId = o.playerId; break; }
            }
        }
        statusLine = p.name + " → " + sideLabel(side);
        return null;
    }

    private boolean isBotHost() {
        if (hostId == null) return false;
        ArenaParticipant h = byId.get(hostId);
        return h != null && h.isDevBot;
    }

    public static String sideLabel(ArenaSide side) {
        return switch (side) {
            case BLUE -> "BLUE";
            case RED -> "RED";
            case SPEC -> "SPEC";
            default -> "?";
        };
    }

    public void leaveInternal(UUID id, boolean removeHost) {
        ArenaParticipant p = byId.remove(id);
        if (p == null) return;
        if (p.side == ArenaSide.BLUE && p.slotIndex >= 0 && p.slotIndex < blue.length) blue[p.slotIndex] = null;
        if (p.side == ArenaSide.RED && p.slotIndex >= 0 && p.slotIndex < red.length) red[p.slotIndex] = null;
        if (p.side == ArenaSide.SPEC && p.slotIndex >= 0 && p.slotIndex < spec.length) spec[p.slotIndex] = null;
        if (removeHost && id.equals(hostId)) {
            hostId = null;
            for (ArenaParticipant o : byId.values()) {
                if (o.isFighter()) { hostId = o.playerId; break; }
            }
        }
    }

    public void resetToOpen() {
        state = ArenaState.OPEN;
        countdownTicks = 0;
        matchTicksLeft = 0;
        elapsedTicks = 0;
        devMatch = false;
        intelTicksLeft = 0;
        intelReady = false;
        statusLine = "等待玩家加入";
        // 清掉 bot，保留真人席位基本信息但取消 ready / 船实体
        List<UUID> removeBots = new ArrayList<>();
        for (ArenaParticipant p : byId.values()) {
            if (p.isDevBot) {
                removeBots.add(p.playerId);
                continue;
            }
            p.ready = false;
            p.shipEntityId = 0;
            p.initialBlocks = 0;
            p.currentBlocks = 0;
            p.shipX = 0;
            p.shipZ = 0;
            p.previewTop = null;
            p.trackedBlockKeys = null;
            p.dead = false;
            p.disconnected = false;
            p.disconnectTicks = 0;
            p.inventorySnapshot = null;
        }
        for (UUID id : removeBots) leaveInternal(id, true);
        rematerializeSlots();
    }

    public void hardReset() {
        boolean keepPve = pveMode;
        int keepLose = loseHpPercent;
        byId.clear();
        clearSlotArrays();
        hostId = null;
        lastResult = "";
        resetToOpen();
        pveMode = keepPve;
        setLoseHpPercent(keepLose);
    }

    /** 开启 PVE 时把红方真人挪到观战；观战满则改 BLUE，避免席位丢失 */
    public int relocateHumanRedToSpec() {
        List<ArenaParticipant> move = new ArrayList<>();
        for (ArenaParticipant p : fighters(ArenaSide.RED)) {
            if (!p.isDevBot) move.add(p);
        }
        int n = 0;
        for (ArenaParticipant p : move) {
            String name = p.name;
            UUID id = p.playerId;
            UUID shipId = p.shipStorageId;
            String shipName = p.shipName;
            leaveInternal(id, false);
            ArenaParticipant np = new ArenaParticipant(id);
            np.name = name;
            String err = join(np, ArenaSide.SPEC);
            if (err != null) {
                err = join(np, ArenaSide.BLUE);
                if (err == null && shipId != null) {
                    np.shipStorageId = shipId;
                    np.shipName = shipName == null ? "" : shipName;
                }
            }
            if (err == null) n++;
        }
        return n;
    }
}
