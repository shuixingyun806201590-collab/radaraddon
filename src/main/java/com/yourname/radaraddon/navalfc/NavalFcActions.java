package com.yourname.radaraddon.navalfc;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.cannon.BatteryTelescopeBridge;
import com.yourname.radaraddon.firecontrol.MunitionProbe;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** 计划板操作（由网络包调用）。 */
public final class NavalFcActions {

    private NavalFcActions() {}

    public static void handle(ServerLevel sl, ServerPlayer player, BlockPos console,
                              byte op, byte missionId, BlockPos bank, boolean hasPoint,
                              Vec3 point, long shipId, String extra) {
        if (!NetworkGuards.requireNearBlock(player, console, NetworkGuards.NAVAL_FC_RANGE)) return;
        // 只读已加载区块里已有的方块实体：必须真是火控计算机（反炮兵雷达只能推目标）。
        if (!NavalFcConsoleGuard.allows(ExistingBlockEntities.get(sl, console), op)) return;
        long own = NavalFcSlewBridge.shipIdAt(sl, console);
        if (own == 0L) {
            player.sendSystemMessage(Component.literal("计算机必须装在 VS 船上"));
            return;
        }
        NavalFcSavedData data = NavalFcSavedData.get(sl);
        NavalFcBoard board = data.board(own);
        board.ownShipId = own;
        if (bank != null && !BlockPos.ZERO.equals(bank)
                && (op == NavalFcBoard.START || op == NavalFcBoard.FIRE || op == NavalFcBoard.NEW
                || op == NavalFcBoard.SELECT_BANK)) {
            board.selectedBank = bank.immutable();
        }
        if (hasPoint && point != null && point.lengthSqr() > 1
                && (op == NavalFcBoard.START || op == NavalFcBoard.FIRE)
                && !NavalFcSlewBridgeInner.aimOnOwnShip(sl, own, point)) {
            board.cueIsShip = false;
            board.cueShipId = 0L;
            board.cuePoint = point;
        }
        switch (op) {
            case NavalFcBoard.NEW -> {
                byte id = board.allocId();
                if (id == 0) {
                    player.sendSystemMessage(Component.literal("任务槽已满"));
                    return;
                }
                NavalFcMission m = new NavalFcMission(id);
                var sel = bankOf(board, board.selectedBank);
                if (sel != null && sel.wpn == NavalFcWeaponIntel.ORDNANCE) {
                    m.qty = 1;
                    m.intervalTicks = 10;
                } else if (sel != null && sel.wpn == NavalFcWeaponIntel.ROCKET) {
                    m.qty = Math.max(1, Math.min(NavalFcMission.MAX_QTY, sel.ready > 0 ? sel.ready : sel.guns));
                    m.intervalTicks = 10;
                }
                board.missions.add(m);
                board.selectedId = id;
                player.sendSystemMessage(Component.literal("已开 PG 任务 M" + id));
            }
            case NavalFcBoard.DELETE -> {
                byte id = missionId != 0 ? missionId : (board.selected() != null ? board.selected().id : 0);
                if (id == 0 && !board.missions.isEmpty()) {
                    id = board.missions.get(board.missions.size() - 1).id;
                }
                byte del = id;
                board.missions.removeIf(m -> m.id == del);
                if (board.selectedId == del) {
                    board.selectedId = board.missions.isEmpty() ? 0 : board.missions.get(0).id;
                }
            }
            case NavalFcBoard.PAUSE -> {
                NavalFcMission m = board.get(missionId);
                if (m != null && m.status == NavalFcMission.ACTIVE) m.status = NavalFcMission.PAUSED;
            }
            case NavalFcBoard.RESUME, NavalFcBoard.START -> {
                NavalFcMission m = board.get(missionId);
                if (m == null) m = board.selected();
                if (m == null) {
                    player.sendSystemMessage(Component.literal("先按 NEW 开任务"));
                    return;
                }
                if (m.status == NavalFcMission.PAUSED) {
                    m.status = NavalFcMission.ACTIVE;
                    m.armed = true;
                    player.sendSystemMessage(Component.literal("任务 M" + m.id + " 继续"));
                    return;
                }
                if (m.legs.isEmpty()) {
                    Vec3 p = board.cueValid() ? board.cuePoint : Vec3.ZERO;
                    if (p.lengthSqr() < 1) {
                        player.sendSystemMessage(Component.literal("先在 GPS 图点选着弹点"));
                        return;
                    }
                    if (NavalFcSlewBridgeInner.aimOnOwnShip(sl, own, p)) {
                        player.sendSystemMessage(Component.literal("GPS 落在本船上，请点地图远处或敌舰"));
                        return;
                    }
                    appendLeg(sl, board, m, bank, board.cueIsShip ? board.cueShipId : 0L, p);
                }
                if (NavalFcWeaponIntel.ordinanceSelected(board)) {
                    m.qty = 1;
                }
                if (m.needsB() && (m.aimB == null || m.aimB.lengthSqr() < 1)) {
                    player.sendSystemMessage(Component.literal(m.pattern == NavalFcMission.PATTERN_CREEP
                            ? "徐进弹幕：先在 GPS 图点一下终点 B"
                            : "覆盖弹幕：先在 GPS 图点一下对角 B"));
                    return;
                }
                m.status = NavalFcMission.ACTIVE;
                m.armed = true;
                m.fired = 0;
                BlockPos liveOrd = NavalFcSlewBridgeInner.findOrdinanceFirePos(sl, board, board.selectedBank);
                if (NavalFcWeaponIntel.ordinanceSelected(board) || liveOrd != null) {
                    m.delayTicks = 0;
                    m.waitTicks = 0;
                    int n = NavalFcSlewBridgeInner.fireMissionPulseCount(sl, board, m);
                    if (n > 0) {
                        m.fired += n;
                        m.armed = false;
                        m.status = NavalFcMission.DONE;
                        NavalFcFireNet.fanoutFire(sl, own, board);
                        player.sendSystemMessage(Component.literal("弹道导弹已发射"));
                    } else {
                        m.armed = false;
                        m.status = NavalFcMission.EDIT;
                        player.sendSystemMessage(Component.literal(
                                NavalFcSlewBridgeInner.ordinanceDeny(sl, board)));
                    }
                    break;
                }
                if (NavalFcWeaponIntel.skipMissionDelay(board)) {
                    m.delayTicks = 0;
                    m.waitTicks = 0;
                }
                m.waitTicks = Math.max(0, m.delayTicks);
                player.sendSystemMessage(Component.literal("任务 M" + m.id + " 进入射击"
                        + (m.delayTicks > 0 ? ("  T+" + String.format("%.1f", m.delayTicks / 20.0) + "s") : "")));
            }
            case NavalFcBoard.TOGGLE_AUTO -> {
                NavalFcMission m = board.get(missionId);
                if (m == null) m = board.selected();
                if (m == null) {
                    player.sendSystemMessage(Component.literal("先按 NEW 开任务再切 AUTO"));
                    return;
                }
                m.autoFire = !m.autoFire;
                player.sendSystemMessage(Component.literal(m.autoFire ? "已开自动齐射" : "已关自动齐射（SEMI）"));
            }
            case NavalFcBoard.SELECT -> board.selectedId = missionId;
            case NavalFcBoard.SELECT_BANK -> {
                if (bank != null && !BlockPos.ZERO.equals(bank)) board.selectedBank = bank.immutable();
            }
            case NavalFcBoard.BIND_BANK -> {
                NavalFcMission m = board.get(missionId);
                if (m == null || m.legs.size() >= NavalFcMission.MAX_LEGS) return;
                if (bank == null || BlockPos.ZERO.equals(bank)) bank = board.selectedBank;
                if (BlockPos.ZERO.equals(bank)) return;
                if (m.findByBank(bank) != null) return;
                NavalFcMission.Leg l = new NavalFcMission.Leg();
                l.bank = bank.immutable();
                l.shell = defaultShell(sl, bank);
                m.legs.add(l);
            }
            case NavalFcBoard.ADD_POINT -> {
                NavalFcMission m = board.ensureSelected(missionId);
                if (m == null) {
                    player.sendSystemMessage(Component.literal("先按 NEW 开任务"));
                    return;
                }
                Vec3 p = hasPoint ? point : board.cuePoint;
                if (p == null || p.lengthSqr() < 1) {
                    player.sendSystemMessage(Component.literal("先在 PPI 点选 GPS 或等指示器"));
                    return;
                }
                appendLeg(sl, board, m, bank, 0L, p);
            }
            case NavalFcBoard.ADD_SHIP -> {
                NavalFcMission m = board.ensureSelected(missionId);
                if (m == null) {
                    player.sendSystemMessage(Component.literal("先按 NEW 开任务"));
                    return;
                }
                long sid = shipId != 0L ? shipId : (board.cueIsShip ? board.cueShipId : 0L);
                if (sid == 0L) {
                    player.sendSystemMessage(Component.literal("先点选态势接触再按 +SHIP"));
                    return;
                }
                Vec3 p = VsShipCache.get(sl, sid).map(c -> c.pos()).orElse(Vec3.ZERO);
                appendLeg(sl, board, m, bank, sid, p);
            }
            case NavalFcBoard.UNDO_LEG -> {
                NavalFcMission m = board.get(missionId);
                if (m == null) m = board.selected();
                if (m == null || m.legs.isEmpty()) {
                    player.sendSystemMessage(Component.literal("没有可撤销的计划段"));
                    return;
                }
                m.legs.remove(m.legs.size() - 1);
            }
            case NavalFcBoard.FIRE -> {
                NavalFcSlewBridge.refreshShip(sl, own, false);
                if (NavalFcWeaponIntel.ordinanceSelected(board)) {
                    if (!board.cueValid()) {
                        player.sendSystemMessage(Component.literal("弹道导弹：先在 GPS 图点选目标"));
                        break;
                    }
                    if (NavalFcSlewBridgeInner.aimOnOwnShip(sl, own, board.cuePoint)) {
                        player.sendSystemMessage(Component.literal("GPS 落在本船上，请点地图远处或敌舰"));
                        break;
                    }
                    boolean ok = NavalFcSlewBridgeInner.fireSelectedOrdinance(sl, board);
                    NavalFcFireNet.fanoutFire(sl, own, board);
                    player.sendSystemMessage(Component.literal(ok ? "弹道导弹已发射"
                            : NavalFcSlewBridgeInner.ordinanceDeny(sl, board)));
                    break;
                }
                NavalFcMission live = board.selected();
                if (live == null) live = board.primaryLive();
                if (live != null && (live.status == NavalFcMission.EDIT || live.status == NavalFcMission.PAUSED)) {
                    handle(sl, player, console, NavalFcBoard.START, live.id, bank, hasPoint, point, shipId, extra);
                    live = board.get(live.id);
                    if (live != null && live.status == NavalFcMission.ACTIVE && live.armed) {
                        if (live.waitTicks <= 0) {
                            int n = NavalFcSlewBridgeInner.fireMissionPulseCount(sl, board, live);
                            if (n > 0) {
                                live.fired += n;
                                if (live.fired >= Math.max(1, live.qty)) {
                                    live.armed = false;
                                    live.status = NavalFcMission.DONE;
                                } else {
                                    int gap = live.salvo ? live.intervalTicks : live.staggerTicks;
                                    live.waitTicks = Math.max(1, gap);
                                }
                                NavalFcFireNet.fanoutFire(sl, own, board);
                                player.sendSystemMessage(Component.literal("PG 已出管  " + n + "发  " + live.fired + "/" + live.qty));
                            } else {
                                player.sendSystemMessage(Component.literal("任务已进入射击，等待管冷却/装填"));
                            }
                        } else {
                            player.sendSystemMessage(Component.literal("延迟中 T+" + String.format("%.1f", live.waitTicks / 20.0) + "s"));
                        }
                        return;
                    }
                    return;
                }
                if (live != null && live.status == NavalFcMission.ACTIVE && live.armed) {
                    if (NavalFcWeaponIntel.ordinanceSelected(board) || missionUsesOrdinance(board, live)) {
                        live.waitTicks = 0;
                        int n = NavalFcSlewBridgeInner.fireMissionPulseCount(sl, board, live);
                        if (n > 0) {
                            live.fired += n;
                            live.armed = false;
                            live.status = NavalFcMission.DONE;
                            NavalFcFireNet.fanoutFire(sl, own, board);
                            player.sendSystemMessage(Component.literal("弹道导弹已发射"));
                        } else {
                            player.sendSystemMessage(Component.literal(
                                    NavalFcSlewBridgeInner.ordinanceDeny(sl, board)));
                        }
                        return;
                    }
                    player.sendSystemMessage(Component.literal("任务进行中，用 PAU 暂停或 CAN 取消"));
                    return;
                }
                boolean hasPlan = live != null && live.status == NavalFcMission.ACTIVE && !live.legs.isEmpty();
                if (!hasPlan && !board.cueValid()) {
                    player.sendSystemMessage(Component.literal("没有交战目标：点选态势或 GPS 图，或 NEW+GO 开 PG 任务"));
                    break;
                }
                if (board.banks.isEmpty()) {
                    player.sendSystemMessage(Component.literal("本船没有登记的炮组或弹道导弹（TAOV 视线火控或模块化弹芯，且区块已加载）"));
                    break;
                }
                boolean any = NavalFcSlewBridgeInner.fireSemi(sl, board);
                NavalFcFireNet.fanoutFire(sl, own, board);
                if (any) {
                    player.sendSystemMessage(Component.literal("已下令射击"));
                } else {
                    player.sendSystemMessage(Component.literal("没有可射炮组/导弹（未占用、未装好或炮未组装）"));
                }
            }
            case NavalFcBoard.SET_SHELL -> {
                NavalFcMission m = board.get(missionId);
                if (m == null) return;
                BlockPos b = bank != null && !BlockPos.ZERO.equals(bank) ? bank : board.selectedBank;
                NavalFcMission.Leg l = m.findByBank(b);
                if (l != null && extra != null && !extra.isEmpty()) l.shell = extra;
            }
            case NavalFcBoard.SET_CUE_SHIP -> {
                if (shipId == 0L || shipId == own) {
                    player.sendSystemMessage(Component.literal("不能把本舰设成 GPS 目标"));
                    return;
                }
                board.cueIsShip = true;
                board.cueShipId = shipId;
                VsShipCache.get(sl, shipId).ifPresent(c -> board.cuePoint = c.pos());
            }
            case NavalFcBoard.SET_CUE_POINT -> {
                if (!hasPoint) return;
                if (NavalFcSlewBridgeInner.aimOnOwnShip(sl, own, point)) {
                    player.sendSystemMessage(Component.literal("GPS 落在本船上，请点地图远处或敌舰"));
                    return;
                }
                board.cueIsShip = false;
                board.cueShipId = 0L;
                board.cuePoint = point;
            }
            case NavalFcBoard.TAKE_DESIGNATOR -> {
                Vec3 p = NavalFcSlewBridgeInner.designatorPoint(sl, own);
                long sid = NavalFcSlewBridgeInner.designatorShip(sl, own);
                if (sid != 0L) {
                    board.cueIsShip = true;
                    board.cueShipId = sid;
                    board.cuePoint = p.lengthSqr() > 1 ? p : VsShipCache.get(sl, sid).map(c -> c.pos()).orElse(p);
                    player.sendSystemMessage(Component.literal("已接收指示器目标"));
                } else if (p.lengthSqr() > 1) {
                    board.cueIsShip = false;
                    board.cueShipId = 0L;
                    board.cuePoint = p;
                    player.sendSystemMessage(Component.literal("已接收指示器 GPS"));
                } else {
                    player.sendSystemMessage(Component.literal("同船没有开机的坐标指示器"));
                }
            }
            case NavalFcBoard.TOGGLE_LINK -> {
                long tgt = shipId;
                if (tgt == 0L || tgt == own) {
                    player.sendSystemMessage(Component.literal("点选态势上的 DL 友舰再按 LNK"));
                    return;
                }
                if (board.linkedShips.contains(tgt)) {
                    board.linkedShips.remove(tgt);
                    player.sendSystemMessage(Component.literal("已断开射击数据链"));
                } else if (!NavalFcFireNet.allows(sl, own, tgt)) {
                    player.sendSystemMessage(Component.literal("无法链接：双方需计算机+搜索数据链+友军且≤4000m"));
                    return;
                } else if (board.linkedShips.size() >= NavalFcFireNet.MAX_LINKS) {
                    player.sendSystemMessage(Component.literal("链路已满"));
                    return;
                } else {
                    board.linkedShips.add(tgt);
                    data.board(tgt).linkedShips.remove(own);
                    player.sendSystemMessage(Component.literal("已链接友舰射击计算机 "
                            + NavalFcFireNet.callsign(sl, tgt)));
                }
            }
            case NavalFcBoard.TOGGLE_TRAJ -> {
                board.highAngle = !board.highAngle;
                player.sendSystemMessage(Component.literal(NavalFcWeaponIntel.ordinanceSelected(board)
                        ? (board.highAngle ? "弹道：高空突防" : "弹道：低空突防")
                        : (board.highAngle ? "弹道：高抛（高射界）" : "弹道：低伸（低射界）")));
            }
            case NavalFcBoard.SET_IFF -> {
                int code = IffRegistry.clamp((int) shipId);
                board.iffCode = code;
                IffRegistry.setByPlayer(sl, own, code, "navalfc@ship=" + own, player);
                player.sendSystemMessage(Component.literal(code == 0
                        ? "IFF 已清除（激光火箭不再跟手持指示器）"
                        : String.format("IFF 已绑定 %04d（激光火箭跟同码指示器）", code)));
            }
            case NavalFcBoard.SET_QTY -> {
                NavalFcMission m = board.get(missionId);
                if (m == null) m = board.selected();
                if (m == null) return;
                m.qty = (int) Math.max(1, Math.min(NavalFcMission.MAX_QTY, shipId));
            }
            case NavalFcBoard.SET_INTERVAL -> {
                NavalFcMission m = board.get(missionId);
                if (m == null) m = board.selected();
                if (m == null) return;
                m.intervalTicks = (int) Math.max(1, Math.min(400, shipId));
            }
            case NavalFcBoard.SET_DELAY -> {
                NavalFcMission m = board.get(missionId);
                if (m == null) m = board.selected();
                if (m == null) return;
                if (NavalFcWeaponIntel.skipMissionDelay(board) || missionUsesOrdinance(board, m)) {
                    m.delayTicks = 0;
                    m.waitTicks = 0;
                    return;
                }
                m.delayTicks = (int) Math.max(0, Math.min(1200, shipId));
            }
            case NavalFcBoard.TOGGLE_CREEP -> {
                NavalFcMission m = board.get(missionId);
                if (m == null) m = board.ensureSelected(missionId);
                if (m == null) return;
                m.setPattern(m.pattern == NavalFcMission.PATTERN_CREEP
                        ? NavalFcMission.PATTERN_POINT : NavalFcMission.PATTERN_CREEP);
                m.aimB = m.needsB() ? m.aimB : Vec3.ZERO;
                player.sendSystemMessage(Component.literal(m.pattern == NavalFcMission.PATTERN_CREEP
                        ? "徐进弹幕：A 点挨个炸到 B，把鼠标移到 GPS 再点一下定终点"
                        : "弹幕已关"));
            }
            case NavalFcBoard.SET_PATTERN -> {
                NavalFcMission m = board.get(missionId);
                if (m == null) m = board.ensureSelected(missionId);
                if (m == null) return;
                m.setPattern((byte) shipId);
                player.sendSystemMessage(Component.literal(switch (m.pattern) {
                    case NavalFcMission.PATTERN_BOX -> "覆盖弹幕：方框内逐格打击，GPS 点对角 B";
                    case NavalFcMission.PATTERN_CREEP -> "徐进弹幕：从 A 挨个慢慢炸到 B";
                    default -> "弹幕已关，打当前着弹点";
                }));
            }
            case NavalFcBoard.SET_AIM_B -> {
                if (!hasPoint) return;
                NavalFcMission m = board.ensureSelected(missionId);
                if (m == null) return;
                if (!m.needsB()) m.setPattern(NavalFcMission.PATTERN_BOX);
                if (!board.cueValid()) {
                    board.cuePoint = point;
                    board.cueIsShip = false;
                    board.cueShipId = 0L;
                    return;
                }
                m.aimB = point;
            }
            case NavalFcBoard.CANCEL -> {
                NavalFcMission m = board.get(missionId);
                if (m == null) m = board.selected();
                if (m == null) return;
                m.status = NavalFcMission.EDIT;
                m.armed = false;
                m.fired = 0;
                m.waitTicks = m.delayTicks;
                player.sendSystemMessage(Component.literal("任务 M" + m.id + " 已取消"));
            }
            case NavalFcBoard.SET_SALVO -> {
                NavalFcMission m = board.get(missionId);
                if (m == null) m = board.selected();
                if (m == null) return;
                m.salvo = shipId != 0L;
                player.sendSystemMessage(Component.literal(m.salvo ? "齐射：所选挂架同时出管" : "顺序：一管一发，间隔可调"));
            }
            case NavalFcBoard.SET_STAGGER -> {
                NavalFcMission m = board.get(missionId);
                if (m == null) m = board.selected();
                if (m == null) return;
                m.staggerTicks = (int) Math.max(0, Math.min(400, shipId));
            }
            case NavalFcBoard.TOGGLE_PYLON -> {
                NavalFcMission m = board.get(missionId);
                if (m == null) m = board.selected();
                if (m == null) return;
                if (bank == null || BlockPos.ZERO.equals(bank)) {
                    m.pylons.clear();
                    player.sendSystemMessage(Component.literal("全管：该炮组全部发射管"));
                    break;
                }
                java.util.List<BlockPos> known = new java.util.ArrayList<>();
                var sel = bankOf(board, board.selectedBank);
                if (sel != null) {
                    for (var p : sel.pylons) {
                        if (p.pos != null) known.add(p.pos);
                    }
                }
                m.togglePylon(bank, known);
            }
            case NavalFcBoard.TOGGLE_CIC_SLEW -> {
                board.cicSlew = !board.cicSlew;
                NavalFcSlewBridge.refreshShip(sl, own, false);
                player.sendSystemMessage(Component.literal(board.cicSlew
                        ? "射击计算机接管瞄准（CIC）"
                        : "已交还 TAOV 视线火控（玩家视角瞄准）"));
            }
            default -> {
            }
        }
        NavalFcFireNet.pushCue(sl, own, board);
        data.setDirty();
    }

