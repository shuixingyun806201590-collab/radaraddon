package com.yourname.radaraddon.cannon;

import com.verr1.taov.blocks.cannon_control.player_cannon_control.PlayerCannonControllerBlockEntity;
import com.verr1.taov.mixinduck.ICannonAccess;
import com.verr1.taov.util.VariableTicker;
import com.yourname.radaraddon.firecontrol.FireControlSolver;
import com.yourname.radaraddon.firecontrol.MunitionProbe;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VSCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.yourname.radaraddon.firecontrol.MunitionLoadout;

/** 仅在 taov_core 已装载时由 {@link BatteryTelescopeBridge} 触达。 */
final class BatteryTelescopeBridgeInner {

    private static final int SEARCH_CHUNK_RADIUS = 4;

    private BatteryTelescopeBridgeInner() {}

    @Nullable
    static BlockPos tryClaim(ServerPlayer player, ServerLevel level, BlockPos telescope) {
        ScopeTaovBridge.releasePlayer(player.getUUID());
        BatteryTelescopeBridge.releasePlayer(player.getUUID());

        List<BlockPos> banks = discoverBanks(player, level, telescope);
        if (banks.isEmpty()) return null;

        // 默认选最近且未被占用的炮组（列表已按距离排序）
        int idx = -1;
        BlockPos ctrlPos = null;
        for (int i = 0; i < banks.size(); i++) {
            BlockPos p = banks.get(i);
            if (ScopeTaovBridge.isControllerClaimed(level, p)) continue;
            if (BatteryTelescopeBridge.isControllerClaimed(level, p)) continue;
            idx = i;
            ctrlPos = p;
            break;
        }
        if (ctrlPos == null) return null;

        String dim = CannonScopeAttachments.dimKey(level);
        DirectionFacingLook look = defaultLook(level, telescope);
        BatteryTelescopeBridge.Claim claim = new BatteryTelescopeBridge.Claim(
                player.getUUID(), ctrlPos, telescope.immutable(), dim,
                look.x, look.y, look.z, 0.0, 0,
                List.copyOf(banks), idx);
        BatteryTelescopeBridge.BY_PLAYER.put(player.getUUID(), claim);
        BatteryTelescopeBridge.BY_CONTROLLER.put(
                BatteryTelescopeBridge.controllerKey(dim, ctrlPos), claim);
        return ctrlPos;
    }

    @Nullable
    static BlockPos selectBank(ServerPlayer player, ServerLevel level, int bankIndex) {
        BatteryTelescopeBridge.Claim claim = BatteryTelescopeBridge.BY_PLAYER.get(player.getUUID());
        if (claim == null) return null;
        List<BlockPos> banks = claim.banks();
        if (banks == null || banks.isEmpty()) return null;
        if (bankIndex < 0 || bankIndex >= banks.size() || bankIndex >= BatteryTelescopeBridge.MAX_BANKS) {
            return null;
        }
        BlockPos next = banks.get(bankIndex);
        if (next.equals(claim.controller())) return next;

        BatteryTelescopeBridge.Claim other =
                BatteryTelescopeBridge.claimForController(level, next);
        if (other != null && !other.player().equals(player.getUUID())) return null;
        if (ScopeTaovBridge.isControllerClaimed(level, next)) return null;

        BlockEntity be = level.getBlockEntity(next);
        if (!(be instanceof PlayerCannonControllerBlockEntity ctrl) || !ctrl.running()) return null;
        ServerPlayer host = ctrl.playerHost();
        if (host == null || !host.getUUID().equals(player.getUUID())) return null;

        String dim = claim.dimKey();
        BatteryTelescopeBridge.BY_CONTROLLER.remove(
                BatteryTelescopeBridge.controllerKey(dim, claim.controller()));
        BatteryTelescopeBridge.Claim updated = claim.withBank(next.immutable(), bankIndex);
        BatteryTelescopeBridge.BY_PLAYER.put(player.getUUID(), updated);
        BatteryTelescopeBridge.BY_CONTROLLER.put(
                BatteryTelescopeBridge.controllerKey(dim, next), updated);
        return next;
    }

    static List<BatteryTelescopeBridge.BankInfo> bankInfos(ServerLevel level, BatteryTelescopeBridge.Claim claim) {
        List<BatteryTelescopeBridge.BankInfo> out = new ArrayList<>();
        if (claim.banks() == null) return out;
        for (BlockPos p : claim.banks()) {
            int guns = 0;
            BlockEntity be = level.getBlockEntity(p);
            if (be instanceof PlayerCannonControllerBlockEntity ctrl) {
                try {
                    for (ICannonAccess c : ctrl.all()) {
                        if (c != null && !c.taov$isRemoved()) guns++;
                    }
                } catch (Throwable ignored) {
                }
            }
            out.add(new BatteryTelescopeBridge.BankInfo(p.immutable(), guns));
        }
        return out;
    }

