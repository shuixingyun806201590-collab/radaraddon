package com.yourname.radaraddon.client;

import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;

import javax.annotation.Nullable;
import java.util.List;

/** WCAM-1：本机见过的一枚可跟飞弹药的外观记忆（类型、同步数据、朝向约定）。顶层类，仅客户端。 */
public final class WeaponCamProxyMemory {
    public final EntityType<?> type;
    /** 最近一次看到的非默认同步数据（OrdinanceMissile 的分段布局、发动机等都在这里）；null = 还没有。 */
    @Nullable public List<SynchedEntityData.DataValue<?>> data;
    /** data 每换一次 +1，替身据此决定要不要重新 assignValues。 */
    public int dataVersion;
    public WeaponCamProxyRotation rotation;

    public WeaponCamProxyMemory(EntityType<?> type, WeaponCamProxyRotation rotation) {
        this.type = type;
        this.rotation = rotation;
    }
}