    public static void setCueShip(ServerLevel sl, long ownShip, long targetShip) {
        if (ownShip == 0L || targetShip == 0L || targetShip == ownShip) return;
        NavalFcSavedData data = NavalFcSavedData.get(sl);
        NavalFcBoard board = data.board(ownShip);
        board.cueIsShip = true;
        board.cueShipId = targetShip;
        VsShipCache.get(sl, targetShip).ifPresent(c -> board.cuePoint = c.pos());
        NavalFcFireNet.pushCue(sl, ownShip, board);
        data.setDirty();
    }

    public static void setCuePoint(ServerLevel sl, long ownShip, Vec3 point) {
        if (ownShip == 0L || point == null || point.lengthSqr() < 1) return;
        if (NavalFcSlewBridgeInner.aimOnOwnShip(sl, ownShip, point)) return;
        NavalFcSavedData data = NavalFcSavedData.get(sl);
        NavalFcBoard board = data.board(ownShip);
        board.cueIsShip = false;
        board.cueShipId = 0L;
        board.cuePoint = point;
        NavalFcFireNet.pushCue(sl, ownShip, board);
        data.setDirty();
    }

    public static void markFromTelescope(ServerPlayer player, ServerLevel sl, Vec3 look, int rangeZero) {
        BatteryTelescopeBridge.Claim claim = BatteryTelescopeBridge.claimForPlayer(player.getUUID());
        if (claim == null) return;
        BlockPos tel = claim.telescope();
        long own = NavalFcSlewBridge.shipIdAt(sl, tel);
        if (own == 0L) own = NavalFcSlewBridge.shipIdAt(sl, claim.controller());
        if (own == 0L) {
            player.sendSystemMessage(Component.literal("炮队镜不在船上"));
            return;
        }
        int rz = Math.max(50, rangeZero);
        Vec3 origin = VsShipCache.getBlockWorldPos(sl, tel);
        Vec3 dir = look.lengthSqr() < 1e-8 ? new Vec3(0, 0, 1) : look.normalize();
        Vec3 point = origin.add(dir.scale(rz));
        NavalFcSavedData data = NavalFcSavedData.get(sl);
        NavalFcBoard board = data.board(own);
        NavalFcMission m = board.selected();
        if (m == null || (m.status != NavalFcMission.EDIT && m.status != NavalFcMission.PAUSED
                && m.status != NavalFcMission.ACTIVE)) {
            board.cueIsShip = false;
            board.cueShipId = 0L;
            board.cuePoint = point;
            player.sendSystemMessage(Component.literal("已推点到交战目标"));
        } else {
            appendLeg(sl, board, m, claim.controller(), 0L, point);
            player.sendSystemMessage(Component.literal("已追加 GPS 段"));
        }
        data.setDirty();
    }

