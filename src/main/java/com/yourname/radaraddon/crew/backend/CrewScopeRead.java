package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.cannon.CannonScopeOccupancy;
import com.yourname.radaraddon.cannon.CannonScopeSettings;
import com.yourname.radaraddon.cannon.ModernScopeEye;
import com.yourname.radaraddon.cannon.ScopeTaovBridge;
import com.yourname.radaraddon.block.entity.ModernCannonScopeBlockEntity;
import com.yourname.radaraddon.crew.CrewScopePick;
import com.yourname.radaraddon.crew.CrewGunOptics;
import com.yourname.radaraddon.crew.CrewGunOpticsCache;
import com.yourname.radaraddon.crew.CrewRules;
import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.firecontrol.MunitionLoadout;
import com.yourname.radaraddon.firecontrol.MunitionProbe;
import com.yourname.radaraddon.item.CannonScopeItem;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * CREW-P3S: the T0 gun scope reads of a crew gun on a CBC cannon mount, for any back end that lays one (GroundGunBackend; the
 * container bench's recording back end, card 4.2: "real CannonScopeAttachments / CannonScopeOccupancy, the gun still the
 * recording one") - the optics (item settings, side, gun entity, pitch range, breech ballistics), the eyepiece (the sight point)
 * and whether a player holds the scope by hand. Imports neither the ground AI nor TAOV (cannon.* / firecontrol.* / CBC only;
 * {@code test_crew_rules.py} layer contract). Read-only: the crew never occupies the scope (review B1 (b')). One per back end:
 * the per-ship cache and the once-logged sets go in {@link #forget} / {@link #clear} (TK-018 #1). Server thread. Top-level.
 */
public final class CrewScopeRead {
    /** CREW-P3S: the T0 scope / gun data per ship (card 3.1 back end: 20 ticks). */
    private final CrewGunOpticsCache optics = new CrewGunOpticsCache();
    /** Ships whose scope eyepiece could not be read (logged once: the back end's own sight point is used). */
    private final Set<Long> eyeMissLogged = new HashSet<>();
    /** Ships whose breech round could not be read (logged once). */
    private final Set<Long> loadMissLogged = new HashSet<>();
    /** SCOPE-M1 (3.7 #9a): the mount each ship's cached optics were read for (another mount: read again). */
    private final Map<Long, BlockPos> readFor = new HashMap<>();

    /**
     * The T0 scope hung on the mount at {@code at} (shipyard) - its item's {@code CannonScope{DefaultMag, MaxMag, Reticle,
     * RangeZero}} and side (clamped by {@link CrewGunOptics}), the gun entity's id and pitch range and the breech round's
     * ballistics (the last round seen while the breech is empty). Cached 20 ticks: a scope taken off / flipped shows within that
     * (review L2'). Null = no mount ({@code at} null), the cache for the ship dropped.
     */
    @Nullable
    public CrewGunOptics optics(ServerLevel level, Object ship, @Nullable BlockPos at) {
        long id = VsPhysics.shipId(ship), now = level.getGameTime();
        if (at != null && !at.equals(readFor.get(id))) optics.stale(id);       // SCOPE-M1: keyed by ship + mount (3.7 #9a)
        CrewGunOptics o = optics.fresh(id, now);
        if (o != null) return o;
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
        ModernCannonScopeBlockEntity modern = modernFor(yard, ship, at);
        int kind = CrewScopePick.choose(modern == null ? CrewGunOptics.KIND_NONE : modernKind(modern), att != null && !att.isEmpty());
        readFor.put(id, at.immutable());
        if (kind >= CrewGunOptics.KIND_M1_DAY) {
            // SCOPE-M1 card 3.1.4: a modern scope block bound to this mount - the M1 sight (3x / 10x, eyepiece offsets on the gun)
            o = new CrewGunOptics(true, M1_RETICLE, CrewGunOptics.M1_NARROW, CrewGunOptics.M1_WIDE, 0, poceId, 1, pMin, pMax,
                    charge, gravity, drag, quadratic, kind, modern.camSide(), modern.camFwd());
        } else if (att == null || att.isEmpty()) {
            o = new CrewGunOptics(false, "", CrewGunOptics.MAG_MIN, CrewGunOptics.MAG_MIN, 0, poceId, 1, pMin, pMax, charge, gravity, drag, quadratic);
        } else {
            CannonScopeSettings.Data d = CannonScopeSettings.read(att.stack());
            o = new CrewGunOptics(true, d.reticle(), d.maxMag(), d.defaultMag(), CannonScopeSettings.readRangeZero(att.stack()), poceId, att.side(),
                    pMin, pMax, charge, gravity, drag, quadratic);
        }
        optics.put(id, o, now);
        return o;
    }

    /** SCOPE-M1: the M1 sight's reticle id (drawn by the crew sight's own M1 HUD, card 3.4). */
    public static final String M1_RETICLE = "us_m1_gps";

    /**
     * SCOPE-M1 (card 3.1.4, 3.7 #9a / #9b): the modern scope block bound to the mount at {@code at} among the ship's existing
     * block entities (loaded chunks only, no getBlockEntity probing - TK-018 #12; once per optics read, i.e. ≤ every 20 ticks),
     * not a weapon station's; several: the lowest position ({@link CrewScopePick}). Null if none.
     */
    @Nullable
    static ModernCannonScopeBlockEntity modernFor(ServerLevel yard, Object ship, BlockPos at) {
        net.minecraft.world.phys.AABB b = VsPhysics.localBounds(ship);
        if (b == null || at == null) return null;
        ModernCannonScopeBlockEntity[] best = new ModernCannonScopeBlockEntity[1];
        java.util.List<ModernCannonScopeBlockEntity> loose = new java.util.ArrayList<>();
        java.util.List<BlockPos> mounts = new java.util.ArrayList<>();
        ExistingBlockEntities.forEachBox(yard, (int) Math.floor(b.minX), (int) Math.floor(b.minY), (int) Math.floor(b.minZ),
                (int) Math.floor(b.maxX), (int) Math.floor(b.maxY), (int) Math.floor(b.maxZ), be -> {
                    if (CannonScopeAim.isScopeMount(be)) mounts.add(be.getBlockPos().immutable());
                    if (!(be instanceof ModernCannonScopeBlockEntity m) || m.isRemoved()) return;
                    if (m.mountPos() == null && !m.rcws()) {
                        loose.add(m);
                        return;
                    }
                    if (!CrewScopePick.counts(at.equals(m.mountPos()), m.rcws())) return;
                    BlockPos p = m.getBlockPos(), q = best[0] == null ? null : best[0].getBlockPos();
                    if (q == null || CrewScopePick.before(p.getX(), p.getY(), p.getZ(), q.getX(), q.getY(), q.getZ())) best[0] = m;
                });
        if (best[0] != null || loose.isEmpty()) return best[0];
        // user 11-19 ("自动识别炮镜位置"): an unbound scope (a saved build; or placed before its gun / before trunnions could be
        // bound) is the crew's for the mount it would auto-bind to - and is bound to it now (the scope's own Mount keys)
        int[][] mm = new int[mounts.size()][];
        for (int i = 0; i < mm.length; i++) mm[i] = new int[]{mounts.get(i).getX(), mounts.get(i).getY(), mounts.get(i).getZ()};
        ModernCannonScopeBlockEntity pick = null;
        for (ModernCannonScopeBlockEntity m : loose) {
            BlockPos p = m.getBlockPos();
            int i = CrewScopePick.bindTarget(new int[]{p.getX(), p.getY(), p.getZ()}, mm, ModernCannonScopeBlockEntity.BIND_RADIUS);
            if (!CrewScopePick.countsUnbound(false, false, i >= 0 && mounts.get(i).equals(at))) continue;
            BlockPos q = pick == null ? null : pick.getBlockPos();
            if (q == null || CrewScopePick.before(p.getX(), p.getY(), p.getZ(), q.getX(), q.getY(), q.getZ())) pick = m;
        }
        if (pick != null) {
            pick.setMount(at);
            CrewSeats.log("modern scope %s had no gun bound - bound to the gun at %s (the nearest in reach; crew sight, user 11-19)",
                    pick.getBlockPos().toShortString(), at.toShortString());
        }
        return pick;
    }

    static int modernKind(ModernCannonScopeBlockEntity m) {
        net.minecraft.resources.ResourceLocation key = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(m.getBlockState().getBlock());
        return key == null ? CrewGunOptics.KIND_NONE : CrewScopePick.kindOfId(key.getPath());
    }

    /**
     * CREW-P3S card 3.1: the sight point when a T0 scope hangs on the mount ({@code o} present) - its eyepiece in shipyard
     * coordinates. Null without a scope, or when the eyepiece cannot be read (logged once per ship; the back end then uses its
     * own sight point).
     */
    @Nullable
    public Vec3 eyepiece(ServerLevel level, Object ship, BlockPos mountYard, @Nullable CrewGunOptics o) {
        if (o == null || !o.present()) return null;
        long id = VsPhysics.shipId(ship);
        Vec3 eye = o.m1() ? modernEyeLocal(level, ship, mountYard, o.camSide(), o.camFwd()) : eyepieceLocal(level, ship, mountYard);
        if (eye != null) {
            eyeMissLogged.remove(id);
            return eye;
        }
        if (eyeMissLogged.add(id)) CrewSeats.log("gun ship %d: scope eyepiece unreadable - the sight falls back to the back end's own point", id);
        return null;
    }

    /**
     * The T0 scope's eyepiece in ship-local (shipyard) coordinates - {@link CannonScopeAttachments#eyeWorldOnPoce} on the mount's
     * gun entity along its world bore (as {@link CannonScopeAim#sample}), back through the ship. Null if unreadable.
     */
    @Nullable
    public static Vec3 eyepieceLocal(ServerLevel level, Object ship, BlockPos mountYard) {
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
     * SCOPE-M1 (card 3.7 #9c): a modern scope's eyepiece in ship-local (shipyard) coordinates - {@link ModernScopeEye} on the
     * mount's gun entity (its own frame is the shipyard on a ship; in the world it is taken back through the ship). Null if
     * unreadable.
     */
    @Nullable
    public static Vec3 modernEyeLocal(ServerLevel level, Object ship, BlockPos mountYard, int camSide, int camFwd) {
        Level yl = VsPhysics.shipLevel(level, ship);
        if (!(yl instanceof ServerLevel yard)) return null;
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(ExistingBlockEntities.get(yard, mountYard));
        Vec3 eye = ModernScopeEye.inGunFrame(poce, camSide, camFwd, 1f);
        if (eye == null) return null;
        if (CannonScopeAttachments.looksShipyard(eye)) return eye;
        if (!CrewRules.inWorld(eye.x, eye.z)) return null;                                     // TK-018 #10
        Vec3 local = VsPhysics.pointToLocal(ship, eye, false);
        return local == null || !Double.isFinite(local.x + local.y + local.z) ? null : local;
    }

    /**
     * A player lays this very mount by his own hands (they beat the crew): a TAOV-bridged scope claim, or (code review r1 M5) the
     * gun scope occupied - by anyone: the crew itself never occupies it (review B1 (b')), so this is never the crew.
     */
    public static boolean handHeld(ServerLevel level, Object ship, BlockPos mountYard) {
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

    /**
     * CREW-P3S user 11-18 (card 3.4, Z1): the crew's gunner set the zero of the T0 scope on the mount at {@code mountYard} -
     * written into the hung scope's item ({@link CannonScopeAttachments#updateRangeZero}: saved, synced to the clients, clamped
     * by {@code CannonScopeBallistics}); the optics are read again on the next {@link #optics} call (the same tick). False = no
     * mount / no T0 scope hung on it (nothing written).
     */
    public boolean setZero(ServerLevel level, Object ship, @Nullable BlockPos mountYard, int rangeZero) {
        Level yl = VsPhysics.shipLevel(level, ship);
        if (mountYard == null || !(yl instanceof ServerLevel yard)) return false;
        CannonScopeAttachments.Attachment att = CannonScopeAttachments.peek(yard, mountYard);
        if (att == null || att.isEmpty() || !CannonScopeAttachments.updateRangeZero(yard, mountYard, rangeZero)) return false;
        optics.stale(VsPhysics.shipId(ship));
        return true;
    }

    /**
     * CREW-P3S user 11-18 (card 3.4, Z2): the zero preset of the T0 scope item in the player's hand, judged now (on receipt) -
     * only a T0 {@link CannonScopeItem} (not a modern scope: its item is no CannonScopeItem). Written like the scope's own
     * settings (into the stack's NBT, synced by the inventory); a scope hung on a mount later keeps it (install stores the
     * stack). False = not a T0 scope in that hand (nothing written).
     */
    public static boolean setHandZero(ServerPlayer player, InteractionHand hand, int rangeZero) {
        ItemStack stack = player.getItemInHand(hand);
        if (stack.isEmpty() || !(stack.getItem() instanceof CannonScopeItem)) return false;
        CannonScopeSettings.writeRangeZero(stack, rangeZero);
        return true;
    }

    /** Ship deleted / back to the pool (TK-018 #1). */
    public void forget(long shipId) {
        optics.forget(shipId);
        readFor.remove(shipId);
        eyeMissLogged.remove(shipId);
        loadMissLogged.remove(shipId);
    }

    /** Server stopping. */
    public void clear() {
        optics.clear();
        readFor.clear();
        eyeMissLogged.clear();
        loadMissLogged.clear();
    }
}
