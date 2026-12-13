package com.yourname.radaraddon.rcws;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 打开遥控界面。独立顶层类，避免写在事件类里。 */
public final class RcwsStationOpener implements MenuProvider {

    private static final Logger LOG = LogUtils.getLogger();

    private final BlockPos station;
    private final BlockPos scope;
    private final Component title;
    private final com.yourname.radaraddon.contraption.weapon.WeaponAddress mounted;

    public RcwsStationOpener(BlockPos station, BlockPos scope) {
        this(station, scope, null);
    }

    public RcwsStationOpener(BlockPos station, BlockPos scope, Component title) { this(station,scope,title,null); }

    public RcwsStationOpener(BlockPos station, BlockPos scope, Component title, com.yourname.radaraddon.contraption.weapon.WeaponAddress mounted) {
        this.mounted=mounted;
        this.station = station == null ? BlockPos.ZERO : station.immutable();
        this.scope = scope == null ? BlockPos.ZERO : scope.immutable();
        this.title = title;
    }

    public static BlockPos findNear(Level level, BlockPos pos) {
        if (level == null || pos == null) return null;
        if (ExistingBlockEntities.sensorAt(level, pos) instanceof RcwsStationBlockEntity) return pos.immutable();
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        BlockPos min = pos.offset(-1, -1, -1);
        BlockPos max = pos.offset(1, 1, 1);
        for (BlockPos cursor : BlockPos.betweenClosed(min, max)) {
            if (!(ExistingBlockEntities.sensorAt(level, cursor) instanceof RcwsStationBlockEntity)) continue;
            double d = cursor.distSqr(pos);
            if (d < bestD) {
                bestD = d;
                best = cursor.immutable();
            }
        }
        return best;
    }

    private static final ConcurrentHashMap<UUID, Long> JUST_BOUND = new ConcurrentHashMap<>();

    /** 这一下右键只算绑定。松手进镜要等下一拍，避免同一次点击把界面打开。 */
    public static void markBound(ServerPlayer player) {
        if (player == null || player.level() == null) return;
        JUST_BOUND.put(player.getUUID(), player.level().getGameTime());
    }

    public static boolean justBound(ServerPlayer player) {
        if (player == null || player.level() == null) return false;
        Long at = JUST_BOUND.get(player.getUUID());
        return at != null && player.level().getGameTime() - at < 12L;
    }

    public static void openFromBlock(ServerPlayer player, ServerLevel level, BlockPos scopePos, BlockPos stationPos) {
        if (player == null || level == null) return;
        if (stationPos == null || !(ExistingBlockEntities.sensorAt(level, stationPos) instanceof RcwsStationBlockEntity)) {
            player.displayClientMessage(Component.literal("武器站不在了"), true);
            return;
        }
        BlockPos scope = scopePos == null ? player.blockPosition() : scopePos.immutable();
        BlockPos station = stationPos.immutable();
        Component title = level.getBlockState(station).getBlock().getName();
        LOG.info("[R6] rcws container title={}", title.getString());
        NetworkHooks.openScreen(player, new RcwsStationOpener(station, scope, title), buf -> {
            buf.writeBlockPos(station);
            buf.writeBlockPos(scope);
        });
    }

    @Override
    public @NotNull Component getDisplayName() {
        if (title != null) {
            return title;
        }
        return Component.translatable("container.radaraddon.rcws");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int id, @NotNull Inventory inventory, @NotNull Player player) {
        return new RcwsStationMenu(id, inventory, station, scope, mounted);
    }
}
