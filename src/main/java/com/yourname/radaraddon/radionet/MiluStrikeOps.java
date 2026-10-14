package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.WeaponFlightChunkSupport;
import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import com.yourname.radaraddon.item.LaserPointerOps;
import com.yourname.radaraddon.network.MiluHoldSnapPacket;
import com.yourname.radaraddon.network.MiluStrikePacket;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.shipyard.ChequeCurrency;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 场外支援打击：订任务挂起、GPS/激光开火、无破坏窗口、激光 IFF。禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MiluStrikeOps {

    public static final String NBT_NOGRIEF = "radaraddon_milu_nogrief";
    public static final double MIN_RANGE = 80.0;
    public static final int INBOUND_SECONDS = 30;
    private static final double MAX_RANGE = 2500.0;
    private static final int FIRST_DELAY = 20 * INBOUND_SECONDS;
    /** 轮与轮间隔约 2.8 秒；轮内迫击炮/火箭仍 8 tick。 */
    private static final int VOLLEY_GAP = 56;
    private static final Map<UUID, MiluStrikeJob> JOBS = new ConcurrentHashMap<>();
    private static final List<MiluStrikeZone> ZONES = new ArrayList<>();

    private MiluStrikeOps() {}

    @Nullable
    public static String call(ServerPlayer player, MiluStrikePacket p) {
        if (player == null || p == null) return "§c呼叫失败";
        if (!(player.level() instanceof ServerLevel sl)) return "§c呼叫失败";
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return "§c呼叫失败";
        BlockPos radio = p.radio;
        if (radio == null || radio.equals(BlockPos.ZERO)) {
            RadioStationSnap near = RadioNetOps.findNear(player);
            radio = near == null ? BlockPos.ZERO : near.pos;
        }
        if (!RadioNetOps.nearRadio(player, radio)) return "§c附近 10 格需要电台或机载火控";
        RadioStationSnap st = RadioNetIndex.get(sl, radio);
        int iff = st == null ? 0 : st.iff;
        if (iff <= 0) return "§c先打开电台/火控设置 IFF";
        MiluStrikeAmmo ammo = MiluStrikeCatalog.byId(p.ammo);
        if (ammo == null || ammo.kind != p.kind) return "§c弹种不对";
        int volleys = Mth.clamp(p.volleys, 1, MiluStrikeCatalog.MAX_VOLLEYS);
        MiluStrikeJob live = JOBS.get(player.getUUID());
        if (live != null && (live.holding || live.volleysLeft > 0 || live.roundsLeft > 0)) {
            return live.holding ? "§e已有场外支援任务，地图右键「开始打击」或激光左键开火，或先取消"
                    : "§e场外支援还在执行你上一轮呼叫";
        }
        if (!ChequeCurrency.itemsPresent()) return "§c未安装绿宝石券（taov_core:emerald_cheque）";
        int cost = MiluStrikeCatalog.costPerVolley(ammo);
        if (ChequeCurrency.balanceInInventory(player.getInventory()) < cost) {
            return "§c券不够（本轮 " + cost + "，现有 "
                    + ChequeCurrency.balanceInInventory(player.getInventory()) + "）";
        }
        if (!ChequeCurrency.tryTake(player, cost)) return "§c扣券失败";
        int rounds = MiluStrikeCatalog.roundsPerVolley(ammo.kind);
        byte scatterId = MiluStrikeCatalog.clampScatter(p.scatter);
        double scatterM = MiluStrikeCatalog.scatterMeters(scatterId);
        MiluStrikeJob job = new MiluStrikeJob(
                player.getUUID(), sl.dimension(), radio, ammo.kind, ammo.id,
                volleys, p.grief, player.position(), Vec3.ZERO, iff, scatterM, 0.0,
                sl.getGameTime() + 5L, rounds, true, cost);
        JOBS.put(player.getUUID(), job);
        pushHold(player, MiluHoldSnapPacket.HOLD);
        String laser = ammo.laser ? " · 激光弹开火后跟同 IFF 照射收束" : "";
        return "§a场外支援已挂起：" + MiluStrikeCatalog.kindZh(ammo.kind) + "·" + ammo.zh
                + " ×" + volleys + "轮 · " + MiluStrikeCatalog.scatterZh(scatterId)
                + "，已扣" + cost + "券。地图右键「开始打击」或激光指示器左键开火" + laser;
    }

    @Nullable
    public static String fireAt(ServerPlayer player, double x, double y, double z) {
        if (player == null) return "§c开火失败";
        if (!(player.level() instanceof ServerLevel sl)) return "§c开火失败";
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return "§c开火失败";
        if (!NetworkGuards.isFiniteVec(x, y, z)) return "§c落点无效";
        MiluStrikeJob job = JOBS.get(player.getUUID());
        if (job == null || !job.holding) return "§e没有挂起的场外支援";
        if (!job.dim.equals(sl.dimension())) return "§c不在任务维度";
        return beginFire(player, job, new Vec3(x, y, z));
    }

    @Nullable
    public static String cancel(ServerPlayer player) {
        if (player == null) return "§c取消失败";
        MiluStrikeJob job = JOBS.remove(player.getUUID());
        if (job == null) {
            pushHold(player, MiluHoldSnapPacket.IDLE);
            return "§e没有场外支援任务";
        }
        if (job.firstCost > 0 && (job.holding || job.waitingInbound)) {
            ChequeCurrency.giveChequePoints(player, job.firstCost);
            pushHold(player, MiluHoldSnapPacket.IDLE);
            return "§a已取消场外支援，退回" + job.firstCost + "券";
        }
        pushHold(player, MiluHoldSnapPacket.IDLE);
        return "§a已取消剩余场外支援轮次";
    }

    public static boolean mayBreak(@Nullable Entity e) {
        if (e == null) return true;
        if (e.getPersistentData().getBoolean(NBT_NOGRIEF)) return false;
        return mayBreakAt(e.level(), e.position());
    }

    public static boolean mayBreakAt(@Nullable LevelAccessor world, double x, double y, double z) {
        return mayBreakAt(world, new Vec3(x, y, z));
    }

    public static boolean mayBreakAt(@Nullable LevelAccessor world, @Nullable Vec3 pos) {
        if (!(world instanceof Level level) || pos == null) return true;
        if (level.isClientSide()) return true;
        long now = level.getGameTime();
        ResourceKey<Level> dim = level.dimension();
        synchronized (ZONES) {
            for (MiluStrikeZone z : ZONES) {
                if (z.untilTick < now) continue;
                if (z.covers(dim, pos)) return false;
            }
        }
        return true;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (event.getServer() == null) return;
        for (ServerLevel sl : event.getServer().getAllLevels()) {
            if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) continue;
            long now = sl.getGameTime();
            synchronized (ZONES) {
                Iterator<MiluStrikeZone> it = ZONES.iterator();
                while (it.hasNext()) {
                    MiluStrikeZone z = it.next();
                    if (z.dim.equals(sl.dimension()) && z.untilTick < now) it.remove();
                }
            }
        }
        if (JOBS.isEmpty()) return;
        for (MiluStrikeJob job : new ArrayList<>(JOBS.values())) {
            ServerLevel sl = event.getServer().getLevel(job.dim);
            if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
                JOBS.remove(job.player);
                continue;
            }
            if (job.holding) continue;
            tickAudio(sl, job);
            if (sl.getGameTime() < job.nextTick) continue;
            tickJob(sl, job);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        MiluStrikeJob job = JOBS.remove(sp.getUUID());
        if (job != null && job.firstCost > 0 && (job.holding || job.waitingInbound)) {
            ChequeCurrency.giveChequePoints(sp, job.firstCost);
        }
        pushHold(sp, MiluHoldSnapPacket.IDLE);
    }

    @SubscribeEvent
    public static void onDetonate(ExplosionEvent.Detonate event) {
        if (event.getLevel() == null || event.getLevel().isClientSide()) return;
        Entity src = event.getExplosion().getExploder();
        if (!mayBreak(src)) {
            event.getAffectedBlocks().clear();
            return;
        }
        Vec3 at = event.getExplosion().getPosition();
        if (at != null && !mayBreakAt(event.getLevel(), at)) {
            event.getAffectedBlocks().clear();
            return;
        }
        if (src == null && at != null && event.getLevel() instanceof ServerLevel sl
                && VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
            AABB box = new AABB(at, at).inflate(8.0);
            for (Entity e : sl.getEntitiesOfClass(Entity.class, box, ent -> ent != null && ent.isAlive())) {
                if (e.getPersistentData().getBoolean(NBT_NOGRIEF)) {
                    event.getAffectedBlocks().clear();
                    return;
                }
            }
        }
    }

    private static String beginFire(ServerPlayer player, MiluStrikeJob job, Vec3 aim) {
        if (player == null || job == null || aim == null) return "§c开火失败";
        if (!(player.level() instanceof ServerLevel sl)) return "§c开火失败";
        if (!job.holding) return "§e没有挂起的场外支援";
        if (!NetworkGuards.isFiniteVec(aim)) return "§c落点无效";
        double dist = player.position().distanceTo(aim);
        boolean laser = LaserPointerOps.isOn(LaserPointerOps.held(player));
        double min = laser ? 12.0 : MIN_RANGE;
        if (dist < min) return laser ? "§c激光落点太近" : "§c落点太近（至少 80 格）";
        if (dist > MAX_RANGE) return "§c落点太远（2500 格内）";
        job.aim = aim;
        job.origin = player.position();
        job.holding = false;
        job.sheafYaw = sl.getRandom().nextDouble() * Math.PI * 2.0;
        job.waitingInbound = true;
        job.nextTick = sl.getGameTime() + FIRST_DELAY;
        job.audioVolleysLeft = Math.max(1, job.volleysLeft);
        job.nextAudioTick = sl.getGameTime() + VOLLEY_GAP;
        playVolleyAudio(sl, job);
        if (!job.grief) {
            long until = sl.getGameTime() + FIRST_DELAY + 200L
                    + (long) Math.max(1, job.volleysLeft) * 120L;
            synchronized (ZONES) {
                ZONES.add(new MiluStrikeZone(sl.dimension(), aim, 64.0 + job.scatterM, until));
            }
        }
        pushHold(player, MiluHoldSnapPacket.HOT);
        MiluStrikeAmmo ammo = MiluStrikeCatalog.byId(job.ammo);
        String zh = ammo == null ? "支援" : ammo.zh;
        return "§a场外支援已确认：" + MiluStrikeCatalog.kindZh(job.kind) + "·" + zh
                + " · 约" + INBOUND_SECONDS + "秒后来袭";
    }

    private static void tickAudio(ServerLevel sl, MiluStrikeJob job) {
        if (job == null || job.audioVolleysLeft <= 0) return;
        if (sl.getGameTime() < job.nextAudioTick) return;
        playVolleyAudio(sl, job);
        job.nextAudioTick = sl.getGameTime() + VOLLEY_GAP;
    }

    private static void playVolleyAudio(ServerLevel sl, MiluStrikeJob job) {
        if (job.audioVolleysLeft <= 0) return;
        if (MiluStrikeVolleyAudio.soundFor(job.kind, job.ammo) == null) {
            job.audioVolleysLeft = 0;
            return;
        }
        Vec3 from = spawnPos(sl, job, job.aim == null ? job.origin : job.aim, sl.getRandom());
        MiluStrikeVolleyAudio.playFar(sl, job, from);
        job.audioVolleysLeft--;
    }

    private static void tickJob(ServerLevel sl, MiluStrikeJob job) {
        if (job.holding) return;
        if (job.volleysLeft <= 0 && job.roundsLeft <= 0) {
            finish(sl, job, "§a场外支援结束");
            return;
        }
        if (job.roundsLeft <= 0) {
            job.volleysLeft--;
            if (job.volleysLeft <= 0) {
                finish(sl, job, "§a场外支援结束");
                return;
            }
            MiluStrikeAmmo ammo = MiluStrikeCatalog.byId(job.ammo);
            int cost = MiluStrikeCatalog.costPerVolley(ammo);
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(job.player);
            if (p == null || p.level() != sl) {
                JOBS.remove(job.player);
                return;
            }
            if (!ChequeCurrency.tryTake(p, cost)) {
                JOBS.remove(job.player);
                pushHold(p, MiluHoldSnapPacket.IDLE);
                tell(sl, job, "§e券不够，后续轮次取消（本轮 " + cost + "）");
                return;
            }
            job.roundsLeft = MiluStrikeCatalog.roundsPerVolley(job.kind);
            job.sheafYaw = sl.getRandom().nextDouble() * Math.PI * 2.0;
            tell(sl, job, "§a场外支援后续一轮已扣" + cost + "券");
        }
        if (!fireOne(sl, job)) {
            job.nextTick = sl.getGameTime() + 8L;
            return;
        }
        if (job.waitingInbound) {
            job.waitingInbound = false;
            tell(sl, job, "§c场外来袭");
        }
        job.roundsLeft--;
        int gap = (job.kind == MiluStrikeCatalog.KIND_MORTAR
                || job.kind == MiluStrikeCatalog.KIND_ROCKET
                || job.kind == MiluStrikeCatalog.KIND_CANNON) ? 8 : 4;
        if (job.roundsLeft <= 0) {
            if (job.volleysLeft <= 1) {
                finish(sl, job, "§a场外支援结束");
                return;
            }
            job.nextTick = sl.getGameTime() + VOLLEY_GAP;
        } else {
            job.nextTick = sl.getGameTime() + gap;
        }
    }

    private static void finish(ServerLevel sl, MiluStrikeJob job, String msg) {
        JOBS.remove(job.player);
        ServerPlayer p = sl.getServer().getPlayerList().getPlayer(job.player);
        if (p != null) pushHold(p, MiluHoldSnapPacket.IDLE);
        tell(sl, job, msg);
    }

    private static boolean fireOne(ServerLevel sl, MiluStrikeJob job) {
        MiluStrikeAmmo ammo = MiluStrikeCatalog.byId(job.ammo);
        if (ammo == null || ammo.type == null) return false;
        EntityType<?> type = ammo.type.get();
        if (type == null) return false;
        Entity spawned = type.create(sl);
        if (spawned == null) return false;
        ServerPlayer owner = sl.getServer().getPlayerList().getPlayer(job.player);
        RandomSource rng = sl.getRandom();
        Vec3 hit = sheafHit(job, rng);
        Vec3 from = spawnPos(sl, job, hit, rng);
        if (job.kind == MiluStrikeCatalog.KIND_CANNON) {
            Vec3 vel = mortarBallistic(from, hit.add(0.0, 0.4, 0.0)).scale(1.35);
            return MiluStrikeCannon.launch(sl, job, ammo, spawned, from, hit, owner, vel);
        }
        spawned.setPos(from.x, from.y, from.z);
        spawned.setNoGravity(true);
        Vec3 vel;
        if (job.kind == MiluStrikeCatalog.KIND_MORTAR) {
            vel = mortarBallistic(from, hit.add(0.0, 0.4, 0.0));
            spawned.setDeltaMovement(vel);
            CompoundTag pd = spawned.getPersistentData();
            pd.putDouble("Vx", vel.x);
            pd.putDouble("Vy", vel.y);
            pd.putDouble("Vz", vel.z);
            pd.putDouble("shijian", 1);
        } else {
            Vec3 dir = hit.add(0.0, 2.0, 0.0).subtract(from);
            if (dir.lengthSqr() < 1.0e-6) dir = new Vec3(0.0, -1.0, 0.0);
            dir = dir.normalize();
            float speed = switch (job.kind) {
                case MiluStrikeCatalog.KIND_BOMB -> 3.6F;
                case MiluStrikeCatalog.KIND_MISSILE -> 2.7F;
                case MiluStrikeCatalog.KIND_ROCKET -> 2.35F;
                default -> 1.55F;
            };
            vel = dir.scale(speed);
            if (spawned instanceof AbstractArrow arrow) {
                arrow.shoot(dir.x, dir.y, dir.z, speed, 0.0F);
                vel = arrow.getDeltaMovement();
            } else {
                spawned.setDeltaMovement(vel);
            }
        }
        if (spawned instanceof AbstractArrow arrow) {
            if (owner != null) arrow.setOwner(owner);
            arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
            arrow.setSilent(true);
            arrow.setBaseDamage(18.0);
        }
        BreadMissileVsSafety.alignLookToDir(spawned, vel, true);
        stamp(spawned, job, ammo, hit);
        if (job.kind == MiluStrikeCatalog.KIND_ROCKET) {
            FarRocketOps.lockBallistic(spawned);
        }
        BreadMissileVsSafety.rememberLaunchContext(spawned);
        if (!com.yourname.radaraddon.eo.OpticalWeaponService.defaultAgmBeforeSpawn(spawned, null)) return false;
        if (!sl.addFreshEntity(spawned)) return false;
        WeaponFlightChunkSupport.pulse(sl, spawned);
        return true;
    }

    private static Vec3 sheafHit(MiluStrikeJob job, RandomSource rng) {
        double r = job.scatterM;
        if (r <= 0.5) return job.aim;
        double ang = rng.nextDouble() * Math.PI * 2.0;
        double rad = r * Math.sqrt(rng.nextDouble());
        return job.aim.add(Math.cos(ang) * rad, 0.0, Math.sin(ang) * rad);
    }

    /** 相对目标斜上方约 400m。不要按方块高度上限钳死（实体可以高于 320）。 */
    private static Vec3 spawnPos(ServerLevel sl, MiluStrikeJob job, Vec3 hit, RandomSource rng) {
        Vec3 origin = job.origin == null ? hit : job.origin;
        Vec3 horiz = new Vec3(hit.x - origin.x, 0.0, hit.z - origin.z);
        double dist = Math.sqrt(horiz.lengthSqr());
        if (horiz.lengthSqr() < 1.0) horiz = new Vec3(1.0, 0.0, 0.0);
        else horiz = horiz.normalize();
        double y = hit.y + 400.0 + rng.nextDouble() * 24.0;
        return switch (job.kind) {
            case MiluStrikeCatalog.KIND_BOMB -> new Vec3(hit.x, y, hit.z);
            case MiluStrikeCatalog.KIND_MISSILE -> {
                double back = slantBack(dist, 80.0 + rng.nextDouble() * 28.0, 0.35);
                Vec3 xz = hit.subtract(horiz.scale(back));
                yield new Vec3(xz.x, y, xz.z);
            }
            case MiluStrikeCatalog.KIND_ROCKET -> {
                double back = slantBack(dist, 44.0 + rng.nextDouble() * 16.0, 0.30);
                Vec3 xz = hit.subtract(horiz.scale(back));
                yield new Vec3(xz.x, y, xz.z);
            }
            case MiluStrikeCatalog.KIND_CANNON -> {
                double back = slantBack(dist, 36.0 + rng.nextDouble() * 18.0, 0.28);
                Vec3 xz = hit.subtract(horiz.scale(back));
                yield new Vec3(xz.x, y, xz.z);
            }
            default -> {
                double back = slantBack(dist, 16.0 + rng.nextDouble() * 12.0, 0.22);
                Vec3 xz = hit.subtract(horiz.scale(back));
                yield new Vec3(xz.x, y, xz.z);
            }
        };
    }

    private static double slantBack(double dist, double want, double frac) {
        double cap = Math.max(4.0, dist * frac);
        return Mth.clamp(want, 4.0, cap);
    }

    /** 对齐迫击炮 trail 的自定义重力：每 tick Vy -= 0.05，水平速度不变。 */
    private static Vec3 mortarBallistic(Vec3 from, Vec3 hit) {
        double dx = hit.x - from.x;
        double dy = hit.y - from.y;
        double dz = hit.z - from.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        double t = Mth.clamp(Math.max(40.0, horiz * 0.45 + Math.abs(dy) * 0.32), 40.0, 140.0);
        double vx = dx / t;
        double vz = dz / t;
        double vy = (dy + 0.05 * t * (t - 1.0) / 2.0) / t;
        return new Vec3(vx, vy, vz);
    }

    static void stamp(Entity spawned, MiluStrikeJob job, MiluStrikeAmmo ammo, Vec3 hit) {
        CompoundTag t = spawned.getPersistentData();
        if (job.iff > 0) t.putInt(LaserPointerOps.NBT_LAUNCH_IFF, job.iff);
        if (!job.grief) t.putBoolean(NBT_NOGRIEF, true);
        t.putBoolean("坐标模式", true);
        t.putBoolean("radaraddon_gps_only", !ammo.laser);
        t.putDouble("target_x", hit.x);
        t.putDouble("target_y", hit.y);
        t.putDouble("target_z", hit.z);
        t.putDouble("x_target", hit.x);
        t.putDouble("y_target", hit.y);
        t.putDouble("z_target", hit.z);
    }

    private static void pushHold(ServerPlayer player, byte state) {
        if (player == null) return;
        RadarAddonNetwork.sendToClient(player, new MiluHoldSnapPacket(state));
    }

    private static void tell(ServerLevel sl, MiluStrikeJob job, String msg) {
        ServerPlayer p = sl.getServer().getPlayerList().getPlayer(job.player);
        if (p != null && msg != null) {
            p.displayClientMessage(net.minecraft.network.chat.Component.literal(msg), true);
        }
    }
}
