package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMobEffects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;

/**
 * 面包垂发地面导弹的频道锁定（用户 10-20：垂发锁不上、发出去不制导）。
 * 频道切换器给发射块写了 锁定模式+频道 并关掉坐标模式，但地面导弹的 trail 只有坐标分支，频道这条从没接上：弹一直无目标。
 * 这里把频道持有者的位置写成弹的坐标目标，交给原有的坐标制导分支（BreadPnSteer）；持有者丢失后沿最后位置飞（惯导）。
 * 真正的坐标射击（发射时就是坐标模式）不受影响。顶层类。
 */
public final class GroundChannelLock {
    private GroundChannelLock() {}
    public static final String FLAG = "radaraddon_channel_aim";
    private static final String LOCK = "锁定模式", COORD = "坐标模式", CHANNEL = "频道";

    /** 每 tick 在坐标分支之前调用。 */
    public static void refresh(LevelAccessor world, Entity missile) {
        if (missile == null || missile.level().isClientSide()) return;
        CompoundTag n = missile.getPersistentData();
        if (!n.getBoolean(LOCK) || n.getBoolean("jamed")) return;
        boolean ours = n.getBoolean(FLAG);
        if (n.getBoolean(COORD) && !ours) return;          // launched as a GPS shot
        if (ours && missile.tickCount % 5 != 0) return;     // re-read the holder 4x a second
        String channel = n.getString(CHANNEL);
        if (channel.isEmpty()) return;
        Entity holder = ChannelLivingLookup.nearest(world, missile.position(), missile, channel,
                e -> !(e instanceof LivingEntity l && l.hasEffect(MianbaosModernwarfareModMobEffects.JAMED.get())));
        if (holder == null) return;                          // lost: keep flying at the last position
        Vec3 p = holder.position().add(0, holder.getBbHeight() * 0.5, 0);
        n.putDouble("x_target", p.x);
        n.putDouble("y_target", p.y);
        n.putDouble("z_target", p.z);
        n.putBoolean(COORD, true);
        n.putBoolean(FLAG, true);
    }
}
