package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.ai.ground.gun.GroundTurretMount;
import com.yourname.radaraddon.ai.ground.gun.GroundTurretPort;
import com.yourname.radaraddon.crew.CrewAmmoRules;
import com.yourname.radaraddon.crew.CrewLoadOps;
import com.yourname.radaraddon.crew.CrewLoadStep;
import com.yourname.radaraddon.crew.CrewAmmoStore;
import com.yourname.radaraddon.crew.CrewRules;
import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * CREW-P3 (card 3.1, TK-018 #17): the ground AI's turret port with the vehicle's real rounds. Everything goes to the gun's own
 * port except {@link #insert(boolean, boolean)}, which runs the pure {@link CrewLoadStep} (code review r1 M2: the GV bench
 * drives that same code) over this port as its {@link CrewLoadOps}: the storage is the ship's containers ({@link CrewAmmoStore}),
 * the breech is {@link CrewBreech#insertItem}, a kept item goes back into storage, else drops at the trunnion (world point).
 * Nothing is ever made up. CREW-P3T (card 3.2): the gun may also have stores of its own ({@link CrewOwnStores}: a turret's) -
 * a round is taken from those first, then from the vehicle's ({@link TurretCrewRules#source}); the CBC mount (P3) has none
 * and is unchanged. Top-level.
 */
public final class CrewAmmoPort implements GroundTurretPort, CrewLoadOps<ItemStack> {
    private final ServerLevel level;
    /** The gun's own port (laying, bore, fire) and its breech (the CBC mount: both are the mount). */
    private final GroundTurretPort gun;
    private final CrewBreech breech;
    /** CREW-P3T: the gun's own stores (a turret's), taken from first; null: none (a CBC mount). */
    @Nullable
    private final CrewOwnStores own;
    private final CrewLoadStep<ItemStack> step = new CrewLoadStep<>();
    /** CREW-L1: a carousel autoloader serves this gun - the crew's own fixed-time loading is off (never takes a round). */
    private final java.util.function.BooleanSupplier autoloaded;
    /** The ship / its shipyard level for the load going on (set by insert). */
    private Object ship;
    private ServerLevel yard;

    CrewAmmoPort(ServerLevel level, GroundTurretMount mount) {
        this(level, mount, () -> false);
    }

    /** LOADER-OPEN-1: as above; {@code autoloaded} true = an open autoloader loads this mount's gun (invariant 5). */
    CrewAmmoPort(ServerLevel level, GroundTurretMount mount, java.util.function.BooleanSupplier autoloaded) {
        this(level, mount, new CrewBreech() {
            @Nullable
            public Object ship() {
                return mount.ship();
            }

            public long shipId() {
                return mount.shipId();
            }

            public ItemStack insertItem(ItemStack stack, boolean simulate) {
                return mount.insertItem(stack, simulate);
            }
        }, null, autoloaded);
    }

    /** CREW-P3T: any gun's port, its breech and (a turret's) own stores. */
    CrewAmmoPort(ServerLevel level, GroundTurretPort gun, CrewBreech breech, @Nullable CrewOwnStores own) {
        this(level, gun, breech, own, () -> false);
    }

    /** CREW-L1: as above; {@code autoloaded} true = an autoloader loads this gun (the crew's own loading step is off). */
    CrewAmmoPort(ServerLevel level, GroundTurretPort gun, CrewBreech breech, @Nullable CrewOwnStores own, java.util.function.BooleanSupplier autoloaded) {
        this.autoloaded = autoloaded;
        this.level = level;
        this.gun = gun;
        this.breech = breech;
        this.own = own;
    }

    /** Kind of the last shot pushed in (CrewAmmoRules.AP / HE), -1 = none yet. */
    int lastShotKind() {
        return step.lastShotKind;
    }

    /** Code review r2 H2: the round just fired had a shot the crew pushed in (CrewLoadStep.takeOwnShot). */
    boolean takeOwnShot() {
        return step.takeOwnShot();
    }

    @Override
    public boolean insert(boolean cartridge) {
        return insert(cartridge, false);
    }

    @Override
    public boolean insert(boolean cartridge, boolean he) {
        if (autoloaded.getAsBoolean()) return false;                     // CREW-L1: the carousel loads, the crew does not
        Object s = breech.ship();
        if (s == null) return false;
        Level yl = VsPhysics.shipLevel(level, s);
        if (!(yl instanceof ServerLevel y)) return false;
        ship = s;
        yard = y;
        int before = gun.bore();
        int r = step.load(this, cartridge, he, level.getGameTime());
        int kind = step.lastKind;
        if (r == CrewLoadStep.LOADED) {
            int[] n = CrewAmmoStore.counts(yard, ship, level.getGameTime(), true);
            CrewSeats.log("gun ship %d: loaded %s (left aboard ap %d he %d carts %d)", breech.shipId(),
                    kind == CrewAmmoRules.CARTRIDGE ? "a cartridge" : kind == CrewAmmoRules.HE ? "an HE shell" : "an AP shot", n[0], n[1], n[2]);
        } else if (r == CrewLoadStep.NOT_TAKEN) {
            CrewSeats.log("gun ship %d: kind %d not taken by the breech (bore %d -> %d): back in the vehicle", breech.shipId(), kind, before, gun.bore());
        }
        return r == CrewLoadStep.LOADED;
    }

    // ---- CrewLoadOps over the ship's containers and the real breech
    @Override
    public int[] counts() {
        int[] aboard = CrewAmmoStore.counts(yard, ship, level.getGameTime(), true);
        return own == null ? aboard : TurretCrewRules.total(own.counts(), aboard);
    }

    /** CREW-P3T: where a round of {@code kind} comes from now - the gun's own stores first (TurretCrewRules.source). */
    private int source(int kind) {
        if (own == null) return TurretCrewRules.SRC_SHIP;
        int i = kind == CrewAmmoRules.AP ? 0 : kind == CrewAmmoRules.HE ? 1 : kind == CrewAmmoRules.CARTRIDGE ? 2 : -1;
        if (i < 0) return TurretCrewRules.SRC_NONE;
        return TurretCrewRules.source(own.counts()[i], CrewAmmoStore.counts(yard, ship, level.getGameTime(), true)[i]);
    }

    @Override
    public ItemStack peek(int kind) {
        return source(kind) == TurretCrewRules.SRC_TURRET ? own.peek(kind) : CrewAmmoStore.peek(yard, ship, kind);
    }

    @Override
    public ItemStack take(int kind) {
        if (source(kind) == TurretCrewRules.SRC_TURRET) {
            ItemStack got = own.take(kind);
            if (!got.isEmpty()) {
                CrewSeats.log("gun ship %d: kind %d taken from the gun's own stores", breech.shipId(), kind);
                return got;
            }
        }
        return CrewAmmoStore.take(yard, ship, kind);
    }

    @Override
    public ItemStack insert(ItemStack item, boolean simulate) {
        return breech.insertItem(item, simulate);
    }

    @Override
    public boolean empty(ItemStack item) {
        return item == null || item.isEmpty();
    }

    @Override
    public boolean sameKind(ItemStack a, ItemStack b) {
        return a != null && b != null && a.getItem() == b.getItem();
    }

    @Override
    public ItemStack copy(ItemStack item) {
        return item.copy();
    }

    @Override
    public void keep(ItemStack s) {
        ItemStack left = CrewAmmoStore.putBack(yard, ship, s);
        if (left.isEmpty()) return;
        double[] t = gun.trunnionWorld();
        if (t == null || !CrewRules.inWorld(t[0], t[2])) {
            CrewSeats.log("gun ship %d: no room aboard and no world point to drop %s - lost", breech.shipId(), left);
            return;
        }
        level.addFreshEntity(new ItemEntity(level, t[0], t[1], t[2], left));
    }

    // ---- everything else is the gun's own port
    @Override public boolean alive() { return gun.alive(); }
    @Override public long gameTime() { return gun.gameTime(); }
    @Override public double[] shipRotation() { return gun.shipRotation(); }
    @Override public double[] shipOmega() { return gun.shipOmega(); }
    @Override public double[] shipWorld() { return gun.shipWorld(); }
    @Override public double[] pointVelocity(double[] worldPoint) { return gun.pointVelocity(worldPoint); }
    @Override public double[] trunnionWorld() { return gun.trunnionWorld(); }
    @Override public double gunYawLocal() { return gun.gunYawLocal(); }
    @Override public double gunPitchLocal() { return gun.gunPitchLocal(); }
    @Override public void command(double yawLocal, double pitchLocal, double yawSlewDps, boolean urgent) { gun.command(yawLocal, pitchLocal, yawSlewDps, urgent); }
    @Override public int bore() { return gun.bore(); }
    @Override public boolean fire() { return gun.fire(); }
    @Override public double[] pitchRange() { return gun.pitchRange(); }
}
