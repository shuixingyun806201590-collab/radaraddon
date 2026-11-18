package com.yourname.radaraddon.crew.backend;

import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTaovTurret;
import com.yourname.radaraddon.ai.ground.gun.GroundGunEntry;
import com.yourname.radaraddon.ai.ground.gun.GroundGunHold;
import com.yourname.radaraddon.ai.ground.gun.GroundGunRegistry;
import com.yourname.radaraddon.ai.ground.gun.GroundGunSpec;
import com.yourname.radaraddon.ai.ground.gun.GroundGunnery;
import com.yourname.radaraddon.ai.ground.gun.GroundTurretMount;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.cannon.CannonScopeOccupancy;
import com.yourname.radaraddon.cannon.CannonScopeSettings;
import com.yourname.radaraddon.cannon.ScopeTaovBridge;
import com.yourname.radaraddon.crew.CrewAmmoRules;
import com.yourname.radaraddon.crew.CrewAmmoStore;
import com.yourname.radaraddon.crew.CrewGun;
import com.yourname.radaraddon.crew.CrewGunBackend;
import com.yourname.radaraddon.crew.CrewGunOptics;
import com.yourname.radaraddon.crew.CrewGunOpticsCache;
import com.yourname.radaraddon.crew.CrewGunReadout;
import com.yourname.radaraddon.crew.CrewGunRules;
import com.yourname.radaraddon.crew.CrewRules;
import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.firecontrol.MunitionLoadout;
import com.yourname.radaraddon.firecontrol.MunitionProbe;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * CREW-P3 (card 3.1): the crew gun on a CBC cannon mount (TAOV structure turret), through the ground AI's own fire control -
 * one {@link GroundGunnery} per ship over a {@link CrewAmmoPort} (the AI's {@link GroundTurretMount} with the vehicle's real
 * rounds). The gunnery's laying, stabiliser and fire gate are untouched (GV-17); the mount is laid by TAOV's law (TK-010).
 * The crew yields to the ground AI (an AI core pilots the ship, or the AI's fire control already holds this gun), to a player
 * laying it by the gun scope ({@link ScopeTaovBridge}) and to a TAOV cannon controller linked to the mount (a running player
 * controller, an AI / auto one, or one it cannot read; card review 8.2 H3) - TK-018 #6. Card review 8.1 B1: {@link #present}
 * and {@link #owner} read the mount position / assembly / controllers without a {@link GroundTurretMount} (whose every read
 * lays the mount); the mount object exists only while the gun is the crew's. CREW-P3S: the T0 gun scope hung on this mount
 * ({@link CannonScopeAttachments}) is the sight - its eyepiece is the sight point, its item settings the optics (read-only,
 * cached 20 ticks; the crew never occupies the scope, review B1 (b')). Not compiled on the test bench (it records instead).
 * Registers itself at common setup. Server thread. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class GroundGunBackend implements CrewGunBackend {
    /** A ship without a mount is looked at again after this many ticks. */
    static final long MISS_RETRY = 40;
    /** Sight: this far above the trunnion (blocks). */
    static final double SIGHT_UP = 0.8;

    static final class Gun {
        final GroundTurretMount mount;
        final CrewAmmoPort port;
        final GroundGunnery gunnery;
        final BlockPos mountYard;
        boolean he;

        Gun(GroundTurretMount mount, CrewAmmoPort port, GroundGunnery gunnery, BlockPos mountYard) {
            this.mount = mount;
            this.port = port;
            this.gunnery = gunnery;
            this.mountYard = mountYard;
        }
    }

    /** Registration order among gun back ends (CrewGun.register): the generic CBC / TAOV mount one, after any specific one. */
    public static final int PRIORITY = 0;


    private final Map<Long, Gun> guns = new HashMap<>();
    private final Map<Long, Long> missedAt = new HashMap<>();
    /** Mount position per ship (read-only lookups). */
    private final Map<Long, BlockPos> mounts = new HashMap<>();
    private final Map<Long, long[]> owners = new HashMap<>();        // {tick, owner, from a TAOV scan}
    /** Tick the crew took each ship's gun (single writer: nothing written that tick). */
    private final Map<Long, Long> takenAt = new HashMap<>();
    /** CREW-P3S: the T0 scope / gun data per ship (card 3.1 back end: 20 ticks; forget / clear drop it, TK-018 #1). */
    private final CrewGunOpticsCache optics = new CrewGunOpticsCache();
    /** CREW-P3S: ships whose scope eyepiece could not be read (logged once: the sight falls back to the trunnion + 0.8). */
    private final Set<Long> eyeMissLogged = new HashSet<>();
    /** CREW-P3S: ships whose breech round could not be read (logged once). */
    private final Set<Long> loadMissLogged = new HashSet<>();

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent e) {
        e.enqueueWork(() -> CrewGun.register(new GroundGunBackend(), PRIORITY));
    }

    /** The mount's shipyard position, found read-only (no GroundTurretMount); null = none (looked at again after MISS_RETRY). */
    @Nullable
    BlockPos mountAt(ServerLevel level, Object ship) {
        long id = VsPhysics.shipId(ship);
        BlockPos at = mounts.get(id);
        long now = level.getGameTime();
        Level yl = VsPhysics.shipLevel(level, ship);
        if (!(yl instanceof ServerLevel yard)) return null;
        if (at != null && GroundTaovTurret.isAssembled(yard, at)) return at;
        Long miss = missedAt.get(id);
        if (at == null && miss != null && now - miss < MISS_RETRY) return null;
        at = GroundTankBuild.findMountPublic(yard, ship);
        if (at == null || !GroundTaovTurret.isAssembled(yard, at)) {   // the crew does not assemble a turret for the player
            mounts.remove(id);
            missedAt.put(id, now);
            return null;
        }
        mounts.put(id, at);
        missedAt.remove(id);
        return at;
    }

    /** The crew's fire control on the mount - called only while the gun is the crew's (holdsMount). */
    @Nullable
    Gun gun(ServerLevel level, Object ship) {
        long id = VsPhysics.shipId(ship);
        Gun g = guns.get(id);
        BlockPos at = mountAt(level, ship);
        if (at == null) {
            guns.remove(id);
            return null;
        }
        if (g != null && g.mountYard.equals(at)) return g;
        // user 11-18 Q9: the crew's own port / fire control keep driving while GroundGunHold quiets the AI's
        GroundTurretMount mount = new GroundTurretMount(level, id, at, 24.0).crewOwned();
        CrewAmmoPort port = new CrewAmmoPort(level, mount);
        GroundGunnery gunnery = new GroundGunnery(port, spec(mount, id), id, Integer.MAX_VALUE).crewOwned();
        g = new Gun(mount, port, gunnery, at);
        guns.put(id, g);
        CrewSeats.log("gun ship %d: crew gun on the mount at %s", id, at.toShortString());
        return g;
    }

    /**
     * A player-built vehicle has no T-72 hull outline: the depression floor is flat at the gun's lowest (the mount's own range
     * caps it each tick through pitchRange), up to +30; the spawn point is one block behind the last barrel block of the gun
     * actually mounted (4.0, the T-72's, when the contraption cannot be read). Fixed reload (no loader role): the T-72's 150 t.
     */
    static GroundGunSpec spec(GroundTurretMount mount, long shipId) {
        double spawn = 4.0;
        PitchOrientedContraptionEntity poce = mount.gun();
        try {
            if (poce != null && poce.getContraption() instanceof MountedBigCannonContraption c && c.initialOrientation() != null) {
                Direction d = c.initialOrientation();
                int last = 0;
                for (int k = 1; k < 64; k++) {
                    if (((Contraption) c).getBlocks().containsKey(new BlockPos(d.getStepX() * k, d.getStepY() * k, d.getStepZ() * k))) last = k;
                    else break;
                }
                if (last >= 2) spawn = last - 1;
            }
        } catch (RuntimeException ex) {
            CrewSeats.log("gun ship %d: barrel length unreadable (%s), spawn offset 4.0", shipId, ex);
        }
        CrewSeats.log("gun ship %d: spawn offset %.1f", shipId, spawn);
        return new GroundGunSpec(24.0, 6.0, -30.0, 30.0, new double[]{-30.0}, 5, 0.0, 150, 8.0, -0.05, 0.01, true, 200, spawn, Integer.MAX_VALUE);
    }

    @Override
    public boolean present(ServerLevel level, Object ship) {
        return mountAt(level, ship) != null;
    }

    @Override
    public int owner(ServerLevel level, Object ship) {
        long id = VsPhysics.shipId(ship);
        // user 11-18: a campaign unit's gun is never taken over (its campaign identity, not whether it has crew seats)
        if (campaignUnit(level, id)) return CrewGunRules.OWNER_CAMPAIGN;
        // our AI (a player's AI core / GV fire control): a player in the gunner's seat may take it (user 11-18 Q9, GroundGunHold)
        if (GroundPilots.pilot(id) != null || GroundGunRegistry.get(id) != null) return CrewGunRules.OWNER_AI;
        BlockPos at = mountAt(level, ship);
        if (at == null) return CrewGunRules.OWNER_FREE;
        long now = level.getGameTime();
        long[] o = owners.get(id);
        // code review r1 H1: a player's gun scope is looked at every tick (online players only); the TAOV controller scan is
        // kept OWNER_TICKS, only 2 while the crew lays this gun (a controller started then takes over within 2 ticks)
        if (scopeHeld(level, ship, at)) {
            if (o == null || o[1] != CrewGunRules.OWNER_HAND) CrewSeats.log("gun ship %d: owner %d", id, CrewGunRules.OWNER_HAND);
            owners.put(id, new long[]{now, CrewGunRules.OWNER_HAND, 0});
            return CrewGunRules.OWNER_HAND;
        }
        if (o != null && o[2] == 1 && now - o[0] < CrewGunRules.ownerCacheTicks(guns.containsKey(id))) return (int) o[1];
        int who = CrewGunRules.OWNER_FREE;
        Level yl = VsPhysics.shipLevel(level, ship);
        if (yl instanceof ServerLevel yard) {
            int t = ScopeTaovBridge.taovHold(yard, at);
            // TAOV's own AI / auto controller cannot be quieted from here: never taken over (OWNER_TAOV, unlike our AI)
            who = t == ScopeTaovBridge.TAOV_AI ? CrewGunRules.OWNER_TAOV : t == ScopeTaovBridge.TAOV_HELD ? CrewGunRules.OWNER_HAND : CrewGunRules.OWNER_FREE;
        }
        if (o == null || o[1] != who) CrewSeats.log("gun ship %d: owner %d", id, who);
        owners.put(id, new long[]{now, who, 1});            // {tick, owner, 1 = a TAOV scan result (cacheable)}
        return who;
    }

    /**
     * User 11-18: a campaign unit - its runtime tank table, or a unit bound to this ship id in the campaign's saved data (read
     * only: {@code DimensionDataStorage.get} never creates the data; no contact-id lookups, those could collide with a ship id).
     */
    static boolean campaignUnit(ServerLevel level, long id) {
        if (id <= 0) return false;
        if (com.yourname.radaraddon.campaign.CampaignGroundTanks.byShip(id) != null) return true;
        ServerLevel ow = level.getServer().overworld();
        com.yourname.radaraddon.campaign.CampaignSavedData d = ow.getDataStorage().get(com.yourname.radaraddon.campaign.CampaignSavedData::load, "radaraddon_campaign");
        return d != null && d.byShip(id) != null;
    }

    /**
     * A player lays this very mount by his own hands (they beat the crew): a TAOV-bridged scope claim, or (code review r1 M5) the
     * gun scope occupied alone - the optical scope fires by redstone without a claim.
     */
    private static boolean scopeHeld(ServerLevel level, Object ship, BlockPos mountYard) {
        Level yl = VsPhysics.shipLevel(level, ship);
        if (CannonScopeOccupancy.occupant(level, mountYard) != null) return true;
        if (yl instanceof ServerLevel yard && yard != level && CannonScopeOccupancy.occupant(yard, mountYard) != null) return true;
        String dim = CannonScopeAttachments.dimKey(yl == null ? level : yl);
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            ScopeTaovBridge.Claim c = ScopeTaovBridge.claimForPlayer(p.getUUID());
            if (c != null && mountYard.equals(c.mount()) && dim.equals(c.dimKey())) return true;
        }
        return false;
    }

    @Nullable
    @Override
    public Vec3 sightLocal(ServerLevel level, Object ship) {
        Gun g = gun(level, ship);
        if (g == null) return null;
        // CREW-P3S card 3.1: a T0 scope on the mount - the sight is its eyepiece (the scope's own eye point, to shipyard coordinates)
        CrewGunOptics o = optics(level, ship);
        if (o != null && o.present()) {
            Vec3 eye = eyepieceLocal(level, ship, g.mountYard);
            if (eye != null) {
                eyeMissLogged.remove(VsPhysics.shipId(ship));
                return eye;
            }
            if (eyeMissLogged.add(VsPhysics.shipId(ship))) {
                CrewSeats.log("gun ship %d: scope eyepiece unreadable - sight at the trunnion + %.1f", VsPhysics.shipId(ship), SIGHT_UP);
            }
        }
        double[] t = g.mount.trunnionWorld();
        if (t == null) return null;
        Vec3 local = VsPhysics.pointToLocal(ship, new Vec3(t[0], t[1], t[2]), false);
        return local == null ? null : local.add(0, SIGHT_UP, 0);
    }

    /**
     * CREW-P3S: the T0 scope's eyepiece in ship-local (shipyard) coordinates - {@link CannonScopeAttachments#eyeWorldOnPoce} on
     * the mount's gun entity along its world bore (as {@link CannonScopeAim#sample}), back through the ship. Null if unreadable.
     */
    @Nullable
    static Vec3 eyepieceLocal(ServerLevel level, Object ship, BlockPos mountYard) {
        Level yl = VsPhysics.shipLevel(level, ship);
        if (!(yl instanceof ServerLevel yard)) return null;
        CannonScopeAttachments.Attachment att = CannonScopeAttachments.peek(yard, mountYard);
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(ExistingBlockEntities.get(yard, mountYard));
        if (att == null || poce == null || !poce.isAlive()) return null;
        Vec3 look = CannonScopeAim.worldLookFromPoce(poce, 1f, ship);
        Vec3 eye = CannonScopeAttachments.eyeWorldOnPoce(poce, att.side(), 1f, look);
        if (eye == null || !Double.isFinite(eye.x + eye.y + eye.z) || !CrewRules.inWorld(eye.x, eye.z)) return null;   // TK-018 #10
        Vec3 local = VsPhysics.pointToLocal(ship, eye, false);
        return local == null || !Double.isFinite(local.x + local.y + local.z) ? null : local;
    }

    /**
     * CREW-P3S (card 3.1 back end): the T0 scope hung on this mount - its item's {@code CannonScope{DefaultMag, MaxMag, Reticle,
     * RangeZero}} and side (clamped by {@link CrewGunOptics}), the gun entity's id and pitch range and the breech round's
     * ballistics (the last round seen while the breech is empty). Read-only (no {@link GroundTurretMount}); cached 20 ticks: a
     * scope taken off / flipped shows within that (review L2'). Null = no mount.
     */
    @Nullable
    @Override
    public CrewGunOptics optics(ServerLevel level, Object ship) {
        long id = VsPhysics.shipId(ship), now = level.getGameTime();
        CrewGunOptics o = optics.fresh(id, now);
        if (o != null) return o;
        BlockPos at = mountAt(level, ship);
        Level yl = VsPhysics.shipLevel(level, ship);
        if (at == null || !(yl instanceof ServerLevel yard)) {
            optics.forget(id);
            return null;
        }
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(ExistingBlockEntities.get(yard, at));
        boolean alive = poce != null && poce.isAlive();
        int poceId = alive ? poce.getId() : -1;
        float pMin = alive ? -poce.maximumDepression() : Float.NaN, pMax = alive ? poce.maximumElevation() : Float.NaN;
        CrewGunOptics last = optics.last(id);
        float charge = last == null ? CrewGunOptics.CHARGE_DEFAULT : last.charge(), gravity = last == null ? CrewGunOptics.GRAVITY_DEFAULT : last.gravity(),
                drag = last == null ? CrewGunOptics.DRAG_DEFAULT : last.drag();
        boolean quadratic = last != null && last.quadratic();
        if (alive) {
            try {
                MunitionLoadout load = MunitionProbe.probeFromPoce(at, poce);
                if (load != null && (!MunitionProbe.isVacant(load) || last == null)) {
                    charge = (float) load.charge();
                    gravity = (float) load.gravity();
                    drag = (float) load.cd();
                    quadratic = load.quadraticDrag();
                }
            } catch (RuntimeException | LinkageError ex) {
                if (loadMissLogged.add(id)) CrewSeats.log("gun ship %d: breech round unreadable for the mil table (%s) - default ballistics", id, ex);
            }
        }
        CannonScopeAttachments.Attachment att = CannonScopeAttachments.peek(yard, at);
        if (att == null || att.isEmpty()) {
            o = new CrewGunOptics(false, "", CrewGunOptics.MAG_MIN, CrewGunOptics.MAG_MIN, 0, poceId, 1, pMin, pMax, charge, gravity, drag, quadratic);
        } else {
            CannonScopeSettings.Data d = CannonScopeSettings.read(att.stack());
            o = new CrewGunOptics(true, d.reticle(), d.maxMag(), d.defaultMag(), CannonScopeSettings.readRangeZero(att.stack()), poceId, att.side(),
                    pMin, pMax, charge, gravity, drag, quadratic);
        }
        optics.put(id, o, now);
        return o;
    }

    @Override
    public void aim(ServerLevel level, Object ship, Vec3 worldPoint, long tick) {
        if (!CrewGunRules.mayWrite(takenAt.getOrDefault(VsPhysics.shipId(ship), Long.MIN_VALUE), tick)) return;   // the takeover tick
        Gun g = gun(level, ship);
        if (g == null) return;
        g.gunnery.aimAt(new double[]{worldPoint.x, worldPoint.y, worldPoint.z}, new double[3], 1.5);
        g.gunnery.tick();
    }

    @Override
    public boolean fire(ServerLevel level, Object ship, long tick) {
        long id = VsPhysics.shipId(ship);
        if (!CrewGunRules.mayWrite(takenAt.getOrDefault(id, Long.MIN_VALUE), tick)) return false;
        Gun g = gun(level, ship);
        if (g == null || !g.gunnery.fire()) return false;
        // code review r2 H2: a shot the crew did not push in was the AI's (in the breech when the gun was taken) - it costs the
        // AI's magazine, so sitting down / getting up over and over never fires more than that magazine holds
        if (!g.port.takeOwnShot()) {
            GroundGunEntry ai = GroundGunRegistry.get(id);
            if (ai != null) ai.gunnery().chargeRound();
            CrewSeats.log("gun ship %d: fired a round the crew did not load%s", id, ai == null ? "" : " - charged to the AI's magazine (" + ai.gunnery().ammo() + " left)");
        }
        return true;
    }

    @Override
    public void he(ServerLevel level, Object ship, boolean he) {
        Gun g = gun(level, ship);
        if (g == null) return;
        g.he = he;
        g.gunnery.loadHe(he);
    }

    @Override
    public CrewGunReadout readout(ServerLevel level, Object ship) {
        Gun g = gun(level, ship);
        if (g == null) return CrewGunReadout.NONE;
        boolean loaded = g.gunnery.loaded();
        boolean laid = g.gunnery.aimError() <= g.gunnery.errLimit();
        int[] n = CrewAmmoStore.counts((ServerLevel) VsPhysics.shipLevel(level, ship), ship, level.getGameTime(), false);
        return new CrewGunReadout(laid, loaded, g.port.lastShotKind() == CrewAmmoRules.HE,
                CrewGunRules.reason(g.gunnery.ready() ? "" : g.gunnery.blockReason(), loaded, g.he, n[0], n[1], n[2]));
    }

    /**
     * User 11-18 Q9: the crew holds this gun this tick - the AI's side stays quiet (GroundGunHold lease, renewed every tick).
     * The first tick of a hold also stops the mount: the AI's last interface speeds would otherwise keep running, its port no
     * longer rewrites them.
     */
    @Override
    public void take(ServerLevel level, Object ship, long tick) {
        long id = VsPhysics.shipId(ship);
        GroundGunHold.hold(id, tick);
        Long at = takenAt.get(id);
        if (at == null) {                                    // the takeover tick: the lease only, nothing written (single writer)
            takenAt.put(id, tick);
            CrewSeats.log("gun ship %d: crew takes the gun at t=%d (AI quiet from the next tick)", id, tick);
            return;
        }
        if (at != tick - 1) return;
        Gun g = gun(level, ship);                            // the next tick: stop what the previous writer left running
        if (g != null) {
            g.gunnery.hold();
            g.mount.idle();
            CrewSeats.log("gun ship %d: crew holds the gun (AI quiet, mount stopped)", id);
        }
    }

    /** The crew no longer holds the gun: the AI (where there is one) lays it again from the next tick. */
    @Override
    public void letGo(ServerLevel level, Object ship, long tick) {
        long id = VsPhysics.shipId(ship);
        takenAt.remove(id);
        GroundGunHold.release(id);
    }

    @Override
    public void release(ServerLevel level, Object ship, long tick, boolean stopMount) {
        Gun g = guns.remove(VsPhysics.shipId(ship));
        if (g == null || !stopMount) return;                 // taken over: drop the fire control, write nothing
        g.gunnery.hold();
        g.mount.idle();
    }

    @Override
    public void forget(long shipId) {
        GroundGunHold.release(shipId);
        takenAt.remove(shipId);
        guns.remove(shipId);
        missedAt.remove(shipId);
        mounts.remove(shipId);
        owners.remove(shipId);
        optics.forget(shipId);
        eyeMissLogged.remove(shipId);
        loadMissLogged.remove(shipId);
    }

    @Override
    public void clear() {
        GroundGunHold.clear();
        takenAt.clear();
        guns.clear();
        missedAt.clear();
        mounts.clear();
        owners.clear();
        optics.clear();
        eyeMissLogged.clear();
        loadMissLogged.clear();
    }
}
