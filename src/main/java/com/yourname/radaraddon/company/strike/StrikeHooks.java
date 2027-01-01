package com.yourname.radaraddon.company.strike;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.BombFallAudio;
import com.yourname.radaraddon.campaign.CampaignStrikeDensity;
import com.yourname.radaraddon.combat.ShipDamageEvents;
import com.yourname.radaraddon.destruction.DestructionExplosion;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.testflight.craft.CraftSessions;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.weaponecho.WeaponEchoTags;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 记录发射时的驾驶员，防止换座后误归属。弹体自身保存去重标志，无全局弹丸表。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class StrikeHooks {
    private static final String PILOT = "radaraddon_strike_pilot";
    private static final String COUNTED = "radaraddon_strike_counted";
    static volatile int active;

    private StrikeHooks() {}

    private static boolean bomb(Entity source) {
        return source != null && (source.getType().is(WeaponEchoTags.FALL_WHISTLE)
                || BombFallAudio.isBombClass(source));
    }

    private static UUID owner(ServerLevel level, Entity source) {
        if (source instanceof Projectile shot && shot.getOwner() instanceof Player p) return p.getUUID();
        var tag = source.getPersistentData();
        if (tag.hasUUID(PILOT)) return tag.getUUID(PILOT);
        long ship = ShipDamageEvents.launchShipOf(source);
        if (ship > 0) {
            var hull = VsPhysics.loadedShipById(level, ship);
            if (hull != null) for (var player : level.players()) {
                if (CraftSessions.activeFlightSeat(player, ship, hull)) return player.getUUID();
            }
        }
        // 明确由其他类型的实体投放时，不把它分配给附近玩家。
        if (source instanceof Projectile shot && shot.getOwner() != null) return shot.getOwner().getUUID();
        return null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void released(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD
                || !(event.getEntity() instanceof Projectile shot) || !bomb(shot)) return;
        UUID id = owner(level, shot);
        if (id != null) shot.getPersistentData().putUUID(PILOT, id);
    }

    @SubscribeEvent
    public static void detonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getExplosion() instanceof DestructionExplosion) return;
        var explosion = event.getExplosion();
        Entity source = explosion.getExploder();
        if (!bomb(source)) return;
        blast(level, explosion.getPosition(), TaovHeBlast.bombHe(source), source);
    }

    /** 仅由通过保护检查的主爆点或原生引爆事件调用。无源的二次爆炸与破片不重复计分。 */
    public static void blast(ServerLevel level, Vec3 center, double power, Entity source) {
        if (level == null || level.dimension() != Level.OVERWORLD || center == null || !bomb(source)
                || !Double.isFinite(power) || power <= 0) return;
        if (!firstBlast(source.getPersistentData())) return;
        UUID player = owner(level, source);
        DailyStrike.blast(level, center, power, player);
        blast(level, center, power, player, true);
    }

    static boolean firstBlast(net.minecraft.nbt.CompoundTag tag) {
        if (tag.getBoolean(COUNTED)) return false;
        tag.putBoolean(COUNTED, true);
        return true;
    }

    public static void blast(ServerLevel level, Vec3 center, double power, UUID owner, boolean bomb) {
        if (active <= 0 || level == null || center == null) return;
        if (!StrikeRules.admit(level.dimension() == Level.OVERWORLD, bomb)) return;
        StrikeOps.onBlast(level, center.x, center.z, power, owner);
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        CampaignStrikeDensity.clear();
    }

    public static void setActive(int n) {
        active = Math.max(0, n);
    }

    public static int active() {
        return active;
    }
}