    /**
     * 同 VS 船上、玩家为 host、运行中的视线火控；无船则退回望远镜附近搜索。
     * 结果按到望远镜距离升序，最多 {@link BatteryTelescopeBridge#MAX_BANKS}。
     */
    static List<BlockPos> discoverBanks(ServerPlayer player, ServerLevel level, BlockPos telescope) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, telescope);
        if (ship == null) ship = VSCompat.getShipAt(level, telescope);
        long shipId = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;

        int radius = shipId > 0 ? 8 : SEARCH_CHUNK_RADIUS;
        int cx0 = (telescope.getX() >> 4) - radius;
        int cx1 = (telescope.getX() >> 4) + radius;
        int cz0 = (telescope.getZ() >> 4) - radius;
        int cz1 = (telescope.getZ() >> 4) + radius;

        List<BlockPos> found = new ArrayList<>();
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                LevelChunk chunk = com.yourname.radaraddon.world.LoadedBlocks.chunk(level, cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof PlayerCannonControllerBlockEntity ctrl)) continue;
                    if (!ctrl.running()) continue;
                    ServerPlayer host = ctrl.playerHost();
                    if (host == null || !host.getUUID().equals(player.getUUID())) continue;
                    try {
                        if (ctrl.all().isEmpty()) continue;
                    } catch (Throwable t) {
                        continue;
                    }
                    BlockPos cp = ctrl.getBlockPos();
                    if (shipId > 0) {
                        Object s2 = VS2ReflectionHelper.getShipManagingPos(level, cp);
                        if (s2 == null) s2 = VSCompat.getShipAt(level, cp);
                        if (s2 == null || VS2ReflectionHelper.getShipId(s2) != shipId) continue;
                    }
                    found.add(cp.immutable());
                }
            }
        }
        found.sort(Comparator.comparingDouble(p -> p.distSqr(telescope)));
        if (found.size() > BatteryTelescopeBridge.MAX_BANKS) {
            return new ArrayList<>(found.subList(0, BatteryTelescopeBridge.MAX_BANKS));
        }
        return found;
    }

    private record DirectionFacingLook(double x, double y, double z) {}

    private static DirectionFacingLook defaultLook(ServerLevel level, BlockPos telescope) {
        var state = level.getBlockState(telescope);
        if (state.getBlock() instanceof com.yourname.radaraddon.block.BatteryTelescopeBlock) {
            var dir = state.getValue(com.yourname.radaraddon.block.BatteryTelescopeBlock.FACING);
            return new DirectionFacingLook(dir.getStepX(), 0, dir.getStepZ());
        }
        return new DirectionFacingLook(0, 0, 1);
    }

    static boolean tryApplyScheduleAim(Object ctrlBe, Object tickCallback) {
        if (!(ctrlBe instanceof PlayerCannonControllerBlockEntity ctrl)) return false;
        if (!(tickCallback instanceof VariableTicker.TickCallback callback)) return false;
        if (ctrl.getLevel() == null || ctrl.getLevel().isClientSide) return false;

        BatteryTelescopeBridge.Claim claim =
                BatteryTelescopeBridge.claimForController(ctrl.getLevel(), ctrl.getBlockPos());
        if (claim == null) return false;

        ServerPlayer host = ctrl.playerHost();
        if (host == null || !host.getUUID().equals(claim.player())) {
            callback.setCooldownTicks(10);
            return true;
        }

        Vec3 worldLook = new Vec3(claim.lookX(), claim.lookY(), claim.lookZ());
        if (worldLook.lengthSqr() < 1e-8) {
            worldLook = new Vec3(0, 0, 1);
        } else {
            worldLook = worldLook.normalize();
        }

        Vector3dc aimDir = toShipOrWorldDir(ctrl, worldLook);
        double yaw = clampYaw(PlayerCannonControllerBlockEntity.yawDeg(aimDir));
        double pitch = clampYaw(PlayerCannonControllerBlockEntity.pitchDeg(aimDir) + ctrl.pitchOffset()
                + claim.milElevDeg());
        pitch = sightPitch(ctrl, pitch);

        yaw = ctrl.keepYawInRange(yaw);
        ctrl.setTargetYaw(nonNan(yaw));
        if (!ctrl.horizontalMode()) {
            ctrl.setTargetPitch(nonNan(pitch));
        } else {
            ctrl.setTargetPitch(0.0);
        }
        callback.setCooldownTicks(2);
        return true;
    }

    /** 船上把世界视线转到船体坐标系；失败则退回世界方向。 */
    private static Vector3dc toShipOrWorldDir(PlayerCannonControllerBlockEntity ctrl, Vec3 worldLook) {
        Vector3d world = new Vector3d(worldLook.x, worldLook.y, worldLook.z);
        try {
            Method isOnShip = ctrl.getClass().getMethod("isOnShip");
            Object onShip = isOnShip.invoke(ctrl);
            if (!(onShip instanceof Boolean b) || !b) return world;

            Method readSelf = ctrl.getClass().getMethod("readSelf");
            Object shipPhys = readSelf.invoke(ctrl);
            if (shipPhys == null) return world;
            Method w2s = shipPhys.getClass().getMethod("w2sTransform");
            Object transform = w2s.invoke(shipPhys);
            if (transform == null) return world;
            Method td = transform.getClass().getMethod("transformDirection", Vector3dc.class, Vector3d.class);
            Object out = td.invoke(transform, world, new Vector3d());
            if (out instanceof Vector3dc v) return v;
        } catch (Throwable ignored) {
        }
        return world;
    }

    static BatteryTelescopeBridge.LoadoutVote majorityLoadout(ServerLevel level, BlockPos controllerPos) {
        BlockEntity be = level.getBlockEntity(controllerPos);
        if (!(be instanceof PlayerCannonControllerBlockEntity ctrl)) {
            return BatteryTelescopeBridge.LoadoutVote.empty();
        }

        Map<String, Agg> map = new HashMap<>();
        int total = 0;
        try {
            for (ICannonAccess c : ctrl.all()) {
                if (c == null || c.taov$isRemoved()) continue;
                BlockPos mount = c.taov$getBlockPos();
                if (mount == null) continue;
                MunitionLoadout load = MunitionProbe.probeMount(level, mount);
                if (!load.fromCbc()) continue;
                total++;
                String key = String.format("%.3f|%.5f|%.5f|%b|%s",
                        load.charge(), load.gravity(), load.cd(), load.quadraticDrag(),
                        load.label() == null ? "" : load.label());
                Agg a = map.computeIfAbsent(key, k -> new Agg(load));
                a.count++;
            }
        } catch (Throwable ignored) {
        }

        if (map.isEmpty()) {
            MunitionLoadout m = MunitionLoadout.manual(FireControlSolver.DEFAULT_CHARGE);
            return new BatteryTelescopeBridge.LoadoutVote(
                    m.charge(), m.gravity(), m.cd(), m.quadraticDrag(), "无膛内样本", 0, total);
        }

        Agg best = null;
        for (Agg a : map.values()) {
            if (best == null || a.count > best.count) best = a;
        }
        MunitionLoadout L = best.load;
        return new BatteryTelescopeBridge.LoadoutVote(
                L.charge(), L.gravity(), L.cd(), L.quadraticDrag(),
                L.label() + " ×" + best.count, best.count, total);
    }

    private static final class Agg {
        final MunitionLoadout load;
        int count;

        Agg(MunitionLoadout load) {
            this.load = load;
            this.count = 0;
        }
    }

    static boolean tryFireAll(ServerPlayer player, ServerLevel level) {
        BatteryTelescopeBridge.Claim claim = BatteryTelescopeBridge.BY_PLAYER.get(player.getUUID());
        if (claim == null) return false;
        if (com.yourname.radaraddon.navalfc.NavalFcActions.fireTelescopeBank(player, level)) {
            return true;
        }
        BlockEntity be = level.getBlockEntity(claim.controller());
        if (!(be instanceof PlayerCannonControllerBlockEntity ctrl) || !ctrl.running()) return false;
        ServerPlayer host = ctrl.playerHost();
        if (host == null || !host.getUUID().equals(player.getUUID())) return false;

        try {
            for (ICannonAccess c : ctrl.all()) {
                if (c == null || c.taov$isRemoved() || !c.taov$isAssembled()) continue;
                c.taov$fire(15, true);
            }
            for (ICannonAccess c : ctrl.all()) {
                if (c == null || c.taov$isRemoved()) continue;
                c.taov$fire(0, true);
            }
        } catch (Throwable t) {
            return false;
        }
        return true;
    }

    private static double clampYaw(double y) {
        return y < 0.0 ? y + 360.0 : (y > 360.0 ? y - 360.0 : y);
    }

    private static double nonNan(double v) {
        return Double.isNaN(v) || Double.isInfinite(v) ? 0.0 : v;
    }

    private static double sightPitch(PlayerCannonControllerBlockEntity ctrl, double pitch) {
        try {
            var m = PlayerCannonControllerBlockEntity.class.getDeclaredMethod("airshipSightPitch", double.class);
            m.setAccessible(true);
            return (Double) m.invoke(ctrl, pitch);
        } catch (Throwable t) {
            return Math.max(-85.0, Math.min(60.0, Math.IEEEremainder(pitch, 360.0)));
        }
    }
}
