package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.aps.CiwsVsTargeting;
import com.yourname.radaraddon.array.ArrayCoreEntity;
import com.yourname.radaraddon.array.ArrayPose;
import com.yourname.radaraddon.block.entity.AiCiwsBlockEntity;
import com.yourname.radaraddon.company.MissionEntityRecord;
import com.yourname.radaraddon.company.MissionEntityState;
import com.yourname.radaraddon.company.MissionSpawnLedger;
import com.yourname.radaraddon.fleet.FleetLaunch;
import com.yourname.radaraddon.fleet.FleetLauncherBlock;
import com.yourname.radaraddon.fleet.FleetLauncherBlockEntity;
import com.yourname.radaraddon.fleet.FleetStructure;
import com.yourname.radaraddon.guidance.RadiatingEmitterIndex;
import com.yourname.radaraddon.guidance.RadiatingEmitterKind;
import com.yourname.radaraddon.radar.SensorIlluminateIndex;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.sensor.IlluminateKind;
import com.yourname.radaraddon.vs2.VsPhysics;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/** Fixed batteries owned by an individual contract. Nothing is inserted in the permanent node table. */
public final class DailyDefense {
    private DailyDefense() {}

    static CampaignKind kind(String role) {
        return switch (role) {
            case "PAC_RADAR", "BASE_RADAR" -> CampaignKind.RADAR;
            case "PAC_LAUNCHER" -> CampaignKind.PAC2;
            case "PAC_INTERCEPTOR" -> CampaignKind.PAC3;
            case "PAC_FLAK", "BASE_FLAK" -> CampaignKind.CIWS;
            default -> null;
        };
    }

    public static BlockState state(String role) {
        CampaignKind k = kind(role);
        return k == null ? null : CampaignBases.state(new CampaignUnit(new UUID(0, 0), 0, 0, 0, k, Vec3.ZERO));
    }

    private static void stamp(BlockEntity be, UUID id) {
        be.getPersistentData().putUUID("DailyUnit", id);
        be.getPersistentData().putLong("DailyUntil", -1);
        be.setChanged();
    }

    private static BlockEntity owned(ServerLevel l, BlockPos pos, UUID id) {
        if (!CampaignChunks.loaded(l, pos)) return null;
        BlockEntity be = l.getBlockEntity(pos);
        if (be == null || !be.getPersistentData().hasUUID("DailyUnit")) return null;
        return id.equals(be.getPersistentData().getUUID("DailyUnit")) ? be : null;
    }

    /** The pad was already cleared. Even a replaceable plant now belongs to a later edit. */
    static boolean clearForInstall(DailyTrenchSite site, BlockPos root, List<BlockPos> cells) {
        var columns = new LongOpenHashSet();
        if (!clearCell(site, root, columns)) return false;
        for (BlockPos off : cells)
            if (!off.equals(BlockPos.ZERO) && !clearCell(site, root.offset(off), columns)) return false;
        return true;
    }

    private static boolean clearCell(DailyTrenchSite site, BlockPos p, LongOpenHashSet columns) {
        int x = p.getX(), z = p.getZ();
        if (columns.add(ChunkPos.asLong(x,z)) && !site.allowed(x,z)) return false;
        BlockState here = site.read(p);
        return here != null && here.isAir() && site.editable(p,here) && !site.occupied(p);
    }

    /** The caller supplies a surveyed pad. Refuse unowned roots, leftover collision cells and unloaded edges. */
    public static boolean install(ServerLevel l, MissionEntityRecord r) {
        if (!CampaignProtection.cityLive(l) || !l.getServer().isSameThread()) return false;
        BlockPos root = r.root();
        BlockState state = state(r.role);
        if (state == null || !CampaignChunks.loaded(l, root) || l.isOutsideBuildHeight(root)) return false;
        if (l.getBlockState(root).is(state.getBlock())) return owned(l, root, r.recordId) != null;
        boolean launcher = state.getBlock() instanceof FleetLauncherBlock;
        List<BlockPos> cells = launcher ? FleetStructure.cells(state) : List.of();
        if (!clearForInstall(DailyTrenchSite.at(l), root, cells)) return false;
        BlockState previous = l.getBlockState(root);
        if (!l.setBlock(root, state, 18)) return false;
        BlockEntity be = l.getBlockEntity(root);
        if (be == null || launcher && !FleetStructure.fill(l, root, state, null)) {
            l.setBlock(root, previous, 18);
            return false;
        }
        stamp(be, r.recordId);
        if (be instanceof FleetLauncherBlockEntity rack) {
            for (BlockPos off : cells) {
                BlockPos p = root.offset(off);
                if (!p.equals(root) && FleetStructure.owns(l, p, root)) stamp(l.getBlockEntity(p), r.recordId);
            }
            rack.campaignAmmo(rack.kind().cells);
        }
        return true;
    }

