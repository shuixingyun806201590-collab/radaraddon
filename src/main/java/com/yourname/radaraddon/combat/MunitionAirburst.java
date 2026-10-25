package com.yourname.radaraddon.combat;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.MissileChaseChunkSupport;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.CiwsBlockEntity;
import com.yourname.radaraddon.bread.BombFallAudio;
import com.yourname.radaraddon.bread.procedures.PortableantimissilemissiletansheexplodeProcedure;
import com.yourname.radaraddon.magazine.MagazineCbcProjectileHits;
import com.yourname.radaraddon.munitions.NukeDetonationGuard;
import com.yourname.radaraddon.munitions.TaovNukeStrike;
import com.yourname.radaraddon.munitions.big_cannon.ClusterSubProjectile;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 飞行导弹/航弹吃爆炸伤、被 CBC 炮弹/机炮打中后空中引爆。
 * 他模弹药只静默丢弃，不走它们的 onHitBlock / 不叠我们的空炸音效。
 * <p>
 * 核战斗部被拦截只拆弹，不走满当量。近防炮仍用 hitscan 静默击毁（贴船不宜殉爆）。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MunitionAirburst {

    public static final String NBT_HP = "radaraddon_airburst_hp";
    public static final String NBT_DETONATING = "radaraddon_airburst_go";
    private static final String NBT_SWEEP_TICK = "radaraddon_airburst_sweep";
    private static final String NBT_HIT_TICK = "radaraddon_airburst_hit_t";

    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);
    private static final ThreadLocal<Set<UUID>> BLAST_SEEN = ThreadLocal.withInitial(HashSet::new);

    private static Method ON_HIT_BLOCK;
    private static boolean ON_HIT_RESOLVED;

    private MunitionAirburst() {}

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if(event.getExplosion() instanceof com.yourname.radaraddon.destruction.DestructionExplosion)return;
        Level level = event.getLevel();
        if (level == null || level.isClientSide || !(level instanceof ServerLevel sl)) return;
        Explosion explosion = event.getExplosion();
        if (explosion == null) return;
        onBlast(sl, explosion.getPosition(), estimateRadius(explosion, event), explosion.getExploder());
    }

    /** CBC {@code handleCustomExplosion} 不走 Forge Detonate，由弹药库钩子转调。 */
    public static void onCbcExplosion(ServerLevel sl, Explosion explosion, float radius) {
        if (sl == null || explosion == null) return;
        onBlast(sl, explosion.getPosition(), Math.max(radius, 3f), explosion.getExploder());
    }

    /** Blast whose launcher is read off the exploder (its launch ship, else its owner / itself); see {@link #sameLauncher}. */
    public static void onBlast(ServerLevel sl, Vec3 epicenter, float radius, @Nullable Entity exploder) {
        onBlast(sl, epicenter, radius, exploder, ShipDamageEvents.launchShipOf(exploder), shooterOf(exploder));
    }

    /**
     * A blast never sets off munitions from its own launcher (launchShip, else owner): one round's impact set off the next in the same
     * salvo 2 m behind it, and so on back up the stream (user 10-25: pod rockets "总是会被其他火箭弹近炸打爆", "几乎所有的弹都这样").
     * launchShip / owner = the blast round's (WeaponDestructionService.LAUNCH and the request owner when the round is already gone).
     * Munitions from any other launcher are struck as before.
     */
    public static void onBlast(ServerLevel sl, Vec3 epicenter, float radius, @Nullable Entity exploder, long launchShip, @Nullable UUID owner) {
        if (sl == null || epicenter == null || radius < 0.4f) return;
        int depth = DEPTH.get();
        if (depth >= 6) return;
        DEPTH.set(depth + 1);
        Set<UUID> seen = BLAST_SEEN.get();
        boolean root = depth == 0;
        if (root) seen.clear();
        try {
            double reach = radius * 1.6;
            AABB box = AABB.ofSize(epicenter, reach * 2.0, reach * 2.0, reach * 2.0);
            // 禁止 getEntities(exploder)：飞弹当查询实体会被 VS 拖进船坞。
            for (Entity e : sl.getEntities((Entity) null, box, MunitionAirburst::canBeStruck)) {
                applyBlast(e, epicenter, radius, reach, exploder, launchShip, owner, seen);
            }
            for (var entry : ActiveMissileIndex.query(sl, epicenter, reach + 4.0)) {
                Entity e = com.yourname.radaraddon.ActiveMissileIndex.resolve(sl, entry.id());
                if (e != null) applyBlast(e, epicenter, radius, reach, exploder, launchShip, owner, seen);
            }
        } finally {
            DEPTH.set(depth);
            if (root) seen.clear();
        }
    }

    /**
     * Munition e came from this launcher: the same launch ship (ShipDamageEvents.launchShipOf: host ship / launch_ship), or, for rounds
     * fired by hand, the same owner. A launcher's rounds never set each other off (blasts, sweeps, collisions); 0 / null = unknown.
     */
    public static boolean sameLauncher(@Nullable Entity e, long launchShip, @Nullable UUID owner) {
        if (e == null || launchShip <= 0 && owner == null) return false;
        if (launchShip > 0 && ShipDamageEvents.launchShipOf(e) == launchShip) return true;
        return owner != null && owner.equals(ownerOf(e));
    }

    /** Both munitions from one launcher (see {@link #sameLauncher(Entity, long, UUID)}). */
    public static boolean sameLauncher(@Nullable Entity a, @Nullable Entity b) {
        return a != null && b != null && a != b && sameLauncher(b, ShipDamageEvents.launchShipOf(a), ownerOf(a));
    }

    @Nullable
    private static UUID ownerOf(@Nullable Entity e) {
        Entity o = e instanceof Projectile p ? p.getOwner() : null;
        return o == null ? null : o.getUUID();
    }

    /** Who fired the blast: a round's owner, else the exploding entity itself (a weapon whose explosion names the shooter). */
    @Nullable
    private static UUID shooterOf(@Nullable Entity exploder) {
        if (exploder == null) return null;
        return exploder instanceof Projectile ? ownerOf(exploder) : exploder.getUUID();
    }

    private static void applyBlast(Entity e, Vec3 epicenter, float radius, double reach,
                                   @Nullable Entity exploder, long launchShip, @Nullable UUID owner, Set<UUID> seen) {
        if (!canBeStruck(e)) return;
        if (sameLauncher(e, launchShip, owner)) return;
        if (exploder != null && (exploder == e || exploder.getUUID().equals(e.getUUID()))) return;
        // A campaign round's burst never sets off the campaign's own rounds nearby (a PAC salvo converging on one target chain-exploded).
        if (exploder != null && exploder.getPersistentData().getLong("CampaignSource") != 0 && e.getPersistentData().getLong("CampaignSource") != 0) return;
        if (!seen.add(e.getUUID())) return;
        double dist = e.position().distanceTo(epicenter);
        if (dist > reach) return;
        float need = hitsNeeded(e);
        float frac = (float) Math.max(0.0, 1.0 - dist / reach);
        float hits = need * (0.40f + 0.80f * frac);
        if (dist <= Math.max(2.2, radius * 0.55)) hits = Math.max(hits, need);
        applyHits(e, hits, true);
    }

    /**
     * CBC / 机炮弹道段 × 已索引弹药包围盒。同一炮弹每 tick 只扫一次。
     * <p>
     * 禁止 {@code Level.getEntities} / {@code clip}：CBC tick 里扫实体会被 VS
     * 拖进船坞坐标，炮弹和鱼雷走三步退两步。只查 {@link ActiveMissileIndex}。
     * 不改炮弹坐标/速度。鱼雷不当高炮源。
     *
     * @return 是否命中并消耗了这发炮弹
     */
    public static boolean tryCbcSweep(Entity shell) {
        if (shell == null || shell.isRemoved() || shell.level().isClientSide()) return false;
        if (!(shell.level() instanceof ServerLevel sl)) return false;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return false;
        if (!MagazineCbcProjectileHits.isCbcKineticProjectile(shell) && !isCannonProjectile(shell)) return false;
        if (canBeStruck(shell)) return false;
        if (TorpedoNetOps.isCbcmsTorpedo(shell)) return false;

        Vec3 from = new Vec3(shell.xo, shell.yo, shell.zo);
        Vec3 to = shell.position();
        if (from.distanceToSqr(to) < 1.0e-8) return false;

        double pad = CombatRangeConfig.AIRBURST_HIT_PAD;
        double reach = from.distanceTo(to) + pad + 4.0;
        Vec3 mid = from.add(to).scale(0.5);
        if (!ActiveMissileIndex.anyWithin(sl, mid, reach + 8.0)) return false;

        CompoundTag tag = shell.getPersistentData();
        long now = sl.getGameTime();
        if (tag.getLong(NBT_SWEEP_TICK) == now) return false;
        tag.putLong(NBT_SWEEP_TICK, now);

        for (var entry : ActiveMissileIndex.query(sl, mid, reach + 8.0)) {
            Entity m = com.yourname.radaraddon.ActiveMissileIndex.resolve(sl, entry.id());
            if (trySegmentHit(shell, m, from, to, pad)) {
                consumeShell(shell);
                return true;
            }
        }
        return false;
    }

    private static boolean trySegmentHit(Entity shell, @Nullable Entity m, Vec3 from, Vec3 to, double pad) {
        if (!canBeStruck(m) || m == shell || sameLauncher(shell, m)) return false;
        AABB box = m.getBoundingBox().inflate(pad);
        if (box.clip(from, to).isEmpty() && !box.intersects(shell.getBoundingBox().inflate(pad * 0.35))) {
            return false;
        }
        float dmg = MagazineCbcProjectileHits.isBigCannonProjectile(shell)
                ? CombatRangeConfig.AIRBURST_BIG_HITS
                : CombatRangeConfig.AIRBURST_AUTO_HITS;
        applyHits(m, dmg, true, shell);
        return true;
    }

    public static boolean applyHits(Entity munition, float hits, boolean detonateWarhead) {
        return applyHits(munition, hits, detonateWarhead, null);
    }

    public static boolean applyHits(Entity munition, float hits, boolean detonateWarhead, @Nullable Entity source) {
        if (!canBeStruck(munition) || hits <= 0f) return false;
        if (!(munition.level() instanceof ServerLevel sl)) return false;
        CompoundTag tag = munition.getPersistentData();
        if (tag.getBoolean(NBT_DETONATING)) return false;
        long now = sl.getGameTime();
        if (source != null && tag.getInt("radaraddon_airburst_src") == source.getId()
                && tag.getLong(NBT_HIT_TICK) == now) {
            return false;
        }
        tag.putLong(NBT_HIT_TICK, now);
        if (source != null) tag.putInt("radaraddon_airburst_src", source.getId());
        float acc = tag.getFloat(NBT_HP);
        if (acc <= 0f && tag.contains(CiwsBlockEntity.NBT_HITS)) {
            acc = tag.getInt(CiwsBlockEntity.NBT_HITS);
        }
        acc += hits;
        tag.putFloat(NBT_HP, acc);
        tag.putInt(CiwsBlockEntity.NBT_HITS, (int) Math.ceil(acc));
        if (acc + 1.0e-3f < hitsNeeded(munition)) return false;
        if (detonateWarhead) {
            detonate(munition);
        }
        return true;
    }

    public static boolean canBeStruck(Entity e) {
        if (!isVulnerableMunition(e)) return false;
        if (e.level() == null || e.level().isClientSide()) return false;
        if (e instanceof AbstractArrow arrow && BreadMissileVsSafety.isInGround(arrow)) return false;
        if (AamDropSafe.isDud(e)) return false;
        BreadMissileVsSafety.rememberLaunchContext(e);
        if (BreadMissileVsSafety.occupyingLaunchShip(e)) return false;
        if (e.tickCount < BreadMissileVsSafety.armingTicks(e) && !BombFallAudio.isBombClass(e)) {
            return false;
        }
        return true;
    }

    public static boolean isVulnerableMunition(Entity e) {
        if (e == null || !e.isAlive() || e.isRemoved()) return false;
        if (BreadMissileVsSafety.isFlameProjectile(e) || BreadMissileVsSafety.isDecoyProjectile(e)) return false;
        if (e instanceof com.yourname.radaraddon.munitions.WariumFragEntity) return false;
        if (e.getPersistentData().getBoolean(NBT_DETONATING)) return false;
        if (IncomingMunitionFilter.isInterceptor(e)) return false;
        if (RwrScan.isClutter(e)) return false;
        if (e instanceof ClusterSubProjectile) return true;
        if (isCbcShellNotWarhead(e)) return false;
        if (BombFallAudio.isBombClass(e)) return true;
        String n = e.getClass().getName().toLowerCase();
        if (n.contains("guidedshell")) return false;
        return RwrScan.isMunition(e) || n.contains("tanshe")
                || n.contains("missile") || n.contains("bomb")
                || n.contains("jdam") || n.contains("rocket")
                || n.contains("agm") || n.contains("cruise")
                || n.contains("torpedo") || n.contains("cluster");
    }

    private static boolean isCbcShellNotWarhead(Entity e) {
        if (!MagazineCbcProjectileHits.isCbcKineticProjectile(e) && !isCannonProjectile(e)) return false;
        String n = e.getClass().getName().toLowerCase();
        return !(n.contains("missile") || n.contains("rocket") || n.contains("bomb")
                || n.contains("cannonmissile"));
    }

    private static boolean isCannonProjectile(Entity e) {
        if (e == null) return false;
        String n = e.getClass().getName();
        return n.contains("createbigcannons.munitions") || n.contains("AbstractCannonProjectile")
                || n.contains("cbcat") || n.contains("cbcmoreshells");
    }

    public static float hitsNeeded(Entity e) {
        if (TaovNukeStrike.isNuclearWarhead(e)) return CombatRangeConfig.CIWS_HITS_MISSILE + 4;
        if (BombFallAudio.isBombClass(e)) return CombatRangeConfig.CIWS_HITS_BOMB;
        return CombatRangeConfig.CIWS_HITS_MISSILE;
    }

    public static void detonate(Entity munition) {
        if (munition == null || munition.isRemoved()) return;
        if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(munition, munition.position())) return;
        if (!(munition.level() instanceof ServerLevel sl)) return;
        CompoundTag tag = munition.getPersistentData();
        if (tag.getBoolean(NBT_DETONATING)) return;
        tag.putBoolean(NBT_DETONATING, true);
        com.yourname.radaraddon.fleet.FleetBurstDiag.gate(munition, munition.position(), "shot_down_airburst");

        ActiveMissileIndex.remove(sl, munition.getUUID());
        MissileChaseChunkSupport.notifyDestroyed(sl, munition.getId());

        if (TaovNukeStrike.isNuclearWarhead(munition)) {
            scrapNuke(sl, munition);
            return;
        }
        if (munition instanceof ClusterSubProjectile sub) {
            sub.interceptExplode();
            return;
        }
        if (munition instanceof Projectile projectile && BreadMissileVsSafety.isRadaraddonEntity(munition)) {
            invokeImpactExplode(projectile);
        }
        if (!munition.isRemoved() && munition.isAlive()) {
            scrap(sl, munition);
        }
    }

    private static void scrapNuke(ServerLevel sl, Entity munition) {
        Vec3 p = munition.position();
        NukeDetonationGuard.release(munition.getUUID());
        if (BreadMissileVsSafety.isRadaraddonEntity(munition)) {
            PortableantimissilemissiletansheexplodeProcedure.airburst(sl, p.x, p.y, p.z);
        }
        if (!munition.isRemoved()) munition.discard();
    }

    private static void scrap(ServerLevel sl, Entity munition) {
        Vec3 p = munition.position();
        if (BreadMissileVsSafety.isRadaraddonEntity(munition)) {
            PortableantimissilemissiletansheexplodeProcedure.airburst(sl, p.x, p.y, p.z);
        }
        if (!munition.isRemoved()) munition.discard();
    }

    private static void consumeShell(Entity shell) {
        if (shell == null || shell.isRemoved()) return;
        shell.discard();
    }

    private static void invokeImpactExplode(Projectile projectile) {
        resolveOnHitBlock();
        if (ON_HIT_BLOCK == null) return;
        Vec3 p = projectile.position();
        BlockHitResult hit = new BlockHitResult(p, Direction.DOWN, BlockPos.containing(p), false);
        try {
            ON_HIT_BLOCK.invoke(projectile, hit);
        } catch (Throwable ignored) {
        }
    }

    private static void resolveOnHitBlock() {
        if (ON_HIT_RESOLVED) return;
        ON_HIT_RESOLVED = true;
        for (String name : new String[]{"onHitBlock", "m_8060_"}) {
            try {
                Method m = Projectile.class.getDeclaredMethod(name, BlockHitResult.class);
                m.setAccessible(true);
                ON_HIT_BLOCK = m;
                return;
            } catch (NoSuchMethodException ignored) {
            }
        }
    }

    private static float estimateRadius(Explosion explosion, ExplosionEvent.Detonate event) {
        float radius = 4f;
        if (event != null) {
            BlockPos epi = BlockPos.containing(explosion.getPosition());
            double maxSane = 48.0 * 48.0;
            for (BlockPos p : event.getAffectedBlocks()) {
                double d2 = p.distSqr(epi);
                if (d2 > maxSane) continue;
                radius = Math.max(radius, (float) Math.sqrt(d2));
            }
        }
        Class<?> c = explosion.getClass();
        while (c != null && c != Object.class) {
            for (String name : new String[]{"radius", "size", "f_46017_"}) {
                try {
                    var f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    float er = f.getFloat(explosion);
                    if (er > 0.5f && er < 64f) radius = Math.max(radius, er);
                } catch (Throwable ignored) {
                }
            }
            c = c.getSuperclass();
        }
        return Math.max(1.5f, Math.min(radius, 48f));
    }
}
