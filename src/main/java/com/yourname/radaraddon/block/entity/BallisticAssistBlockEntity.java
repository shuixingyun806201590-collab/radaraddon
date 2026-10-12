package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.firecontrol.FireControlDiagLog;
import com.yourname.radaraddon.firecontrol.FireControlPrediction;
import com.yourname.radaraddon.firecontrol.FireControlSolver;
import com.yourname.radaraddon.firecontrol.FireControlTarget;
import com.yourname.radaraddon.firecontrol.FireControlTrack;
import com.yourname.radaraddon.firecontrol.MunitionProbe;
import com.yourname.radaraddon.network.BallisticAssistHudPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;
import com.yourname.radaraddon.firecontrol.MunitionLoadout;
import com.yourname.radaraddon.firecontrol.FireControlSolution;

public class BallisticAssistBlockEntity extends BlockEntity {

    public static final double VIEW_RANGE = 48.0;

    private final Set<UUID> viewers = new HashSet<>();
    private double manualCharge = FireControlSolver.DEFAULT_CHARGE;
    private int tick;
    /** 轻量帧复用上一次解 */
    private FireControlSolution lastSol;
    private MunitionLoadout lastLoad;
    private Vec3 lastGun = Vec3.ZERO;

    public BallisticAssistBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.BALLISTIC_ASSIST_BE.get(), pos, state);
    }

    public double getManualCharge() {
        return manualCharge;
    }

    public double cycleCharge() {
        // 手动值 = CBC 药量 = 初速(格/tick)；常见 4~12
        manualCharge += 1.0;
        if (manualCharge > 12.0) manualCharge = 1.0;
        setChanged();
        return manualCharge;
    }

    /** @return true if now active for this player */
    public boolean toggleViewer(ServerPlayer player) {
        UUID id = player.getUUID();
        if (viewers.contains(id)) {
            viewers.remove(id);
            RadarAddonNetwork.sendToClient(player, BallisticAssistHudPacket.off());
            setChanged();
            return false;
        }
        viewers.add(id);
        setChanged();
        pushTo(player);
        return true;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BallisticAssistBlockEntity be) {
        if (level.isClientSide || !(level instanceof ServerLevel sl)) return;
        be.tick++;
        if (be.viewers.isEmpty()) return;
        // 每 tick 推 HUD；弹道重算每 2 tick（客户端按速度外推补帧）
        boolean heavy = be.tick % 2 == 0;

        Iterator<UUID> it = be.viewers.iterator();
        while (it.hasNext()) {
            UUID id = it.next();
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(id);
            if (p == null || p.level() != sl) {
                it.remove();
                continue;
            }
            Vec3 blockWorld = VsShipCache.getBlockWorldPos(sl, pos);
            if (p.position().distanceToSqr(blockWorld) > VIEW_RANGE * VIEW_RANGE) {
                it.remove();
                RadarAddonNetwork.sendToClient(p, BallisticAssistHudPacket.off());
                continue;
            }
            if (heavy) be.pushTo(p);
            else be.pushLight(p);
        }
        if (be.viewers.isEmpty()) be.setChanged();
    }

    private void pushTo(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return;
        FireControlDiagLog.ensureOpen(sl.getServer());
        MunitionLoadout load = MunitionProbe.probeNear(sl, worldPosition, manualCharge);
        var trackOpt = FireControlTarget.fromNearbyLock(sl, worldPosition);

        if (trackOpt.isEmpty()) {
            RadarAddonNetwork.sendToClient(player, BallisticAssistHudPacket.noLock(load.charge()));
            return;
        }
        FireControlTrack track = trackOpt.get();
        Vec3 gun = player.getEyePosition();
        if (load.muzzleHint() != null) {
            gun = load.muzzleHint();
        }
        double gunTgtDist = gun.distanceTo(track.pos());
        // 船坞/世界坐标混用时会出现数万公里假距离；宁可提示异常也不解弹道
        if (gunTgtDist > 12_000.0) {
            String why = String.format("目标坐标异常(%.0fkm)", gunTgtDist / 1000.0);
            if (tick % 10 == 0) {
                FireControlDiagLog.event(sl, "SOLVE", "FAIL target=#" + track.id()
                        + " gun=" + String.format("%.1f,%.1f,%.1f", gun.x, gun.y, gun.z)
                        + " tgt=" + String.format("%.1f,%.1f,%.1f", track.pos().x, track.pos().y, track.pos().z)
                        + " " + why);
            }
            RadarAddonNetwork.sendToClient(player, BallisticAssistHudPacket.fail(
                    track.id(), track.pos(), track.dx(), track.dy(), track.dz(),
                    track.vel().x, track.vel().y, track.vel().z,
                    load.charge(), why));
            return;
        }
        // VS 舰速为 m/s；CBC 初速为格/tick → 除以 20
        Vec3 gunVelMs = shipVelocityAt(sl, BlockPos.containing(gun));
        if (gunVelMs.equals(Vec3.ZERO)) {
            gunVelMs = shipVelocityAt(sl, worldPosition);
        }
        Vec3 gunVelTick = gunVelMs.scale(1.0 / 20.0);
        // 提前量：目标速度也是 m/s，与 tof(秒) 相乘
        FireControlSolution sol = FireControlSolver.solveCbc(
                gun, gunVelTick, track.pos(), track.vel(),
                load.charge(), load.gravity(), load.cd(), load.quadraticDrag(), load.flightTicks());

        // SOLVE 降频写日志，避免刷屏
        if (tick % 10 == 0) {
            FireControlDiagLog.event(sl, "SOLVE",
                    (sol.ok() ? "OK" : "FAIL")
                            + " target=#" + track.id()
                            + " gun=" + String.format("%.1f,%.1f,%.1f", gun.x, gun.y, gun.z)
                            + " tgt=" + String.format("%.1f,%.1f,%.1f", track.pos().x, track.pos().y, track.pos().z)
                            + " vel=" + String.format("%.2f,%.2f,%.2f", track.vel().x, track.vel().y, track.vel().z)
                            + " " + load.label()
                            + (sol.ok() ? String.format(" pitch=%.2f yaw=%.2f range=%.1f tof=%.2f lead=%.1f,%.1f,%.1f",
                            sol.pitchDeg(), sol.yawDeg(), sol.horizontalRange(), sol.timeOfFlight(),
                            sol.leadTarget().x, sol.leadTarget().y, sol.leadTarget().z)
                            : (" " + sol.failReason())));
        }

        if (!sol.ok()) {
            RadarAddonNetwork.sendToClient(player, BallisticAssistHudPacket.fail(
                    track.id(), track.pos(), track.dx(), track.dy(), track.dz(),
                    track.vel().x, track.vel().y, track.vel().z,
                    load.charge(), sol.failReason()));
            return;
        }

        FireControlPrediction.publish(track.id(), track.pos(), sol.leadTarget(), sol.aimPoint(), gun, sol, load);
        lastSol = sol;
        lastLoad = load;
        lastGun = gun;

        RadarAddonNetwork.sendToClient(player, new BallisticAssistHudPacket(
                true, true, true,
                track.id(),
                track.pos().x, track.pos().y, track.pos().z,
                track.dx(), track.dy(), track.dz(),
                track.vel().x, track.vel().y, track.vel().z,
                sol.aimPoint().x, sol.aimPoint().y, sol.aimPoint().z,
                gun.x, gun.y, gun.z,
                sol.pitchDeg(), sol.yawDeg(), sol.horizontalRange(), sol.timeOfFlight(),
                load.charge(),
                load.label()
        ));
    }

    /** 奇数 tick：用最新目标位速 + 上次仰角/方位快速刷新 HUD */
    private void pushLight(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return;
        if (lastSol == null || !lastSol.ok() || lastLoad == null) {
            pushTo(player);
            return;
        }
        var trackOpt = FireControlTarget.fromNearbyLock(sl, worldPosition);
        if (trackOpt.isEmpty()) {
            RadarAddonNetwork.sendToClient(player, BallisticAssistHudPacket.noLock(lastLoad.charge()));
            return;
        }
        FireControlTrack track = trackOpt.get();
        Vec3 gun = lastLoad.muzzleHint() != null ? lastLoad.muzzleHint() : player.getEyePosition();
        if (lastGun != null && lastGun.lengthSqr() > 1) gun = lastGun;

        double tof = lastSol.timeOfFlight();
        Vec3 lead = track.pos().add(track.vel().scale(tof));
        Vec3 dir = FireControlSolver.aimDirection(lastSol.yawDeg(), lastSol.pitchDeg());
        double w = Math.sqrt(
                (gun.x - lead.x) * (gun.x - lead.x) + (gun.z - lead.z) * (gun.z - lead.z));
        double pipDist = Math.max(24.0, Math.min(w, 220.0));
        Vec3 aim = gun.add(dir.scale(pipDist));

        RadarAddonNetwork.sendToClient(player, new BallisticAssistHudPacket(
                true, true, true,
                track.id(),
                track.pos().x, track.pos().y, track.pos().z,
                track.dx(), track.dy(), track.dz(),
                track.vel().x, track.vel().y, track.vel().z,
                aim.x, aim.y, aim.z,
                gun.x, gun.y, gun.z,
                lastSol.pitchDeg(), lastSol.yawDeg(), w, tof,
                lastLoad.charge(),
                lastLoad.label()
        ));
    }

    private static Vec3 shipVelocityAt(ServerLevel level, BlockPos pos) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        if (ship == null) return Vec3.ZERO;
        Vec3 v = VS2ReflectionHelper.getShipVelocity(ship);
        return v == null ? Vec3.ZERO : v;
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel sl && !viewers.isEmpty()) {
            for (UUID id : viewers) {
                ServerPlayer p = sl.getServer().getPlayerList().getPlayer(id);
                if (p != null) {
                    RadarAddonNetwork.sendToClient(p, BallisticAssistHudPacket.off());
                }
            }
            viewers.clear();
        }
        super.setRemoved();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putDouble("charge", manualCharge);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("charge")) manualCharge = tag.getDouble("charge");
    }
}