    public static boolean fireTelescopeBank(ServerPlayer player, ServerLevel sl) {
        BatteryTelescopeBridge.Claim claim = BatteryTelescopeBridge.claimForPlayer(player.getUUID());
        if (claim == null) return false;
        return NavalFcSlewBridgeInner.fireOneBank(sl, claim.controller());
    }

    private static NavalFcBoard.NavalFcBankView bankOf(NavalFcBoard board, BlockPos pos) {
        if (board == null || board.banks.isEmpty()) return null;
        if (pos != null && !BlockPos.ZERO.equals(pos)) {
            for (var v : board.banks) {
                if (pos.equals(v.pos)) return v;
            }
        }
        return board.banks.get(0);
    }

    private static void appendLeg(ServerLevel sl, NavalFcBoard board, NavalFcMission m,
                                  BlockPos bank, long shipId, Vec3 aim) {
        if (m.legs.size() >= NavalFcMission.MAX_LEGS) return;
        if (bank == null || BlockPos.ZERO.equals(bank)) bank = board.selectedBank;
        if (BlockPos.ZERO.equals(bank)) {
            if (!board.banks.isEmpty()) bank = board.banks.get(0).pos;
        }
        if (bank == null || BlockPos.ZERO.equals(bank)) return;
        NavalFcMission.Leg exist = m.findByBank(bank);
        if (exist != null) {
            exist.aim = aim;
            exist.shipId = shipId;
            exist.state = NavalFcMission.LEG_PLAN;
            return;
        }
        NavalFcMission.Leg l = new NavalFcMission.Leg();
        l.bank = bank.immutable();
        l.shell = defaultShell(sl, bank);
        l.aim = aim;
        l.shipId = shipId;
        m.legs.add(l);
    }

    private static String defaultShell(ServerLevel sl, BlockPos bank) {
        var v = MunitionProbe.probeNear(sl, bank, 4.0);
        String id = NavalFcSlewBridgeInner.shellId(v);
        return id == null || id.isEmpty() ? NavalFcMission.ANY_SHELL : id;
    }

    private static boolean missionUsesOrdinance(NavalFcBoard board, NavalFcMission m) {
        if (m == null || board == null) return false;
        if (NavalFcWeaponIntel.ordinanceSelected(board)) return true;
        for (NavalFcMission.Leg l : m.legs) {
            if (l == null || l.bank == null) continue;
            for (var v : board.banks) {
                if (v.pos.equals(l.bank) && v.wpn == NavalFcWeaponIntel.ORDNANCE) return true;
            }
        }
        return false;
    }
}
