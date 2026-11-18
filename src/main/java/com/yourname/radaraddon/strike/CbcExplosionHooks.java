package com.yourname.radaraddon.strike;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.magazine.MagazineDamageHandler;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** CBC mixin 的反射落点，避免织入外部模组的类硬引用 radaraddon。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CbcExplosionHooks {
    private static final Object LOCK = new Object();
    private static final Set<Explosion> FORGE_DETONATED =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<Explosion> CALCULATED =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<Explosion> NEEDS_FALLBACK =
            Collections.newSetFromMap(new WeakHashMap<>());

    private CbcExplosionHooks() {}

    /** CBC 5.8.3 会正常发 Detonate；记录后让 mixin 只充当旧版兼容兜底，避免重复伤害。 */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onForgeDetonate(ExplosionEvent.Detonate event) {
        Explosion explosion = event.getExplosion();
        if (explosion == null) return;
        synchronized (LOCK) {
            FORGE_DETONATED.add(explosion);
        }
    }

    /** {@code Explosion#explode()} 后、finalize 前：此时 toBlow 已生成，仍来得及保护方块。 */
    public static void afterExplodeCalculated(Level level, Explosion explosion) {
        if (explosion == null) return;
        boolean fallback;
        synchronized (LOCK) {
            CALCULATED.add(explosion);
            fallback = !FORGE_DETONATED.remove(explosion);
            if (fallback) NEEDS_FALLBACK.add(explosion);
        }
        if (!fallback) return;
        StrikeZoneOps.suppressExplosionBlocks(level, explosion);
        com.yourname.radaraddon.vehicle.wheel.TrackExplosionGuard.filter(level, explosion.getToBlow());
        MagazineDamageHandler.onCbcExplosionCalculated(level, explosion);
        try {
            com.yourname.radaraddon.campaign.soldier.SoldierThreatEvents.blast(level, explosion);   // SOLDIER-4A: soldiers duck (no Detonate here)
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[radaraddon] soldier CBC explosion fallback failed", t);
        }
        // 战役部件：Forge 路径由 CampaignProtection.explode 处理，这里只补没发 Detonate 的 CBC。
        if (level instanceof net.minecraft.server.level.ServerLevel sl) {
            try {
                com.yourname.radaraddon.campaign.CampaignProtection.explosion(sl, explosion, explosion.getToBlow());
            } catch (Throwable t) {
                RadarAddonMod.LOGGER.warn("[radaraddon] campaign CBC explosion fallback failed", t);
            }
        }
    }

    /** 仅旧 CBC 未发 Detonate 时补结算；Start 取消或正常 Forge 路径都不会重复执行。 */
    public static void afterHandled(Level level, Explosion explosion) {
        if (explosion == null) return;
        boolean fallback;
        synchronized (LOCK) {
            if (!CALCULATED.remove(explosion)) {
                FORGE_DETONATED.remove(explosion);
                NEEDS_FALLBACK.remove(explosion);
                return;
            }
            fallback = NEEDS_FALLBACK.remove(explosion);
            FORGE_DETONATED.remove(explosion);
        }
        if (!fallback) return;
        MagazineDamageHandler.onCbcCustomExplosion(level, explosion);
    }
}