    private static BlockEntity live(ServerLevel l, MissionEntityRecord r) {
        return r.state == MissionEntityState.SPAWNED ? owned(l, r.root(), r.recordId) : null;
    }

    private static void emission(ServerLevel l, MissionEntityRecord radar, boolean active) {
        if (active) {
            RadiatingEmitterIndex.upsert(l, radar.root(), 0, RadiatingEmitterKind.SEARCH, true);
        } else if (radar.memory.getBoolean("emitting")) {
            RadiatingEmitterIndex.remove(l, radar.root());
        }
        radar.memory.putBoolean("emitting", active);
        if (!active) radar.memory.remove("lockShip");
    }

    private static boolean tracking(ServerLevel l, MissionEntityRecord radar, ServerPlayer owner, Vec3 target, long ship) {
        long now = l.getGameTime();
        Vec3 start = radar.pos.add(0, 6, 0);
        if (ship <= 0 || !SensorScanOps.irClear(l, start, target)) {
            radar.memory.remove("lockShip");
            return false;
        }
        if (radar.memory.getLong("lockShip") != ship || now - radar.memory.getLong("seen") > 12) {
            radar.memory.putLong("lockShip", ship);
            radar.memory.putLong("lockStart", now);
        }
        radar.memory.putLong("seen", now);
        boolean locked = now - radar.memory.getLong("lockStart") >= 40;
        if (locked) CampaignThreats.locked(owner, now);
        else CampaignThreats.detected(owner, now);
        Vec3 relative = target.subtract(start);
        SensorIlluminateIndex.publish(l, ship, radar.recordId.getLeastSignificantBits(),
                locked ? IlluminateKind.TRACK : IlluminateKind.SEARCH,
                Math.toDegrees(Math.atan2(relative.z, relative.x)), 1);
        return locked;
    }

