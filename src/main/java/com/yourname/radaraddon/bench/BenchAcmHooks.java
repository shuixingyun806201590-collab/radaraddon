package com.yourname.radaraddon.bench;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.guidance.aam.AamKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.UUID;

/**
 * PL-008 A0：空空弹发射点（实体进世界）与在飞弹读取。只读，不改实体、不取消事件。
 * 放在实体生成路径上而不是 FighterAirPilot 里：直射、DsFireGate 挂架、以后新大脑的发射都经过这里。
 */
public final class BenchAcmHooks {
    /** BreadMissileVsSafety.NBT_LAUNCH_SHIP；只读。 */
    static final String NBT_LAUNCH_SHIP = "launch_ship";
    static final String NBT_TARGET_SHIP = "target_ship";

    private BenchAcmHooks() {}

    /** BenchEvents 的 EntityJoinLevelEvent 订阅转到这里。没 arm 时第一行就返回。 */
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!BenchAcmGate.armed()) return;
        if (event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel)) return;
        Entity e = event.getEntity();
        if (e == null || !AamKind.isAamClassName(e.getClass().getName())) return;
        CompoundTag nbt = e.getPersistentData();
        long launcher = nbt.getLong(NBT_LAUNCH_SHIP);
        if (launcher != 0L && !BenchAcmGate.watches(launcher)) return;
        BenchAcmGate.offer(new BenchAcmLaunch(e.getUUID().toString(), launcher, nbt.getLong(NBT_TARGET_SHIP),
                typeKey(e), e.getX(), e.getY(), e.getZ()));
    }

    /** 与 ShipDamageEvents.typeOf 同口径（注册名），好和损伤事件的 sourceEntityType 对上。 */
    static String typeKey(Entity e) {
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return key == null ? e.getClass().getSimpleName() : key.toString();
    }

    /** 按 id 取弹（含 MunitionRuntime 的逻辑弹）；已消失返回 null。 */
    static Entity resolve(ServerLevel level, String missileId) {
        UUID id;
        try {
            id = UUID.fromString(missileId);
        } catch (IllegalArgumentException bad) {
            return null;
        }
        Entity e = ActiveMissileIndex.resolve(level, id);
        if (e == null || !e.isAlive() || e.isRemoved()) return null;
        return e;
    }
}
