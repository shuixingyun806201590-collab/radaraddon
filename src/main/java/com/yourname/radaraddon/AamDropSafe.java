package com.yourname.radaraddon;

import com.yourname.radaraddon.aam.AamRackSettings;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.entity.Agm1tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm2tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm3tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm4tansheEntity;
import com.yourname.radaraddon.bread.entity.AntiairmissiletansheEntity;
import com.yourname.radaraddon.bread.entity.ArmmissiletansheEntity;
import com.yourname.radaraddon.bread.entity.Closemissile1tansheEntity;
import com.yourname.radaraddon.bread.entity.Closemissile2tansheEntity;
import com.yourname.radaraddon.bread.entity.Farmissile1tansheEntity;
import com.yourname.radaraddon.bread.entity.Farmissile2tansheEntity;
import com.yourname.radaraddon.bread.entity.Missile2tansheEntity;
import com.yourname.radaraddon.bread.entity.MissiletansheEntity;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 挂架空空弹（近/中/远）发射安全：
 * <ul>
 *   <li>冷发射：发动机未工作；姿态锁挂架轴（勿跟总速度——高速舰上速度≈舰速，会与挂架轴互撕）</li>
 *   <li>2 秒内近炸不工作</li>
 *   <li>发动机启动前落地 → 哑弹，可右键捡起；地上超过 45 秒消失</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AamDropSafe {

    public static final String NBT_AAM = "radaraddon_aam_drop";
    public static final String NBT_DUD = "radaraddon_aam_dud";
    public static final String NBT_GROUND_TICK = "radaraddon_aam_ground_t";
    public static final String NBT_LAUNCH_DX = "radaraddon_aam_ldx";
    public static final String NBT_LAUNCH_DY = "radaraddon_aam_ldy";
    public static final String NBT_LAUNCH_DZ = "radaraddon_aam_ldz";
    public static final String NBT_IGNITE_TICKS = "radaraddon_aam_ignite";
    public static final String NBT_PENDING_DIR = "radaraddon_aam_pending_dir";

    public static final int FREEFALL_TICKS = 10;
    public static final int PROX_SAFE_TICKS = 40;
    public static final int GROUND_DESPAWN_TICKS = 45 * 20;
    private static final double FREEFALL_MIN_FORWARD = 0.35;

    /** 冷发射中：tick END 再盖挂架姿，盖掉 AbstractArrow 按舰速改朝向 */
    private static final Map<Integer, ResourceKey<Level>> FREEFALL_ACTIVE = new ConcurrentHashMap<>();

    public static final String NBT_COMBINED_RELEASE="radaraddon_combined_release";
    private AamDropSafe() {}

    public static boolean isAamMissile(Entity e) {
        if (e == null) return false;
        return e instanceof Closemissile1tansheEntity
                || e instanceof Closemissile2tansheEntity
                || e instanceof Missile2tansheEntity
                || e instanceof Farmissile1tansheEntity
                || e instanceof Farmissile2tansheEntity;
    }

    public static boolean isColdLaunchMissile(Entity e) {
        if (e == null) return false;
        return e.getPersistentData().getBoolean(NBT_COMBINED_RELEASE) || isAamMissile(e)
                || e instanceof Agm1tansheEntity
                || e instanceof Agm2tansheEntity
                || e instanceof Agm3tansheEntity
                || e instanceof Agm4tansheEntity
                || e instanceof ArmmissiletansheEntity
                || e instanceof MissiletansheEntity
                || e instanceof AntiairmissiletansheEntity;
    }

    public static boolean isDropTagged(Entity e) {
        if (e == null) return false;
        if (e.getPersistentData().getBoolean("ai_controlled")) {
            return e.getPersistentData().getBoolean(NBT_AAM);
        }
        return e.getPersistentData().getBoolean(NBT_AAM) || isAamMissile(e);
    }

    public static boolean isDud(Entity e) {
        return e != null && e.getPersistentData().getBoolean(NBT_DUD);
    }

    public static int freefallTicks(Entity e) {
        if (e == null) return FREEFALL_TICKS;
        CompoundTag nbt = e.getPersistentData();
        if (nbt.contains(NBT_IGNITE_TICKS)) {
            return Math.max(0, nbt.getInt(NBT_IGNITE_TICKS));
        }
        return FREEFALL_TICKS;
    }

    public static void setIgniteTicks(Entity missile, int ticks) {
        if (missile == null) return;
        missile.getPersistentData().putInt(NBT_IGNITE_TICKS,
                Math.max(0, Math.min(AamRackSettings.IGNITE_MAX, ticks)));
    }

    public static boolean inFreefall(Entity e) {
        if (!isDropTagged(e) || isDud(e)) return false;
        if (e.level() != null && e.level().isClientSide()) return !clientLit(e);
        return e.tickCount <= freefallTicks(e);
    }

    /** RLV-4: client-only latch (client PersistentData), tick the motor was seen lit. */
    private static final String NBT_CLIENT_LIT = "radaraddon_c_lit";

    /**
     * RLV-4: the client does not get the rack's ignite delay (NBT is not synced) and used a fixed 10 ticks, so with
     * any other GUI setting the client lit early or late (attitude unlock, exhaust and render snap out of step with the
     * server). The server sets no-gravity once the motor lights (synced entity flag): latch on it. From tick 3 only (a
     * spawn flag set by other code is cleared by the server's first freefall tick); capped at the GUI maximum.
     */
    public static boolean clientLit(Entity e) {
        if (e == null) return true;
        CompoundTag nbt = e.getPersistentData();
        if (nbt.contains(NBT_CLIENT_LIT)) return true;
        if ((e.tickCount >= 3 && e.isNoGravity()) || e.tickCount > AamRackSettings.IGNITE_MAX + 1) {
            nbt.putInt(NBT_CLIENT_LIT, e.tickCount);
            return true;
        }
        return false;
    }

    /** RLV-4: client tick the motor was seen lit, or -1. */
    public static int clientLitTick(Entity e) {
        if (e == null || !clientLit(e)) return -1;
        return e.getPersistentData().getInt(NBT_CLIENT_LIT);
    }

    public static boolean suppressProximity(Entity e) {
        // TC-2 G2 (user 11-03): the rack AAM proximity safety is the round's arming time, not a separate 40 ticks; own-ship
        // safety comes from OwnShipGuard (own hits ignored, fuze target never own, 2-block / 60-tick blast backstop).
        return isAamMissile(e) && isDropTagged(e) && (isDud(e) || e.tickCount < BreadMissileVsSafety.armingTicks(e));
    }

    public static void markFromRack(Entity missile, Level level, BlockPos rackPos) {
        markFromRack(missile, level, rackPos, null);
    }

    public static void markFromRack(Entity missile, Level level, BlockPos rackPos, @Nullable Vec3 worldShootDir) {
        markFromRack(missile, level, rackPos, worldShootDir, false, false);
    }

    /**
     * RLV-4: the three AAM rack procedures (round spawned at the rack seat). Only these may cold-eject: the ship's SAM
     * mount ({@code AntiairLauncherMountFire}) and contraption racks ({@code RackMunitionLaunch}) also come through
     * markFromRack and were ejected into their own deck / from the old 2.6-ahead point.
     */
    public static void markFromRackSeat(Entity missile, Level level, BlockPos rackPos, @Nullable Vec3 worldShootDir) {
        markFromRack(missile, level, rackPos, worldShootDir, true, false);
    }

    /** Combined racks supply the selected model rail's transformed center before the normal eject. */
    public static void markFromCombinedRail(Entity missile, Level level, BlockPos rackPos, Vec3 worldShootDir) {
        markFromRack(missile, level, rackPos, worldShootDir, true, true);
    }

    private static void markFromRack(Entity missile, Level level, BlockPos rackPos, @Nullable Vec3 worldShootDir,
            boolean seatEject, boolean combinedRail) {
        if (missile == null) return;
        if (com.yourname.radaraddon.diag.RadarDiagGate.on()) {
            com.yourname.radaraddon.diag.RadarDiagWeapons.launch(missile);
        }
        if (!isColdLaunchMissile(missile)) return;
        CompoundTag nbt = missile.getPersistentData();
        nbt.putBoolean(NBT_AAM, true);
        AamRackSettings.Data cfg = com.yourname.radaraddon.aam.RackTune.read(level, rackPos);
        if (seatEject) nbt.putBoolean(NBT_SEAT_ORIGIN, true);
        setIgniteTicks(missile, cfg.igniteTicks());
        com.yourname.radaraddon.guidance.aam.IrUncage.stamp(missile, cfg);
        if (worldShootDir != null && worldShootDir.lengthSqr() > 1.0e-8) {
            setLaunchDir(missile, worldShootDir.normalize());
        } else {
            setLaunchDir(missile, dirFromLook(missile));
        }
        BreadMissileVsSafety.rememberLaunchContextAt(missile, rackPos);
        // RLV-3: from a flying platform the round is ejected (platform velocity + 4 m/s away from the hull) instead of
        // being shot out along the rack at +40 m/s; slow / ground platforms keep the rail launch inside this call.
        boolean ejected = false;
        if (seatEject && (isAamMissile(missile) || missile.getPersistentData().getBoolean(NBT_COMBINED_RELEASE))) {
            Vec3 down = RackVsLaunch.shipDownWorld(level, rackPos);
            boolean blocked = RackVsLaunch.ejectPathBlocked(level, rackPos, missile.position(), down, launchDir(missile));
            if (BreadMissileVsSafety.applyColdEjectNow(missile, launchDir(missile), down, blocked)) {
                ejected = stampReleaseVisual(missile, level, rackPos, cfg, combinedRail);
            }
        } else {
            BreadMissileVsSafety.applyLaunchInertiaNow(missile);
        }
        BreadMissileVsSafety.markLaunchNoclip(missile);
        com.yourname.radaraddon.combat.MunitionFlightBudget.resetLaunch(missile);
        reassertLaunchLook(missile, true);
        BreadMissileVsSafety.snapOldTransform(missile);
        trackFreefall(missile);
        // RLV-5: an ejected round's puff is drawn by the client at the DRAWN pylon (RackReleaseVisualClient); a
        // server world-space puff lands ahead of the drawn aircraft by its speed x the draw lag.
        if (!ejected) com.yourname.radaraddon.bread.procedures.RackLaunchFx.coldEject(missile);
        RackVsLaunch.logEntityOrient("markFromRack", missile, rackPos, worldShootDir);
        if (!level.isClientSide()) {
            if (missile.isAddedToWorld()) {
                flushLaunchDirSync(missile);
            } else {
                missile.getPersistentData().putBoolean(NBT_PENDING_DIR, true);
            }
        }
    }

    /** RLV-5: what the client needs to draw the round in its aircraft's frame (see RackReleaseVisual). */
    public static final String NBT_SEAT_ORIGIN = "radaraddon_release_at_rack_seat";
    private static final String NBT_RV_SHIP = "radaraddon_rv_ship";
    private static final String NBT_RV = "radaraddon_rv";

    /** @return true when the client will draw this round (and its eject puff) in the aircraft's frame. */
    private static boolean stampReleaseVisual(Entity missile, Level level, BlockPos rackPos, AamRackSettings.Data cfg, boolean combinedRail) {
        Object ship = RackVsLaunch.shipAt(level, rackPos);
        long id = ship != null ? com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipId(ship) : 0L;
        if (id == 0L) return false; // ground rack: the round and the ground are drawn on the same clock
        net.minecraft.core.Direction face = RackVsLaunch.facing(level.getBlockState(rackPos));
        double ax = face.getStepX(), ay = face.getStepY() + AamRackSettings.pitchBiasFromDeg(cfg.pitchDeg()), az = face.getStepZ();
        double al = Math.sqrt(ax * ax + ay * ay + az * az);
        if (al < 1.0e-6) return false;
        CompoundTag v = new CompoundTag();
        v.putDouble("sx", rackPos.getX() + 0.5);
        v.putDouble("sy", rackPos.getY() + com.yourname.radaraddon.bread.procedures.RackSeat.DROP_Y);
        v.putDouble("sz", rackPos.getZ() + 0.5);
        v.putFloat("ax", (float) (ax / al));
        v.putFloat("ay", (float) (ay / al));
        v.putFloat("az", (float) (az / al));
        if (combinedRail) {
            var seat = com.yourname.radaraddon.vs2.VsPhysics.pointToLocal(ship, missile.position(), false);
            var axis = com.yourname.radaraddon.vs2.VsPhysics.directionToLocal(ship, launchDir(missile), false);
            if (seat == null || axis == null || axis.lengthSqr() < 1.0e-8) return false;
            v.putDouble("sx", seat.x);
            v.putDouble("sy", seat.y);
            v.putDouble("sz", seat.z);
            axis = axis.normalize();
            v.putFloat("ax", (float) axis.x);
            v.putFloat("ay", (float) axis.y);
            v.putFloat("az", (float) axis.z);
        }
        missile.getPersistentData().putLong(NBT_RV_SHIP, id);
        missile.getPersistentData().put(NBT_RV, v);
        return true;
    }

    /** RLV-5: sent with the launch-dir sync, i.e. once the round is tracked. */
    private static void sendReleaseVisual(Entity missile) {
        CompoundTag nbt = missile.getPersistentData();
        if (!nbt.contains(NBT_RV) || missile.tickCount > 2) return;
        CompoundTag v = nbt.getCompound(NBT_RV);
        com.yourname.radaraddon.network.ExtNetwork.CHANNEL.send(
                PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> missile),
                new com.yourname.radaraddon.network.RackReleasePacket(missile.getId(), nbt.getLong(NBT_RV_SHIP),
                        v.getDouble("sx"), v.getDouble("sy"), v.getDouble("sz"),
                        v.getFloat("ax"), v.getFloat("ay"), v.getFloat("az"),
                        Math.min(AamRackSettings.IGNITE_MAX, freefallTicks(missile)),
                        (float) nbt.getDouble(BreadMissileVsSafety.NBT_COLD_SLIDE)));
    }

    /** Forge pairs the entity before this event, including when it was born outside ticking chunks. */
    @SubscribeEvent
    public static void onStartTracking(net.minecraftforge.event.entity.player.PlayerEvent.StartTracking event) {
        Entity missile = event.getTarget();
        if (!(event.getEntity() instanceof ServerPlayer player) || !(missile instanceof net.minecraft.world.entity.projectile.Projectile)) return;
        var tag = missile.getPersistentData();
        long shipId = tag.getLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP);
        if (!tag.contains(BreadMissileVsSafety.NBT_RACK_BLOCK) || shipId == 0) return;
        Vec3 dir = launchDir(missile);
        if (dir == null) dir = Vec3.ZERO;
        var packet = new com.yourname.radaraddon.network.AamLaunchDirPacket(missile.getId(), dir.x, dir.y, dir.z);
        packet.position = missile.position();
        packet.velocity = missile.getDeltaMovement();
        if (missile.tickCount <= 2) {
            Object ship = VS2ReflectionHelper.getShipById(missile.level(), shipId);
            Vec3 p = packet.position;
            packet.shipLocal = VS2ReflectionHelper.worldPosToShipyard(ship, p.x, p.y, p.z);
            // The ship can advance between launch and pairing. These procedures explicitly spawn at RackSeat.
            if (missile.tickCount == 0 && tag.contains(BreadMissileVsSafety.NBT_RELEASE_LOCAL)) {
                CompoundTag point = tag.getCompound(BreadMissileVsSafety.NBT_RELEASE_LOCAL);
                packet.shipLocal = new Vec3(point.getDouble("x"), point.getDouble("y"), point.getDouble("z"));
            } else if (tag.getBoolean(NBT_SEAT_ORIGIN)) {
                BlockPos rack = BlockPos.of(tag.getLong(BreadMissileVsSafety.NBT_RACK_BLOCK));
                packet.shipLocal = new Vec3(rack.getX() + 0.5, rack.getY() + com.yourname.radaraddon.bread.procedures.RackSeat.DROP_Y, rack.getZ() + 0.5);
            }
            if (packet.shipLocal != null) {
                packet.shipId = shipId;
                packet.relativeVelocity = packet.velocity.subtract(VS2ReflectionHelper.getPointWorldVelocity(ship, p).scale(0.05));
            }
        }
        RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    /** 实体已进世界后发送挂架朝向（PersistentData 不同步） */
    public static void flushLaunchDirSync(Entity missile) {
        if (missile == null || missile.level() == null || missile.level().isClientSide()) return;
        sendReleaseVisual(missile);
        CompoundTag nbt = missile.getPersistentData();
        Vec3 d = launchDir(missile);
        if (d == null) {
            nbt.remove(NBT_PENDING_DIR);
            return;
        }
        nbt.remove(NBT_PENDING_DIR);
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> missile),
                new com.yourname.radaraddon.network.AamLaunchDirPacket(
                        missile.getId(), d.x, d.y, d.z));
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity e = event.getEntity();
        if (!isDropTagged(e)) return;
        BreadMissileVsSafety.snapOldTransform(e);
        if (e.getPersistentData().getBoolean(NBT_PENDING_DIR)) {
            flushLaunchDirSync(e);
        }
        trackFreefall(e);
    }

    public static void setLaunchDir(Entity missile, Vec3 dir) {
        if (missile == null || dir == null || dir.lengthSqr() < 1.0e-8) return;
        Vec3 n = dir.normalize();
        CompoundTag nbt = missile.getPersistentData();
        nbt.putDouble(NBT_LAUNCH_DX, n.x);
        nbt.putDouble(NBT_LAUNCH_DY, n.y);
        nbt.putDouble(NBT_LAUNCH_DZ, n.z);
        applyLook(missile, n, true);
        trackFreefall(missile);
    }

    public static void reassertLaunchLook(Entity missile) {
        reassertLaunchLook(missile, false);
    }

    public static void reassertLaunchLook(Entity missile, boolean snapOld) {
        if (missile == null) return;
        Vec3 d = launchDir(missile);
        if (inFreefall(missile) && d != null) {
            applyLook(missile, d, snapOld);
            return;
        }
        Vec3 vel = missile.getDeltaMovement();
        if (vel.lengthSqr() > 0.04 && !inFreefall(missile)) {
            BreadMissileVsSafety.alignLookToFlight(missile, snapOld);
            return;
        }
        if (d != null) applyLook(missile, d, snapOld);
    }

    public static void ensureLaunchAttitudeBeforePhysics(Entity missile) {
        if (missile == null || !isDropTagged(missile)) return;
        if(com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(missile))return;
        if (missile.tickCount > freefallTicks(missile)) return;
        if (launchDir(missile) == null) {
            setLaunchDir(missile, dirFromLook(missile));
        } else {
            reassertLaunchLook(missile, false);
        }
        trackFreefall(missile);
    }

    private static void trackFreefall(Entity missile) {
        if (missile == null || missile.level() == null || !inFreefall(missile)) return;
        FREEFALL_ACTIVE.put(missile.getId(), missile.level().dimension());
    }

    /** 与 {@link #applyLook} / AbstractArrow 同一套 */
    private static Vec3 dirFromLook(Entity missile) {
        double y = Math.toRadians(missile.getYRot());
        double x = Math.toRadians(missile.getXRot());
        double cosX = Math.cos(x);
        Vec3 dir = new Vec3(Math.sin(y) * cosX, Math.sin(x), Math.cos(y) * cosX);
        if (dir.lengthSqr() < 1.0e-6) return new Vec3(0, 0, 1);
        return dir.normalize();
    }

    /** @deprecated 易把舰速当成出膛轴；请用 setLaunchDir / dirFromLook */
    public static void captureLaunchDir(Entity missile) {
        if (missile == null) return;
        setLaunchDir(missile, dirFromLook(missile));
    }

    @Nullable
    public static Vec3 getLaunchDir(Entity missile) {
        return launchDir(missile);
    }

    @Nullable
    private static Vec3 launchDir(Entity missile) {
        CompoundTag nbt = missile.getPersistentData();
        if (!nbt.contains(NBT_LAUNCH_DX)) return null;
        Vec3 d = new Vec3(nbt.getDouble(NBT_LAUNCH_DX), nbt.getDouble(NBT_LAUNCH_DY), nbt.getDouble(NBT_LAUNCH_DZ));
        if (d.lengthSqr() < 1.0e-8) return null;
        return d.normalize();
    }

    private static void applyLook(Entity missile, Vec3 dir, boolean snapOld) {
        if (dir == null || dir.lengthSqr() < 1.0e-8) return;
        double horiz = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
        float yRot = (float) (Math.toDegrees(Math.atan2(dir.x, dir.z)));
        float xRot = (float) (Math.toDegrees(Math.atan2(dir.y, horiz)));
        missile.setYRot(yRot);
        missile.setXRot(xRot);
        if (snapOld) {
            missile.yRotO = yRot;
            missile.xRotO = xRot;
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (event.level.isClientSide()) return;
        tickFreefallLookEnd(event.level);
    }

    /**
     * 箭矢会按世界速度改朝向。高速时世界速度≈航迹，模型应对准航迹而不是再盖回挂架轴。
     */
    public static void tickFreefallLookEnd(Level level) {
        if (FREEFALL_ACTIVE.isEmpty()) return;
        Iterator<Map.Entry<Integer, ResourceKey<Level>>> it = FREEFALL_ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, ResourceKey<Level>> e = it.next();
            if (!e.getValue().equals(level.dimension())) continue;
            Entity ent = level.getEntity(e.getKey());
            if (ent == null || !ent.isAlive() || !inFreefall(ent)
                    || com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(ent)) {
                it.remove();
                continue;
            }
            reassertLaunchLook(ent, false);
        }
    }

    public static boolean tickSuppressFlight(Entity missile) {
        if (missile == null) return false;
        if(com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(missile))return true;
        if (!isDropTagged(missile)) return false;
        CompoundTag nbt = missile.getPersistentData();
        if (!nbt.getBoolean(NBT_AAM) && isAamMissile(missile)) {
            nbt.putBoolean(NBT_AAM, true);
            if (!missile.level().isClientSide()) {
                BreadMissileVsSafety.rememberLaunchContext(missile);
            }
        }
        if (isDud(missile)) {
            if (!missile.level().isClientSide()) tickDud(missile);
            return true;
        }
        boolean client = missile.level().isClientSide();
        int ff = freefallTicks(missile);
        if (client ? !clientLit(missile) : missile.tickCount <= ff) {
            if (launchDir(missile) == null) setLaunchDir(missile, dirFromLook(missile));
            stabilizeFreefall(missile);
            trackFreefall(missile);
            if (missile.tickCount == 1 && !missile.level().isClientSide()) {
                RackVsLaunch.logEntityOrient("freefall_t1", missile,
                        BlockPos.containing(missile.position()), launchDir(missile));
            }
            if (com.yourname.radaraddon.munition.MissileBurnout.overRange(missile, 0)) {
                com.yourname.radaraddon.munition.MissileBurnout.cutMotor(missile);
                return false;
            }
            return true;
        }
        FREEFALL_ACTIVE.remove(missile.getId());
        if (client ? missile.tickCount == clientLitTick(missile) : missile.tickCount == ff + 1) {
            igniteColdEject(missile);
            kickstartAfterFreefall(missile);
            com.yourname.radaraddon.bread.procedures.RackLaunchFx.ignite(missile, launchDir(missile));
        }
        if (!missile.level().isClientSide()) {
            missile.setNoGravity(true);
        }
        return false;
    }

    private static void stabilizeFreefall(Entity missile) {
        missile.setNoGravity(false);
        Vec3 launch = launchDir(missile);
        if (launch == null) return;

        if (!missile.level().isClientSide()
                && missile.getPersistentData().getBoolean(BreadMissileVsSafety.NBT_COLD_EJECT)) {
            // RLV-3: an unpowered missile is not an arrow: undo most of the x0.99 arrow drag, and no forward nudge
            // (the round keeps the platform's speed; a nudge along the rack would throw it ahead again).
            missile.setDeltaMovement(missile.getDeltaMovement().scale(com.yourname.radaraddon.ColdEject.freefallDragFix()));
        } else if (!missile.level().isClientSide()) {
            Vec3 vel = missile.getDeltaMovement();
            Vec3 axis = launch.lengthSqr() > 1.0e-8
                    ? com.yourname.radaraddon.flight.MunitionKinematics.toEntityDir(missile, launch).normalize()
                    : null;
            if (axis != null) {
                double along = vel.dot(axis);
                if (along < FREEFALL_MIN_FORWARD) {
                    missile.setDeltaMovement(vel.add(axis.scale(FREEFALL_MIN_FORWARD - along)));
                }
            }
        }
        reassertLaunchLook(missile, false);
    }

    /**
     * RLV-6: one motor-boost tick of the AAM trail procedures. Rail-launched rounds: exactly the old
     * {@code v * min(base, capMul)}. Cold-ejected rounds: the boost ramps up over the 10 ticks (same final speed) and
     * pushes along the rack axis, so the path curves out of the drop instead of shooting along it in a hard line.
     */
    public static Vec3 motorBoost(Entity missile, Vec3 v, double base, double capMul) {
        if (missile == null || v == null) return v;
        if (!missile.getPersistentData().getBoolean(BreadMissileVsSafety.NBT_COLD_EJECT)) {
            double f = Double.isFinite(capMul) ? Math.min(base, capMul) : base;
            return v.scale(f);
        }
        Vec3 ax = launchDir(missile);
        int k = (int) Math.round(missile.getPersistentData().getDouble("fadongji1"));
        if (ax == null) ax = v;
        double[] n = com.yourname.radaraddon.ColdEject.motorStep(v.x, v.y, v.z, ax.x, ax.y, ax.z, base, k, capMul);
        return new Vec3(n[0], n[1], n[2]);
    }

    /** RLV-3: motor lights: turn the falling path 20% back toward the rack axis (same speed); guidance takes over. */
    private static void igniteColdEject(Entity missile) {
        if (missile.level().isClientSide()
                || !missile.getPersistentData().getBoolean(BreadMissileVsSafety.NBT_COLD_EJECT)) {
            return;
        }
        Vec3 axis = launchDir(missile);
        if (axis == null) return;
        Vec3 v = missile.getDeltaMovement();
        double[] n = com.yourname.radaraddon.ColdEject.igniteVelocity(v.x, v.y, v.z, axis.x, axis.y, axis.z);
        missile.setDeltaMovement(n[0], n[1], n[2]);
        missile.hasImpulse = true;
    }

    private static void kickstartAfterFreefall(Entity missile) {
        reassertLaunchLook(missile, true);
    }

    public static boolean tryBecomeDudBeforeEngine(Entity missile) {
        if (missile == null || missile.level().isClientSide()) return false;
        if (!isAamMissile(missile) || isDud(missile)) return false;
        if (missile.tickCount > freefallTicks(missile)) return false;
        becomeDud(missile);
        return true;
    }

    public static void becomeDud(Entity missile) {
        if (missile == null) return;
        CompoundTag nbt = missile.getPersistentData();
        nbt.putBoolean(NBT_AAM, true);
        nbt.putBoolean(NBT_DUD, true);
        nbt.putInt(NBT_GROUND_TICK, 0);
        missile.setDeltaMovement(Vec3.ZERO);
        missile.setNoGravity(true);
        missile.clearFire();
        FREEFALL_ACTIVE.remove(missile.getId());
        if (missile instanceof AbstractArrow arrow) {
            arrow.setCritArrow(false);
            arrow.setBaseDamage(0);
            arrow.pickup = AbstractArrow.Pickup.ALLOWED;
        }
        nbt.remove("target_ship");
        nbt.remove("ai_target_ship");
        nbt.putBoolean("radaraddon_guided", false);
    }

    private static void tickDud(Entity missile) {
        CompoundTag nbt = missile.getPersistentData();
        int t = nbt.getInt(NBT_GROUND_TICK) + 1;
        nbt.putInt(NBT_GROUND_TICK, t);
        missile.setDeltaMovement(Vec3.ZERO);
        missile.setNoGravity(true);
        if (missile instanceof AbstractArrow arrow) {
            try {
                arrow.setDeltaMovement(Vec3.ZERO);
            } catch (Throwable ignored) {}
        }
        if (t >= GROUND_DESPAWN_TICKS) {
            missile.discard();
        }
    }

    public static boolean handleInGroundTick(Entity missile) {
        if (!isDropTagged(missile)) return false;
        if (isDud(missile)) {
            tickDud(missile);
            return true;
        }
        if (missile.tickCount <= freefallTicks(missile)) {
            becomeDud(missile);
            return true;
        }
        return false;
    }

    public static ItemStack pickupStackFor(Entity missile) {
        if (missile instanceof Closemissile2tansheEntity) {
            if(missile.getType()==com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities.LIGHT_IR_C.get())
                return new ItemStack(MianbaosModernwarfareModItems.LIGHT_IR_C.get());
            return new ItemStack(missile.getType() == com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities.LIGHT_IR_B.get()
                    ? MianbaosModernwarfareModItems.LIGHT_IR_B.get() : MianbaosModernwarfareModItems.CLOSEMISSILE_2.get());
        }
        if (missile instanceof Closemissile1tansheEntity) {
            return new ItemStack(missile.getType() == com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities.LIGHT_IR_A.get()
                    ? MianbaosModernwarfareModItems.LIGHT_IR_A.get() : MianbaosModernwarfareModItems.CLOSEMISSILE_1.get());
        }
        if (missile instanceof Farmissile2tansheEntity) {
            return new ItemStack(MianbaosModernwarfareModItems.FAR_MISSILE_2.get());
        }
        if (missile instanceof Farmissile1tansheEntity) {
            return new ItemStack(MianbaosModernwarfareModItems.FAR_MISSILE_1.get());
        }
        if (missile instanceof Missile2tansheEntity) {
            return new ItemStack(missile.getType() == com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities.MEDIUM_RADAR_A.get()
                    ? MianbaosModernwarfareModItems.MEDIUM_RADAR_A.get() : MianbaosModernwarfareModItems.MEDIUM_MISSILE.get());
        }
        return ItemStack.EMPTY;
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide()) return;
        Entity target = event.getTarget();
        if (!isDud(target) || !isDropTagged(target)) return;
        Player player = event.getEntity();
        if (player == null) return;
        ItemStack stack = pickupStackFor(target);
        if (stack.isEmpty()) return;
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
        event.getLevel().playSound(null, target.blockPosition(), SoundEvents.ITEM_PICKUP,
                SoundSource.PLAYERS, 0.6f, 1.0f);
        target.discard();
        event.setCanceled(true);
        if (player instanceof ServerPlayer) {
            player.swing(event.getHand() == null ? InteractionHand.MAIN_HAND : event.getHand(), true);
        }
    }
}
