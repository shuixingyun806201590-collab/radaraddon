package com.yourname.radaraddon.console;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

/**
 * 火控席核心自带的跟踪雷达（PL-008 FC-5，TK-007 §25）：火控台 + 天线就能锁定 / 跟踪 / 照射制导 / 联动发射架，
 * 不用另放跟踪雷达方块。整套沿用 {@link TrackingRadarBlockEntity}（干扰、诱饵脱锁、RWR、回波投影、半主动照射全照旧），
 * 坐标 = 核心坐标，天线 = 核心绑的天线（{@code AntennaIndex.findForConsole(核心)}）。
 * <ul>
 *   <li>不放进世界、不存档：由 {@link ConsoleFireControl} 建、每 tick 驱动、用完 {@link #dispose}；读档后锁定丢失（同 FC-1 绑定不存档）。</li>
 *   <li>按坐标找它的地方走 {@link TrackingRadarBlockEntity#of}（取到核心时返回 {@code fireControl().hosted()}）。</li>
 *   <li>{@link #setChanged} 不碰世界：它不是区块里的方块实体，不能每 tick 给核心周围发比较器更新。</li>
 * </ul>
 */
public final class ConsoleFcrRadar extends TrackingRadarBlockEntity {

    ConsoleFcrRadar(ServerLevel sl, BlockPos core) {
        super(core.immutable(), RadarAddonMod.TRACKING_RADAR_BLOCK.get().defaultBlockState());
        setLevel(sl);
    }

    /** 一拍：同跟踪雷达方块的服务端 tick（坐标 = 核心）。 */
    void tickOnce(ServerLevel sl) {
        TrackingRadarBlockEntity.tick(sl, getBlockPos(), getBlockState(), this);
    }

    /** 不用了（换绑外部火控 / 核心拆除或卸载）：脱锁、注销跟踪登记、退出活动表。 */
    void dispose() {
        if (isRemoved()) return;
        if (isLocked()) unlock();
        setRemoved();
    }

    /** ANT CTL（PL-008 FC-6）：true = 锁定时把核心的碟拧向目标（原跟踪雷达行为）；false = 不碰碟，碟留给搜索 */
    private boolean dishControl = true;
    private boolean staring;

    void setDishControl(boolean on) {
        dishControl = on;
    }

    @Override
    public boolean controlsDish() {
        return dishControl;
    }

    /** 放开时不发盯视；刚放开那一拍把自己发过的盯视收回（搜索关着也不会一直钉在目标上）。 */
    @Override
    public void driveAntenna(net.minecraft.world.level.Level sl) {
        if (!dishControl) {
            if (staring) {
                com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity ant =
                        com.yourname.radaraddon.radar.AntennaIndex.findForConsole(sl, getBlockPos());
                if (ant != null) ant.endStare();
                staring = false;
            }
            return;
        }
        super.driveAntenna(sl);
        staring = isLocked() && isPowered();
    }

    @Override
    public void setChanged() {
        // 不在区块里：没有要存的、也没有要通知的邻居
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("console.fc.own_fcr");
    }
}
