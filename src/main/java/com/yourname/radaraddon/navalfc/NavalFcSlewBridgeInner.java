package com.yourname.radaraddon.navalfc;

import com.verr1.controlcraft.foundation.data.ShipPhysics;
import com.verr1.taov.blocks.cannon_control.player_cannon_control.PlayerCannonControllerBlockEntity;
import com.verr1.taov.mixinduck.ICannonAccess;
import com.verr1.taov.util.VariableTicker;
import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.block.entity.NavalFireComputerBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import com.yourname.radaraddon.bread.block.entity.FarrocketslauncherheadBlockEntity;
import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import com.yourname.radaraddon.bread.cannon.MountedFarRocketContraption;
import com.yourname.radaraddon.bread.cannon.MountedOrdinanceContraption;
import com.yourname.radaraddon.cannon.BatteryTelescopeBridge;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.cannon.CannonScopeAimSample;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.cannon.ScopeTaovBridge;
import com.yourname.radaraddon.cannon.TurretRadarBind;
import com.yourname.radaraddon.cannon.naval.NavalCannonIds;
import com.yourname.radaraddon.firecontrol.FireControlPrediction;
import com.yourname.radaraddon.firecontrol.FireControlSolver;
import com.yourname.radaraddon.firecontrol.MunitionProbe;
import com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight;
import com.yourname.radaraddon.ordnance.OrdinanceBuild;
import com.yourname.radaraddon.ordnance.OrdinanceCoreBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceFirePlan;
import com.yourname.radaraddon.ordnance.OrdinanceKind;
import com.yourname.radaraddon.ordnance.OrdinanceLaunch;
import com.yourname.radaraddon.ordnance.OrdinanceLayout;
import com.yourname.radaraddon.ordnance.OrdinanceMissileEntity;
import com.yourname.radaraddon.ordnance.OrdinanceScan;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelFcr;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VSCompat;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.compat.cbcms.CbcMsDualCannonProbe;
import com.yourname.radaraddon.firecontrol.MunitionLoadout;
import com.yourname.radaraddon.firecontrol.FireControlSolution;

final class NavalFcSlewBridgeInner {

    private static final double ON_TARGET_DEG = 2.5;
    private static final int AUTO_COOLDOWN = 25;
    private static final Map<String, NavalFcAim> AIMS = new ConcurrentHashMap<>();
    /** 计算机船坞坐标：扫描绝不能用海面重心。 */
    private static final Map<Long, BlockPos> CONSOLE_HINT = new ConcurrentHashMap<>();
    /** 同船已加载视线火控（mixin 或 chunk BE 表登记，不依赖 running）。 */
    private static final Set<BlockPos> LIVE_CTRLS = ConcurrentHashMap.newKeySet();
    /** 火控上次确认的船 id。chunk 闪空时 shipIdAt 会变 0，靠这个把炮组留在本舰栏里。 */
    private static final Map<BlockPos, Long> CTRL_SHIP = new ConcurrentHashMap<>();
    private static final Map<BlockPos, Integer> BANK_MISS = new ConcurrentHashMap<>();
    private static final int BANK_HOLD_TICKS = 50;
    private static final Map<Long, Long> LAST_HARVEST = new ConcurrentHashMap<>();
    private static final int HARVEST_CHUNK_R = 8;
    private static final int HARVEST_PERIOD = 40;
    private static final int MAX_BANKS = 32;
    private static final Map<BlockPos, Long> LIVE_SEARCH = new ConcurrentHashMap<>();
    private static final Map<BlockPos, Long> LIVE_FCR = new ConcurrentHashMap<>();
    private static final Map<BlockPos, Long> LIVE_DES = new ConcurrentHashMap<>();
    private static final Map<BlockPos, Long> LIVE_ORD = new ConcurrentHashMap<>();
    private static final Map<BlockPos, MunitionLoadout> LAST_LOAD = new ConcurrentHashMap<>();

    static void noteConsole(long shipId, BlockPos pos) {
        if (shipId != 0L && pos != null) CONSOLE_HINT.put(shipId, pos.immutable());
    }

    /** 船上还有已加载的射击计算机。挖掉后清 hint，避免幽灵任务把 FCR 弹体藏掉。 */
    static boolean hasLiveConsole(ServerLevel sl, long shipId) {
        if (sl == null || shipId == 0L) {
            return false;
        }
        BlockPos p = CONSOLE_HINT.get(shipId);
        if (p == null || BlockPos.ZERO.equals(p)) {
            return false;
        }
        BlockEntity be = ExistingBlockEntities.get(sl, p);
        if (be instanceof NavalFireComputerBlockEntity && !be.isRemoved()) {
            return true;
        }
        CONSOLE_HINT.remove(shipId, p);
        return false;
    }

    @Nullable
    static BlockPos consolePos(long shipId) {
        return shipId == 0L ? null : CONSOLE_HINT.get(shipId);
    }

    static long shipIdForConsole(BlockPos pos) {
        if (pos == null || BlockPos.ZERO.equals(pos)) return 0L;
        for (var e : CONSOLE_HINT.entrySet()) {
            if (pos.equals(e.getValue())) return e.getKey();
        }
        return 0L;
    }

    static java.util.Set<Long> knownConsoleShips() {
        return java.util.Set.copyOf(CONSOLE_HINT.keySet());
    }

    static void noteSearch(ServerLevel sl, BlockPos pos) {
        noteLive(LIVE_SEARCH, sl, pos);
    }

    static void noteFcr(ServerLevel sl, BlockPos pos) {
        noteLive(LIVE_FCR, sl, pos);
    }

    static void noteDesignator(ServerLevel sl, BlockPos pos) {
        noteLive(LIVE_DES, sl, pos);
    }

    static void noteOrdnance(ServerLevel sl, BlockPos pos) {
        noteLive(LIVE_ORD, sl, pos);
    }

    static void clearDimension() {
        LIVE_CTRLS.clear();
        CTRL_SHIP.clear();
        BANK_MISS.clear();
        LIVE_SEARCH.clear();
        LIVE_FCR.clear();
        LIVE_DES.clear();
        LIVE_ORD.clear();
        CONSOLE_HINT.clear();
        LAST_HARVEST.clear();
        LAST_LOAD.clear();
        AIMS.clear();
        NavalFcPlotFxServer.clearAll();
    }

    private static void noteLive(Map<BlockPos, Long> map, ServerLevel sl, BlockPos pos) {
        if (sl == null || pos == null) return;
        long sid = shipIdAt(sl, pos);
        if (sid != 0L) map.put(pos.immutable(), sid);
    }

    private static void noteLiveController(ServerLevel sl, PlayerCannonControllerBlockEntity ctrl) {
        BlockPos p = ctrl.getBlockPos().immutable();
        LIVE_CTRLS.add(p);
        long sid = shipIdAt(sl, p);
        if (sid != 0L) CTRL_SHIP.put(p, sid);
    }

    private NavalFcSlewBridgeInner() {}

    static long shipIdAt(Level level, BlockPos pos) {
        Object ship = VS2ReflectionHelper.shipManaging(level, pos);
        if (ship == null) ship = VSCompat.getShipAt(level, pos);
        return ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
    }

    static boolean tryApplyScheduleAim(Object ctrlBe, Object tickCallback) {
        if (!(tickCallback instanceof VariableTicker.TickCallback callback)) return false;
        if (!tryApplyTickRotation(ctrlBe)) return false;
        callback.setCooldownTicks(2);
        return true;
    }

    /**
     * 接管 TAOV 视线火控的 yaw+pitch。弹道导弹当场解算（任务 bank 常是 ordinance_tel，
     * 不是火控方块坐标），不要只靠上一拍 AIMS，也不要被 horizontalMode 打成 0。
     */
    static boolean tryApplyTickRotation(Object ctrlBe) {
        if (!(ctrlBe instanceof PlayerCannonControllerBlockEntity ctrl)) return false;
        Level level = ctrl.getLevel();
        if (!(level instanceof ServerLevel sl) || level.isClientSide) return false;
        if (ScopeTaovBridge.isControllerClaimed(sl, ctrl.getBlockPos())) return false;
        if (BatteryTelescopeBridge.isControllerClaimed(sl, ctrl.getBlockPos())) return false;
        if (cicExcludedController(ctrl)) {
            AIMS.remove(aimKey(sl, ctrl.getBlockPos()));
            return false;
        }
        noteLiveController(sl, ctrl);
        NavalFcAim aim = resolveAim(sl, ctrl);
        if (aim == null) return false;
        applyAimToController(ctrl, aim);
        return true;
    }

    private static NavalFcAim resolveAim(ServerLevel sl, PlayerCannonControllerBlockEntity ctrl) {
        NavalFcAim live = liveOrdinanceAim(sl, ctrl);
        if (live != null) {
            String key = aimKey(sl, ctrl.getBlockPos());
            AIMS.put(key, live);
            return live;
        }
        return AIMS.get(aimKey(sl, ctrl.getBlockPos()));
    }

    private static void applyAimToController(PlayerCannonControllerBlockEntity ctrl, NavalFcAim aim) {
        if (ctrl == null || aim == null) {
            return;
        }
        ctrl.setTargetYaw(nonNan(aim.yaw));
        boolean holdPitch = !aim.forcePitch && (aim.horizontal || ctrl.horizontalMode());
        if (!holdPitch) {
            ctrl.setTargetPitch(nonNan(aim.pitch));
        } else {
            ctrl.setTargetPitch(0.0);
        }
        if (aim.forcePitch) {
            driveControllerMounts(ctrl, aim.yaw, aim.pitch);
        }
    }

    static void tickLevel(ServerLevel level) {
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        if ((level.getGameTime() & 1L) != 0L) return;
        NavalFcSavedData data = NavalFcSavedData.get(level);
        Set<String> keep = new HashSet<>();
        String prefix = level.dimension().location() + "|";
        for (var e : new ArrayList<>(data.boards.entrySet())) {
            if (e.getKey() == 0L) continue;
            // SavedData 是主世界一份；其它维 tick 时不要把 banks/cue 清掉
            if (VsShipCache.get(level, e.getKey()).isEmpty()) {
                for (BlockPos p : listLiveOnShip(level, e.getKey())) {
                    keep.add(aimKey(level, p));
                }
                continue;
            }
            tickBoard(level, e.getKey(), e.getValue(), data, keep, true);
        }
        AIMS.entrySet().removeIf(e -> e.getKey().startsWith(prefix) && !keep.contains(e.getKey()));
    }

    private static void tickBoard(ServerLevel sl, long shipId, NavalFcBoard board, NavalFcSavedData data,
                                  Set<String> keep, boolean allowAuto) {
        board.ownShipId = shipId;
        VsShipCache.get(sl, shipId).ifPresent(s -> board.ownWorld = s.pos());
        BlockPos consoleHint = CONSOLE_HINT.get(shipId);
        if (consoleHint != null) {
            Vec3 cw = VsShipCache.getBlockWorldPos(sl, consoleHint);
            if (cw != null && cw.lengthSqr() > 1
                    && (board.ownWorld == null || board.ownWorld.lengthSqr() < 1
                    || board.ownWorld.distanceToSqr(cw) > 2_000_000.0)) {
                board.ownWorld = cw;
            }
        }
        NavalFcPlotFxServer.beginShip(shipId);
        if (board.iffCode != 0) {
            if ((sl.getGameTime() % 80L) == 0L) {
                board.iffCode = IffRegistry.adopt(sl, shipId, board.iffCode, "navalfc@ship=" + shipId);
            }
        } else {
            int live = IffRegistry.get(sl, shipId);
            if (live != 0) board.iffCode = live;
        }
        NavalFcFireNet.prune(sl, shipId, board);
        List<BlockPos> ctrls = discoverControllers(sl, shipId);
        refreshContacts(sl, shipId, board);
        if (board.cueIsShip && board.cueShipId != 0L) {
            VsShipCache.get(sl, board.cueShipId).ifPresent(s -> board.cuePoint = s.pos());
        }
        NavalFcFireNet.pushCue(sl, shipId, board);
        for (NavalFcMission m : board.missions) {
            for (NavalFcMission.Leg l : m.legs) {
                if (l.shipId != 0L) {
                    VsShipCache.get(sl, l.shipId).ifPresent(s -> l.aim = s.pos());
                }
            }
            if (m.status == NavalFcMission.ACTIVE && m.armed && m.needsB()) {
                Vec3 a = board.cueValid() ? board.cuePoint
                        : (m.legs.isEmpty() || m.legs.get(0).aim == null ? Vec3.ZERO : m.legs.get(0).aim);
                Vec3 stepped = m.patternAim(a);
                if (stepped != null && stepped.lengthSqr() > 1) {
                    for (NavalFcMission.Leg l : m.legs) {
                        if (l.shipId == 0L) l.aim = stepped;
                    }
                }
            }
        }

        java.util.List<NavalFcBoard.NavalFcBankView> sticky = new java.util.ArrayList<>();
        for (var old : board.banks) {
            if (!dropFromCic(old)) sticky.add(old);
        }
        if (ctrls.isEmpty()) {
            for (var old : sticky) {
                if (old.pos != null && !BlockPos.ZERO.equals(old.pos)) ctrls.add(old.pos.immutable());
            }
        }
        board.banks.clear();
        board.seenShells.add(NavalFcMission.ANY_SHELL);
        int now = (int) sl.getGameTime();
        boolean pgBusy = false;
        for (NavalFcMission m : board.missions) {
            if (m.armed && m.status == NavalFcMission.ACTIVE) pgBusy = true;
        }

        for (BlockPos cp : ctrls) {
            try {
                if (sl.getChunkSource().getChunkNow(cp.getX() >> 4, cp.getZ() >> 4) == null) continue;
                BlockEntity be = existingBe(sl, cp);
                if (!(be instanceof PlayerCannonControllerBlockEntity ctrl)) continue;
                if (cicExcludedController(ctrl)) {
                    AIMS.remove(aimKey(sl, cp));
                    continue;
                }
                NavalFcBankSol sol = solveBank(sl, shipId, board, ctrl, now);
                if (sol.owned && sol.aimed) {
                    double yaw = ctrl.keepYawInRange(sol.yaw);
                    boolean forcePitch = ordinanceSol(sol);
                    if (ctrl.running() || forcePitch) {
                        NavalFcAim aim = new NavalFcAim(yaw, sol.pitch,
                                forcePitch ? false : ctrl.horizontalMode(), forcePitch);
                        String key = aimKey(sl, cp);
                        AIMS.put(key, aim);
                        keep.add(key);
                        applyAimToController(ctrl, aim);
                    }
                    if (allowAuto && ctrl.running() && !pgBusy && sol.green && sol.auto && !sol.maxRange
                            && now - sol.lastFire >= AUTO_COOLDOWN) {
                        if (fireMatching(sl, ctrl, sol.wantShell)) {
                            markFired(board, cp, now, sol);
                            data.setDirty();
                        }
                    }
                }
                NavalFcBoard.NavalFcBankView v = new NavalFcBoard.NavalFcBankView();
                v.pos = cp.immutable();
                v.guns = sol.guns;
                v.shell = sol.haveShell;
                v.green = sol.green;
                v.maxRange = sol.maxRange;
                v.owned = sol.owned;
                v.status = sol.status;
                v.wpn = sol.wpn;
                v.rangeM = sol.rangeM;
                v.laser = sol.laser;
                v.blastM = sol.blastM;
                v.ready = sol.ready;
                attachPylons(sl, ctrl, v);
                holdKind(v, stickyOf(sticky, cp));
                if (dropFromCic(v)) continue;
                board.banks.add(v);
                if (sol.haveShell != null && !sol.haveShell.isEmpty()) {
                    board.seenShells.add(sol.haveShell);
                }
                if (board.banks.size() >= MAX_BANKS) break;
            } catch (Throwable ignored) {
            }
        }
        appendOrdinanceBanks(sl, shipId, board, sticky, now, allowAuto, pgBusy, data, keep);
        holdMissingBanks(sl, board, sticky);
        board.banks.sort(Comparator.comparingLong(v -> v.pos == null ? 0L : v.pos.asLong()));
        keepSelectedBank(board);
        evictLastLoad();
        tickPgFire(sl, board, data);
        while (board.seenShells.size() > 32) {
            var it = board.seenShells.iterator();
            if (it.hasNext()) {
                String first = it.next();
                if (!NavalFcMission.ANY_SHELL.equals(first)) {
                    it.remove();
                } else if (it.hasNext()) {
                    it.next();
                    it.remove();
                } else break;
            } else break;
        }
        trackHits(sl, board, now);
        for (NavalFcMission m : board.missions) m.refreshDone();
        board.footer = footer(board);
    }