    public static void tick(ServerLevel l, MissionSpawnLedger b, ServerPlayer owner) {
        if (!b.approach || b.failed || b.retired >= 0 || owner == null || owner.level() != l || !owner.isAlive() || owner.isSpectator()
                || !b.owner.equals(owner.getUUID())) { stop(l, b); return; }
        Vec3 at = CampaignIntel.playerPos(owner);
        if (Math.hypot(at.x - b.x, at.z - b.z) > 2000) { stop(l, b); return; }
        MissionEntityRecord radar = null;
        FleetLauncherBlockEntity interceptor = null;
        for (var r : b.records) {
            if (r.radar()) radar = r;
            if (r.role.equals("PAC_INTERCEPTOR") && live(l, r) instanceof FleetLauncherBlockEntity rack)
                interceptor = rack;
        }
        if (radar == null) return;
        long now = l.getGameTime();
        long ship = CampaignIntel.airborne(l, owner) ? CampaignIntel.playerShip(owner) : 0;
        boolean active = false;
        if (live(l, radar) instanceof ArrayCoreEntity core) {
            active = DailyIntercept.scan(l, radar, interceptor);
            if (active && now - radar.memory.getLong("sweep") >= 20) {
                var a = core.pose();
                float yaw = Mth.wrapDegrees((float)(-90 - now * 1.8 % 360));
                core.configure(new ArrayPose(a.yaw(), a.pitch(), a.roll(), a.x(), a.y(), a.z(),
                        a.width(), a.height(), yaw, 15), true);
                radar.memory.putLong("sweep", now);
            }
        }
        emission(l, radar, active);
        boolean locked = active && tracking(l, radar, owner, at, ship);
        for (var r : b.records) {
            if (kind(r.role) == null || r.radar()) continue;
            BlockEntity be = live(l, r);
            if (be == null) continue;
            CompoundTag data = be.getPersistentData();
            b.lastSalvo = Math.max(b.lastSalvo, data.getLong("DailyFired"));
            if (be instanceof AiCiwsBlockEntity) {
                // Independent optical close defence only follows this pilot's aircraft.
                data.putLong("DailyShip", ship);
                data.putLong("DailyUntil", ship > 0 && at.distanceToSqr(r.pos) <= 330 * 330 ? now + 10 : -1);
            } else if (be instanceof FleetLauncherBlockEntity rack) {
                boolean defensive = rack == interceptor;
                data.putLong("DailyShip", locked ? ship : 0);
                data.putLong("DailyUntil", active && (defensive || locked) ? now + 10 : -1);
                if (!active) DailyIntercept.abort(data);
                if (defensive) {
                    if (active && DailyIntercept.engage(l, radar, rack)) b.lastSalvo = now;
                } else if (locked && now - radar.memory.getLong("fired") >= 70 && rack.launchReady()) {
                    Projectile shot = FleetLaunch.create(l, rack.kind().round);
                    if (shot != null) {
                        shot.getPersistentData().putLong("target_ship", ship);
                        shot.getPersistentData().putUUID("DailyBank", r.recordId);
                        if (rack.requestCampaign(shot)) {
                            radar.memory.putLong("fired", now);
                            b.lastSalvo = now;
                        }
                    }
                }
                // A warm but not block-ticking chunk must not leave a lid permanently open.
                if (rack.busy() && !l.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(r.root())))
                    rack.advance(null, r.root(), r.root());
            }
        }
    }

    public static CiwsVsTargeting.Aim flakAim(ServerLevel l, Vec3 muzzle, CompoundTag data) {
        long ship = data.getLong("DailyShip");
        if (ship <= 0) return null;
        Object hull = VsPhysics.loadedShipById(l, ship);
        Vec3 pos = hull == null ? null : VsPhysics.worldPos(hull);
        if (pos == null || pos.distanceToSqr(muzzle) > CampaignCiws.RANGE * CampaignCiws.RANGE
                || !CiwsVsTargeting.clearLos(l, muzzle, pos, 0, ship)) return null;
        return new CiwsVsTargeting.Aim(ship, pos, VsPhysics.linearVelocity(hull).scale(.05), true, pos.distanceTo(muzzle));
    }

    public static boolean authorized(FleetLauncherBlockEntity rack, CompoundTag shot) {
        CompoundTag d = rack.getPersistentData();
        return rack.getLevel() != null && valid(d, shot, rack.getLevel().getGameTime());
    }

    static boolean valid(CompoundTag d, CompoundTag shot, long now) {
        return d.hasUUID("DailyUnit") && shot.hasUUID("DailyBank")
                && shot.getUUID("DailyBank").equals(d.getUUID("DailyUnit"))
                && d.getLong("DailyUntil") >= now && d.getLong("DailyUntil") <= now + 10
                && (shot.hasUUID("DailyIntercept") || d.getLong("DailyShip") > 0
                && d.getLong("DailyShip") == shot.getLong("target_ship"));
    }

    public static boolean release(ServerLevel l, FleetLauncherBlockEntity rack, Projectile shot, Vec3 from, Vec3 dir) {
        if (!authorized(rack, shot.getPersistentData())) return false;
        boolean ok = shot.getPersistentData().hasUUID("DailyIntercept")
                ? DailyIntercept.begin(l, rack, shot.getPersistentData(), from, dir)
                : FleetLaunch.spawn(l, shot, rack.getBlockPos(), from, dir);
        if (ok) rack.getPersistentData().putLong("DailyFired", l.getGameTime());
        return ok;
    }

    private static void cease(ServerLevel l, MissionEntityRecord r) {
        if (r.radar()) emission(l, r, false);
        BlockEntity be = owned(l, r.root(), r.recordId);
        if (be == null) return;
        var data = be.getPersistentData();
        data.putLong("DailyUntil", -1);
        data.remove("DailyShip");
        DailyIntercept.abort(data);
    }

    public static void stop(ServerLevel l, MissionSpawnLedger b) {
        for (var r : b.records) if (kind(r.role) != null) cease(l, r);
    }

    public static void remove(ServerLevel l, MissionEntityRecord r) {
        BlockState state = state(r.role);
        if (state == null) return;
        cease(l, r);
        BlockPos root = r.root();
        if (owned(l, root, r.recordId) != null && l.getBlockState(root).is(state.getBlock()))
            l.removeBlock(root, false);
        if (state.getBlock() instanceof FleetLauncherBlock) {
            for (BlockPos off : FleetStructure.cells(state)) {
                BlockPos pos = root.offset(off);
                if (!root.equals(pos) && owned(l, pos, r.recordId) != null && FleetStructure.owns(l, pos, root))
                    l.removeBlock(pos, false);
            }
        }
    }
}
