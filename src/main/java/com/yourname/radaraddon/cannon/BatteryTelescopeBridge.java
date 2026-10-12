package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.firecontrol.FireControlSolver;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 炮队镜 × TAOV：同船多个 PlayerCannonController = 多个炮组（Bank），数字键切换。
 */
public final class BatteryTelescopeBridge {

    public static final String TAOV_MOD = "taov_core";
    public static final int MAX_BANKS = 9;

    public record Claim(
            UUID player,
            BlockPos controller,
            BlockPos telescope,
            String dimKey,
            double lookX, double lookY, double lookZ,
            double milElevDeg,
            int rangeZero,
            List<BlockPos> banks,
            int bankIndex
    ) {
        public Claim withLook(double x, double y, double z, double milElev, int rz) {
            return new Claim(player, controller, telescope, dimKey, x, y, z, milElev, rz, banks, bankIndex);
        }

        public Claim withBank(BlockPos newController, int newIndex) {
            return new Claim(player, newController, telescope, dimKey,
                    lookX, lookY, lookZ, milElevDeg, rangeZero, banks, newIndex);
        }
    }

    public record LoadoutVote(
            double charge, double gravity, double drag, boolean quadratic,
            String label, int votes, int total
    ) {
        public static LoadoutVote empty() {
            return new LoadoutVote(
                    FireControlSolver.DEFAULT_CHARGE,
                    FireControlSolver.DEFAULT_GRAVITY,
                    FireControlSolver.DEFAULT_DRAG,
                    FireControlSolver.DEFAULT_QUADRATIC,
                    "无装药样本", 0, 0);
        }
    }

    /** 同步给客户端的炮组摘要。 */
    public record BankInfo(BlockPos controller, int gunCount) {}

    static final Map<UUID, Claim> BY_PLAYER = new ConcurrentHashMap<>();
    static final Map<String, Claim> BY_CONTROLLER = new ConcurrentHashMap<>();

    private BatteryTelescopeBridge() {}

    public static boolean isPresent() {
        return ModList.get().isLoaded(TAOV_MOD);
    }

    static String controllerKey(String dim, BlockPos controller) {
        return dim + "|" + controller.asLong();
    }

    /** @return 当前炮组 controller；失败 null */
    @Nullable
    public static BlockPos tryClaim(ServerPlayer player, ServerLevel level, BlockPos telescope) {
        if (!isPresent() || player == null || level == null || telescope == null) return null;
        return BatteryTelescopeBridgeInner.tryClaim(player, level, telescope);
    }

    /** 切换炮组（0-based）。成功返回新 controller。 */
    @Nullable
    public static BlockPos selectBank(ServerPlayer player, ServerLevel level, int bankIndex) {
        if (!isPresent() || player == null || level == null) return null;
        return BatteryTelescopeBridgeInner.selectBank(player, level, bankIndex);
    }

    public static List<BankInfo> bankInfos(ServerLevel level, Claim claim) {
        if (!isPresent() || claim == null) return List.of();
        return BatteryTelescopeBridgeInner.bankInfos(level, claim);
    }

    public static void releasePlayer(UUID player) {
        if (player == null) return;
        Claim c = BY_PLAYER.remove(player);
        if (c != null) {
            BY_CONTROLLER.remove(controllerKey(c.dimKey(), c.controller()));
        }
    }

    public static void releaseTelescope(Level level, BlockPos telescope) {
        if (level == null || telescope == null) return;
        String dim = CannonScopeAttachments.dimKey(level);
        BY_PLAYER.entrySet().removeIf(e -> {
            Claim c = e.getValue();
            if (!dim.equals(c.dimKey()) || !telescope.equals(c.telescope())) return false;
            BY_CONTROLLER.remove(controllerKey(c.dimKey(), c.controller()));
            return true;
        });
    }

    public static boolean isControllerClaimed(Level level, BlockPos controllerPos) {
        if (level == null || controllerPos == null) return false;
        return BY_CONTROLLER.containsKey(controllerKey(CannonScopeAttachments.dimKey(level), controllerPos));
    }

    @Nullable
    public static Claim claimForPlayer(UUID player) {
        return player == null ? null : BY_PLAYER.get(player);
    }

    @Nullable
    public static Claim claimForController(Level level, BlockPos controllerPos) {
        if (level == null || controllerPos == null) return null;
        return BY_CONTROLLER.get(controllerKey(CannonScopeAttachments.dimKey(level), controllerPos));
    }

    public static void updateAim(ServerPlayer player, double lookX, double lookY, double lookZ,
                                 double milElevDeg, int rangeZero) {
        Claim c = BY_PLAYER.get(player.getUUID());
        if (c == null) return;
        Claim next = c.withLook(lookX, lookY, lookZ, milElevDeg, rangeZero);
        BY_PLAYER.put(player.getUUID(), next);
        BY_CONTROLLER.put(controllerKey(c.dimKey(), c.controller()), next);
    }

    public static boolean tryApplyScheduleAim(Object ctrlBe, Object tickCallback) {
        if (!isPresent()) return false;
        return BatteryTelescopeBridgeInner.tryApplyScheduleAim(ctrlBe, tickCallback);
    }

    public static LoadoutVote majorityLoadout(ServerLevel level, BlockPos controllerPos) {
        if (!isPresent() || level == null || controllerPos == null) return LoadoutVote.empty();
        return BatteryTelescopeBridgeInner.majorityLoadout(level, controllerPos);
    }

    public static boolean tryFireAll(ServerPlayer player, ServerLevel level) {
        if (!isPresent()) return false;
        return BatteryTelescopeBridgeInner.tryFireAll(player, level);
    }
}
