package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.aam.AamRackSettings;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 挂架发射：船坞 facing / 偏移 → 世界坐标与射向。
 * 地面无船时退回原版 step 轴；船上必须用 shipToWorld，否则弹体朝向与挂架模型错开。
 */
public final class RackVsLaunch {

    private RackVsLaunch() {}

    public static double pitchBiasAt(LevelAccessor world, double x, double y, double z) {
        return AamRackSettings.pitchBiasFromDeg(
                com.yourname.radaraddon.aam.RackTune.read(world, BlockPos.containing(x, y, z)).pitchDeg());
    }

    /** 无动力/滑翔：挂架近旁出生（船坞→世界），略偏下离开挂点 */
    public static final double BOMB_ALONG = 0.15;
    public static final double BOMB_DROP_Y = -0.55;

    /** 炸弹 / JDAM / 巡航投弹挂架：船坞 → 世界坐标与朝向 */
    public static RackLaunchSpawn resolveBombDrop(LevelAccessor world, double x, double y, double z) {
        BlockPos pos = BlockPos.containing(x, y, z);
        AamRackSettings.Data cfg = com.yourname.radaraddon.aam.RackTune.read(world, pos);
        return resolve(world, x, y, z, BOMB_ALONG, BOMB_DROP_Y,
                AamRackSettings.pitchBiasFromDeg(cfg.pitchDeg()));
    }

    /** @deprecated 用 {@link #tagBombDrop(Entity, Level, BlockPos, RackLaunchSpawn)} */
    public static void tagBombDrop(Entity entity, Level level, BlockPos rackPos) {
        tagBombDrop(entity, level, rackPos, null);
    }

    /** 投弹收尾：软抛离 + 挂架朝向锁 + 发射舰/舰速 */
    public static void tagBombDrop(Entity entity, Level level, BlockPos rackPos, @Nullable RackLaunchSpawn launch) {
        if (entity == null || level == null) return;
        com.yourname.radaraddon.eo.OpticalWeaponService.bindBeforeSpawn(entity, rackPos);
        if (launch == null) {
            stampShipVelocityBeforeSpawn(entity, level, rackPos);
            return;
        }
        com.yourname.radaraddon.BombDropSafe.finishDrop(entity, level, rackPos, launch);
    }

    /**
     * shoot() 之后、{@code addFreshEntity} 之前叠舰速。
     * 否则生成包先带无舰速，下一 tick 再叠 → 高速回溯抽动。
     */
    public static void stampShipVelocityBeforeSpawn(Entity entity, LevelAccessor world, BlockPos rackPos) {
        if (entity == null || !(world instanceof Level level)) return;
        stampShipVelocityBeforeSpawn(entity, level, rackPos);
    }

    public static void stampShipVelocityBeforeSpawn(Entity entity, Level level, BlockPos rackPos) {
        stampShipVelocityBeforeSpawn(entity, level, rackPos, true);
    }

    /**
     * @param barrelBoost false=只叠舰速（远火箭弹道）；导弹仍用 true 以免擦发射舰。
     */
    public static void stampShipVelocityBeforeSpawn(Entity entity, Level level, BlockPos rackPos, boolean barrelBoost) {
        if (entity == null || level == null) return;
        com.yourname.radaraddon.eo.OpticalWeaponService.bindBeforeSpawn(entity, rackPos);
        com.yourname.radaraddon.BreadMissileVsSafety.rememberLaunchContextAt(entity, rackPos);
        com.yourname.radaraddon.combat.MunitionFlightBudget.resetLaunch(entity);
        if (barrelBoost) {
            com.yourname.radaraddon.BreadMissileVsSafety.applyLaunchInertiaNow(entity);
        } else {
            com.yourname.radaraddon.BreadMissileVsSafety.applyLaunchInertiaNowBallistic(entity);
        }
        com.yourname.radaraddon.BreadMissileVsSafety.markLaunchNoclip(entity);
    }

