package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.crew.CrewSightRules;
import com.yourname.radaraddon.firecontrol.MunitionProbe;
import com.yourname.radaraddon.firecontrol.MunitionLoadout;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.ai.ground.gun.GroundGunSpec;
import com.yourname.radaraddon.ai.ground.gun.GroundGunnery;
import com.yourname.radaraddon.ai.ground.gun.GroundTurretPort;
import com.yourname.radaraddon.crew.CrewAmmoRules;
import com.yourname.radaraddon.crew.CrewAmmoStore;
import com.yourname.radaraddon.crew.CrewGun;
import com.yourname.radaraddon.crew.CrewGunBackend;
import com.yourname.radaraddon.crew.CrewGunOptics;
import com.yourname.radaraddon.crew.CrewGunReadout;
import com.yourname.radaraddon.crew.CrewGunRules;
import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.turret.TurretGroundPort;
import com.yourname.radaraddon.turret.TurretGunPort;
import com.yourname.radaraddon.turret.TurretLease;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.turret.TurretTrunnionBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.autocannon.breech.AbstractAutocannonBreechBlockEntity;
import rbasamoyai.createbigcannons.munitions.autocannon.ammo_container.AutocannonAmmoContainerItem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CREW-P3T part B (card 3.2): the crew gunner on one of our turrets (a ring and its trunnion gun, PL-023) through TURRET's
 * {@link TurretGunPort}. Registered above the CBC-mount back end (priority 1 &gt; 0): a ship with both lays the turret.
 * <ul>
 *   <li>Which turret (user 11-18, Q-T2): the one nearest to the seat the gun is chosen from ({@link CrewGun#gunnerSeat}),
 *       {@link TurretCrewRules#nearest}; the hold and its hand-over / releases are {@link TurretCrewHold} (review H1, M1, M4).</li>
 *   <li>Who else holds it: the turret's lease ({@link TurretCrewRules#owner}: CREW is free to the crew); a campaign unit is never
 *       taken over ({@link CrewCampaignUnits}). Nothing here touches {@code GroundGunHold} (the CBC mount AI's lease).</li>
 *   <li>A big cannon: P3's own fire control, {@link GroundGunnery} over the turret's port ({@link TurretGunPort#groundPort}) with
 *       the crew's real rounds ({@link CrewAmmoPort}: the turret's stores first, then the vehicle's). Only a closed
 *       quick-firing breech can be loaded that way (A review ⑥): any other reads {@link CrewGunRules#R_BREECH}.</li>
 *   <li>An autocannon (no ground port, A review ①): the turret is laid straight at the point ({@link TurretGunPort#bearing}, no
 *       ballistic correction, no "laid" gate), fire = the trigger held (renewed by every press; the sight repeats the press
 *       while the button is down), rounds counted by {@link TurretTrunnionBlockEntity#shots()}.</li>
 *   <li>The T0 gun scope may hang on the trunnion (card 3.3): its reads are {@link CrewScopeRead} at the trunnion.</li>
 * </ul>
 * {@link #present} and {@link #owner} only read. Registers itself at common setup. Server thread. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TurretGunBackend implements CrewGunBackend {
    private final BlockPos fixedRing, fixedTrunnion;
    public TurretGunBackend() { this(null,null); }
    public TurretGunBackend(BlockPos ring,BlockPos trunnion) { fixedRing=ring;fixedTrunnion=trunnion; }
    public boolean directCrewControl() { return true; }
    public boolean simpleAmmo(ServerLevel level,Object ship) { return automaticFire(level,ship); }
    public boolean automaticFire(ServerLevel level,Object ship) {
        var t=chosenGun(pick(level,ship));
        return t!=null && t.gun().getContraption() instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
    }
    private TurretTrunnionBlockEntity chosenGun(TurretRingBlockEntity ring) {
        if(ring==null) return null;
        if(fixedTrunnion==null) return TurretGunPort.gun(ring);
        return ring.trunnions().stream().filter(t->t.getBlockPos().equals(fixedTrunnion)&&t.running()&&t.gun()!=null).findFirst().orElse(null);
    }
    /** Ring-mode carousel serves the original main trunnion only; an open carousel binds a specific gun. */
    private static CrewAutoloaderBlockEntity loader(TurretRingBlockEntity ring,TurretTrunnionBlockEntity trunnion) {
        if(trunnion==null) return null;
        var open=CrewAutoloaderBlockEntity.forGun(trunnion.gun());
        return open!=null?open:TurretGunPort.gun(ring)==trunnion?CrewAutoloaderBlockEntity.of(ring):null;
    }
    @Override public java.util.List<com.yourname.radaraddon.crew.CrewWeaponMount> weapons(ServerLevel level,Object ship) {
        var out=new java.util.ArrayList<com.yourname.radaraddon.crew.CrewWeaponMount>();
        for(var ring:TurretGunPort.all(level,ship)) for(var t:ring.trunnions().stream().sorted(java.util.Comparator.comparing(TurretTrunnionBlockEntity::getBlockPos)).toList()) {
            if(!t.running() || t.gun()==null) continue;
            boolean auto=t.gun().getContraption() instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
            out.add(new com.yourname.radaraddon.crew.CrewWeaponMount(com.yourname.radaraddon.crew.CrewWeaponMount.id("turret_cbc",t.getBlockPos()),
                net.minecraft.network.chat.Component.translatable(auto?"crew.radaraddon.weapon_autocannon":"crew.radaraddon.weapon_cannon"),t.getBlockPos(),new TurretGunBackend(ring.getBlockPos(),t.getBlockPos())));
        }
        return out;
    }
    /** Above GroundGunBackend's 0 (card 3.2). */
    public static final int PRIORITY = 1;
    /** Autocannon laying: the ring's slew (deg/s; the ring's own limit caps it) and the trunnion's elevation rate (deg/s). */
    static final double AUTO_SLEW = 30.0, AUTO_ELEVATE = 40.0;

    /** The crew's fire control on one turret: a big cannon's gunnery and port, or an autocannon's (both null). */
    static final class Gun {
        final TurretRingBlockEntity ring;
        final TurretTrunnionBlockEntity trunnion;
        final int gunEntity;
        @Nullable final GroundGunnery gunnery;
        @Nullable final CrewAmmoPort port;
        boolean he;
        /** User 11-19: the ballistics the fire control lays with ({muzzle, gravity, drag, quadratic}) and when last read. */
        double[] bal;
        long balAt = Long.MIN_VALUE / 2;

        Gun(TurretRingBlockEntity ring, TurretTrunnionBlockEntity trunnion, @Nullable GroundGunnery gunnery, @Nullable CrewAmmoPort port) {
            this.ring = ring;
            this.trunnion = trunnion;
            this.gunEntity = trunnion.gun().getId();
            this.gunnery = gunnery;
            this.port = port;
        }

        boolean auto() {
            return gunnery == null;
        }
    }

    /** The turret picked for a ship this tick (TurretCrewRules.nearest from the gun seat). */
    private record Pick(long at, @Nullable TurretRingBlockEntity ring) {}

    private final Map<Long, Pick> picks = new HashMap<>();
    private final Map<Long, Gun> guns = new HashMap<>();
    private final Map<Long, TurretCrewHold<TurretRingBlockEntity>> holds = new HashMap<>();
    /** Tick the crew took each ship's turret (single writer: nothing written that tick, as P3). */
    private final Map<Long, Long> takenAt = new HashMap<>();
    /** Autocannon: shots() when the crew's trigger went down (the rounds of one burst, logged when it lets go). */
    private final Map<Long, long[]> bursts = new HashMap<>();
    private final Map<Long, Integer> owners = new HashMap<>();
    private final CrewScopeRead scope = new CrewScopeRead();

    /** The real turret calls of the hold (TurretCrewHold.Ops). */
    final TurretCrewHold.Ops<TurretRingBlockEntity> OPS = new TurretCrewHold.Ops<>() {
        public boolean gone(TurretRingBlockEntity ring) {
            return ring.isRemoved();
        }

        public boolean hasGun(TurretRingBlockEntity ring) {
            TurretTrunnionBlockEntity t = chosenGun(ring);
            return t != null && !t.isRemoved();
        }

        public void hold(TurretRingBlockEntity ring, long now) {
            TurretGunPort.hold(ring, TurretLease.CREW, now);
        }

        public void haltRing(TurretRingBlockEntity ring) {
            ring.halt(TurretLease.CREW);
        }

        public void haltGun(TurretRingBlockEntity ring) {
            TurretTrunnionBlockEntity t = chosenGun(ring);
            if (t == null || t.isRemoved()) return;
            t.halt(TurretLease.CREW);
            t.ceaseFire(TurretLease.CREW);
        }
    };

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent e) {
        e.enqueueWork(() -> CrewGun.register(new TurretGunBackend(), PRIORITY));
    }

    /**
     * User 11-18 (Q-T2): this ship's turret for the crew now - of its active turrets with a gun, the nearest to the seat the gun
     * is chosen from; no crew seat known (nobody aboard): the first in shipyard order (only for {@link #present}). Read-only;
     * once a tick.
     */
    @Nullable
    TurretRingBlockEntity pick(ServerLevel level, Object ship) {
        if(fixedRing!=null) { var ring=CrewWeaponMounts.ring(level,ship,fixedRing); return chosenGun(ring)==null?null:ring; }
        long id = VsPhysics.shipId(ship), now = level.getGameTime();
        Pick p = picks.get(id);
        if (p != null && p.at() == now) return p.ring();
        List<TurretRingBlockEntity> rings = new ArrayList<>();
        for (TurretRingBlockEntity r : TurretGunPort.all(level, ship)) if (chosenGun(r) != null) rings.add(r);
        BlockPos seat = CrewGun.gunnerSeat(id);
        int i;
        if (seat == null) {
            i = rings.isEmpty() ? -1 : 0;
        } else {
            int[][] cells = new int[rings.size()][];
            for (int k = 0; k < cells.length; k++) {
                BlockPos c = rings.get(k).getBlockPos();
                cells[k] = new int[]{c.getX(), c.getY(), c.getZ()};
            }
            i = TurretCrewRules.nearest(cells, new int[]{seat.getX(), seat.getY(), seat.getZ()});
        }
        TurretRingBlockEntity r = i < 0 ? null : rings.get(i);
        if (p == null || p.ring() != r) {
            CrewSeats.log("gun ship %d: turret %s (of %d with a gun; seat %s)", id, r == null ? "none" : r.getBlockPos().toShortString(), rings.size(),
                    seat == null ? "-" : seat.toShortString());
        }
        picks.put(id, new Pick(now, r));
        return r;
    }

    @Override
    public boolean present(ServerLevel level, Object ship) {
        return pick(level, ship) != null;
    }

    @Override
    public int owner(ServerLevel level, Object ship) {
        long id = VsPhysics.shipId(ship);
        if (CrewCampaignUnits.campaignUnit(level, id)) return CrewGunRules.OWNER_CAMPAIGN;   // user 11-18: never taken over
        TurretRingBlockEntity r = pick(level, ship);
        int who = r == null ? CrewGunRules.OWNER_FREE : TurretCrewRules.owner(r.lease().holder(level.getGameTime()));
        Integer was = owners.put(id, who);
        if (was == null || was != who) CrewSeats.log("gun ship %d: turret owner %d (lease %d)", id, who, r == null ? -1 : r.lease().holder(level.getGameTime()));
        return who;
    }

    /** The crew's fire control on the picked turret - called only while the gun is the crew's (holdsMount). */
    @Nullable
    Gun gun(ServerLevel level, Object ship) {
        long id = VsPhysics.shipId(ship);
        TurretRingBlockEntity ring = pick(level, ship);
        TurretTrunnionBlockEntity t = ring == null ? null : chosenGun(ring);
        if (ring == null || t == null) {
            guns.remove(id);
            return null;
        }
        Gun g = guns.get(id);
        if (g != null && g.ring == ring && g.trunnion == t && g.gunEntity==t.gun().getId()) return g;
        GroundTurretPort gp = TurretGunPort.groundPort(level, ship, ring, t);
        GroundGunnery gunnery = null;
        CrewAmmoPort port = null;
        if (gp instanceof TurretGroundPort tp) {
            port = new CrewAmmoPort(level, gp, breech(tp, ship, id), stores(ring), () -> loader(ring,t)!=null);
            gunnery = new GroundGunnery(port, spec(t, id), id, Integer.MAX_VALUE).crewOwned();
        }
        g = new Gun(ring, t, gunnery, port);
        guns.put(id, g);
        CrewSeats.log("gun ship %d: crew gun on the turret at %s, trunnion %s (%s)", id, ring.getBlockPos().toShortString(),
                t.getBlockPos().toShortString(), gunnery == null ? "autocannon: laid by bearing, trigger held" : "big cannon: P3 fire control");
        return g;
    }

    private static CrewBreech breech(TurretGroundPort tp, Object ship, long id) {
        return new CrewBreech() {
            public Object ship() {
                return ship;
            }

            public long shipId() {
                return id;
            }

            public ItemStack insertItem(ItemStack stack, boolean simulate) {
                return tp.insertItem(stack, simulate);
            }
        };
    }

    /** The turret's own stores (card 3.2: taken from before the vehicle's). */
    static CrewOwnStores stores(TurretRingBlockEntity ring) {
        return new CrewOwnStores() {
            public int[] counts() {
                // user 11-19: every store of the turret - the carousel's cassettes too (a live block's store), read through the
                // handlers themselves (ammoStacks skips the live stores while the turret's part is not bound)
                java.util.List<int[]> kc = new java.util.ArrayList<>();
                for (net.minecraftforge.items.IItemHandler h : TurretGunPort.stores(ring)) {
                    for (int i = 0; i < h.getSlots(); i++) {
                        ItemStack s = h.getStackInSlot(i);
                        if (!s.isEmpty()) kc.add(new int[]{CrewAmmoStore.kind(s), s.getCount()});
                    }
                }
                int[] k = new int[kc.size()], c = new int[kc.size()];
                for (int i = 0; i < k.length; i++) {
                    k[i] = kc.get(i)[0];
                    c[i] = kc.get(i)[1];
                }
                return CrewAmmoRules.tally(k, c);
            }

            public ItemStack peek(int kind) {
                for (ItemStack s : TurretGunPort.ammoStacks(ring)) if (CrewAmmoStore.kind(s) == kind) return s.copyWithCount(1);
                return ItemStack.EMPTY;
            }

            public ItemStack take(int kind) {
                return TurretGunPort.takeAmmo(ring, s -> CrewAmmoStore.kind(s) == kind, 1);
            }
        };
    }

    /**
     * As {@code GroundGunBackend.spec} for a player-built vehicle, the elevation range the trunnion's (−10..+60 for a big cannon),
     * the spawn point one block behind the last barrel block of the gun actually on the trunnion (4.0 when unreadable).
     */
    static GroundGunSpec spec(TurretTrunnionBlockEntity t, long shipId) {
        double spawn = 4.0;
        PitchOrientedContraptionEntity poce = t.gun();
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
            CrewSeats.log("gun ship %d: turret barrel length unreadable (%s), spawn offset 4.0", shipId, ex);
        }
        double[] pr = t.pitchRange();
        double lo = Double.isFinite(pr[0]) ? pr[0] : -10.0, hi = Double.isFinite(pr[1]) ? pr[1] : 60.0;
        CrewSeats.log("gun ship %d: turret gun spawn offset %.1f, elevation %.0f..%.0f", shipId, spawn, lo, hi);
        return new GroundGunSpec(24.0, 6.0, lo, hi, new double[]{lo}, 5, 0.0, 150, SPEC_BAL[0], SPEC_BAL[1], SPEC_BAL[2], SPEC_BAL[3] != 0, 200,
                spawn, Integer.MAX_VALUE);
    }

    /**
     * Until a round's ballistics are read: a full CBC cartridge (strength 2 x power 4 = 8 b/t) and CBC's shell defaults - gravity
     * -0.05, LINEAR drag 0.01 (every CBC big-cannon shell's munition_properties: quadratic_drag false). The spec had quadratic
     * drag (P3's T-72 numbers): the solver then over-elevated, rounds high by +4..+6 at 200 m and +5..+13 at 300 m (bench 11-19).
     */
    static final double[] SPEC_BAL = {8.0, -0.05, 0.01, 0};
    /** How often the breech round is read for the fire control (ticks). */
    static final int BAL_EVERY = 10;
    private boolean probeWarned;

    /**
     * User 11-19 ("炮弹没有命中黄色的圈，打高了"): the fire control lays with the round actually in the breech - CBC fires it at
     * the charges' power ({@code MountedBigCannonContraption.fireShot} -> {@code AbstractBigCannonProjectile.shoot(dir,
     * chargesUsed, spread)}) with the shell's own gravity / drag ({@link MunitionProbe#probeFromPoce}, the scope's mil table's
     * source); read only when the bore is ready (shell + charge), the last read kept meanwhile, the spec before any.
     */
    void ballistics(Gun g, long tick, long id) {
        if (g.gunnery == null || tick - g.balAt < BAL_EVERY) return;
        g.balAt = tick;
        double[] probe = null;
        try {
            PitchOrientedContraptionEntity poce = g.trunnion.gun();
            if (poce != null && g.port != null && g.port.bore() == GroundTurretPort.BORE_READY) {
                MunitionLoadout l = MunitionProbe.probeFromPoce(g.trunnion.getBlockPos(), poce);
                if (l != null && !MunitionProbe.isVacant(l)) probe = new double[]{l.charge(), l.gravity(), l.cd(), l.quadraticDrag() ? 1 : 0};
            }
        } catch (RuntimeException | LinkageError ex) {
            if (!probeWarned) {
                probeWarned = true;
                CrewSeats.log("gun ship %d: the breech round's ballistics unreadable (%s) - the spec's kept", id, ex);
            }
        }
        double[] use = CrewSightRules.ballistics(probe, g.bal, SPEC_BAL);
        if (CrewSightRules.ballisticsChanged(use, g.bal)) {
            CrewSeats.log("gun ship %d: fire control ballistics %s - muzzle %.2f b/t, gravity %.3f, drag %.4f %s", id,
                    probe != null ? "from the breech round" : "(spec)", use[0], use[1], use[2], use[3] != 0 ? "quadratic" : "linear");
            g.gunnery.ballistics(use[0], use[1], use[2], use[3] != 0);
            g.bal = use;
        }
    }

    private TurretCrewHold<TurretRingBlockEntity> hold(long id) {
        return holds.computeIfAbsent(id, k -> new TurretCrewHold<>());
    }

    /** The trunnion (shipyard) of the turret picked for the crew now (read-only): where its scope hangs. Null: none. */
    @Nullable
    BlockPos pickedTrunnion(ServerLevel level, Object ship) {
        TurretRingBlockEntity r = pick(level, ship);
        TurretTrunnionBlockEntity t = r == null ? null : chosenGun(r);
        return t == null ? null : t.getBlockPos();
    }

    /**
     * SCOPE-M1 (3.7 #8c): the mount the crew lays - on a turret its trunnion (shipyard; the gun's control block, where a scope's
     * mount would point), while the crew's fire control is on it; null otherwise.
     */
    @Nullable
    @Override
    public BlockPos heldMount(ServerLevel level, Object ship) {
        Gun g = guns.get(VsPhysics.shipId(ship));
        return g == null || g.trunnion.isRemoved() ? null : g.trunnion.getBlockPos();
    }

    @Nullable
    @Override
    public int[] rounds(ServerLevel level, Object ship, long now) {
        TurretRingBlockEntity r = pick(level, ship);
        Level yl = VsPhysics.shipLevel(level, ship);
        if (!(yl instanceof ServerLevel yard)) return null;
        int[] aboard = CrewAmmoStore.counts(yard, ship, now, false);
        return r == null ? aboard : TurretCrewRules.total(stores(r).counts(), aboard);
    }

    @Nullable
    @Override
    public Vec3 sightLocal(ServerLevel level, Object ship) {
        Gun g = gun(level, ship);
        if (g == null) return null;
        // card 3.3: a T0 scope on the trunnion - its eyepiece (unreadable: logged once, the gun's own sight point)
        CrewGunOptics o = optics(level, ship);
        Vec3 eye = scope.eyepiece(level, ship, g.trunnion.getBlockPos(), o);
        // user 11-19 ("为什么非得在炮管上方，而不是炮镜的实际位置然后再伸长"): a scope's view starts at the scope itself - a modern
        // scope block on the turret at its own cell, else its / a T0 scope's eyepiece - and is pushed forward along the bore only
        // past the turret's cells (TurretEye.scopeEye; the client's camera the same way). Where the barrel leaves the turret
        // (TurretEye.eye, user 11-18) is only the plain sight's (no scope) and the fallback
        if (o != null && o.present()) {
            BlockPos cell = o.m1() ? TurretEye.modernScopeCell(g.ring, g.trunnion.getBlockPos()) : null;
            Vec3 base = cell != null ? TurretEye.scopeCellEye(g.ring, cell, 1f) : eye;
            Vec3 own = TurretEye.scopeEye(g.ring, g.trunnion.gun(), base, 1f);
            if (own != null) return own;
        }
        Vec3 auto = TurretEye.eye(g.ring, g.trunnion.gun(), 1f);
        if (auto != null) return auto;
        return eye != null ? eye : TurretGunPort.sightLocal(g.ring, g.trunnion);
    }

    /**
     * Card 3.3: the T0 scope hung on the turret's trunnion ({@link CrewScopeRead#optics}, read-only), with the elevation range the
     * trunnion's own ({@code pitchRange()}, card 3.3: manual traverse stops there) - the gun entity on a trunnion reports no
     * limits of its own (container run 2: 0..0, manual traverse could not raise the gun). Null = no turret. The trunnion is read
     * with {@code ExistingBlockEntities.get} (code review M2: called every tick; never creates or loads a block entity).
     */
    @Nullable
    @Override
    public CrewGunOptics optics(ServerLevel level, Object ship) {
        BlockPos at = pickedTrunnion(level, ship);
        CrewGunOptics o = scope.optics(level, ship, at);
        TurretTrunnionBlockEntity t = o == null || at == null ? null : (com.yourname.radaraddon.world.ExistingBlockEntities.get(level, at) instanceof TurretTrunnionBlockEntity x ? x : null);
        if (t == null) {
            Level yl = VsPhysics.shipLevel(level, ship);
            t = o == null || at == null || !(yl instanceof ServerLevel yard) ? null : (com.yourname.radaraddon.world.ExistingBlockEntities.get(yard, at) instanceof TurretTrunnionBlockEntity x ? x : null);
        }
        if (t == null) return o;
        double[] pr = t.pitchRange();
        return new CrewGunOptics(o.present(), o.reticle(), o.magMax(), o.magDefault(), o.rangeZero(), o.poceId(), o.side(), (float) pr[0], (float) pr[1],
                o.charge(), o.gravity(), o.drag(), o.quadratic(), o.kind(), o.camSide(), o.camFwd());   // user 11-18: keep the M1 kind (modern scope on a turret)
    }

    /** CREW-P3S zero (card 3.4, Z1) for a T0 scope on the turret's trunnion ({@link CrewScopeRead#setZero}). */
    @Override
    public boolean zero(ServerLevel level, Object ship, int rangeZero) {
        return scope.setZero(level, ship, pickedTrunnion(level, ship), rangeZero);
    }

    /** CREW-P3S zero (card 3.4, Z2): the T0 scope item in a hand, as the CBC-mount back end ({@link CrewScopeRead#setHandZero}). */
    @Override
    public boolean zeroHand(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.InteractionHand hand, int rangeZero) {
        return CrewScopeRead.setHandZero(player, hand, rangeZero);
    }

    @Override
    public void aim(ServerLevel level, Object ship, Vec3 worldPoint, long tick) {
        if (!CrewGunRules.mayWrite(takenAt.getOrDefault(VsPhysics.shipId(ship), Long.MIN_VALUE), tick)) return;   // the takeover tick
        Gun g = gun(level, ship);
        if (g == null) return;
        if (!g.auto()) {
            ballistics(g, tick, VsPhysics.shipId(ship));
            g.gunnery.aimAt(new double[]{worldPoint.x, worldPoint.y, worldPoint.z}, new double[3], 1.5);
            g.gunnery.tick();
            // CREW-L1: through the carousel's loading the elevation is the autoloader's (the ring still follows the target)
            CrewAutoloaderBlockEntity al = loader(g.ring,g.trunnion);
            if (al != null && al.holdsPitch()) g.trunnion.command(TurretLease.CREW, al.loadAngle(), TurretTrunnionBlockEntity.RATE_MAX);
            return;
        }
        // an autocannon: straight at the point (A review ①: no ground port, no ballistic correction)
        double[] b = TurretGunPort.bearing(g.ring, g.trunnion, worldPoint);
        if (b == null || !Double.isFinite(b[0] + b[1])) return;
        g.ring.command(TurretLease.CREW, b[0], AUTO_SLEW);
        g.trunnion.command(TurretLease.CREW, b[1], AUTO_ELEVATE);
    }

    @Override
    public boolean fire(ServerLevel level, Object ship, long tick) {
        long id = VsPhysics.shipId(ship);
        if (!CrewGunRules.mayWrite(takenAt.getOrDefault(id, Long.MIN_VALUE), tick)) return false;
        Gun g = gun(level, ship);
        if (g == null) return false;
        if (!g.auto()) {
            if (!g.gunnery.fire()) return false;
            CrewAutoloaderBlockEntity.onProjectileShot(g.trunnion.gun());
            g.port.takeOwnShot();                    // no AI magazine on a turret: a round in the breech before is just fired
            return true;
        }
        // an autocannon: each press holds the trigger TRIGGER_TICKS more (the sight repeats it while the button is down)
        long[] b = bursts.computeIfAbsent(id, k -> new long[]{-1, -1});
        if (b[0] < 0 || tick - b[1] > TurretTrunnionBlockEntity.TRIGGER_TICKS) {
            b[0] = g.trunnion.shots();
            CrewSeats.log("gun ship %d: autocannon trigger down (shots %d, magazine %d)", id, b[0], magazine(g.trunnion));
        }
        b[1] = tick;
        return g.trunnion.fire(TurretLease.CREW);
    }

    /** Autocannon: a burst ended (no press for TRIGGER_TICKS) - its rounds, by the trunnion's own counter. */
    private void burstEnd(long id, @Nullable Gun g, long now) {
        long[] b = bursts.get(id);
        if (b == null || b[0] < 0 || g == null || now - b[1] <= TurretTrunnionBlockEntity.TRIGGER_TICKS + 2) return;
        CrewSeats.log("gun ship %d: autocannon burst over - %d round(s) left the barrel (shots %d -> %d, magazine %d)", id,
                TurretCrewRules.shotsBetween(b[0], g.trunnion.shots()), b[0], g.trunnion.shots(), magazine(g.trunnion));
        b[0] = -1;
    }

    /** Rounds in an autocannon's magazine and breech queue (CBC); -1: not an autocannon / unreadable. */
    static int magazine(TurretTrunnionBlockEntity t) {
        PitchOrientedContraptionEntity p = t.gun();
        if (p == null || !(p.getContraption() instanceof MountedAutocannonContraption c) || c.getStartPos() == null) return -1;
        if (!(c.presentBlockEntities.get(c.getStartPos()) instanceof AbstractAutocannonBreechBlockEntity b)) return -1;
        return AutocannonAmmoContainerItem.getTotalAmmoCount(b.getMagazine()) + b.getInputBuffer().size();
    }

    @Override
    public boolean supportsAmmoSelection(ServerLevel level, Object ship) {
        var t = chosenGun(pick(level, ship));
        return t != null && CrewQfBreech.of(t.gun()) != null;
    }

    @Override
    public boolean selectedHe(ServerLevel level, Object ship) {
        var ring = pick(level, ship);
        var t = chosenGun(ring);
        var al = loader(ring,t);
        Gun g = guns.get(VsPhysics.shipId(ship));
        return al != null ? al.selectedHe() : g != null && g.ring == ring && g.he;
    }

    @Override
    public boolean ammoLocked(ServerLevel level, Object ship) {
        var ring = pick(level, ship);
        var t = chosenGun(ring);
        if (t == null || t.gun() == null) return true;
        var al = loader(ring,t);
        var qb = CrewQfBreech.of(t.gun());
        // Unknown / non-QF guns cannot safely accept a crew shell selection.
        int bore = CrewQfBreech.bore(qb);
        return (al != null && al.ammoLocked()) || bore != GroundTurretPort.BORE_EMPTY;
    }

    @Override
    public void he(ServerLevel level, Object ship, boolean he) {
        if (ammoLocked(level, ship)) return;
        Gun g = gun(level, ship);
        if (g == null) return;
        if (g.auto()) {
            CrewSeats.log("gun ship %d: an autocannon has no round kinds to switch", VsPhysics.shipId(ship));
            return;
        }
        var al = loader(g.ring,g.trunnion);
        if (al != null && !al.chooseHe(he)) return;
        g.he = he;
        g.gunnery.loadHe(he);                     // CREW-L1: the next cycle turns to this kind
    }

    @Override
    public double aimErrorDeg(ServerLevel level, Object ship) {
        Gun g = gun(level, ship);
        return g == null || g.gunnery == null ? Double.NaN : g.gunnery.aimError();
    }

    @Override
    public boolean pitchHeld(ServerLevel level, Object ship) {
        Gun g = gun(level, ship);
        CrewAutoloaderBlockEntity al = g == null ? null : loader(g.ring,g.trunnion);
        return al != null && al.holdsPitch();
    }

    @Override
    public CrewGunReadout readout(ServerLevel level, Object ship) {
        Gun g = gun(level, ship);
        if (g == null) return CrewGunReadout.NONE;
        long id = VsPhysics.shipId(ship), now = level.getGameTime();
        if (g.auto()) {
            burstEnd(id, g, now);
            int mag = magazine(g.trunnion);
            // A review ①: no "laid" gate on an autocannon - the trigger is the gunner's while the turret still turns
            return new CrewGunReadout(true, mag != 0, false, mag == 0 ? CrewGunRules.R_MAG_EMPTY : CrewGunRules.R_NONE);
        }
        boolean loaded = g.gunnery.loaded();
        boolean laid = g.gunnery.aimError() <= g.gunnery.errLimit();
        // A review ⑥: only a closed quick-firing breech can be loaded by the crew - any other reads "unknown", never "loading";
        // user 11-19: the carousel opens the QF breech itself (after the shot, through its cycle) - that is loading, not "unknown"
        CrewAutoloaderBlockEntity al = loader(g.ring,g.trunnion);
        if (!loaded && al != null && al.busy()) return new CrewGunReadout(laid, false, false, CrewGunRules.R_AUTOLOAD);   // CREW-L1
        if (!loaded && !(al != null && al.breechOpen()) && g.port.bore() == GroundTurretPort.BORE_UNKNOWN) {
            return new CrewGunReadout(laid, false, false, CrewGunRules.R_BREECH);
        }
        int[] n = rounds(level, ship, now);
        if (n == null) n = new int[3];
        return new CrewGunReadout(laid, loaded, g.port.lastShotKind() == CrewAmmoRules.HE,
                CrewGunRules.reason(g.gunnery.ready() ? "" : g.gunnery.blockReason(), loaded, g.he, n[0], n[1], n[2]));
    }

    /**
     * Review H1: the turret is the crew's this tick - its lease renewed (on target or idle alike); the turret for the gunner
     * changed: the old one let go first, then the new one held, in this tick (M4). The first tick writes nothing else (P3).
     */
    @Override
    public void take(ServerLevel level, Object ship, long tick) {
        long id = VsPhysics.shipId(ship);
        TurretCrewHold<TurretRingBlockEntity> h = hold(id);
        TurretRingBlockEntity before = h.held();
        if (h.take(pick(level, ship), tick, OPS)) {
            CrewSeats.log("gun ship %d: crew holds the turret at %s (let go %s) t=%d", id, h.held() == null ? "-" : h.held().getBlockPos().toShortString(),
                    before == null ? "-" : before.getBlockPos().toShortString(), tick);
            Gun g = guns.get(id);
            if (g != null && g.ring != h.held()) guns.remove(id);               // the old turret's fire control goes with it
        }
        if (!takenAt.containsKey(id)) {
            takenAt.put(id, tick);
            CrewSeats.log("gun ship %d: crew takes the turret at t=%d (lease only this tick)", id, tick);
        }
    }

    /** The crew no longer holds the turret: halted and its lease given back, once (review M1). */
    @Override
    public void letGo(ServerLevel level, Object ship, long tick) {
        long id = VsPhysics.shipId(ship);
        takenAt.remove(id);
        TurretCrewHold<TurretRingBlockEntity> h = holds.get(id);
        if (h != null) h.letGo(OPS);
    }

    @Override
    public void release(ServerLevel level, Object ship, long tick, boolean stopMount) {
        long id = VsPhysics.shipId(ship);
        Gun g = stopMount?guns.get(id):guns.remove(id);
        bursts.remove(id);
        TurretCrewHold<TurretRingBlockEntity> h = holds.get(id);
        if (!stopMount) {                                     // taken over (a hand, our AI): nothing written
            if (h != null) h.lost();
            return;
        }
        if (g != null && g.gunnery != null) g.gunnery.hold();
        if (h != null) h.stop(OPS);                           // halt + trigger let go, once per path
    }

    /** Ship gone / pooled, chunk unloaded: forgotten, nothing written (lifecycle table). */
    @Override
    public void forget(long shipId) {
        TurretCrewHold<TurretRingBlockEntity> h = holds.remove(shipId);
        if (h != null) h.forget();
        picks.remove(shipId);
        guns.remove(shipId);
        takenAt.remove(shipId);
        bursts.remove(shipId);
        owners.remove(shipId);
        scope.forget(shipId);
    }

    /** Server stopping: everything dropped, nothing written. */
    @Override
    public void clear() {
        for (TurretCrewHold<TurretRingBlockEntity> h : holds.values()) h.forget();
        holds.clear();
        picks.clear();
        guns.clear();
        takenAt.clear();
        bursts.clear();
        owners.clear();
        scope.clear();
    }
}