    private static String footer(NavalFcBoard board) {
        NavalFcMission sel = board.selected();
        String mode = sel != null && sel.autoFire ? "AUTO" : "SEMI";
        String slew = board.cicSlew ? "CIC" : "LOS";
        String cue = board.cueValid()
                ? (board.cueIsShip ? "CUE #" + board.cueShipId : "CUE GPS")
                : "NO CUE";
        int g = 0;
        for (var b : board.banks) if (b.green) g++;
        String lnk = board.linkedShips.isEmpty() ? "" : "  LNK " + board.linkedShips.size();
        String traj = NavalFcWeaponIntel.trajLabel(board);
        String iff = board.iffCode > 0 ? String.format("IFF %04d", board.iffCode) : "IFF ----";
        return slew + "  " + mode + "  " + traj + "  " + iff + "  " + cue + "  GREEN " + g + "/" + board.banks.size() + lnk;
    }

    private static NavalFcBankSol solveBank(ServerLevel sl, long ownShip, NavalFcBoard board,
                                     PlayerCannonControllerBlockEntity ctrl, int now) {
        NavalFcBankSol s = new NavalFcBankSol();
        BlockPos cp = ctrl.getBlockPos();
        List<ICannonAccess> all = uniqueMounts(safeAll(ctrl));
        s.guns = all.size();
        NavalFcShellSample samp = sampleShells(sl, all);
        s.haveShell = samp.majority;
        s.muzzle = worldMuzzle(sl, ownShip, cp, samp);
        NavalFcWeaponIntel.apply(s, samp.load);

        NavalFcMission.Leg liveLeg = liveLegForMounts(board, sl, cp, all);
        boolean cueFollow = liveLeg == null && board.cueValid() && board.cicSlew;
        s.owned = liveLeg != null || cueFollow;
        if (!s.owned) {
            s.status = "STANDBY";
            return s;
        }

        if (liveLeg != null) {
            s.wantShell = liveLeg.shell == null || liveLeg.shell.isEmpty()
                    ? NavalFcMission.ANY_SHELL : liveLeg.shell;
            s.target = liveLeg.aim;
            if (liveLeg.shipId != 0L) {
                VsShipCache.get(sl, liveLeg.shipId).ifPresent(c -> {
                    s.target = c.pos();
                    s.targetVel = c.vel() == null ? Vec3.ZERO : c.vel();
                });
                liveLeg.aim = s.target;
            }
            NavalFcMission owner = ownerMission(board, liveLeg);
            s.auto = owner != null && owner.autoFire && owner.status == NavalFcMission.ACTIVE;
            s.lastFire = liveLeg.fireTick;
        } else {
            s.wantShell = NavalFcMission.ANY_SHELL;
            s.target = board.cuePoint;
            if (board.cueIsShip) {
                VsShipCache.get(sl, board.cueShipId).ifPresent(c -> {
                    s.target = c.pos();
                    s.targetVel = c.vel() == null ? Vec3.ZERO : c.vel();
                });
            }
            NavalFcMission sel = board.selected();
            if (sel == null) sel = board.primaryLive();
            if (sel != null && sel.armed && sel.needsB() && board.cueValid() && !board.cueIsShip) {
                s.target = sel.patternAim(board.cuePoint);
            }
            s.auto = false;
            s.lastFire = -9999;
        }

        if (s.target == null) s.target = Vec3.ZERO;
        if (ordinanceSample(samp) || s.wpn == NavalFcWeaponIntel.ORDNANCE) {
            s.wpn = NavalFcWeaponIntel.ORDNANCE;
            applyOrdinanceAim(sl, ctrl, board, s, liveLeg, samp);
            return s;
        }
        boolean ammoOk = ammoMatches(s.wantShell, samp);
        if (!ammoOk) {
            s.status = "WAIT " + s.wantShell;
            return s;
        }
        if (samp.mounts.isEmpty()) {
            s.status = "NO GUN";
            return s;
        }

        // VS 线速度是格/秒；solver.simulate 把 gunVel 加到「格/tick」初速上。提前量仍用格/秒×秒。
        Vec3 ownVelTick = Vec3.ZERO;
        var cached = VsShipCache.get(sl, ownShip);
        if (cached.isPresent() && cached.get().vel() != null) {
            ownVelTick = cached.get().vel().scale(1.0 / 20.0);
        }

        MunitionLoadout load = samp.load;
        if (load == null) {
            s.status = "NO GUN";
            return s;
        }
        int maxT = load.flightTicksNavalFc();
        FireControlSolution sol = FireControlSolver.solveCbcOrMaxWarm(cp.asLong(),
                s.muzzle, ownVelTick, s.target, s.targetVel,
                load.charge(), load.gravity(), load.cd(), load.solverQuadratic(), maxT, board.highAngle);
        s.maxRange = sol.ok() && FireControlSolver.MAX_RANGE_HINT.equals(sol.failReason());
        Vec3 worldDir;
        if (sol.ok()) {
            worldDir = FireControlSolver.aimDirection(sol.yawDeg(), sol.pitchDeg());
            long predId = liveLeg != null ? liveLeg.shipId : (board.cueIsShip ? board.cueShipId : 0L);
            FireControlPrediction.publish(predId, s.target, sol.leadTarget(), sol.aimPoint(),
                    s.muzzle, sol, load);
            FireControlPrediction.maxTicks = maxT;
        } else {
            worldDir = s.target.subtract(s.muzzle);
        }
        if (worldDir.lengthSqr() < 1e-10) {
            s.status = "NO TGT";
            return s;
        }
        if (board.highAngle && s.haveShell != null && s.haveShell.contains("弹道导弹")
                && loftOrdnance(board, liveLeg)) {
            worldDir = OrdinanceLaunch.loftHigh(worldDir);
        }
        // 与 TAOV 玩家火控同一套：世界瞄准方向 → 船体坐标 → yawDeg/pitchDeg + pitchOffset
        Vector3dc dir = toShipDir(ctrl, worldDir);
        s.yaw = clampYaw(PlayerCannonControllerBlockEntity.yawDeg(dir));
        s.pitch = clampPitch(PlayerCannonControllerBlockEntity.pitchDeg(dir) + ctrl.pitchOffset());
        s.yaw = ctrl.keepYawInRange(s.yaw);
        s.aimed = true;

        boolean inArc = ctrl.safeYaw(s.yaw);
        boolean onTgt = onTarget(ctrl, sl, samp.mounts.get(0), s.yaw, s.pitch);
        boolean friend = false;
        long tgtShip = liveLeg != null ? liveLeg.shipId : (board.cueIsShip ? board.cueShipId : 0L);
        if (tgtShip != 0L && s.auto) {
            friend = IffRegistry.isFriend(sl, ownShip, tgtShip);
        }
        s.green = sol.ok() && inArc && onTgt && ammoOk && !friend;
        if (sol.ok()) {
            NavalFcPlotFxServer.addSol(ownShip, s.muzzle, ownVelTick, sol.leadTarget(), sol, load, s.green, maxT);
        }
        if (s.maxRange) s.status = "MAX RNG";
        else if (!inArc) s.status = "ARC";
        else if (!onTgt) s.status = "SLEW";
        else if (friend) s.status = "IFF";
        else if (s.green) s.status = "GREEN";
        else s.status = sol.failReason() == null || sol.failReason().isEmpty() ? "SOL" : sol.failReason();

        if (liveLeg != null) {
            liveLeg.green = s.green;
            liveLeg.maxRange = s.maxRange;
            liveLeg.status = s.status;
            liveLeg.etaSec = (float) sol.timeOfFlight();
        }
        return s;
    }

    private static boolean onTarget(PlayerCannonControllerBlockEntity ctrl, ServerLevel sl,
                                    BlockPos mount, double yaw, double pitch) {
        CannonScopeAimSample samp = CannonScopeAim.sample(sl, mount, 1f);
        if (samp == null || samp.look() == null) return true;
        Vector3dc dir = toShipDir(ctrl, samp.look());
        double cy = clampYaw(PlayerCannonControllerBlockEntity.yawDeg(dir));
        double cp = clampPitch(PlayerCannonControllerBlockEntity.pitchDeg(dir) + ctrl.pitchOffset());
        return angDiff(cy, yaw) <= ON_TARGET_DEG
                && Math.abs(cp - pitch) <= ON_TARGET_DEG + 2;
    }

    private static double angDiff(double a, double b) {
        double d = (a - b) % 360.0;
        if (d > 180) d -= 360;
        if (d < -180) d += 360;
        return Math.abs(d);
    }

    private static boolean ordinanceSol(NavalFcBankSol s) {
        if (s == null) return false;
        if (s.wpn == NavalFcWeaponIntel.ORDNANCE) return true;
        return s.haveShell != null && s.haveShell.contains("弹道导弹");
    }

    private static boolean ordinanceSample(NavalFcShellSample samp) {
        if (samp == null) return false;
        if (samp.majority != null && samp.majority.contains("弹道导弹")) return true;
        if (samp.load != null && samp.load.label() != null && samp.load.label().contains("弹道导弹")) return true;
        for (String id : samp.perMount) {
            if (id != null && id.contains("弹道导弹")) return true;
        }
        return false;
    }

    private static void applyOrdinanceAim(ServerLevel sl, PlayerCannonControllerBlockEntity ctrl,
                                          NavalFcBoard board, NavalFcBankSol s,
                                          @Nullable NavalFcMission.Leg liveLeg, NavalFcShellSample samp) {
        if (s.target == null || s.target.lengthSqr() < 1) {
            s.status = "NO TGT";
            return;
        }
        Vec3 worldDir = ordinanceWorldDir(s.muzzle, s.target, loftOrdnance(board, liveLeg));
        if (worldDir.lengthSqr() < 1e-10) {
            s.status = "NO TGT";
            return;
        }
        Vector3dc dir = toShipDir(ctrl, worldDir);
        s.yaw = clampYaw(PlayerCannonControllerBlockEntity.yawDeg(dir));
        s.pitch = clampPitch(PlayerCannonControllerBlockEntity.pitchDeg(dir) + ctrl.pitchOffset());
        s.yaw = ctrl.keepYawInRange(s.yaw);
        s.aimed = true;
        boolean inArc = ctrl.safeYaw(s.yaw);
        boolean onTgt = samp.mounts.isEmpty()
                || onTarget(ctrl, sl, samp.mounts.get(0), s.yaw, s.pitch);
        boolean friend = false;
        long tgtShip = liveLeg != null ? liveLeg.shipId : (board.cueIsShip ? board.cueShipId : 0L);
        if (tgtShip != 0L && s.auto) {
            friend = IffRegistry.isFriend(sl, board.ownShipId, tgtShip);
        }
        double dist = Math.hypot(s.target.x - s.muzzle.x, s.target.z - s.muzzle.z);
        s.maxRange = dist > OrdinanceBallisticFlight.RANGE_M;
        boolean stacked = s.haveShell != null && s.haveShell.contains("弹道导弹");
        s.green = stacked && !s.maxRange && inArc && onTgt && !friend;
        if (s.maxRange) s.status = "MAX RNG";
        else if (!inArc) s.status = "ARC";
        else if (!onTgt) s.status = "SLEW";
        else if (friend) s.status = "IFF";
        else if (!stacked) s.status = "WAIT STACK";
        else if (s.green) s.status = "GREEN";
        else s.status = "SOL";
        if (liveLeg != null) {
            liveLeg.green = s.green;
            liveLeg.maxRange = s.maxRange;
            liveLeg.status = s.status;
            liveLeg.etaSec = (float) (dist / Math.max(1.0, 20.0 * (board.highAngle
                    ? OrdinanceBallisticFlight.HIGH_CRUISE : OrdinanceBallisticFlight.LOW_SPEED)));
        }
    }

    private static Vec3 ordinanceWorldDir(Vec3 muzzle, Vec3 target, boolean high) {
        Vec3 d = (target == null ? Vec3.ZERO : target).subtract(muzzle == null ? Vec3.ZERO : muzzle);
        if (d.lengthSqr() < 1e-10) {
            return new Vec3(0.0, 1.0, 0.0);
        }
        if (high) {
            return OrdinanceLaunch.loftHigh(d);
        }
        Vec3 n = d.normalize();
        if (n.y >= 0.02) {
            return n;
        }
        Vec3 flat = new Vec3(n.x, 0.0, n.z);
        if (flat.lengthSqr() < 1e-8) {
            return new Vec3(0.0, 0.08, 1.0).normalize();
        }
        return flat.normalize().add(0.0, 0.08, 0.0).normalize();
    }

    /** 雷达锁舰走防空直指，不要把 CIC 陆地 GPS 高抛套到空中目标。 */
    private static boolean loftOrdnance(@Nullable NavalFcBoard board, @Nullable NavalFcMission.Leg liveLeg) {
        if (board == null || !board.highAngle) {
            return false;
        }
        if (board.cueIsShip) {
            return false;
        }
        return liveLeg == null || liveLeg.shipId == 0L;
    }