    /**
     * 导引头光轴：挂架朝向、无下抛偏置（冷发射阶段视场应对准机头/挂架前向，勿跟重力速度低头）。
     */
    public static Vec3 seekerBoresight(LevelAccessor world, double x, double y, double z) {
        BlockPos rack=BlockPos.containing(x,y,z);
        Direction face=facing(world.getBlockState(rack));
        Vec3 local=new Vec3(face.getStepX(),face.getStepY(),face.getStepZ());
        Object ship=world instanceof Level level?com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,rack):null;
        Vec3 transformed=ship==null?local:com.yourname.radaraddon.vs2.VsPhysics.directionToWorld(ship,local,false);
        return transformed==null?local:transformed.normalize();
    }

    /** Read-only seeker origin, without launch side effects or per-observation launch logging. */
    public static Vec3 opticalOrigin(Level level,BlockPos rack) {
        BlockState state = level.getBlockState(rack);
        Vec3 local = localOpticalOrigin(rack, state, facing(state));
        Object ship=com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,rack);
        Vec3 transformed=ship==null?local:com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship,local,false);
        return transformed==null?local:transformed;
    }

    /** Local optical point shared by the server observation and the interpolated pilot HUD. */
    public static Vec3 localOpticalOrigin(BlockPos rack, BlockState state, Direction face) {
        if (state.getBlock() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock f
                && f.kind == com.yourname.radaraddon.fleet.FleetLauncherKind.KH38MT_RACK)
            return com.yourname.radaraddon.fleet.Kh38Mount.seekerOrigin(rack, face);
        return new Vec3(rack.getX() + .5 + face.getStepX() * 2.6, rack.getY() - 1 + face.getStepY() * 2.6,
                rack.getZ() + .5 + face.getStepZ() * 2.6);
    }

    public static Direction facing(BlockState bs) {
        if (bs == null) return Direction.NORTH;
        Property<?> prop = bs.getBlock().getStateDefinition().getProperty("facing");
        if (prop instanceof DirectionProperty dp) return bs.getValue(dp);
        prop = bs.getBlock().getStateDefinition().getProperty("axis");
        if (prop instanceof EnumProperty<?> ep && !ep.getPossibleValues().isEmpty()
                && ep.getPossibleValues().iterator().next() instanceof Direction.Axis) {
            @SuppressWarnings("unchecked")
            EnumProperty<Direction.Axis> ap = (EnumProperty<Direction.Axis>) ep;
            return Direction.fromAxisAndDirection(bs.getValue(ap), Direction.AxisDirection.POSITIVE);
        }
        return Direction.NORTH;
    }

    public static Direction facingAt(LevelAccessor world, double x, double y, double z) {
        return facing(world.getBlockState(BlockPos.containing(x, y, z)));
    }

    /**
     * @param alongFacing 沿 facing 推出的船坞米数（AAM 挂架常用 2.6）
     * @param dropY       相对方块底的 Y 偏移（原版 fromY = y - 1 + …，即 dropY = -1）
     * @param pitchBias   射向额外俯仰（原版 stepY + 0.025）
     */
    public static RackLaunchSpawn resolve(LevelAccessor world, double x, double y, double z,
                                double alongFacing, double dropY, double pitchBias) {
        return resolve(world, x, y, z, alongFacing, dropY, pitchBias, true);
    }

    /** Same spawn as {@link #resolveBombDrop} without the INFO log line: the NB-1 bombsight asks every tick. */
    public static RackLaunchSpawn resolveBombDropQuiet(LevelAccessor world, double x, double y, double z) {
        BlockPos pos = BlockPos.containing(x, y, z);
        AamRackSettings.Data cfg = com.yourname.radaraddon.aam.RackTune.read(world, pos);
        return resolve(world, x, y, z, BOMB_ALONG, BOMB_DROP_Y, AamRackSettings.pitchBiasFromDeg(cfg.pitchDeg()), false);
    }

    /** {@link #resolve(LevelAccessor, double, double, double, double, double, double)}; log=false skips the [AamOrient] line. */
    public static RackLaunchSpawn resolve(LevelAccessor world, double x, double y, double z,
                                double alongFacing, double dropY, double pitchBias, boolean log) {
        Direction face = facingAt(world, x, y, z);
        double sdx = face.getStepX();
        double sdy = face.getStepY();
        double sdz = face.getStepZ();

        double yardSx = x + 0.5 + sdx * alongFacing;
        double yardSy = y + dropY + sdy * alongFacing;
        double yardSz = z + 0.5 + sdz * alongFacing;
        double shootDx = sdx;
        double shootDy = sdy + pitchBias;
        double shootDz = sdz;

        BlockPos rackPos = BlockPos.containing(x, y, z);
        Object ship = null;
        long shipId = 0L;
        boolean transformed = false;
        if (world instanceof Level level) {
            ship = VS2ReflectionHelper.shipManaging(level, rackPos);
            if (ship != null) shipId = VS2ReflectionHelper.getShipId(ship);
        }
        Vec3 mount = null;
        if (ship != null) {
            Vec3 worldPos = VS2ReflectionHelper.shipyardPosToWorld(ship, yardSx, yardSy, yardSz);
            Vec3 worldDir = VS2ReflectionHelper.transformDirectionToWorld(ship, shootDx, shootDy, shootDz);
            if (worldPos != null) {
                mount = new Vec3(yardSx, yardSy, yardSz);
                yardSx = worldPos.x;
                yardSy = worldPos.y;
                yardSz = worldPos.z;
            }
            if (worldDir != null && worldDir.lengthSqr() > 1e-10) {
                double len = worldDir.length();
                shootDx = worldDir.x / len;
                shootDy = worldDir.y / len;
                shootDz = worldDir.z / len;
                transformed = true;
            }
        }

        RackLaunchSpawn spawn = new RackLaunchSpawn(yardSx, yardSy, yardSz, shootDx, shootDy, shootDz, mount);
        if (!log) return spawn;
        RadarAddonMod.LOGGER.info(
                "[AamOrient] rack resolve rack={} face={} yardStep=({},{},{}) worldDir=({},{},{}) shipId={} transformed={} spawn=({},{},{})",
                rackPos,
                face,
                fmt(sdx), fmt(sdy), fmt(sdz),
                fmt(shootDx), fmt(shootDy), fmt(shootDz),
                shipId,
                transformed,
                fmt(yardSx), fmt(yardSy), fmt(yardSz));
        return spawn;
    }

    /**
     * RLV-2：导弹挂架从挂架座（模型上弹体所在处）出生，而不是前 2.6、下 1 格。射向/俯仰与 {@link #resolve} 相同。
     * 出生点在本舰挂架方块内：出膛穿模由 {@code BreadMissileVsSafety.wantsLaunchNoclip} 的净空检查结束。
     */
    public static RackLaunchSpawn resolveSeat(LevelAccessor world, double x, double y, double z, double pitchBias) {
        return resolve(world, x, y, z, RackSeat.ALONG, RackSeat.DROP_Y, pitchBias);
    }

    /**
     * 垂发：先把单元格变到世界，再沿船体 +Y（世界 up）出管。
     * 禁止在船坞坐标上 {@code getBlockState} 再变换——陆基会被旁边船 AABB 误变换，船上则常采到主世界空气提前停。
     */
    public static RackLaunchSpawn resolveVls(LevelAccessor world, double x, double y, double z) {
        return resolveVls(world, x, y, z, 2.5);
    }

    public static RackLaunchSpawn resolveVls(LevelAccessor world, double x, double y, double z, double alongUp) {
        BlockPos cell = BlockPos.containing(x, y, z);
        Vec3 up = new Vec3(0.0, 1.0, 0.0);
        Vec3 base = Vec3.atCenterOf(cell);
        if (world instanceof Level level) {
            Object ship = VS2ReflectionHelper.shipManaging(level, cell);
            if (ship != null && shouldTransformVls(cell, ship)) {
                Vec3 worldPos = level instanceof ServerLevel sl
                        ? VsShipCache.getBlockWorldPos(sl, cell)
                        : VS2ReflectionHelper.shipyardPosToWorld(
                                ship, cell.getX() + 0.5, cell.getY() + 0.5, cell.getZ() + 0.5);
                Vec3 worldUp = VS2ReflectionHelper.transformDirectionToWorld(ship, 0.0, 1.0, 0.0);
                if (worldPos != null) base = worldPos;
                if (worldUp != null && worldUp.lengthSqr() > 1e-10) {
                    up = worldUp.normalize();
                }
            }
        }
        Vec3 spawn = base.add(up.scale(Math.max(alongUp, 2.5)));
        if (world instanceof Level lv) {
            for (int i = 0; i < 12; i++) {
                BlockPos a = BlockPos.containing(spawn);
                BlockPos b = BlockPos.containing(spawn.add(up));
                if (openForVls(lv, a) && openForVls(lv, b)) break;
                spawn = spawn.add(up);
            }
        }
        spawn = spawn.add(up.scale(4.0));
        return new RackLaunchSpawn(spawn.x, spawn.y, spawn.z, up.x, up.y, up.z);
    }

    /** 垂发弹体朝向：平视水平出管，朝下看甲板则竖管向上。船上把方块朝向变到世界。 */
    public static RackLaunchSpawn resolveAlongFacing(LevelAccessor world, double x, double y, double z) {
        BlockPos cell = BlockPos.containing(x, y, z);
        Direction face = Direction.UP;
        BlockState st = world.getBlockState(cell);
        Property<?> prop = st.getBlock().getStateDefinition().getProperty("facing");
        if (prop instanceof DirectionProperty dp) {
            face = st.getValue(dp);
        }
        Vec3 dir = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
        if (dir.lengthSqr() < 1.0e-8) {
            dir = new Vec3(0.0, 1.0, 0.0);
        } else {
            dir = dir.normalize();
        }
        Vec3 base = Vec3.atCenterOf(cell);
        if (world instanceof Level level) {
            Object ship = VS2ReflectionHelper.shipManaging(level, cell);
            if (ship != null && shouldTransformVls(cell, ship)) {
                Vec3 worldPos = level instanceof ServerLevel sl
                        ? VsShipCache.getBlockWorldPos(sl, cell)
                        : VS2ReflectionHelper.shipyardPosToWorld(
                                ship, cell.getX() + 0.5, cell.getY() + 0.5, cell.getZ() + 0.5);
                Vec3 worldDir = VS2ReflectionHelper.transformDirectionToWorld(ship, dir.x, dir.y, dir.z);
                if (worldPos != null) {
                    base = worldPos;
                }
                if (worldDir != null && worldDir.lengthSqr() > 1e-10) {
                    dir = worldDir.normalize();
                }
            }
        }
        Vec3 spawn = base.add(dir.scale(2.5));
        if (world instanceof Level lv) {
            for (int i = 0; i < 12; i++) {
                BlockPos a = BlockPos.containing(spawn);
                BlockPos b = BlockPos.containing(spawn.add(dir));
                if (openForVls(lv, a) && openForVls(lv, b)) {
                    break;
                }
                spawn = spawn.add(dir);
            }
        }
        spawn = spawn.add(dir.scale(4.0));
        return new RackLaunchSpawn(spawn.x, spawn.y, spawn.z, dir.x, dir.y, dir.z);
    }

    /** 船坞极端坐标必须变换；陆基世界坐标被异常大船 AABB 误认时跳过变换。 */
    private static boolean shouldTransformVls(BlockPos cell, Object ship) {
        if (cell == null || ship == null) return false;
        boolean yardExtreme = Math.abs(cell.getX()) > 80_000 || Math.abs(cell.getZ()) > 80_000;
        Vec3 transformed = VS2ReflectionHelper.shipyardPosToWorld(
                ship, cell.getX() + 0.5, cell.getY() + 0.5, cell.getZ() + 0.5);
        if (transformed == null) return false;
        if (yardExtreme) return true;
        double jump = transformed.distanceTo(Vec3.atCenterOf(cell));
        if (jump < 8.0) return true;
        if (jump > 400.0) return false;
        AABB box = VS2ReflectionHelper.getShipAABB(ship);
        if (box != null) {
            double maxDim = Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize()));
            if (maxDim > 512.0 && jump > 80.0) return false;
        }
        return true;
    }

    private static boolean openForVls(Level lv, BlockPos p) {
        var st = lv.getBlockState(p);
        return st.isAir() || st.canBeReplaced() || st.getCollisionShape(lv, p).isEmpty();
    }

    /** 发射前把单元上的坐标/锁定/频道写到弹上（出膛后弹在世界坐标，船坞 AABB 搜不到）。 */
    public static void copyVlsCellTarget(Entity missile, LevelAccessor world, BlockPos cell) {
        if (missile == null || world == null || cell == null) return;
        BlockEntity be = world.getBlockEntity(cell);
        CompoundTag dst = missile.getPersistentData();
        boolean cellAim = false;
        if (be != null) {
            CompoundTag src = be.getPersistentData();
            if (src.contains("\u9501\u5B9A\u6A21\u5F0F")) {
                dst.putBoolean("\u9501\u5B9A\u6A21\u5F0F", src.getBoolean("\u9501\u5B9A\u6A21\u5F0F"));
            }
            if (src.contains("\u9891\u9053")) {
                dst.putString("\u9891\u9053", src.getString("\u9891\u9053"));
            }
            long sid = src.getLong("target_ship");
            if (sid != 0L) {
                dst.putLong("target_ship", sid);
            }
            // Channel mode (锁定 on, 坐标 off) leaves the old target_x on the cell; that is not an aim.
            boolean channel = src.getBoolean("\u9501\u5B9A\u6A21\u5F0F") && !src.getBoolean("\u5750\u6807\u6A21\u5F0F");
            boolean hasAim = src.getBoolean("\u5750\u6807\u6A21\u5F0F")
                    || !channel && (src.contains("target_x") || src.contains("x_target"));
            if (hasAim) {
                double x = src.contains("target_x") ? src.getDouble("target_x") : src.getDouble("x_target");
                double y = src.contains("target_y") ? src.getDouble("target_y") : src.getDouble("y_target");
                double z = src.contains("target_z") ? src.getDouble("target_z") : src.getDouble("z_target");
                if (Double.isFinite(x) && Double.isFinite(z) && x * x + z * z >= 1.0) {
                    Vec3 p = new Vec3(x, y, z);
                    if (com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(p)
                            && world instanceof ServerLevel sl) {
                        Vec3 w = VS2ReflectionHelper.worldPosForFlightTicket(sl, x, y, z);
                        if (w != null && !com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(w)) {
                            p = w;
                        } else {
                            p = null;
                        }
                    }
                    if (p != null) {
                        // Only a coordinate the player set (坐标模式); a leftover target_x still takes the ship lock.
                        cellAim = src.getBoolean("\u5750\u6807\u6A21\u5F0F");
                        dst.putBoolean("\u5750\u6807\u6A21\u5F0F", true);
                        dst.putDouble("target_x", p.x);
                        dst.putDouble("target_y", p.y);
                        dst.putDouble("target_z", p.z);
                        dst.putDouble("x_target", p.x);
                        dst.putDouble("y_target", p.y);
                        dst.putDouble("z_target", p.z);
                    }
                }
            }
        }
        com.yourname.radaraddon.airborne.PendingPgBind.onSpawned(missile);
        if (com.yourname.radaraddon.airborne.PendingPgBind.alreadyBound(missile)) return;
        // The cell's own coordinate is the shot (user 10-21: GPS silo shots flew elsewhere): the own ship's radar
        // lock or fire-control cue below must not replace it. A ship target written on the cell still steers.
        if (cellAim && dst.getLong("target_ship") == 0L) {
            dst.putBoolean("radaraddon_gps_only", true);
            return;
        }
        if (!(world instanceof ServerLevel sl)) return;
        Object ownShip = VS2ReflectionHelper.shipManaging(sl, cell);
        long own = ownShip != null ? VS2ReflectionHelper.getShipId(ownShip) : 0L;
        long lock = 0L;
        Vec3 gps = null;
        if (own != 0L) {
            var board = com.yourname.radaraddon.navalfc.NavalFcSavedData.get(sl).boards.get(own);
            if (board != null && board.cueValid()) {
                if (board.cueIsShip) lock = board.cueShipId;
                if (board.cuePoint != null && board.cuePoint.lengthSqr() > 1.0) gps = board.cuePoint;
            }
            for (var t : com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity.getActiveRadars(sl)) {
                if (t == null || t.getLockedShipId() == 0L) continue;
                Object ts = VS2ReflectionHelper.shipManaging(sl, t.getBlockPos());
                if (ts != null && VS2ReflectionHelper.getShipId(ts) == own) {
                    lock = t.getLockedShipId();
                    break;
                }
            }
        }
        if (lock != 0L) {
            com.yourname.radaraddon.MissileGuidanceSystem.register(missile, lock);
        } else if (gps != null) {
            if (com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(gps)) {
                Vec3 w = VS2ReflectionHelper.worldPosForFlightTicket(sl, gps.x, gps.y, gps.z);
                if (w != null && !com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(w)) {
                    gps = w;
                } else {
                    gps = null;
                }
            }
            if (gps != null) {
                com.yourname.radaraddon.airborne.AirbornePgBoard.applyGps(missile, gps);
            }
        }
    }

    /** RLV-3: the rack's ship "down" in the world (ground rack: world down). Used as the cold-eject direction. */
    public static Vec3 shipDownWorld(Level level, BlockPos rackPos) {
        Vec3 down = new Vec3(0.0, -1.0, 0.0);
        if (level == null || rackPos == null) return down;
        Object ship = VS2ReflectionHelper.shipManaging(level, rackPos);
        if (ship == null) return down;
        Vec3 w = VS2ReflectionHelper.transformDirectionToWorld(ship, 0.0, -1.0, 0.0);
        return w != null && w.lengthSqr() > 1.0e-10 ? w.normalize() : down;
    }

    /**
     * RLV-4: is the cold-eject drop below the seat blocked? Three rays (body rear / middle / nose) from just under the
     * rack block down {@link com.yourname.radaraddon.ColdEject#PATH_BLOCKS} blocks against the own ship's voxels, the
     * world and every other ship (a deck rack, a jet parked on a moving carrier, a low pass over ground).
     */
    public static boolean ejectPathBlocked(Level level, BlockPos rackPos, Vec3 seatWorld, Vec3 down, @Nullable Vec3 axis) {
        if (level == null || rackPos == null || seatWorld == null || down == null) return true;
        Object ship = VS2ReflectionHelper.shipManaging(level, rackPos);
        long own = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        Vec3 d = down.lengthSqr() > 1.0e-10 ? down.normalize() : new Vec3(0.0, -1.0, 0.0);
        Vec3 a = axis != null && axis.lengthSqr() > 1.0e-10 ? axis.normalize() : Vec3.ZERO;
        // RLV-6: both the straight drop (fast platform, no slide) and the slow-platform slide path (up to
        // SLIDE_MAX_BPT along the rack for 15 ticks), each for the body's rear / middle / nose.
        for (double slide : new double[] { 0.0, com.yourname.radaraddon.ColdEject.SLIDE_MAX_BPT }) {
            for (double along : new double[] { -1.2, 0.0, 1.2 }) {
                Vec3 prev = null;
                for (int t = 0; t <= 15; t += 5) {
                    double drop = 0.55 + com.yourname.radaraddon.RackReleaseVisual.drop(t);
                    Vec3 p = seatWorld.add(a.scale(along + slide * t)).add(d.scale(drop));
                    if (prev != null && segmentBlocked(level, own, prev, p)) return true;
                    prev = p;
                }
                if (prev != null && segmentBlocked(level, own, prev, prev.add(d.scale(1.5)))) return true;
                if (slide == 0.0) {
                    Vec3 from = seatWorld.add(a.scale(along)).add(d.scale(0.55));
                    if (segmentBlocked(level, own, from, from.add(d.scale(com.yourname.radaraddon.ColdEject.PATH_BLOCKS)))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean segmentBlocked(Level level, long own, Vec3 from, Vec3 to) {
        if (own != 0L) {
            var hit = com.yourname.radaraddon.vs2.WorldShipRayClip.clipShip(level, own, from, to);
            if (hit != null && !hit.miss()) return true;
        }
        var any = com.yourname.radaraddon.vs2.WorldShipRayClip.clip(level, from, to, own);
        return any != null && !any.miss();
    }

    /** 挂架世界坐标；组装挂架只接受同维度、同挂架且两 tick 内的发射提示。 */
    public static Vec3 rackWorldCenter(Level level, BlockPos rackPos) {
        Vec3 spawned = com.yourname.radaraddon.bread.cannon.ContraptionRackAccess
                .spawnWorldFor(level, rackPos);
        if (spawned != null) return spawned;
        if (level instanceof ServerLevel sl) {
            return VsShipCache.getBlockWorldPos(sl, rackPos);
        }
        Object ship = VS2ReflectionHelper.shipManaging(level, rackPos);
        if (ship != null) {
            Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(
                    ship, rackPos.getX() + 0.5, rackPos.getY() + 0.5, rackPos.getZ() + 0.5);
            if (w != null) return w;
        }
        return Vec3.atCenterOf(rackPos);
    }

    @Nullable
    public static Object shipAt(LevelAccessor world, BlockPos pos) {
        if (!(world instanceof Level level)) return null;
        return VS2ReflectionHelper.shipManaging(level, pos);
    }

    /** 发射后实体姿态快照（服务端） */
    public static void logEntityOrient(String stage, Entity missile, BlockPos rackPos, @Nullable Vec3 wantDir) {
        if (missile == null || missile.level().isClientSide()) return;
        Vec3 vel = missile.getDeltaMovement();
        Vec3 look = lookFromRot(missile);
        long shipId = missile.getPersistentData().getLong(com.yourname.radaraddon.BreadMissileVsSafety.NBT_LAUNCH_SHIP);
        var nbt = missile.getPersistentData();
        String launchNbt = nbt.contains("radaraddon_aam_ldx")
                ? String.format("(%.3f,%.3f,%.3f)",
                nbt.getDouble("radaraddon_aam_ldx"),
                nbt.getDouble("radaraddon_aam_ldy"),
                nbt.getDouble("radaraddon_aam_ldz"))
                : "none";
        String want = wantDir == null ? "n/a" : String.format("(%.3f,%.3f,%.3f)", wantDir.x, wantDir.y, wantDir.z);
        double dotWantLook = wantDir != null && wantDir.lengthSqr() > 1e-8 && look.lengthSqr() > 1e-8
                ? wantDir.normalize().dot(look.normalize()) : Double.NaN;
        double dotWantVel = wantDir != null && wantDir.lengthSqr() > 1e-8 && vel.lengthSqr() > 1e-8
                ? wantDir.normalize().dot(vel.normalize()) : Double.NaN;
        RadarAddonMod.LOGGER.info(
                "[AamOrient] {} type={} id={} rack={} shipId={} wantDir={} launchNbt={} yRot={} xRot={} look={} vel={} |v|={} dot(want,look)={} dot(want,vel)={} pos=({},{},{})",
                stage,
                missile.getType().toShortString(),
                missile.getId(),
                rackPos,
                shipId,
                want,
                launchNbt,
                fmt(missile.getYRot()),
                fmt(missile.getXRot()),
                String.format("(%.3f,%.3f,%.3f)", look.x, look.y, look.z),
                String.format("(%.3f,%.3f,%.3f)", vel.x, vel.y, vel.z),
                fmt(vel.length()),
                Double.isNaN(dotWantLook) ? "n/a" : fmt(dotWantLook),
                Double.isNaN(dotWantVel) ? "n/a" : fmt(dotWantVel),
                fmt(missile.getX()), fmt(missile.getY()), fmt(missile.getZ()));
    }

    private static Vec3 lookFromRot(Entity missile) {
        float yr = missile.getYRot() * ((float) Math.PI / 180f);
        float xr = missile.getXRot() * ((float) Math.PI / 180f);
        float cosX = (float) Math.cos(xr);
        // AbstractArrow / AamDropSafe store projectile yaw and pitch with the opposite signs to Entity's view.
        // This is the rendered body axis; interpreting it as getLookAngle falsely reports a reversed launch.
        double sign = missile instanceof AbstractArrow ? 1.0 : -1.0;
        Vec3 dir = new Vec3(sign * Math.sin(yr) * cosX, sign * Math.sin(xr), Math.cos(yr) * cosX);
        if (dir.lengthSqr() < 1.0e-6) return new Vec3(0, 0, 1);
        return dir.normalize();
    }

    private static String fmt(double v) {
        return String.format("%.3f", v);
    }
}
