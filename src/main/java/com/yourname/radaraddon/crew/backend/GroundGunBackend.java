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
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.cannon.ScopeTaovBridge;
import com.yourname.radaraddon.crew.CrewAmmoRules;
import com.yourname.radaraddon.crew.CrewAmmoStore;
import com.yourname.radaraddon.crew.CrewGun;
import com.yourname.radaraddon.crew.CrewGunBackend;
import com.yourname.radaraddon.crew.CrewGunOptics;
import com.yourname.radaraddon.crew.CrewGunReadout;
import com.yourname.radaraddon.crew.CrewGunRules;
import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.crew.CrewSightRules;
import com.yourname.radaraddon.firecontrol.MunitionLoadout;
import com.yourname.radaraddon.firecontrol.MunitionProbe;
import com.yourname.radaraddon.ai.ground.gun.GroundTurretPort;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.HashMap;
import java.util.Map;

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
 * cached 20 ticks; the crew never occupies the scope, review B1 (b')); those reads are {@link CrewScopeRead}, shared with the
 * test bench. This class is not compiled on the bench (no TAOV there: it records instead).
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
        final int gunEntity;
        boolean he;
        double[] bal;
        long balAt = Long.MIN_VALUE / 2;

        Gun(GroundTurretMount mount, CrewAmmoPort port, GroundGunnery gunnery, BlockPos mountYard) {
            this.mount = mount;
            this.port = port;
            this.gunnery = gunnery;
            this.mountYard = mountYard;
            var entity=mount.gun();
            this.gunEntity=entity==null?-1:entity.getId();
        }
    }

    private final BlockPos fixedMount;
    public GroundGunBackend() { this(null); }
    public GroundGunBackend(BlockPos mount) { fixedMount=mount; }
    public boolean directCrewControl() { return true; }
    public boolean simpleAmmo(ServerLevel level,Object ship) { return automaticFire(level,ship); }
    public boolean automaticFire(ServerLevel level,Object ship) {
        var o=optics(level,ship);
        return o!=null && level.getEntity(o.poceId()) instanceof PitchOrientedContraptionEntity p
            && p.getContraption() instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
    }
    @Override public java.util.List<com.yourname.radaraddon.crew.CrewWeaponMount> weapons(ServerLevel level,Object ship) {
        var out=new java.util.ArrayList<com.yourname.radaraddon.crew.CrewWeaponMount>();
        com.yourname.radaraddon.crew.CrewShipScan.forEach(level,ship,be->{
            if(!(be instanceof com.simibubi.create.content.contraptions.IControlContraption)
                && !(be instanceof rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity)
                && !(be instanceof rbasamoyai.createbigcannons.cannon_control.fixed_cannon_mount.FixedCannonMountBlockEntity)) return;
            if(com.yourname.radaraddon.turret.TurretFrames.ringAt(level,be.getBlockPos())!=null || !GroundTaovTurret.isAssembled(level,be.getBlockPos())) return;
            if(com.yourname.radaraddon.ordnance.OrdinancePlatform.missileOnly(be)) return;
            out.add(new com.yourname.radaraddon.crew.CrewWeaponMount(com.yourname.radaraddon.crew.CrewWeaponMount.id("ground_mount",be.getBlockPos()),be.getBlockState().getBlock().getName(),be.getBlockPos(),new GroundGunBackend(be.getBlockPos())));
        });
        out.sort(java.util.Comparator.comparing(com.yourname.radaraddon.crew.CrewWeaponMount::position));
        return out;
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
    /** CREW-P3S: the T0 scope reads (optics cached 20 ticks per ship; forget / clear drop them, TK-018 #1). */
    private final CrewScopeRead scope = new CrewScopeRead();

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent e) {
        e.enqueueWork(() -> {
            GroundGunBackend b = new GroundGunBackend();
            INSTANCE = b;
            CrewGun.register(b, PRIORITY);
        });
    }

    /** LOADER-OPEN-1 r2: an open autoloader's loading window holds this mount's elevation - the crew does not lay it then. */
    private static boolean loading(ServerLevel level, Object ship, Gun g) {
        Level yl = VsPhysics.shipLevel(level, ship);
        return yl instanceof ServerLevel yard && CrewAutoloaderBlockEntity.windowOn(CrewLoadGunMount.gunAt(yard, g.mountYard));
    }

    /** LOADER-OPEN-1: the registered back end (the open autoloader reads whether the crew holds a mount's gun). */
    private static volatile GroundGunBackend INSTANCE;

    /**
     * LOADER-OPEN-1 (card 3.3): who has the elevation of the CBC mount at {@code mountYard} ({@code ship} null: on the ground),
     * from the same reads as {@link #owner} - a player's gun scope ({@link CrewScopeRead#handHeld}), a TAOV controller linked
     * to the mount ({@link ScopeTaovBridge#taovHold}: AI / auto, a player's, or unreadable = running), a campaign unit, our AI
     * on the ship, the crew's own fire control on this mount - as {@link CrewAutoloaderRules#loadOwner}. Not cached: the
     * autoloader asks every {@link CrewAutoloaderRules#OWNER_EVERY} ticks while bound.
     */
    static int loadOwner(ServerLevel level, @Nullable Object ship, BlockPos mountYard) {
        Level yl = VsPhysics.shipLevel(level, ship);
        boolean hand = CrewScopeRead.handHeld(level, ship, mountYard);
        boolean taov = !(yl instanceof ServerLevel yard) || ScopeTaovBridge.taovHold(yard, mountYard) != ScopeTaovBridge.TAOV_FREE;
        long id = ship == null ? Long.MIN_VALUE : VsPhysics.shipId(ship);
        boolean campaign = ship != null && campaignUnit(level, id);
        boolean ai = ship != null && (GroundPilots.pilot(id) != null || GroundGunRegistry.get(id) != null);
        GroundGunBackend b = INSTANCE;
        Gun g = b == null || ship == null ? null : b.guns.get(id);
        boolean crew = g != null && g.mountYard.equals(mountYard) || CrewGun.crewOwnsMount(level,mountYard);
        return CrewAutoloaderRules.loadOwner(hand, taov, campaign, ai, crew);
    }

    /** The mount's shipyard position, found read-only (no GroundTurretMount); null = none (looked at again after MISS_RETRY). */
    @Nullable
    BlockPos mountAt(ServerLevel level, Object ship) {
        if(fixedMount!=null) return CrewWeaponMounts.block(level,ship,fixedMount)!=null && GroundTaovTurret.isAssembled(level,fixedMount)?fixedMount:null;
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
        if (g != null && g.mountYard.equals(at)) {
            var entity=g.mount.gun();
            if(entity!=null && entity.getId()==g.gunEntity) return g;
        }
        // user 11-18 Q9: the crew's own port / fire control keep driving while GroundGunHold quiets the AI's
        GroundTurretMount mount = new GroundTurretMount(level, id, at, 24.0).crewOwned();
        Level yl = VsPhysics.shipLevel(level, ship);
        // LOADER-OPEN-1 invariant 5: an open autoloader bound to this mount's gun - the crew's timed loading is off
        CrewAmmoPort port = new CrewAmmoPort(level, mount, () -> yl instanceof ServerLevel yard
                && CrewAutoloaderBlockEntity.servesGun(CrewLoadGunMount.gunAt(yard, at)));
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
        return new GroundGunSpec(24.0, 6.0, -30.0, SPEC_ELEV_MAX, new double[]{-30.0}, 5, 0.0, 150, SPEC_MUZZLE, SPEC_GRAVITY, SPEC_DRAG,
                SPEC_QUADRATIC, SPEC_FLIGHT_TICKS, spawn, Integer.MAX_VALUE);
    }

    /** The crew gun's ballistics (P3; named for SCOPE-M1's max range, values unchanged). */
    static final double SPEC_MUZZLE = 8.0, SPEC_GRAVITY = -0.05, SPEC_DRAG = 0.01, SPEC_ELEV_MAX = 30.0;
    static final boolean SPEC_QUADRATIC = true;
    static final int SPEC_FLIGHT_TICKS = 200;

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
        if (CrewScopeRead.handHeld(level, ship, at)) {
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
        return CrewCampaignUnits.campaignUnit(level, id);           // CREW-P3T: shared with the turret back end, unchanged
    }

    @Nullable
    @Override
    public Vec3 sightLocal(ServerLevel level, Object ship) {
        Gun g = gun(level, ship);
        if (g == null) return null;
        // CREW-P3S card 3.1: a T0 scope on the mount - the sight is its eyepiece (unreadable: logged once, trunnion + 0.8)
        Vec3 eye = scope.eyepiece(level, ship, g.mountYard, optics(level, ship));
        if (eye != null) return eye;
        double[] t = g.mount.trunnionWorld();
        if (t == null) return null;
        Vec3 local = VsPhysics.pointToLocal(ship, new Vec3(t[0], t[1], t[2]), false);
        return local == null ? null : local.add(0, SIGHT_UP, 0);
    }

    /** CREW-P3S (card 3.1 back end): the T0 scope hung on this mount ({@link CrewScopeRead#optics}). Null = no mount. */
    @Nullable
    @Override
    public CrewGunOptics optics(ServerLevel level, Object ship) {
        return scope.optics(level, ship, mountAt(level, ship));
    }

    /** CREW-P3S user 11-18 (card 3.4, Z1): the zero of the T0 scope on this mount ({@link CrewScopeRead#setZero}). */
    @Override
    public boolean zero(ServerLevel level, Object ship, int rangeZero) {
        return scope.setZero(level, ship, mountAt(level, ship), rangeZero);
    }

    /** CREW-P3S user 11-18 (card 3.4, Z2): the T0 scope item in a hand ({@link CrewScopeRead#setHandZero}). */
    @Override
    public boolean zeroHand(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.InteractionHand hand, int rangeZero) {
        return CrewScopeRead.setHandZero(player, hand, rangeZero);
    }

    @Override
    public void aim(ServerLevel level, Object ship, Vec3 worldPoint, long tick) {
        aim(level, ship, worldPoint, new double[3], tick);
    }

    /**
     * SCOPE-M1 (card 3.3, CREW 3.7.1 #2a): lay on a point moving at {@code velMps} (world, blocks/s = m/s) - the fire control
     * leads it by the time of flight (GroundGunnery.solve; the hull's own velocity goes in separately as gunVel). A zero
     * velocity is exactly P3's aim (same call). The takeover-tick guard and the gunnery tick stay as they were.
     */
    @Override
    public void aim(ServerLevel level, Object ship, Vec3 worldPoint, double[] velMps, long tick) {
        if (!CrewGunRules.mayWrite(takenAt.getOrDefault(VsPhysics.shipId(ship), Long.MIN_VALUE), tick)) return;   // the takeover tick
        Gun g = gun(level, ship);
        if (g == null || loading(level, ship, g)) return;
        double[] v = velMps == null || velMps.length < 3 ? new double[3] : new double[]{velMps[0], velMps[1], velMps[2]};
        ballistics(g, tick, VsPhysics.shipId(ship));
        g.gunnery.aimAt(new double[]{worldPoint.x, worldPoint.y, worldPoint.z}, v, 1.5);
        g.gunnery.tick();
    }

    private boolean probeWarned;

    /**
     * CREW 11-19 ("rounds go high"): lay with the breech round's own ballistics - CBC fires at chargesUsed b/t with the
     * shell's gravity / drag ({@link MunitionProbe#probeFromPoce}, as TurretGunBackend). Nothing readable yet: the mount's
     * own registry spec stays (no override), the last read round is kept while the bore is between rounds.
     */
    void ballistics(Gun g, long tick, long id) {
        if (tick - g.balAt < TurretGunBackend.BAL_EVERY) return;
        g.balAt = tick;
        double[] probe = null;
        try {
            PitchOrientedContraptionEntity poce = g.mount.gun();
            if (poce != null && g.mount.bore() == GroundTurretPort.BORE_READY) {
                MunitionLoadout l = MunitionProbe.probeFromPoce(g.mountYard, poce);
                if (l != null && !MunitionProbe.isVacant(l)) probe = new double[]{l.charge(), l.gravity(), l.cd(), l.quadraticDrag() ? 1 : 0};
            }
        } catch (RuntimeException | LinkageError ex) {
            if (!probeWarned) {
                probeWarned = true;
                CrewSeats.log("gun ship %d: the breech round's ballistics unreadable (%s) - the mount's spec kept", id, ex);
            }
        }
        double[] use = CrewSightRules.ballistics(probe, g.bal, null);
        if (use != null && CrewSightRules.ballisticsChanged(use, g.bal)) {
            CrewSeats.log("gun ship %d: fire control ballistics from the breech round - muzzle %.2f b/t, gravity %.3f, drag %.4f %s", id,
                    use[0], use[1], use[2], use[3] != 0 ? "quadratic" : "linear");
            g.gunnery.ballistics(use[0], use[1], use[2], use[3] != 0);
            g.bal = use;
        }
    }

    /** SCOPE-M1 (3.7 #8c): the mount the crew lays - this ship's mount while the crew's fire control is on it. */
    @Nullable
    @Override
    public BlockPos heldMount(ServerLevel level, Object ship) {
        Gun g = guns.get(VsPhysics.shipId(ship));
        return g == null ? null : g.mountYard;
    }

    /** SCOPE-M1 (review B1): {@link #spec}'s ballistics never change - integrated once (≈ 510 blocks). */
    private static final double MAX_RANGE = com.yourname.radaraddon.crew.CrewLaser.maxRange(SPEC_MUZZLE, SPEC_GRAVITY, SPEC_DRAG,
            SPEC_QUADRATIC, SPEC_ELEV_MAX, SPEC_FLIGHT_TICKS);

    @Override
    public double maxRange(ServerLevel level, Object ship) {
        return MAX_RANGE;
    }

    @Override
    public boolean fire(ServerLevel level, Object ship, long tick) {
        long id = VsPhysics.shipId(ship);
        if (!CrewGunRules.mayWrite(takenAt.getOrDefault(id, Long.MIN_VALUE), tick)) return false;
        Gun g = gun(level, ship);
        if (g == null || !g.gunnery.fire()) return false;
        CrewAutoloaderBlockEntity.onProjectileShot(g.mount.gun());
        // code review r2 H2: a shot the crew did not push in was the AI's (in the breech when the gun was taken) - it costs the
        // AI's magazine, so sitting down / getting up over and over never fires more than that magazine holds
        if (!g.port.takeOwnShot()) {
            GroundGunEntry ai = GroundGunRegistry.get(id);
            if (ai != null) ai.gunnery().chargeRound();
            CrewSeats.log("gun ship %d: fired a round the crew did not load%s", id, ai == null ? "" : " - charged to the AI's magazine (" + ai.gunnery().ammo() + " left)");
        }
        return true;
    }

    @Nullable
    private PitchOrientedContraptionEntity ammoGun(ServerLevel level, Object ship) {
        var at = mountAt(level, ship);
        Level yl = VsPhysics.shipLevel(level, ship);
        Object gun = at == null || !(yl instanceof ServerLevel yard) ? null : CrewLoadGunMount.gunAt(yard, at);
        return gun instanceof PitchOrientedContraptionEntity poce ? poce : null;
    }

    @Override
    public boolean supportsAmmoSelection(ServerLevel level, Object ship) {
        var p = ammoGun(level, ship);
        return CrewQfBreech.of(p) != null;
    }

    @Override
    public boolean selectedHe(ServerLevel level, Object ship) {
        var al = CrewAutoloaderBlockEntity.forGun(ammoGun(level, ship));
        Gun g = guns.get(VsPhysics.shipId(ship));
        return al != null ? al.selectedHe() : g != null && g.he;
    }

    @Override
    public boolean ammoLocked(ServerLevel level, Object ship) {
        var p = ammoGun(level, ship);
        if (p == null) return true;
        var al = CrewAutoloaderBlockEntity.forGun(p);
        int bore = CrewQfBreech.bore(CrewQfBreech.of(p));
        return (al != null && al.ammoLocked()) || bore != GroundTurretPort.BORE_EMPTY;
    }

    @Override
    public void he(ServerLevel level, Object ship, boolean he) {
        if (ammoLocked(level, ship)) return;
        Gun g = gun(level, ship);
        if (g == null) return;
        var al = CrewAutoloaderBlockEntity.forGun(g.mount.gun());
        if (al != null && !al.chooseHe(he)) return;
        g.he = he;
        g.gunnery.loadHe(he);
    }

    @Override
    public double aimErrorDeg(ServerLevel level, Object ship) {
        Gun g = gun(level, ship);
        return g == null ? Double.NaN : g.gunnery.aimError();
    }

    @Override
    public boolean pitchHeld(ServerLevel level, Object ship) {
        Gun g = gun(level, ship);
        return g != null && loading(level, ship, g);
    }

    @Override
    public CrewGunReadout readout(ServerLevel level, Object ship) {
        Gun g = gun(level, ship);
        if (g == null) return CrewGunReadout.NONE;
        boolean loaded = g.gunnery.loaded();
        boolean laid = g.gunnery.aimError() <= g.gunnery.errLimit();
        int[] n = CrewAmmoStore.counts((ServerLevel) VsPhysics.shipLevel(level, ship), ship, level.getGameTime(), false);
        return new CrewGunReadout(laid, loaded, g.port.lastShotKind() == CrewAmmoRules.HE,
                CrewGunRules.reason(g.gunnery.ready() ? "" : g.gunnery.blockReason(), loaded, g.he, n[0], n[1], n[2]),
                CrewAmmoRules.chambered(loaded, g.port.lastShotKind()) != CrewAmmoRules.NONE);   // SCOPE-M1 review R2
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
        Gun g = stopMount?guns.get(VsPhysics.shipId(ship)):guns.remove(VsPhysics.shipId(ship));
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
        scope.forget(shipId);
    }

    @Override
    public void clear() {
        GroundGunHold.clear();
        takenAt.clear();
        guns.clear();
        missedAt.clear();
        mounts.clear();
        owners.clear();
        scope.clear();
    }
}