    @Nullable
    private static NavalFcMission.Leg liveLegForMounts(NavalFcBoard board, ServerLevel sl, BlockPos ctrlPos,
                                                       List<ICannonAccess> all) {
        NavalFcMission.Leg l = liveLegFor(board, ctrlPos);
        if (l != null) {
            return l;
        }
        if (all == null) {
            return null;
        }
        for (ICannonAccess c : all) {
            BlockPos p = null;
            try {
                p = c.taov$getBlockPos();
            } catch (Throwable ignored) {
            }
            if (p == null) {
                continue;
            }
            l = liveLegFor(board, p);
            if (l != null) {
                return l;
            }
            BlockPos bind = OrdinanceTelNestOps.bindPos(sl, p);
            if (bind != null && !bind.equals(p)) {
                l = liveLegFor(board, bind);
                if (l != null) {
                    return l;
                }
            }
            if (c instanceof OrdinanceTelBlockEntity) {
                OrdinanceLayout layout = scanOrdinanceAt(sl, p);
                if (layout != null && layout.corePos() != null) {
                    l = liveLegFor(board, layout.corePos());
                    if (l != null) {
                        return l;
                    }
                }
            }
        }
        return null;
    }

    @Nullable
    private static NavalFcAim liveOrdinanceAim(ServerLevel sl, PlayerCannonControllerBlockEntity ctrl) {
        if (ctrl == null || sl == null) {
            return null;
        }
        BlockPos cp = ctrl.getBlockPos();
        long sid = shipIdAt(sl, cp);
        if (sid == 0L) {
            Long remembered = CTRL_SHIP.get(cp);
            if (remembered != null) {
                sid = remembered;
            }
        }
        if (sid == 0L) {
            return null;
        }
        NavalFcBoard board = NavalFcSavedData.get(sl).boards.get(sid);
        if (board == null) {
            return null;
        }
        List<ICannonAccess> all = uniqueMounts(safeAll(ctrl));
        boolean maybeOrd = false;
        for (ICannonAccess c : all) {
            if (c instanceof OrdinanceTelBlockEntity) {
                maybeOrd = true;
                break;
            }
            try {
                PitchOrientedContraptionEntity poce = c.taov$getContraption();
                if (poce != null && poce.isAlive()
                        && poce.getContraption() instanceof MountedOrdinanceContraption) {
                    maybeOrd = true;
                    break;
                }
            } catch (Throwable ignored) {
            }
        }
        if (!maybeOrd) {
            return null;
        }
        NavalFcShellSample samp = sampleShells(sl, all);
        boolean ord = ordinanceSample(samp);
        if (!ord) {
            for (ICannonAccess c : all) {
                if (c instanceof OrdinanceTelBlockEntity tel) {
                    MunitionLoadout load = probeTel(sl, tel);
                    if (load != null && load.label() != null && load.label().contains("弹道导弹")) {
                        ord = true;
                        break;
                    }
                }
                try {
                    PitchOrientedContraptionEntity poce = c.taov$getContraption();
                    if (poce != null && poce.isAlive()
                            && poce.getContraption() instanceof MountedOrdinanceContraption) {
                        ord = true;
                        break;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        if (!ord) {
            return null;
        }
        NavalFcMission.Leg liveLeg = liveLegForMounts(board, sl, cp, all);
        boolean cueFollow = liveLeg == null && board.cueValid() && board.cicSlew;
        if (liveLeg == null && !cueFollow) {
            return null;
        }
        if (liveLeg == null && TurretRadarBind.trackFor(sl, cp).isPresent()) {
            return null;
        }
        Vec3 target;
        if (liveLeg != null) {
            target = liveLeg.aim;
            if (liveLeg.shipId != 0L) {
                var cached = VsShipCache.get(sl, liveLeg.shipId);
                if (cached.isPresent()) {
                    target = cached.get().pos();
                }
            }
        } else {
            target = board.cuePoint;
            if (board.cueIsShip) {
                var cached = VsShipCache.get(sl, board.cueShipId);
                if (cached.isPresent()) {
                    target = cached.get().pos();
                }
            }
        }
        if (target == null || target.lengthSqr() < 1) {
            return null;
        }
        Vec3 muzzle = worldMuzzle(sl, sid, cp, samp);
        Vec3 worldDir = ordinanceWorldDir(muzzle, target, loftOrdnance(board, liveLeg));
        if (worldDir.lengthSqr() < 1e-10) {
            return null;
        }
        Vector3dc dir = toShipDir(ctrl, worldDir);
        double yaw = ctrl.keepYawInRange(clampYaw(PlayerCannonControllerBlockEntity.yawDeg(dir)));
        double pitch = clampPitch(PlayerCannonControllerBlockEntity.pitchDeg(dir) + ctrl.pitchOffset());
        return new NavalFcAim(yaw, pitch, false, true);
    }

    @Nullable
    private static NavalFcMission.Leg liveLegFor(NavalFcBoard board, BlockPos bank) {
        for (NavalFcMission m : board.missions) {
            if (m.status != NavalFcMission.ACTIVE && m.status != NavalFcMission.PAUSED) continue;
            for (NavalFcMission.Leg l : m.legs) {
                if ((l.state == NavalFcMission.LEG_PLAN || l.state == NavalFcMission.LEG_AIR)
                        && bank.equals(l.bank)) {
                    return l;
                }
            }
        }
        return null;
    }

    @Nullable
    private static NavalFcMission ownerMission(NavalFcBoard board, NavalFcMission.Leg leg) {
        for (NavalFcMission m : board.missions) {
            if (m.legs.contains(leg)) return m;
        }
        return null;
    }

    private static List<ICannonAccess> safeAll(PlayerCannonControllerBlockEntity ctrl) {
        List<ICannonAccess> out = new ArrayList<>();
        try {
            for (ICannonAccess c : ctrl.all()) {
                if (c != null && !c.taov$isRemoved()) out.add(c);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static NavalFcShellSample sampleShells(ServerLevel sl, List<ICannonAccess> all) {
        NavalFcShellSample s = new NavalFcShellSample();
        Map<String, Integer> votes = new java.util.HashMap<>();
        MunitionLoadout best = null;
        int bestN = 0;
        for (ICannonAccess c : all) {
            BlockPos mount = c.taov$getBlockPos();
            if (mount == null) continue;
            s.mounts.add(mount.immutable());
            MunitionLoadout load;
            try {
                load = probeAccess(sl, c, mount);
            } catch (Throwable ignored) {
                load = vacantHint(mount);
            }
            String id = shellId(load);
            s.perMount.add(id);
            String lab = load == null || load.label() == null ? "" : load.label();
            boolean rocketish = lab.contains("火箭") || lab.contains("弹头") || lab.contains("制导")
                    || lab.contains("弹道导弹")
                    || lab.toLowerCase().contains("rocket");
            if (rocketish) {
                best = load;
                bestN = 999;
                s.majority = id;
            } else if (load != null && load.fromCbc()) {
                int n = votes.merge(id, 1, Integer::sum);
                if (n > bestN) {
                    bestN = n;
                    best = load;
                    s.majority = id;
                }
                if (s.muzzle.lengthSqr() < 1 && load.muzzleHint() != null) {
                    s.muzzle = load.muzzleHint();
                }
            } else if (best == null && load != null && load.label() != null && !load.label().isEmpty()) {
                best = load;
                s.majority = id;
            }
        }
        if (best != null) s.load = best;
        return s;
    }

    private static MunitionLoadout probeAccess(ServerLevel sl, ICannonAccess access, BlockPos mount) {
        if (access instanceof OrdinanceTelBlockEntity tel) {
            MunitionLoadout telLoad = probeTel(sl, tel);
            if (!MunitionProbe.isVacant(telLoad)) {
                LAST_LOAD.put(mount.immutable(), telLoad);
                return telLoad;
            }
        }
        PitchOrientedContraptionEntity poce = null;
        try {
            Object raw = access.taov$getContraption();
            if (raw instanceof PitchOrientedContraptionEntity p && p.isAlive()) poce = p;
        } catch (Throwable ignored) {
        }
        MunitionLoadout load = poce != null
                ? MunitionProbe.probeFromPoce(mount, poce)
                : vacantHint(mount);
        BlockPos key = mount.immutable();
        if (!MunitionProbe.isVacant(load)) {
            LAST_LOAD.put(key, load);
            return load;
        }
        MunitionLoadout last = LAST_LOAD.get(key);
        return last != null ? last : load;
    }

    private static MunitionLoadout vacantHint(BlockPos mount) {
        return new MunitionLoadout(
                FireControlSolver.DEFAULT_CHARGE,
                FireControlSolver.DEFAULT_GRAVITY,
                FireControlSolver.DEFAULT_DRAG,
                FireControlSolver.DEFAULT_QUADRATIC,
                "空膛/未组装", false, mount == null ? null : mount.immutable(), null);
    }

    static String shellId(MunitionLoadout load) {
        if (load == null || load.label() == null) return "";
        String lab = load.label();
        int x = lab.indexOf('×');
        if (x < 0) return "";
        int sp = lab.indexOf(' ', x);
        if (sp < 0) return "";
        int g = lab.indexOf(" g=", sp);
        String name = (g > sp ? lab.substring(sp + 1, g) : lab.substring(sp + 1)).trim();
        return name;
    }

    private static boolean ammoMatches(String want, NavalFcShellSample samp) {
        if (want == null || want.isEmpty() || NavalFcMission.ANY_SHELL.equals(want)) {
            return !samp.mounts.isEmpty();
        }
        for (String id : samp.perMount) {
            if (want.equals(id)) return true;
        }
        return false;
    }

    static boolean fireMatching(ServerLevel sl, PlayerCannonControllerBlockEntity ctrl, String want) {
        return fireMatchingCount(sl, ctrl, want, null) > 0;
    }

    static int fireMatchingCount(ServerLevel sl, PlayerCannonControllerBlockEntity ctrl, String want,
                                 @Nullable NavalFcMission m) {
        List<ICannonAccess> all = uniqueMounts(safeAll(ctrl));
        NavalFcShellSample samp = sampleShells(sl, all);
        List<ICannonAccess> pulse = new ArrayList<>();
        try {
            for (int i = 0; i < all.size(); i++) {
                ICannonAccess c = all.get(i);
                if (!c.taov$isAssembled()) continue;
                BlockPos mp = null;
                try {
                    mp = c.taov$getBlockPos();
                } catch (Throwable ignored) {
                }
                if (m != null && mp != null && !m.pylonOn(mp)) continue;
                if (!cicAllowedMount(c)) continue;
                String id = i < samp.perMount.size() ? samp.perMount.get(i) : "";
                boolean ok = want == null || want.isEmpty() || NavalFcMission.ANY_SHELL.equals(want)
                        || want.equals(id);
                if (!ok) continue;
                pulse.add(c);
            }
        } catch (Throwable t) {
            return 0;
        }
        if (pulse.isEmpty()) return 0;
        int budget = m == null ? 99 : Math.max(0, Math.max(1, m.qty) - m.fired);
        if (budget <= 0) return 0;
        if (m != null && (!m.salvo || m.needsB()) && !pulse.isEmpty()) {
            int start = m.rippleIndex & 0xFF;
            for (int k = 0; k < pulse.size(); k++) {
                int i = Math.floorMod(start + k, pulse.size());
                int got = fireOneMount(sl, pulse.get(i));
                if (got > 0) {
                    m.rippleIndex = (byte) ((i + 1) % pulse.size());
                    return Math.min(got, budget);
                }
            }
            return 0;
        }
        int n = 0;
        FireControlPrediction.markFcFire();
        for (ICannonAccess c : pulse) {
            if (n >= budget) break;
            n += fireOneMount(sl, c);
        }
        return n;
    }

    private static int fireOneMount(ServerLevel sl, ICannonAccess c) {
        if (c == null || sl == null) return 0;
        try {
            if (c.taov$isRemoved() || !c.taov$isAssembled()) return 0;
            if (c instanceof OrdinanceTelBlockEntity tel) {
                PitchOrientedContraptionEntity ordPoce = OrdinanceTelFcr.firstOrdinance(tel);
                if (ordPoce != null && ordPoce.isAlive()
                        && ordPoce.getContraption() instanceof MountedOrdinanceContraption mo
                        && OrdinanceLaunch.tryFireMounted(sl, ordPoce, mo, cicPlanAt(sl, tel.taov$getBlockPos()))) {
                    return 1;
                }
                tel.taov$fire(15, true);
                tel.taov$fire(0, true);
                return 1;
            }
            PitchOrientedContraptionEntity poce = c.taov$getContraption();
            if (poce != null && poce.isAlive() && poce.getContraption() instanceof MountedFarRocketContraption) {
                return FarRocketOps.fireMounted(sl, poce, poce.getContraption()) ? 1 : 0;
            }
            if (poce != null && poce.isAlive() && poce.getContraption() instanceof MountedOrdinanceContraption mo) {
                return OrdinanceLaunch.tryFireMounted(sl, poce, mo, cicPlanAt(sl, c.taov$getBlockPos())) ? 1 : 0;
            }
            return 0;
        } catch (Throwable t) {
            return 0;
        }
    }

    private static void attachPylons(ServerLevel sl, PlayerCannonControllerBlockEntity ctrl,
                                      NavalFcBoard.NavalFcBankView v) {
        List<ICannonAccess> all = uniqueMounts(safeAll(ctrl));
        v.guns = all.size();
        int ammoSum = 0;
        for (ICannonAccess c : all) {
            if (v.pylons.size() >= NavalFcPylonView.MAX) break;
            NavalFcPylonView pv = snapPylon(sl, c);
            if (pv == null || NavalFcWeaponIntel.hideFromCic(pv.wpn)) continue;
            v.pylons.add(pv);
            ammoSum += Math.max(0, pv.ammo);
            if (v.wpn == NavalFcWeaponIntel.UNK && pv.wpn != NavalFcWeaponIntel.UNK) {
                v.wpn = pv.wpn;
                v.laser = pv.laser;
                if (pv.shell != null && !pv.shell.isEmpty()) v.shell = pv.shell;
            }
            if (pv.wpn == NavalFcWeaponIntel.ROCKET && v.rangeM < 1) {
                v.rangeM = NavalFcWeaponIntel.envelopeM(new MunitionLoadout(
                        FarRocketOps.Kind.GUIDED.speed, FarRocketOps.GRAVITY, 1.0e-6, false,
                        "1× 制导弹头 g=-0.030", true, pv.pos, null, FarRocketOps.LIFE_TICKS));
                v.blastM = 12f;
            }
            if (pv.wpn == NavalFcWeaponIntel.ORDNANCE && v.rangeM < 1) {
                v.rangeM = (float) OrdinanceBallisticFlight.RANGE_M;
                v.blastM = 16f;
            }
        }
        if (ammoSum > 0) v.ready = ammoSum;
        if (v.pylons.isEmpty()) attachPylonsFromNearby(sl, v);
    }

    /** 视线火控 all() 空时，用附近已组装火箭管填表（不 getBlockEntity）。 */
    private static void attachPylonsFromNearby(ServerLevel sl, NavalFcBoard.NavalFcBankView v) {
        if (v == null || v.pos == null) return;
        Vec3 origin = VsShipCache.getBlockWorldPos(sl, v.pos);
        if (origin == null || origin.lengthSqr() < 1) origin = Vec3.atCenterOf(v.pos);
        AABB box = new AABB(origin, origin).inflate(80);
        long vs = shipIdAt(sl, v.pos);
        int ammoSum = 0;
        try {
            for (PitchOrientedContraptionEntity poce : sl.getEntitiesOfClass(
                    PitchOrientedContraptionEntity.class, box, e -> e.isAlive())) {
                if (v.pylons.size() >= NavalFcPylonView.MAX) break;
                Contraption cc = poce.getContraption();
                boolean rocket = cc instanceof MountedFarRocketContraption;
                boolean ord = cc instanceof MountedOrdinanceContraption;
                if (!rocket && !ord) continue;
                BlockPos mp = poce.blockPosition().immutable();
                long sid = shipIdAt(sl, mp);
                if (vs != 0L && sid != 0L && sid != vs) continue;
                boolean dup = false;
                for (var p : v.pylons) {
                    if (p.pos.equals(mp)) {
                        dup = true;
                        break;
                    }
                }
                if (dup) continue;
                NavalFcPylonView pv = new NavalFcPylonView();
                pv.pos = mp;
                pv.assembled = true;
                if (ord) {
                    OrdinanceLayout layout = OrdinanceScan.scanContraption(cc, null);
                    boolean stacked = layout != null && layout.length() >= 3;
                    pv.wpn = NavalFcWeaponIntel.ORDNANCE;
                    pv.ammo = stacked ? 1 : 0;
                    pv.ammoMax = 1;
                    pv.ready = stacked;
                    pv.shell = stacked ? "弹道导弹" : "";
                    v.pylons.add(pv);
                    ammoSum += Math.max(0, pv.ammo);
                    if (v.wpn == NavalFcWeaponIntel.UNK) {
                        v.wpn = NavalFcWeaponIntel.ORDNANCE;
                        v.shell = pv.shell;
                        v.rangeM = (float) OrdinanceBallisticFlight.RANGE_M;
                        v.blastM = 16f;
                    }
                    continue;
                }
                pv.wpn = NavalFcWeaponIntel.ROCKET;
                pv.ammoMax = FarRocketOps.MAX_AMMO;
                FarrocketslauncherheadBlockEntity head = FarRocketOps.headOf(poce.getContraption());
                if (head != null) {
                    pv.ammo = head.total();
                    long now = sl.getGameTime();
                    int left = 0;
                    if (head.getLastFireGameTime() > 0L) {
                        left = (int) Math.max(0, FarRocketOps.WORLD_COOLDOWN - (now - head.getLastFireGameTime()));
                    }
                    pv.cool = Math.max(head.getCooldown(), left);
                    pv.ready = pv.ammo > 0 && head.canFireAt(now);
                    FarRocketOps.Kind k = head.loaded();
                    pv.laser = k == FarRocketOps.Kind.GUIDED;
                    pv.shell = k == null ? "空管" : kindShell(k);
                }
                v.pylons.add(pv);
                ammoSum += Math.max(0, pv.ammo);
                if (v.wpn == NavalFcWeaponIntel.UNK) {
                    v.wpn = NavalFcWeaponIntel.ROCKET;
                    v.laser = pv.laser;
                    v.shell = pv.shell;
                    v.rangeM = NavalFcWeaponIntel.envelopeM(new MunitionLoadout(
                            FarRocketOps.Kind.GUIDED.speed, FarRocketOps.GRAVITY, 1.0e-6, false,
                            "1× 制导弹头 g=-0.030", true, pv.pos, null, FarRocketOps.LIFE_TICKS));
                    v.blastM = 12f;
                }
            }
        } catch (Throwable ignored) {
        }
        if (ammoSum > 0) v.ready = Math.max(v.ready, ammoSum);
        if (v.guns < v.pylons.size()) v.guns = v.pylons.size();
    }

    @Nullable
    private static NavalFcPylonView snapPylon(ServerLevel sl, ICannonAccess c) {
        if (c == null) return null;
        NavalFcPylonView pv = new NavalFcPylonView();
        try {
            BlockPos mp = c.taov$getBlockPos();
            pv.pos = mp == null ? BlockPos.ZERO : mp.immutable();
            pv.assembled = c.taov$isAssembled();
            if (c instanceof OrdinanceTelBlockEntity tel) {
                MunitionLoadout telLoad = probeTel(sl, tel);
                if (telLoad != null && telLoad.label() != null && telLoad.label().contains("弹道导弹")) {
                    boolean stacked = !MunitionProbe.isVacant(telLoad);
                    pv.wpn = NavalFcWeaponIntel.ORDNANCE;
                    pv.ammo = stacked ? 1 : 0;
                    pv.ammoMax = 1;
                    pv.ready = pv.assembled && stacked;
                    pv.shell = stacked ? "弹道导弹" : "";
                    return pv;
                }
            }
            PitchOrientedContraptionEntity poce = c.taov$getContraption();
            if (poce != null && poce.isAlive() && poce.getContraption() instanceof MountedFarRocketContraption) {
                FarrocketslauncherheadBlockEntity head = FarRocketOps.headOf(poce.getContraption());
                pv.wpn = NavalFcWeaponIntel.ROCKET;
                pv.ammoMax = FarRocketOps.MAX_AMMO;
                if (head != null) {
                    pv.ammo = head.total();
                    long now = sl.getGameTime();
                    int left = 0;
                    if (head.getLastFireGameTime() > 0L) {
                        left = (int) Math.max(0, FarRocketOps.WORLD_COOLDOWN - (now - head.getLastFireGameTime()));
                    }
                    pv.cool = Math.max(head.getCooldown(), left);
                    pv.ready = pv.assembled && pv.ammo > 0 && head.canFireAt(now);
                    FarRocketOps.Kind k = head.loaded();
                    pv.laser = k == FarRocketOps.Kind.GUIDED;
                    pv.shell = k == null ? "空管" : kindShell(k);
                } else {
                    pv.shell = "空管";
                }
                return pv;
            }
            if (poce != null && poce.isAlive() && poce.getContraption() instanceof MountedOrdinanceContraption mo) {
                OrdinanceLayout layout = OrdinanceScan.scanContraption(mo, null);
                boolean stacked = layout != null && layout.length() >= 3;
                pv.wpn = NavalFcWeaponIntel.ORDNANCE;
                pv.ammo = stacked ? 1 : 0;
                pv.ammoMax = 1;
                pv.ready = pv.assembled && stacked;
                pv.shell = stacked ? "弹道导弹" : "";
                return pv;
            }
            MunitionLoadout load = probeAccess(sl, c, pv.pos);
            if (!MunitionProbe.isVacant(load)) {
                if (load.label() != null && (load.label().contains("火箭") || load.lifetimeTicks() >= FarRocketOps.LIFE_TICKS - 8)) {
                    pv.wpn = NavalFcWeaponIntel.ROCKET;
                } else if (NavalFcWeaponIntel.isNavalLoad(load)
                        || navalPoce(poce)
                        || load.fromCbc()
                        || (poce != null && cicShellCannon(poce.getContraption()))) {
                    return null;
                }
                pv.laser = load.label() != null && (load.label().contains("制导") || load.label().contains("激光"));
                pv.shell = shellId(load);
                pv.ammo = 1;
                pv.ammoMax = 1;
                pv.ready = pv.assembled;
            } else if (navalPoce(poce) || (poce != null && cicShellCannon(poce.getContraption()))) {
                return null;
            }
        } catch (Throwable ignored) {
        }
        return pv;
    }

    private static boolean navalPoce(PitchOrientedContraptionEntity poce) {
        return poce != null && poce.isAlive()
                && poce.getContraption() instanceof MountedBigCannonContraption big
                && NavalCannonIds.isNavalContraption(big);
    }

    private static boolean dropFromCic(NavalFcBoard.NavalFcBankView v) {
        if (v == null) return true;
        if (NavalFcWeaponIntel.cicAllowed(v.wpn)) return false;
        if (NavalFcWeaponIntel.hideFromCic(v.wpn)) return true;
        if (v.pylons != null) {
            for (var p : v.pylons) {
                if (p != null && NavalFcWeaponIntel.cicAllowed(p.wpn)) return false;
            }
        }
        return true;
    }

    private static boolean cicExcludedController(PlayerCannonControllerBlockEntity ctrl) {
        if (ctrl == null) return true;
        try {
            for (ICannonAccess c : uniqueMounts(safeAll(ctrl))) {
                if (cicAllowedMount(c)) return false;
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    private static boolean cicAllowedMount(ICannonAccess c) {
        if (c == null) return false;
        try {
            if (c instanceof OrdinanceTelBlockEntity tel) {
                return tel.taov$isAssembled();
            }
            PitchOrientedContraptionEntity poce = c.taov$getContraption();
            if (poce == null || !poce.isAlive()) return false;
            return cicAllowedContraption(poce.getContraption());
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean cicAllowedContraption(Object c) {
        if (c instanceof MountedFarRocketContraption) return true;
        if (c instanceof MountedOrdinanceContraption) return true;
        if (c == null) return false;
        if (cicShellCannon(c)) return false;
        String n = c.getClass().getName();
        return n.startsWith("com.yourname.radaraddon");
    }

    private static boolean cicShellCannon(Object c) {
        if (c == null) return false;
        if (c instanceof MountedBigCannonContraption) return true;
        if (c instanceof Contraption && CbcMsDualCannonProbe.isDual((Contraption) c)) return true;
        String n = c.getClass().getName();
        if (n.contains("MountedAutocannon")) return true;
        if (n.contains("cbcmoreshells")) return true;
        return n.contains("createbigcannons") && n.contains("Mounted") && n.contains("Cannon");
    }

    private static String kindShell(FarRocketOps.Kind k) {
        if (k == null) return "";
        return switch (k) {
            case GUIDED -> "制导弹头";
            case FIRE -> "火焰弹头";
            case WP -> "白磷弹头";
            case CLUSTER -> "集束弹头";
            case APS -> "近防弹头";
            default -> "高爆弹头";
        };
    }

    private static List<ICannonAccess> uniqueMounts(List<ICannonAccess> all) {
        List<ICannonAccess> out = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        for (ICannonAccess c : all) {
            if (c == null) continue;
            BlockPos p = null;
            try {
                p = c.taov$getBlockPos();
            } catch (Throwable ignored) {
            }
            if (p != null && !seen.add(p.immutable())) continue;
            out.add(c);
        }
        return out;
    }

    private static void keepSelectedBank(NavalFcBoard board) {
        if (board.banks.isEmpty()) return;
        for (var v : board.banks) {
            if (v.pos.equals(board.selectedBank)) {
                return;
            }
        }
        if (board.selectedBank != null && !BlockPos.ZERO.equals(board.selectedBank)) {
            return;
        }
        NavalFcBoard.NavalFcBankView loaded = null;
        for (var v : board.banks) {
            if (v.wpn != NavalFcWeaponIntel.UNK) {
                loaded = v;
                break;
            }
        }
        if (loaded != null) {
            board.selectedBank = loaded.pos.immutable();
            return;
        }
        board.selectedBank = board.banks.get(0).pos.immutable();
    }

    @Nullable
    private static NavalFcBoard.NavalFcBankView stickyOf(List<NavalFcBoard.NavalFcBankView> sticky, BlockPos pos) {
        if (sticky == null || pos == null) return null;
        for (var old : sticky) {
            if (old != null && pos.equals(old.pos)) return old;
        }
        return null;
    }

    private static void holdKind(NavalFcBoard.NavalFcBankView v, NavalFcBoard.NavalFcBankView old) {
        if (v == null || old == null) return;
        if (v.wpn != NavalFcWeaponIntel.UNK) return;
        if (old.wpn == NavalFcWeaponIntel.UNK) return;
        if (NavalFcWeaponIntel.hideFromCic(old.wpn)) return;
        v.wpn = old.wpn;
        if (v.shell == null || v.shell.isEmpty()) v.shell = old.shell;
        if (v.rangeM < 1f) v.rangeM = old.rangeM;
        v.laser = old.laser;
        if (v.blastM < 1f) v.blastM = old.blastM;
        if (v.guns < old.guns) v.guns = old.guns;
        if (v.pylons.isEmpty() && !old.pylons.isEmpty()) {
            v.pylons.addAll(old.pylons);
        }
    }

    private static void holdMissingBanks(ServerLevel sl, NavalFcBoard board,
                                          List<NavalFcBoard.NavalFcBankView> sticky) {
        if (board == null || sticky == null || sticky.isEmpty()) return;
        Set<Long> have = new HashSet<>();
        for (var v : board.banks) {
            if (v != null && v.pos != null) {
                have.add(v.pos.asLong());
                BANK_MISS.remove(v.pos);
            }
        }
        for (var old : sticky) {
            if (old == null || old.pos == null || BlockPos.ZERO.equals(old.pos)) continue;
            if (have.contains(old.pos.asLong())) continue;
            if (bankConfirmedGone(sl, old)) {
                LIVE_CTRLS.remove(old.pos);
                CTRL_SHIP.remove(old.pos);
                BANK_MISS.remove(old.pos);
                continue;
            }
            int miss = BANK_MISS.merge(old.pos.immutable(), 1, Integer::sum);
            if (miss > BANK_HOLD_TICKS) {
                BANK_MISS.remove(old.pos);
                continue;
            }
            if (board.banks.size() >= MAX_BANKS) break;
            board.banks.add(old);
            have.add(old.pos.asLong());
        }
    }

    private static boolean bankConfirmedGone(ServerLevel sl, NavalFcBoard.NavalFcBankView old) {
        if (sl == null || old == null || old.pos == null) return false;
        if (sl.getChunkSource().getChunkNow(old.pos.getX() >> 4, old.pos.getZ() >> 4) == null) {
            return false;
        }
        BlockEntity be = existingBe(sl, old.pos);
        if (old.wpn == NavalFcWeaponIntel.ORDNANCE) {
            return !isOrdinanceStation(be);
        }
        return !(be instanceof PlayerCannonControllerBlockEntity);
    }

    private static void evictLastLoad() {
        int n = LAST_LOAD.size() - 64;
        if (n <= 0) return;
        var it = LAST_LOAD.keySet().iterator();
        while (n-- > 0 && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    private static void markFired(NavalFcBoard board, BlockPos bank, int now, NavalFcBankSol sol) {
        NavalFcMission.Leg live = liveLegFor(board, bank);
        if (live == null) return;
        live.state = NavalFcMission.LEG_AIR;
        live.fireTick = now;
        live.expireTick = now + Math.max(40, (int) (sol.green ? 80 : 120) + (int) (live.etaSec * 20) + 60);
    }

    private static void trackHits(ServerLevel sl, NavalFcBoard board, int now) {
        for (NavalFcMission m : board.missions) {
            for (NavalFcMission.Leg l : m.legs) {
                if (l.state != NavalFcMission.LEG_AIR) continue;
                Vec3 aim = l.aim;
                AABB box;
                if (l.shipId != 0L) {
                    var opt = VsShipCache.get(sl, l.shipId);
                    if (opt.isPresent()) {
                        var c = opt.get();
                        Vec3 p = c.pos();
                        double hx = Math.min(48.0, Math.max(8.0, c.dx() * 0.5 + 4));
                        double hy = Math.min(48.0, Math.max(8.0, c.dy() * 0.5 + 4));
                        double hz = Math.min(48.0, Math.max(8.0, c.dz() * 0.5 + 4));
                        box = new AABB(p.x - hx, p.y - hy, p.z - hz, p.x + hx, p.y + hy, p.z + hz);
                    } else {
                        box = new AABB(aim.x - 8, aim.y - 8, aim.z - 8, aim.x + 8, aim.y + 8, aim.z + 8);
                    }
                } else {
                    box = new AABB(aim.x - 8, aim.y - 8, aim.z - 8, aim.x + 8, aim.y + 8, aim.z + 8);
                }
                if (VS2ReflectionHelper.aabbTooBigForVsGetEntities(box)) {
                    box = new AABB(aim.x - 8, aim.y - 8, aim.z - 8, aim.x + 8, aim.y + 8, aim.z + 8);
                }
                List<AbstractCannonProjectile> hits = sl.getEntitiesOfClass(AbstractCannonProjectile.class, box,
                        e -> e.isAlive());
                if (hits.isEmpty()) {
                    List<OrdinanceMissileEntity> ord = sl.getEntitiesOfClass(OrdinanceMissileEntity.class, box,
                            e -> e.isAlive());
                    if (!ord.isEmpty()) {
                        Entity e = ord.get(0);
                        l.munitionId = e.getId();
                        l.munPos = e.position();
                        l.state = NavalFcMission.LEG_HIT;
                        l.status = "HIT";
                        continue;
                    }
                } else {
                    Entity e = hits.get(0);
                    l.munitionId = e.getId();
                    l.munPos = e.position();
                    l.state = NavalFcMission.LEG_HIT;
                    l.status = "HIT";
                    continue;
                }
                if (l.expireTick > 0 && now >= l.expireTick) {
                    l.state = NavalFcMission.LEG_PLAN;
                    l.status = "MISS";
                    l.munitionId = 0;
                }
            }
        }
    }

    static void refreshShip(ServerLevel sl, long shipId) {
        refreshShip(sl, shipId, true);
    }

    static void refreshShip(ServerLevel sl, long shipId, boolean allowAuto) {
        if (sl == null || shipId == 0L) return;
        harvestNow(sl, shipId);
        NavalFcSavedData data = NavalFcSavedData.get(sl);
        tickBoard(sl, shipId, data.board(shipId), data, new HashSet<>(), allowAuto);
    }

    static List<BlockPos> discoverControllers(ServerLevel level, long shipId) {
        harvestIfDue(level, shipId);
        return listLiveOnShip(level, shipId);
    }

    private static List<BlockPos> listLiveOnShip(ServerLevel level, long shipId) {
        LinkedHashSet<BlockPos> found = new LinkedHashSet<>();
        for (BlockPos p : new ArrayList<>(LIVE_CTRLS)) {
            if (level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) {
                Long remembered = CTRL_SHIP.get(p);
                if (remembered != null && remembered == shipId) found.add(p.immutable());
                continue;
            }
            BlockEntity be = existingBe(level, p);
            if (!(be instanceof PlayerCannonControllerBlockEntity ctrl)) {
                LIVE_CTRLS.remove(p);
                CTRL_SHIP.remove(p);
                BANK_MISS.remove(p);
                continue;
            }
            if (cicExcludedController(ctrl)) {
                LIVE_CTRLS.remove(p);
                AIMS.remove(aimKey(level, p));
                continue;
            }
            long sid = shipIdAt(level, p);
            if (sid != 0L) CTRL_SHIP.put(p.immutable(), sid);
            else {
                Long remembered = CTRL_SHIP.get(p);
                if (remembered != null) sid = remembered;
            }
            if (sid == shipId) {
                found.add(p.immutable());
            } else if (sid == 0L) {
                BlockPos hint = CONSOLE_HINT.get(shipId);
                if (hint != null && p.closerThan(hint, 512)) found.add(p.immutable());
            }
        }
        List<BlockPos> out = new ArrayList<>(found);
        out.sort(Comparator.comparingLong(BlockPos::asLong));
        if (out.size() > MAX_BANKS) return new ArrayList<>(out.subList(0, MAX_BANKS));
        return out;
    }

    private static void harvestIfDue(ServerLevel sl, long shipId) {
        if (sl == null || shipId == 0L) return;
        Long last = LAST_HARVEST.get(shipId);
        if (last != null && sl.getGameTime() - last < HARVEST_PERIOD) return;
        harvestNow(sl, shipId);
    }

    /**
     * 只读已加载 chunk 的 BE 表，不 getBlockEntity、不拉未加载船坞。
     * 不要求 running：视线火控关机时 TAOV 根本不 tick scheduleAim。
     */
    private static void harvestNow(ServerLevel sl, long shipId) {
        LAST_HARVEST.put(shipId, sl.getGameTime());
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        BlockPos hint = CONSOLE_HINT.get(shipId);
        boolean harvestedHint = false;
        int hMinCx = 0, hMaxCx = 0, hMinCz = 0, hMaxCz = 0;
        if (hint != null) {
            int minCx = (hint.getX() >> 4) - HARVEST_CHUNK_R;
            int maxCx = (hint.getX() >> 4) + HARVEST_CHUNK_R;
            int minCz = (hint.getZ() >> 4) - HARVEST_CHUNK_R;
            int maxCz = (hint.getZ() >> 4) + HARVEST_CHUNK_R;
            Object ship = VS2ReflectionHelper.getShipById(sl, shipId);
            AABB yard = ship != null ? VS2ReflectionHelper.getShipyardAABB(ship) : null;
            if (yard != null) {
                int yMinCx = ((int) Math.floor(yard.minX)) >> 4;
                int yMaxCx = ((int) Math.floor(yard.maxX)) >> 4;
                int yMinCz = ((int) Math.floor(yard.minZ)) >> 4;
                int yMaxCz = ((int) Math.floor(yard.maxZ)) >> 4;
                minCx = Math.max(minCx, yMinCx);
                maxCx = Math.min(maxCx, yMaxCx);
                minCz = Math.max(minCz, yMinCz);
                maxCz = Math.min(maxCz, yMaxCz);
                if (minCx > maxCx || minCz > maxCz) {
                    minCx = (hint.getX() >> 4) - HARVEST_CHUNK_R;
                    maxCx = (hint.getX() >> 4) + HARVEST_CHUNK_R;
                    minCz = (hint.getZ() >> 4) - HARVEST_CHUNK_R;
                    maxCz = (hint.getZ() >> 4) + HARVEST_CHUNK_R;
                }
            }
            harvestChunkRange(sl, shipId, hint, minCx, maxCx, minCz, maxCz);
            harvestedHint = true;
            hMinCx = minCx;
            hMaxCx = maxCx;
            hMinCz = minCz;
            hMaxCz = maxCz;
        }
        for (BlockPos p : new ArrayList<>(LIVE_CTRLS)) {
            if (rememberedShip(p, sl) != shipId) continue;
            if (harvestedHint && chunkInHarvest(p, hMinCx, hMaxCx, hMinCz, hMaxCz)) continue;
            harvestAround(sl, shipId, p, 3);
        }
        try {
            NavalFcBoard board = NavalFcSavedData.get(sl).board(shipId);
            for (var v : board.banks) {
                if (v.pos == null) continue;
                if (harvestedHint && chunkInHarvest(v.pos, hMinCx, hMaxCx, hMinCz, hMaxCz)) continue;
                harvestAround(sl, shipId, v.pos, 3);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void harvestAround(ServerLevel sl, long shipId, BlockPos center, int chunkR) {
        if (center == null) return;
        int cx0 = center.getX() >> 4;
        int cz0 = center.getZ() >> 4;
        harvestChunkRange(sl, shipId, CONSOLE_HINT.get(shipId),
                cx0 - chunkR, cx0 + chunkR, cz0 - chunkR, cz0 + chunkR);
    }

    private static boolean isHarvestCandidate(BlockEntity be) {
        return be instanceof PlayerCannonControllerBlockEntity
                || be instanceof OrdinanceCoreBlockEntity
                || be instanceof OrdinanceTelBlockEntity
                || CannonScopeAim.isMount(be);
    }

    private static boolean chunkInHarvest(BlockPos p, int minCx, int maxCx, int minCz, int maxCz) {
        if (p == null) return false;
        int cx = p.getX() >> 4;
        int cz = p.getZ() >> 4;
        return cx >= minCx && cx <= maxCx && cz >= minCz && cz <= maxCz;
    }

    private static long rememberedShip(BlockPos p, ServerLevel sl) {
        Long remembered = CTRL_SHIP.get(p);
        if (remembered != null && remembered != 0L) return remembered;
        return shipIdAt(sl, p);
    }

    private static void harvestChunkRange(ServerLevel sl, long shipId, BlockPos hint,
                                         int minCx, int maxCx, int minCz, int maxCz) {
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                var chunk = sl.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!isHarvestCandidate(be)) continue;
                    BlockPos bp = be.getBlockPos().immutable();
                    long sid = shipIdAt(sl, bp);
                    boolean onShip = sid == shipId || (sid == 0L && hint != null && bp.closerThan(hint, 256));
                    if (!onShip) continue;
                    if (be instanceof PlayerCannonControllerBlockEntity ctrl) {
                        if (cicExcludedController(ctrl)) continue;
                        LIVE_CTRLS.add(bp);
                        CTRL_SHIP.put(bp, sid == 0L ? shipId : sid);
                    } else if (be instanceof OrdinanceCoreBlockEntity || isOrdinanceStation(be)) {
                        LIVE_ORD.put(bp, sid == 0L ? shipId : sid);
                    }
                }
            }
        }
    }

    static List<NavalFcSlewBridge.HandoffDest> handoffDests(ServerLevel level, BlockPos searchPos) {
        List<NavalFcSlewBridge.HandoffDest> out = new ArrayList<>();
        long shipId = shipIdAt(level, searchPos);
        pruneLive(LIVE_FCR, level, TrackingRadarBlockEntity.class);
        for (var e : LIVE_FCR.entrySet()) {
            if (shipId != 0L && e.getValue() != shipId) continue;
            out.add(new NavalFcSlewBridge.HandoffDest(
                    NavalFcSlewBridge.HandoffDest.FCR, e.getKey(), "FC " + e.getKey().toShortString()));
            if (out.size() >= 8) break;
        }
        BlockPos comp = shipId != 0L ? CONSOLE_HINT.get(shipId) : null;
        if (comp != null && !BlockPos.ZERO.equals(comp)) {
            out.add(new NavalFcSlewBridge.HandoffDest(
                    NavalFcSlewBridge.HandoffDest.COMP, comp.immutable(), "计算机"));
        }
        if (shipId != 0L) {
            for (long other : NavalFcFireNet.linkableShips(level, shipId)) {
                if (out.size() >= 12) break;
                BlockPos p = CONSOLE_HINT.get(other);
                if (p == null || BlockPos.ZERO.equals(p)) continue;
                String cs = NavalFcFireNet.callsign(level, other);
                out.add(new NavalFcSlewBridge.HandoffDest(
                        NavalFcSlewBridge.HandoffDest.COMP, p.immutable(), "DL " + cs));
            }
        }
        return out;
    }

    static void refreshContacts(ServerLevel sl, long shipId, NavalFcBoard board) {
        board.contacts.clear();
        pruneLive(LIVE_SEARCH, sl, SearchRadarBlockEntity.class);
        for (var e : LIVE_SEARCH.entrySet()) {
            if (e.getValue() != shipId) continue;
            BlockEntity be = existingBe(sl, e.getKey());
            if (!(be instanceof SearchRadarBlockEntity sr)) continue;
            for (var r : sr.getScanResults()) {
                if (r == null || r.shipId == 0L || r.shipId == shipId) continue;
                NavalFcBoard.NavalFcContact c = new NavalFcBoard.NavalFcContact();
                c.shipId = r.shipId;
                c.x = r.center.x;
                c.y = r.center.y;
                c.z = r.center.z;
                c.name = "#" + r.shipId;
                board.contacts.add(c);
                if (board.contacts.size() >= 24) break;
            }
            break;
        }
        for (CounterBatteryBattery b : CounterBatteryOps.batteries(shipId)) {
            if (board.contacts.size() >= 32) break;
            NavalFcBoard.NavalFcContact c = new NavalFcBoard.NavalFcContact();
            c.shipId = b.shipId();
            c.x = b.pos().x;
            c.y = b.pos().y;
            c.z = b.pos().z;
            c.name = b.shipId() != 0L
                    ? ("CBR #" + b.shipId() + " " + b.rpm() + "/m")
                    : ("CBR GPS " + b.rpm() + "/m");
            board.contacts.add(c);
        }
        for (long other : NavalFcFireNet.linkableShips(sl, shipId)) {
            if (board.contacts.size() >= 32) break;
            String cs = NavalFcFireNet.callsign(sl, other);
            String name = (board.linkedShips.contains(other) ? "DL* " : "DL ") + cs;
            NavalFcBoard.NavalFcContact exist = null;
            for (var c : board.contacts) {
                if (c.shipId == other) {
                    exist = c;
                    break;
                }
            }
            if (exist != null) {
                if (exist.name == null || !exist.name.startsWith("CBR")) exist.name = name;
                continue;
            }
            var cached = VsShipCache.get(sl, other);
            if (cached.isEmpty()) continue;
            NavalFcBoard.NavalFcContact c = new NavalFcBoard.NavalFcContact();
            c.shipId = other;
            c.x = cached.get().pos().x;
            c.y = cached.get().pos().y;
            c.z = cached.get().pos().z;
            c.name = name;
            board.contacts.add(c);
        }
    }

    static Vec3 designatorPoint(ServerLevel sl, long shipId) {
        pruneLive(LIVE_DES, sl, CoordinateDesignatorBlockEntity.class);
        for (var e : LIVE_DES.entrySet()) {
            if (e.getValue() != shipId) continue;
            BlockEntity be = existingBe(sl, e.getKey());
            if (!(be instanceof CoordinateDesignatorBlockEntity d)) continue;
            if (d.getDesignatedPos() != null) return d.getDesignatedPos();
            if (d.getDesignatedShipId() != 0L) {
                var t = VsShipCache.get(sl, d.getDesignatedShipId());
                if (t.isPresent()) return t.get().pos();
            }
        }
        return Vec3.ZERO;
    }

    static long designatorShip(ServerLevel sl, long shipId) {
        pruneLive(LIVE_DES, sl, CoordinateDesignatorBlockEntity.class);
        for (var e : LIVE_DES.entrySet()) {
            if (e.getValue() != shipId) continue;
            BlockEntity be = existingBe(sl, e.getKey());
            if (be instanceof CoordinateDesignatorBlockEntity d) return d.getDesignatedShipId();
        }
        return 0L;
    }

    @Nullable
    private static BlockEntity existingBe(ServerLevel level, BlockPos pos) {
        return ExistingBlockEntities.get(level, pos);
    }

    private static boolean isOrdinanceStation(@Nullable BlockEntity be) {
        if (be instanceof OrdinanceCoreBlockEntity) {
            return true;
        }
        if (be instanceof OrdinanceTelBlockEntity tel) {
            return tel.taov$isAssembled();
        }
        if (!CannonScopeAim.isMount(be)) {
            return false;
        }
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(be);
        return poce != null && poce.getContraption() instanceof MountedOrdinanceContraption;
    }

    private static boolean mountAlreadyShown(NavalFcBoard board, BlockPos cp) {
        if (board == null || cp == null) {
            return false;
        }
        for (var v : board.banks) {
            if (v == null) {
                continue;
            }
            if (cp.equals(v.pos)) {
                return true;
            }
            if (v.pylons == null) {
                continue;
            }
            for (var p : v.pylons) {
                if (p != null && cp.equals(p.pos)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Nullable
    private static OrdinanceFirePlan cicPlanAt(ServerLevel sl, BlockPos pos) {
        if (sl == null || pos == null) {
            return null;
        }
        long sid = shipIdAt(sl, pos);
        NavalFcBoard board = sid == 0L ? null : NavalFcSavedData.get(sl).boards.get(sid);
        if (board == null) {
            return null;
        }
        Vec3 aim = board.cueValid() ? board.cuePoint : null;
        long tgt = board.cueIsShip ? board.cueShipId : 0L;
        Vec3 gpsAim = aim != null && aim.lengthSqr() > 1 ? aim : null;
        if (!board.highAngle && tgt != 0L) {
            return OrdinanceFirePlan.sam(GuidanceMode.PROPORTIONAL, tgt, gpsAim);
        }
        return OrdinanceFirePlan.cic(board.highAngle, tgt, gpsAim);
    }

    private static void pruneLive(Map<BlockPos, Long> map, ServerLevel level, Class<?> type) {
        for (BlockPos p : new ArrayList<>(map.keySet())) {
            BlockEntity be = existingBe(level, p);
            if (be == null || !type.isInstance(be)) map.remove(p);
        }
    }

    static boolean fireBank(ServerLevel sl, PlayerCannonControllerBlockEntity ctrl, String want) {
        return fireMatching(sl, ctrl, want);
    }

    private static void appendOrdinanceBanks(ServerLevel sl, long shipId, NavalFcBoard board,
                                             List<NavalFcBoard.NavalFcBankView> sticky, int now,
                                             boolean allowAuto, boolean pgBusy, NavalFcSavedData data,
                                             Set<String> keep) {
        LinkedHashSet<BlockPos> ords = new LinkedHashSet<>(listLiveOrdnance(sl, shipId));
        for (var old : sticky) {
            if (old != null && old.wpn == NavalFcWeaponIntel.ORDNANCE && old.pos != null
                    && !BlockPos.ZERO.equals(old.pos)) {
                ords.add(old.pos.immutable());
            }
        }
        Set<Long> have = new HashSet<>();
        for (var v : board.banks) {
            if (v.pos != null) have.add(v.pos.asLong());
        }
        Set<Long> occupied = new HashSet<>(have);
        for (BlockPos cp : ords) {
            if (board.banks.size() >= MAX_BANKS) break;
            if (cp == null || occupied.contains(cp.asLong())) continue;
            if (sl.getChunkSource().getChunkNow(cp.getX() >> 4, cp.getZ() >> 4) == null) continue;
            BlockEntity be = existingBe(sl, cp);
            if (be == null || !isOrdinanceStation(be)) {
                LIVE_ORD.remove(cp);
                continue;
            }
            if (mountAlreadyShown(board, cp)) {
                continue;
            }
            OrdinanceLayout layout = OrdinanceScan.scanWorldOrMount(sl, cp);
            BlockPos key = cp;
            if (layout != null && layout.fromTail != null) {
                boolean taken = false;
                for (BlockPos p : layout.fromTail) {
                    if (p != null && occupied.contains(p.asLong())) {
                        taken = true;
                        break;
                    }
                }
                if (taken) {
                    continue;
                }
                for (BlockPos p : layout.fromTail) {
                    if (p != null) occupied.add(p.asLong());
                }
                if (layout.corePos() != null) {
                    key = layout.corePos();
                }
            } else if (!occupied.add(cp.asLong())) {
                continue;
            }
            if (!have.add(key.asLong())) {
                continue;
            }
            try {
                NavalFcBankSol sol = solveOrdinance(sl, shipId, board, key, now);
                if (sol.aimed) {
                    bindControllersToOrdinance(sl, shipId, key, sol, keep);
                }
                if (allowAuto && !pgBusy && sol.green && sol.auto && !sol.maxRange
                        && now - sol.lastFire >= AUTO_COOLDOWN) {
                    if (fireOrdinanceAt(sl, board, key, board.primaryLive()) > 0) {
                        data.setDirty();
                    }
                }
                NavalFcBoard.NavalFcBankView v = new NavalFcBoard.NavalFcBankView();
                v.pos = key.immutable();
                v.guns = sol.guns;
                v.shell = sol.haveShell;
                v.green = sol.green;
                v.maxRange = sol.maxRange;
                v.owned = sol.owned;
                v.status = sol.status;
                v.wpn = sol.wpn;
                v.rangeM = sol.rangeM;
                v.laser = sol.laser;
                v.blastM = sol.blastM;
                v.ready = sol.ready;
                holdKind(v, stickyOf(sticky, key));
                board.banks.add(v);
                if (sol.haveShell != null && !sol.haveShell.isEmpty()) {
                    board.seenShells.add(sol.haveShell);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    /** 弹道导弹 bank 常是 ordinance_tel / core，把 yaw+pitch 写到绑了这座的视线火控上。 */
    private static void bindControllersToOrdinance(ServerLevel sl, long shipId, BlockPos station,
                                                   NavalFcBankSol sol, Set<String> keep) {
        if (sl == null || station == null || sol == null) {
            return;
        }
        BlockPos want = OrdinanceTelNestOps.bindPos(sl, station);
        if (want == null) {
            want = station;
        }
        for (BlockPos cp : new ArrayList<>(LIVE_CTRLS)) {
            if (cp == null) {
                continue;
            }
            Long remembered = CTRL_SHIP.get(cp);
            if (remembered != null && remembered != 0L && remembered != shipId) {
                continue;
            }
            if (sl.getChunkSource().getChunkNow(cp.getX() >> 4, cp.getZ() >> 4) == null) {
                continue;
            }
            BlockEntity be = existingBe(sl, cp);
            if (!(be instanceof PlayerCannonControllerBlockEntity ctrl)) {
                continue;
            }
            if (cicExcludedController(ctrl) || !controllerLinksStation(sl, ctrl, want, station)) {
                continue;
            }
            double yaw = ctrl.keepYawInRange(sol.yaw);
            double pitch = clampPitch(sol.pitch + ctrl.pitchOffset());
            NavalFcAim aim = new NavalFcAim(yaw, pitch, false, true);
            String key = aimKey(sl, cp);
            AIMS.put(key, aim);
            if (keep != null) {
                keep.add(key);
            }
            applyAimToController(ctrl, aim);
        }
    }

    private static boolean controllerLinksStation(ServerLevel sl, PlayerCannonControllerBlockEntity ctrl,
                                                 BlockPos want, BlockPos station) {
        for (ICannonAccess c : uniqueMounts(safeAll(ctrl))) {
            BlockPos p = null;
            try {
                p = c.taov$getBlockPos();
            } catch (Throwable ignored) {
            }
            if (p == null) {
                continue;
            }
            if (p.equals(station) || p.equals(want)) {
                return true;
            }
            BlockPos bind = OrdinanceTelNestOps.bindPos(sl, p);
            if (bind != null && (bind.equals(station) || bind.equals(want))) {
                return true;
            }
        }
        return false;
    }

    private static List<BlockPos> listLiveOrdnance(ServerLevel level, long shipId) {
        LinkedHashSet<BlockPos> found = new LinkedHashSet<>();
        for (var e : new ArrayList<>(LIVE_ORD.entrySet())) {
            BlockPos p = e.getKey();
            if (level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) {
                if (e.getValue() != null && e.getValue() == shipId) found.add(p.immutable());
                continue;
            }
            BlockEntity be = existingBe(level, p);
            if (!isOrdinanceStation(be)) {
                LIVE_ORD.remove(p);
                continue;
            }
            long sid = shipIdAt(level, p);
            if (sid == shipId || (sid == 0L && e.getValue() == shipId)) {
                found.add(p.immutable());
            }
        }
        List<BlockPos> out = new ArrayList<>(found);
        out.sort(Comparator.comparingLong(BlockPos::asLong));
        return out;
    }

    @Nullable
    static BlockPos findOrdinanceFirePos(ServerLevel sl, NavalFcBoard board, BlockPos hint) {
        if (sl == null) {
            return null;
        }
        long sid = 0L;
        if (board != null && board.ownShipId != 0L) {
            sid = board.ownShipId;
        } else if (hint != null) {
            sid = shipIdAt(sl, hint);
        }
        BlockPos got = scanOkOrdinance(sl, hint);
        if (got != null) {
            return got;
        }
        if (hint != null) {
            BlockEntity be = existingBe(sl, toFirePos(sl, hint));
            if (be instanceof PlayerCannonControllerBlockEntity ctrl && controllerHasOrdinance(sl, ctrl)) {
                BlockPos yard = toFirePos(sl, hint);
                if (yard != null) {
                    return yard;
                }
            }
        }
        if (sid != 0L) {
            if (hint != null) {
                harvestAround(sl, sid, hint, 4);
            }
            List<BlockPos> live = listLiveOrdnance(sl, sid);
            for (BlockPos p : live) {
                got = scanOkOrdinance(sl, p);
                if (got != null) {
                    return got;
                }
            }
            for (BlockPos cp : new ArrayList<>(LIVE_CTRLS)) {
                if (cp == null || shipIdAt(sl, cp) != sid) {
                    continue;
                }
                harvestAround(sl, sid, cp, 3);
                BlockEntity cbe = existingBe(sl, cp);
                if (cbe instanceof PlayerCannonControllerBlockEntity ctrl && controllerHasOrdinance(sl, ctrl)) {
                    return cp;
                }
            }
            live = listLiveOrdnance(sl, sid);
            for (BlockPos p : live) {
                got = scanOkOrdinance(sl, p);
                if (got != null) {
                    return got;
                }
            }
        }
        got = findOrdinanceInRadius(sl, hint, 16);
        if (got != null) {
            return got;
        }
        if (sid != 0L) {
            for (BlockPos cp : new ArrayList<>(LIVE_CTRLS)) {
                if (cp == null || shipIdAt(sl, cp) != sid) {
                    continue;
                }
                got = findOrdinanceInRadius(sl, cp, 12);
                if (got != null) {
                    return got;
                }
            }
        }
        return null;
    }

    private static boolean isShipyardPos(@Nullable BlockPos p) {
        return p != null && (Math.abs(p.getX()) >= 100_000 || Math.abs(p.getZ()) >= 100_000);
    }

    @Nullable
    private static BlockPos toFirePos(ServerLevel sl, BlockPos p) {
        if (p == null || BlockPos.ZERO.equals(p)) {
            return null;
        }
        if (isShipyardPos(p)) {
            return p;
        }
        if (sl == null) {
            return null;
        }
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, p);
        if (ship == null) {
            return null;
        }
        BlockPos y = VS2ReflectionHelper.worldToShipyard(ship, p);
        return isShipyardPos(y) ? y : null;
    }

    private static boolean controllerHasOrdinance(ServerLevel sl, PlayerCannonControllerBlockEntity ctrl) {
        if (ctrl == null) {
            return false;
        }
        for (ICannonAccess c : uniqueMounts(safeAll(ctrl))) {
            if (c instanceof OrdinanceTelBlockEntity tel && tel.taov$isAssembled()) {
                MunitionLoadout telLoad = probeTel(sl, tel);
                if (telLoad != null && telLoad.label() != null && telLoad.label().contains("弹道导弹")
                        && !MunitionProbe.isVacant(telLoad)) {
                    return true;
                }
            }
            try {
                PitchOrientedContraptionEntity poce = c.taov$getContraption();
                if (poce != null && poce.isAlive()
                        && poce.getContraption() instanceof MountedOrdinanceContraption) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    @Nullable
    private static BlockPos scanOkOrdinance(ServerLevel sl, BlockPos pos) {
        pos = toFirePos(sl, pos);
        if (sl == null || pos == null) {
            return null;
        }
        if (sl.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) {
            return null;
        }
        OrdinanceLayout layout = OrdinanceScan.scanFrom(sl, pos);
        if (layout != null && layout.length() >= 3) {
            BlockPos core = layout.corePos();
            if (isShipyardPos(core)) {
                return core;
            }
            return pos;
        }
        BlockEntity be = existingBe(sl, pos);
        if (be instanceof PlayerCannonControllerBlockEntity ctrl && controllerHasOrdinance(sl, ctrl)) {
            return pos;
        }
        if (isOrdinanceStation(be)) {
            return pos;
        }
        if (CannonScopeAim.isMount(be)) {
            PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(be);
            if (poce != null && poce.getContraption() instanceof MountedOrdinanceContraption) {
                return pos;
            }
        }
        return null;
    }

    @Nullable
    private static BlockPos findOrdinanceInRadius(ServerLevel sl, BlockPos origin, int r) {
        if (sl == null || origin == null || r < 1) {
            return null;
        }
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int cx = (origin.getX() + dx) >> 4;
                int cz = (origin.getZ() + dz) >> 4;
                if (sl.getChunkSource().getChunkNow(cx, cz) == null) {
                    continue;
                }
                for (int dy = -6; dy <= 10; dy++) {
                    BlockPos p = origin.offset(dx, dy, dz);
                    if (OrdinanceKind.of(sl.getBlockState(p)) == null) {
                        continue;
                    }
                    BlockPos got = scanOkOrdinance(sl, p);
                    if (got != null) {
                        return got;
                    }
                }
            }
        }
        return null;
    }

    private static NavalFcBankSol solveOrdinance(ServerLevel sl, long ownShip, NavalFcBoard board,
                                                 BlockPos core, int now) {
        NavalFcBankSol s = new NavalFcBankSol();
        s.wpn = NavalFcWeaponIntel.ORDNANCE;
        s.rangeM = (float) OrdinanceBallisticFlight.RANGE_M;
        s.laser = false;
        s.guns = 1;
        s.muzzle = VsShipCache.getBlockWorldPos(sl, core);
        OrdinanceLayout layout = scanOrdinanceAt(sl, core);
        boolean stacked = layout != null && layout.length() >= 3;
        boolean fueled = stacked && OrdinanceBuild.fuelReadyAtCore(sl, core);
        s.ready = stacked && fueled ? 1 : 0;
        s.haveShell = stacked ? "弹道导弹" : "";
        s.blastM = stacked && layout != null ? layout.hePower() : 0f;

        NavalFcMission.Leg liveLeg = liveLegFor(board, core);
        boolean cueFollow = liveLeg == null && board.cueValid() && board.cicSlew;
        s.owned = liveLeg != null || cueFollow;
        if (!s.owned) {
            s.status = !stacked ? "WAIT STACK" : (fueled ? "STANDBY" : "WAIT FUEL");
            return s;
        }
        if (liveLeg != null) {
            s.wantShell = liveLeg.shell == null || liveLeg.shell.isEmpty()
                    ? NavalFcMission.ANY_SHELL : liveLeg.shell;
            s.target = liveLeg.aim;
            if (liveLeg.shipId != 0L) {
                VsShipCache.get(sl, liveLeg.shipId).ifPresent(c -> {
                    s.target = c.pos();
                    s.targetVel = c.vel() == null ? Vec3.ZERO : c.vel();
                });
                liveLeg.aim = s.target;
            }
            NavalFcMission owner = ownerMission(board, liveLeg);
            s.auto = owner != null && owner.autoFire && owner.status == NavalFcMission.ACTIVE;
            s.lastFire = liveLeg.fireTick;
        } else {
            s.wantShell = NavalFcMission.ANY_SHELL;
            s.target = board.cuePoint;
            if (board.cueIsShip) {
                VsShipCache.get(sl, board.cueShipId).ifPresent(c -> {
                    s.target = c.pos();
                    s.targetVel = c.vel() == null ? Vec3.ZERO : c.vel();
                });
            }
            s.auto = false;
            s.lastFire = -9999;
        }
        if (s.target == null) s.target = Vec3.ZERO;
        if (s.target.lengthSqr() >= 1) {
            Vec3 worldDir = ordinanceWorldDir(s.muzzle, s.target, loftOrdnance(board, liveLeg));
            Vector3dc shipDir = worldDirToShipAt(sl, core, worldDir);
            s.yaw = clampYaw(PlayerCannonControllerBlockEntity.yawDeg(shipDir));
            s.pitch = clampPitch(PlayerCannonControllerBlockEntity.pitchDeg(shipDir));
            s.aimed = true;
            slewOrdinanceStation(sl, core, worldDir);
        }
        if (!stacked) {
            s.status = "WAIT STACK";
            return s;
        }
        if (!fueled) {
            s.status = "WAIT FUEL";
            return s;
        }
        if (s.target.lengthSqr() < 1) {
            s.status = "NO TGT";
            return s;
        }
        double dist = Math.hypot(s.target.x - s.muzzle.x, s.target.z - s.muzzle.z);
        s.maxRange = dist > OrdinanceBallisticFlight.RANGE_M;
        boolean friend = false;
        long tgtShip = liveLeg != null ? liveLeg.shipId : (board.cueIsShip ? board.cueShipId : 0L);
        if (tgtShip != 0L && s.auto) {
            friend = IffRegistry.isFriend(sl, ownShip, tgtShip);
        }
        s.green = s.owned && stacked && !s.maxRange && !friend;
        if (s.maxRange) s.status = "MAX RNG";
        else if (friend) s.status = "IFF";
        else if (s.green) s.status = "GREEN";
        else s.status = "SOL";
        if (liveLeg != null) {
            liveLeg.green = s.green;
            liveLeg.maxRange = s.maxRange;
            liveLeg.status = s.status;
            liveLeg.etaSec = (float) (dist / Math.max(1.0, 20.0 * (board.highAngle
                    ? OrdinanceBallisticFlight.HIGH_CRUISE : OrdinanceBallisticFlight.LOW_SPEED)));
        }
        return s;
    }

    private static int fireOrdinanceAt(ServerLevel sl, NavalFcBoard board, BlockPos pos,
                                       @Nullable NavalFcMission m) {
        if (sl == null || board == null || pos == null || BlockPos.ZERO.equals(pos)) return 0;
        Vec3 aim = board.cueValid() ? board.cuePoint : Vec3.ZERO;
        long sid = board.cueIsShip ? board.cueShipId : 0L;
        NavalFcMission.Leg live = liveLegFor(board, pos);
        if (live != null) {
            if (live.shipId != 0L) sid = live.shipId;
            if (live.aim != null && live.aim.lengthSqr() > 1) aim = live.aim;
        }
        if (m != null && m.needsB() && board.cueValid() && !board.cueIsShip) {
            Vec3 stepped = m.patternAim(board.cuePoint);
            if (stepped != null && stepped.lengthSqr() > 1) aim = stepped;
        }
        long ownShip = board.ownShipId != 0L ? board.ownShipId : shipIdAt(sl, pos);
        if (aimOnOwnShip(sl, ownShip, aim)) {
            return 0;
        }
        Vec3 gpsAim = aim != null && aim.lengthSqr() > 1 ? aim : null;
        OrdinanceFirePlan plan = (!board.highAngle && sid != 0L)
                ? OrdinanceFirePlan.sam(GuidanceMode.PROPORTIONAL, sid, gpsAim)
                : OrdinanceFirePlan.cic(board.highAngle, sid, gpsAim);
        long own = ownShip;
        if (own != 0L) {
            board.iffCode = NavalFcIffSync.adoptOnFire(sl, own, board.iffCode);
        }
        BlockPos fireAt = toFirePos(sl, pos);
        if (fireAt != null) {
            pos = fireAt;
        }
        BlockEntity station = existingBe(sl, pos);
        if (station instanceof PlayerCannonControllerBlockEntity ctrl) {
            String want = live != null && live.shell != null ? live.shell : NavalFcMission.ANY_SHELL;
            int n = fireMatchingCount(sl, ctrl, want, m);
            if (n > 0) {
                noteOrdinanceFired(sl, board, pos, live);
                return n;
            }
        }
        if (station instanceof ICannonAccess acc) {
            int n = fireOneMount(sl, acc);
            if (n > 0) {
                noteOrdinanceFired(sl, board, pos, live);
                return n;
            }
        }
        if (OrdinanceLaunch.tryFire(sl, pos, plan)) {
            noteOrdinanceFired(sl, board, pos, live);
            return 1;
        }
        OrdinanceLayout layout = OrdinanceScan.scanFrom(sl, pos);
        BlockPos core = layout == null ? null : layout.corePos();
        if (core != null && isShipyardPos(core) && !core.equals(pos) && OrdinanceLaunch.tryFire(sl, core, plan)) {
            noteOrdinanceFired(sl, board, core, live);
            return 1;
        }
        return 0;
    }

    private static void noteOrdinanceFired(ServerLevel sl, NavalFcBoard board, BlockPos pos,
                                           @Nullable NavalFcMission.Leg live) {
        BlockEntity be = existingBe(sl, pos);
        if (be == null) be = ExistingBlockEntities.get(sl, pos);
        if (!(CannonScopeAim.isMount(be))) {
            LIVE_ORD.remove(pos.immutable());
        }
        if (live != null) {
            NavalFcBankSol dummy = new NavalFcBankSol();
            dummy.green = true;
            markFired(board, pos, (int) sl.getGameTime(), dummy);
        }
    }

    static boolean aimOnOwnShip(ServerLevel sl, long shipId, Vec3 aim) {
        if (sl == null || shipId == 0L || aim == null) return false;
        var opt = VsShipCache.get(sl, shipId);
        if (opt.isPresent()) {
            VsShipCache.CachedShip c = opt.get();
            double r = Math.max(96.0, c.maxDim() * 0.6 + 40.0);
            double dx = aim.x - c.pos().x;
            double dz = aim.z - c.pos().z;
            if (dx * dx + dz * dz < r * r) return true;
        }
        Object ship = VS2ReflectionHelper.getShipById(sl, shipId);
        AABB box = ship == null ? null : VS2ReflectionHelper.getShipAABB(ship);
        if (box == null) return false;
        AABB pad = box.inflate(32.0);
        return aim.x >= pad.minX && aim.x <= pad.maxX && aim.z >= pad.minZ && aim.z <= pad.maxZ;
    }

    static String ordinanceDeny(ServerLevel sl, NavalFcBoard board) {
        if (board == null) return "无法发射";
        Vec3 aim = board.cueValid() ? board.cuePoint : Vec3.ZERO;
        if (aimOnOwnShip(sl, board.ownShipId, aim)) {
            return "GPS 落在本船上，请在地图上点远处海面或敌舰";
        }
        BlockPos pos = selectedOrdinancePos(board);
        if (pos == null) {
            for (var v : board.banks) {
                if (v.wpn == NavalFcWeaponIntel.ORDNANCE && v.pos != null) {
                    pos = v.pos;
                    break;
                }
            }
        }
        if (pos == null) return "没有弹道导弹发射井";
        OrdinanceLayout layout = OrdinanceScan.scanWorldOrMount(sl, pos);
        if (layout == null || layout.length() < 3) return "弹芯未装好（WAIT STACK）";
        if (!OrdinanceBuild.fuelReadyAtCore(sl, pos)) return "油箱未加满，先注油再开火";
        return "发射井无法离轨";
    }

    static int fireMissionPulseCount(ServerLevel sl, NavalFcBoard board, NavalFcMission m) {
        if (m == null) return 0;
        BlockPos ordPos = selectedOrdinancePos(board);
        if (ordPos == null) {
            ordPos = findOrdinanceFirePos(sl, board, board == null ? null : board.selectedBank);
        }
        if (ordPos != null) {
            int n = fireOrdinanceAt(sl, board, ordPos, m);
            if (n > 0) return n;
        }
        Vec3 a = board.cueValid() ? board.cuePoint
                : (m.legs.isEmpty() || m.legs.get(0).aim == null ? Vec3.ZERO : m.legs.get(0).aim);
        Vec3 aim = m.creepAim(a);
        if (m.legs.isEmpty()) {
            BlockPos want = cueBankToFire(board);
            if (want == null && !board.banks.isEmpty()) want = board.banks.get(0).pos;
            if (want == null) return 0;
            int ord = fireOrdinanceAt(sl, board, want, m);
            if (ord > 0) return ord;
            BlockEntity be = existingBe(sl, want);
            if (!(be instanceof PlayerCannonControllerBlockEntity ctrl)) return 0;
            return fireMatchingCount(sl, ctrl, NavalFcMission.ANY_SHELL, m);
        }
        int n = 0;
        for (NavalFcMission.Leg l : m.legs) {
            if (l.state == NavalFcMission.LEG_AIR) l.state = NavalFcMission.LEG_PLAN;
            if (l.shipId == 0L && aim != null && aim.lengthSqr() > 1) l.aim = aim;
            if (l.state != NavalFcMission.LEG_PLAN) continue;
            int got = fireOrdinanceAt(sl, board, l.bank, m);
            if (got <= 0) {
                BlockEntity be = existingBe(sl, l.bank);
                if (!(be instanceof PlayerCannonControllerBlockEntity ctrl)) continue;
                got = fireMatchingCount(sl, ctrl, l.shell, m);
                if (got > 0) {
                    NavalFcBankSol dummy = new NavalFcBankSol();
                    dummy.green = true;
                    markFired(board, l.bank, (int) sl.getGameTime(), dummy);
                }
            }
            if (got > 0) {
                n += got;
                if (!m.salvo) return n;
            }
        }
        if (n <= 0) {
            for (var v : board.banks) {
                if (v.wpn != NavalFcWeaponIntel.ORDNANCE || v.pos == null) continue;
                int got = fireOrdinanceAt(sl, board, v.pos, m);
                if (got > 0) return got;
            }
            BlockPos found = findOrdinanceFirePos(sl, board, board.selectedBank);
            if (found != null) {
                int got = fireOrdinanceAt(sl, board, found, m);
                if (got > 0) return got;
            }
        }
        return n;
    }

    static boolean fireMissionPulse(ServerLevel sl, NavalFcBoard board, NavalFcMission m) {
        return fireMissionPulseCount(sl, board, m) > 0;
    }

    private static void tickPgFire(ServerLevel sl, NavalFcBoard board, NavalFcSavedData data) {
        boolean dirty = false;
        for (NavalFcMission m : board.missions) {
            if (m.status != NavalFcMission.ACTIVE || !m.armed) continue;
            if (NavalFcWeaponIntel.ordinanceSelected(board)) {
                m.waitTicks = 0;
            }
            if (m.waitTicks > 0) {
                // tickBoard 每 2 游戏刻一次，按墙钟秒扣
                m.waitTicks = Math.max(0, m.waitTicks - 2);
                dirty = true;
                continue;
            }
            int n = fireMissionPulseCount(sl, board, m);
            if (n <= 0) continue;
            m.fired += n;
            dirty = true;
            if (m.fired >= Math.max(1, m.qty)) {
                m.armed = false;
                m.status = NavalFcMission.DONE;
                m.waitTicks = 0;
            } else {
                int gap = m.salvo ? m.intervalTicks : m.staggerTicks;
                m.waitTicks = Math.max(1, gap);
            }
        }
        if (dirty) data.setDirty();
    }

    static boolean fireSelectedOrdinance(ServerLevel sl, NavalFcBoard board) {
        BlockPos pos = selectedOrdinancePos(board);
        if (pos == null) return false;
        return fireOrdinanceAt(sl, board, pos, board.primaryLive()) > 0;
    }

    static boolean fireSemi(ServerLevel sl, NavalFcBoard board) {
        BlockPos ordPos = selectedOrdinancePos(board);
        if (ordPos != null) {
            return fireOrdinanceAt(sl, board, ordPos, board.primaryLive()) > 0;
        }
        boolean any = false;
        NavalFcMission m = board.primaryLive();
        if (m != null && m.status == NavalFcMission.ACTIVE) {
            for (NavalFcMission.Leg l : m.legs) {
                if (l.state != NavalFcMission.LEG_PLAN) continue;
                if (fireOrdinanceAt(sl, board, l.bank, m) > 0) {
                    any = true;
                    continue;
                }
                BlockEntity be = existingBe(sl, l.bank);
                if (!(be instanceof PlayerCannonControllerBlockEntity ctrl)) continue;
                if (fireMatching(sl, ctrl, l.shell)) {
                    NavalFcBankSol dummy = new NavalFcBankSol();
                    dummy.green = true;
                    markFired(board, l.bank, (int) sl.getGameTime(), dummy);
                    any = true;
                }
            }
            return any;
        }
        if (!board.cueValid()) return false;
        BlockPos want = cueBankToFire(board);
        if (want == null) return false;
        for (var v : board.banks) {
            if (!v.owned || !want.equals(v.pos)) continue;
            if (liveLegFor(board, v.pos) != null) continue;
            if (fireOrdinanceAt(sl, board, v.pos, null) > 0) {
                any = true;
                continue;
            }
            BlockEntity be = existingBe(sl, v.pos);
            if (!(be instanceof PlayerCannonControllerBlockEntity ctrl)) continue;
            if (fireMatching(sl, ctrl, NavalFcMission.ANY_SHELL)) any = true;
        }
        return any;
    }

    @Nullable
    private static BlockPos selectedOrdinancePos(NavalFcBoard board) {
        if (board == null || board.selectedBank == null || BlockPos.ZERO.equals(board.selectedBank)) return null;
        for (var v : board.banks) {
            if (v.pos.equals(board.selectedBank) && v.wpn == NavalFcWeaponIntel.ORDNANCE) {
                return v.pos;
            }
        }
        return null;
    }

    @Nullable
    private static BlockPos cueBankToFire(NavalFcBoard board) {
        BlockPos sel = board.selectedBank;
        if (sel != null && !BlockPos.ZERO.equals(sel)) {
            for (var v : board.banks) {
                if (!sel.equals(v.pos)) continue;
                if (v.wpn == NavalFcWeaponIntel.ORDNANCE) return sel;
                if (v.owned) return sel;
            }
        }
        BlockPos ord = selectedOrdinancePos(board);
        if (ord != null) return ord;
        for (var v : board.banks) {
            if (v.owned) return v.pos;
        }
        return null;
    }

    static boolean fireOneBank(ServerLevel sl, BlockPos bank) {
        long sid = shipIdAt(sl, bank);
        NavalFcBoard board = sid == 0L ? null : NavalFcSavedData.get(sl).board(sid);
        if (board != null && fireOrdinanceAt(sl, board, bank, board.primaryLive()) > 0) {
            NavalFcSavedData.get(sl).setDirty();
            return true;
        }
        BlockEntity be = existingBe(sl, bank);
        if (!(be instanceof PlayerCannonControllerBlockEntity ctrl)) return false;
        NavalFcMission.Leg live = board == null ? null : liveLegFor(board, bank);
        String want = live != null ? live.shell : NavalFcMission.ANY_SHELL;
        boolean ok = fireMatching(sl, ctrl, want);
        if (ok && live != null && board != null) {
            NavalFcBankSol dummy = new NavalFcBankSol();
            dummy.green = true;
            markFired(board, bank, (int) sl.getGameTime(), dummy);
            NavalFcSavedData.get(sl).setDirty();
        }
        return ok;
    }

    private static String aimKey(ServerLevel sl, BlockPos pos) {
        return sl.dimension().location() + "|" + pos.asLong();
    }

    /**
     * Dual/CBC {@code toGlobalVector} 常停在船坞系；当世界目标解会变成「最大射程仰角 45°」。
     */
    private static Vec3 worldMuzzle(ServerLevel sl, long ownShip, BlockPos ctrlPos, NavalFcShellSample samp) {
        BlockPos hint = (samp.mounts != null && !samp.mounts.isEmpty()) ? samp.mounts.get(0) : ctrlPos;
        Vec3 m = samp.muzzle;
        if (m != null && m.lengthSqr() >= 1e-8) {
            m = CannonScopeAttachments.ensureWorldCoords(sl, hint, m);
        }
        if (m == null || m.lengthSqr() < 1e-8 || !muzzleOnOwnShip(sl, ownShip, m)) {
            m = VsShipCache.getBlockWorldPos(sl, hint);
        }
        return m;
    }

    private static boolean muzzleOnOwnShip(ServerLevel sl, long ownShip, Vec3 muzzle) {
        var opt = VsShipCache.get(sl, ownShip);
        if (opt.isEmpty() || muzzle == null) return true;
        VsShipCache.CachedShip c = opt.get();
        double lim = Math.max(96.0, c.maxDim()) * 1.5 + 48.0;
        return muzzle.distanceToSqr(c.pos()) <= lim * lim;
    }

    /**
     * 对齐 {@code PlayerCannonControllerBlockEntity.scheduleAim}：世界方向经 w2s 进船体再 yawDeg。
     * 不用 Class.getMethod：Mixin/JOML 分加载器时反射会静默退回世界角，船一偏航炮就指错。
     */
    private static Vector3dc toShipDir(PlayerCannonControllerBlockEntity ctrl, Vec3 worldLook) {
        Vec3 n = worldLook == null || worldLook.lengthSqr() < 1e-12
                ? new Vec3(0, 0, 1) : worldLook.normalize();
        Vector3d world = new Vector3d(n.x, n.y, n.z);
        try {
            if (ctrl.isOnShip()) {
                ShipPhysics phys = ctrl.readSelf();
                if (phys != null && phys.w2sTransform() != null
                        && phys.ID() != null && phys.ID() != -1L) {
                    Vector3d out = phys.w2sTransform().transformDirection(world, new Vector3d());
                    if (out.lengthSquared() > 1e-12) {
                        return out.normalize();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return vsWorldDirToShip(ctrl, n, world);
    }

    private static Vector3dc vsWorldDirToShip(PlayerCannonControllerBlockEntity ctrl, Vec3 n, Vector3d worldFallback) {
        try {
            Level level = ctrl.getLevel();
            if (!(level instanceof ServerLevel sl)) return worldFallback;
            Object ship = VS2ReflectionHelper.getShipManagingPos(sl, ctrl.getBlockPos());
            if (ship == null) return worldFallback;
            Vec3 p = VsShipCache.getBlockWorldPos(sl, ctrl.getBlockPos());
            Vec3 q = p.add(n);
            Vec3 ps = VS2ReflectionHelper.worldPosToShipyard(ship, p.x, p.y, p.z);
            Vec3 qs = VS2ReflectionHelper.worldPosToShipyard(ship, q.x, q.y, q.z);
            if (ps == null || qs == null) return worldFallback;
            Vec3 d = qs.subtract(ps);
            if (d.lengthSqr() < 1e-12) return worldFallback;
            d = d.normalize();
            return new Vector3d(d.x, d.y, d.z);
        } catch (Throwable ignored) {
            return worldFallback;
        }
    }

    private static MunitionLoadout probeTel(ServerLevel sl, OrdinanceTelBlockEntity tel) {
        if (tel == null) {
            return vacantHint(null);
        }
        AbstractContraptionEntity moved = tel.moved();
        BlockPos mp = tel.getBlockPos();
        if (moved != null && moved.isAlive()) {
            for (Entity p : moved.getPassengers()) {
                if (p instanceof PitchOrientedContraptionEntity poce && poce.isAlive()) {
                    MunitionLoadout load = MunitionProbe.probeFromPoce(mp, poce);
                    if (!MunitionProbe.isVacant(load)) {
                        return load;
                    }
                }
                if (p instanceof AbstractContraptionEntity ace && ace.isAlive()) {
                    Contraption c = ace.getContraption();
                    if (c instanceof MountedOrdinanceContraption) {
                        OrdinanceLayout layout = OrdinanceScan.scanContraption(c, null);
                        boolean stacked = layout != null && layout.length() >= 3;
                        int life = (int) Math.max(40.0, OrdinanceBallisticFlight.RANGE_M / 1.7);
                        return new MunitionLoadout(1.7, 0.02, 1.0e-6, false,
                                stacked ? "1× 弹道导弹" : "空膛/未组装",
                                stacked, mp, ace.position(), life);
                    }
                }
            }
            OrdinanceLayout onTel = OrdinanceScan.scanContraption(moved.getContraption(), null);
            if (onTel != null && onTel.length() >= 3) {
                int life = (int) Math.max(40.0, OrdinanceBallisticFlight.RANGE_M / 1.7);
                return new MunitionLoadout(1.7, 0.02, 1.0e-6, false,
                        "1× 弹道导弹", true, mp, moved.position(), life);
            }
        }
        OrdinanceLayout world = OrdinanceScan.scanWorldOrMount(sl, mp);
        if (world != null && world.length() >= 3) {
            int life = (int) Math.max(40.0, OrdinanceBallisticFlight.RANGE_M / 1.7);
            return new MunitionLoadout(1.7, 0.02, 1.0e-6, false,
                    "1× 弹道导弹", true, mp, null, life);
        }
        MunitionLoadout last = LAST_LOAD.get(mp.immutable());
        return last != null ? last : vacantHint(mp);
    }

    @Nullable
    private static OrdinanceLayout scanOrdinanceAt(ServerLevel sl, BlockPos pos) {
        OrdinanceLayout layout = OrdinanceScan.scanWorldOrMount(sl, pos);
        if (layout != null) {
            return layout;
        }
        BlockEntity be = existingBe(sl, pos);
        if (!(be instanceof OrdinanceTelBlockEntity tel)) {
            return null;
        }
        AbstractContraptionEntity moved = tel.moved();
        if (moved == null || !moved.isAlive()) {
            return null;
        }
        layout = OrdinanceScan.scanContraption(moved.getContraption(), null);
        if (layout != null) {
            return layout;
        }
        for (Entity p : moved.getPassengers()) {
            if (p instanceof AbstractContraptionEntity ace && ace.isAlive()) {
                layout = OrdinanceScan.scanContraption(ace.getContraption(), null);
                if (layout != null) {
                    return layout;
                }
            }
        }
        return null;
    }

    private static void driveControllerMounts(PlayerCannonControllerBlockEntity ctrl, double yaw, double pitch) {
        if (ctrl == null) {
            return;
        }
        Level level = ctrl.getLevel();
        boolean any = false;
        for (ICannonAccess c : uniqueMounts(safeAll(ctrl))) {
            if (isSecondaryAccess(level, c)) {
                continue;
            }
            driveAccess(c, yaw, pitch);
            any = true;
        }
        if (any || !(level instanceof ServerLevel sl)) {
            return;
        }
        for (ICannonAccess c : uniqueMounts(safeAll(ctrl))) {
            BlockPos p = null;
            try {
                p = c.taov$getBlockPos();
            } catch (Throwable ignored) {
            }
            if (p == null) continue;
            BlockPos prim = OrdinanceTelNestOps.bindPos(sl, p);
            if (prim == null || prim.equals(p)) continue;
            BlockEntity be = existingBe(sl, prim);
            if (be instanceof OrdinanceTelBlockEntity tel) {
                tel.taov$setYaw((float) yaw);
                tel.taov$setPitch((float) pitch);
            }
        }
    }

    private static boolean isSecondaryAccess(Level level, ICannonAccess c) {
        if (level == null || c == null) {
            return false;
        }
        try {
            BlockPos p = c.taov$getBlockPos();
            return p != null && OrdinanceTelNestOps.isSecondaryTel(level, p);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void driveAccess(ICannonAccess c, double yaw, double pitch) {
        if (c == null) {
            return;
        }
        try {
            if (c.taov$isRemoved()) {
                return;
            }
            c.taov$setYaw((float) yaw);
            c.taov$setPitch((float) pitch);
        } catch (Throwable ignored) {
        }
    }

    private static void slewOrdinanceStation(ServerLevel sl, BlockPos core, Vec3 worldDir) {
        if (sl == null || core == null || worldDir == null) {
            return;
        }
        BlockEntity driver = existingBe(sl, core);
        if (!(driver instanceof OrdinanceTelBlockEntity) && !CannonScopeAim.isMount(driver)
                && !(driver instanceof ICannonAccess)) {
            OrdinanceLayout layout = scanOrdinanceAt(sl, core);
            if (layout != null && layout.fromTail != null) {
                for (BlockPos p : layout.fromTail) {
                    if (p == null) continue;
                    BlockEntity be = existingBe(sl, p);
                    if (be instanceof OrdinanceTelBlockEntity || CannonScopeAim.isMount(be)
                            || be instanceof ICannonAccess) {
                        driver = be;
                        break;
                    }
                }
            }
        }
        if (driver == null) {
            return;
        }
        Vector3dc shipDir = worldDirToShipAt(sl, driver.getBlockPos(), worldDir);
        float yaw = PlayerCannonControllerBlockEntity.yawDeg(shipDir);
        float pitch = PlayerCannonControllerBlockEntity.pitchDeg(shipDir);
        if (driver instanceof OrdinanceTelBlockEntity tel) {
            tel.taov$setYaw(yaw);
            tel.taov$setPitch(pitch);
            return;
        }
        if (driver instanceof ICannonAccess acc) {
            driveAccess(acc, yaw, pitch);
        }
    }

    private static Vector3dc worldDirToShipAt(ServerLevel sl, BlockPos at, Vec3 worldDir) {
        Vec3 n = worldDir == null || worldDir.lengthSqr() < 1e-12
                ? new Vec3(0, 0, 1) : worldDir.normalize();
        Vector3d world = new Vector3d(n.x, n.y, n.z);
        try {
            Object ship = VS2ReflectionHelper.getShipManagingPos(sl, at);
            if (ship == null) {
                return world;
            }
            Vec3 p = VsShipCache.getBlockWorldPos(sl, at);
            Vec3 q = p.add(n);
            Vec3 ps = VS2ReflectionHelper.worldPosToShipyard(ship, p.x, p.y, p.z);
            Vec3 qs = VS2ReflectionHelper.worldPosToShipyard(ship, q.x, q.y, q.z);
            if (ps == null || qs == null) {
                return world;
            }
            Vec3 d = qs.subtract(ps);
            if (d.lengthSqr() < 1e-12) {
                return world;
            }
            d = d.normalize();
            return new Vector3d(d.x, d.y, d.z);
        } catch (Throwable ignored) {
            return world;
        }
    }

    private static double clampYaw(double y) {
        return y < 0.0 ? y + 360.0 : (y > 360.0 ? y - 360.0 : y);
    }

    /** 俯仰禁止走 clampYaw（负仰角会变成 350°+，炮会抬头乱转）。 */
    private static double clampPitch(double p) {
        if (Double.isNaN(p) || Double.isInfinite(p)) return 0.0;
        return Math.max(-89.0, Math.min(89.0, p));
    }

    private static double nonNan(double v) {
        return Double.isNaN(v) || Double.isInfinite(v) ? 0.0 : v;
    }
}
