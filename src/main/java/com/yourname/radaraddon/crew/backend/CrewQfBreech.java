package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.turret.TurretTrunnionBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBehavior;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.IBigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonMunitionBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlock;

import java.util.HashSet;
import java.util.Set;

/**
 * User 11-19 ("没有和 CBC 的这个炮闩联动，一直都是关着炮闩装填，抛壳也是"; "可以加速 CBC 炮闩的动画，反正总共 7 秒就行"): the carousel
 * autoloader drives the gun's CBC quick-firing breech the way CBC's own hand interaction does (QuickfiringBreechBlock
 * .onInteractWhileAssembled, CBC 5.8.2, read from its bytecode) - through CBC's public API only, no reflection:
 * <ul>
 *   <li>open / close: {@link QuickfiringBreechBlockEntity#toggleOpening} (refused on its interaction cooldown, as by hand), the
 *   change synced to the clients with {@link BigCannonBlock#writeAndSyncMultipleBlockData} - CBC's own breech-block animation
 *   ({@code tickAnimation}, run by the gun contraption's tick) plays on every client;</li>
 *   <li>ejection: on opening CBC hands out whatever is in the chamber; the autoloader takes out only a SPENT cartridge (its
 *   {@link BigCannonMunitionBlock#getExtractedItem}; a live projectile of a charge-only cycle stays in);</li>
 *   <li>loading with the breech open: CBC's hand-loading - {@link BigCannonMunitionBlock#getHandloadingInfo} into the chamber, a
 *   round already there pushed one cell deeper ({@code canLoadBlock} / {@code loadBlock} / {@code removeBlock}) - which has no
 *   loading cooldown (the closed-breech insert sets 40 ticks after the projectile: the user's lost charge);</li>
 *   <li>speed: only this breech, only while the autoloader drives it - CBC's own animation step run more than once a tick
 *   ({@link CrewAutoloaderRules#breechSpeed}) when the server's opening time is longer than {@link CrewAutoloaderRules#BREECH_TICKS}
 *   (the default, 5 ticks, is already that: nothing changes).</li>
 * </ul>
 * The bore is read here with the breech open too ({@code GroundGunLoader.bore} reads an open breech as unknown, by design for
 * the closed-breech loaders). Server thread. Top-level.
 */
public final class CrewQfBreech {
    private CrewQfBreech() {}

    /** The gun's QF breech and where its chamber is (the contraption's own coordinates). */
    public record Breech(PitchOrientedContraptionEntity poce, AbstractMountedCannonContraption cannon, net.minecraft.world.level.block.entity.BlockEntity be,
                         BlockPos breechPos, BlockPos chamber, Direction fire, boolean dual) {}

    /** The QF breech of the gun this trunnion carries; null: no gun / not a big cannon / not a QF breech (the closed-breech path). */
    @Nullable
    public static Breech of(@Nullable TurretTrunnionBlockEntity gun) {
        return of(gun == null ? null : gun.gun());
    }

    /** LOADER-OPEN-1: the QF breech of any CBC big-cannon gun entity (a CBC mount's or our trunnion's); null as above. */
    @Nullable
    public static Breech of(@Nullable PitchOrientedContraptionEntity poce) {
        // LOADER-COMPAT-1 (user 12-02): CBC big cannons and More Shells' dual cannons (same breech API, CrewQfBreechDual)
        if (poce == null || !poce.isAlive() || !(poce.getContraption() instanceof AbstractMountedCannonContraption c)) return null;
        Direction fire = c.initialOrientation();
        BlockPos start = c.getStartPos();
        if (fire == null || start == null || c.presentBlockEntities == null) return null;
        BlockPos bp = start.relative(fire.getOpposite());
        var be = c.presentBlockEntities.get(bp);
        if (be instanceof QuickfiringBreechBlockEntity) return new Breech(poce, c, be, bp, start, fire, false);
        if (CrewQfBreechDual.present() && CrewQfBreechDual.isBreech(be)) return new Breech(poce, c, be, bp, start, fire, true);
        return null;
    }

    /** The breech as the cycle reads it ({@link CrewAutoloaderRules#breechState}). */
    public static int state(@Nullable Breech b) {
        if (b == null) return CrewAutoloaderRules.BREECH_NONE;
        return CrewAutoloaderRules.breechState(openProgress(b), openingTime(b), openDirection(b));
    }

    /** The bore with the breech open or closed: GroundTurretPort's BORE_EMPTY / BORE_SHOT / BORE_READY / BORE_UNKNOWN. */
    public static int bore(@Nullable Breech b) {
        if (b == null) return CrewAutoloaderRules.BORE_UNKNOWN;
        StructureBlockInfo first = contained(b, b.chamber()), second = contained(b, b.chamber().relative(b.fire()));
        if (first == null || second == null) return CrewAutoloaderRules.BORE_UNKNOWN;
        Block a = first.state().getBlock(), c = second.state().getBlock();
        boolean spent = a instanceof BigCartridgeBlock && BigCartridgeBlock.getPowerFromData(first) <= 0.0F;
        if ((first.state().isAir() || spent) && second.state().isAir()) return CrewAutoloaderRules.BORE_EMPTY;
        if (projectile(b, a) && second.state().isAir()) return CrewAutoloaderRules.BORE_SHOT;
        if (a instanceof BigCartridgeBlock && !spent && projectile(b, c)) return CrewAutoloaderRules.BORE_READY;
        return CrewAutoloaderRules.BORE_UNKNOWN;
    }

    /** Open the breech (CBC's toggle); false if it is not closed or is still moving. */
    public static boolean open(Breech b) {
        if (state(b) != CrewAutoloaderRules.BREECH_CLOSED) return false;
        toggle(b);
        sync(b, b.breechPos());
        return openDirection(b) > 0 || isOpen(b);
    }

    /** Close the breech; false if it is not fully open. */
    public static boolean close(Breech b) {
        if (state(b) != CrewAutoloaderRules.BREECH_OPEN) return false;
        toggle(b);
        sync(b, b.breechPos());
        return openDirection(b) < 0 || !isOpen(b);
    }

    /** The spent cartridge out of the chamber (as CBC's opening hands it out); empty if the chamber holds none. */
    public static ItemStack ejectSpent(Breech b) {
        return ejectSpent(b,false);
    }

    public static ItemStack ejectSpent(Breech b,boolean simulate) {
        if (b==null) return ItemStack.EMPTY;
        BigCannonBehavior cb = behavior(b, b.chamber());
        StructureBlockInfo info = cb == null ? null : cb.block();
        if (info == null || !(info.state().getBlock() instanceof BigCartridgeBlock cart) || BigCartridgeBlock.getPowerFromData(info) > 0.0F) {
            return ItemStack.EMPTY;
        }
        ItemStack out = cart.getExtractedItem(info);
        if (out==null || out.isEmpty())return ItemStack.EMPTY;
        if (simulate)return out.copy();
        cb.removeBlock();
        sync(b, b.chamber());
        return out == null ? ItemStack.EMPTY : out;
    }

    /**
     * One round into the open breech, as CBC's hand-loading: the round already in the chamber pushed one cell deeper first.
     * False (nothing changed) if the breech is not fully open, the stack is no big-cannon munition or the push is refused.
     */
    public static boolean load(Breech b, ItemStack stack) {
        if (state(b) != CrewAutoloaderRules.BREECH_OPEN || stack.isEmpty()) return false;
        if (!(Block.byItem(stack.getItem()) instanceof BigCannonMunitionBlock mb)) return false;
        if (!fits(b, (Block) mb)) return false;                            // a dual-cannon round never into a CBC breech, nor the reverse
        BigCannonBehavior cb = behavior(b, b.chamber());
        if (cb == null) return false;
        StructureBlockInfo info = mb.getHandloadingInfo(stack, b.chamber(), b.fire());
        StructureBlockInfo there = cb.block();
        Set<BlockPos> changed = new HashSet<>();
        if (there != null && !there.state().isAir()) {
            BlockPos next = b.chamber().relative(b.fire());
            BigCannonBehavior nb = behavior(b, next);
            if (nb == null || !nb.canLoadBlock(there)) return false;
            nb.loadBlock(there);
            cb.removeBlock();
            changed.add(next);
        }
        cb.tryLoadingBlock(info);
        changed.add(b.chamber());
        sync(b, changed);
        return true;
    }

    /**
     * Only while the autoloader drives it: CBC's animation step run {@link CrewAutoloaderRules#breechSpeed} - 1 more times this
     * tick (the contraption's own tick runs it once), synced so the clients' breech keeps up. Nothing with CBC's default
     * opening time.
     */
    public static void speed(Breech b) {
        int extra = CrewAutoloaderRules.breechSpeed(openingTime(b)) - 1;
        if (extra <= 0 || state(b) != CrewAutoloaderRules.BREECH_MOVING) return;
        for (int i = 0; i < extra; i++) tickAnimation(b);
        sync(b, b.breechPos());
    }

    @Nullable
    private static StructureBlockInfo contained(Breech b, BlockPos pos) {
        BigCannonBehavior cb = behavior(b, pos);
        return cb == null ? null : cb.block();
    }

    @Nullable
    private static BigCannonBehavior behavior(Breech b, BlockPos pos) {
        Object be = b.cannon().presentBlockEntities.get(pos);
        if (b.dual()) return CrewQfBreechDual.behavior(be);
        return be instanceof IBigCannonBlockEntity cbe ? cbe.cannonBehavior() : null;
    }

    private static void sync(Breech b, BlockPos pos) {
        Set<BlockPos> s = new HashSet<>();
        s.add(pos);
        sync(b, s);
    }

    private static void sync(Breech b, Set<BlockPos> s) {
        if (b.dual()) CrewQfBreechDual.sync(s, b.poce(), b.cannon());
        else BigCannonBlock.writeAndSyncMultipleBlockData(s, b.poce(), b.cannon());
    }

    // ---- the two breech kinds (LOADER-COMPAT-1): CBC's QuickfiringBreechBlockEntity / More Shells' dual-cannon one ----
    private static int openProgress(Breech b) { return b.dual() ? CrewQfBreechDual.openProgress(b.be()) : ((QuickfiringBreechBlockEntity) b.be()).getOpenProgress(); }
    private static int openingTime(Breech b) { return b.dual() ? CrewQfBreechDual.openingTime(b.be()) : QuickfiringBreechBlockEntity.getOpeningTime(); }
    private static int openDirection(Breech b) { return b.dual() ? CrewQfBreechDual.openDirection(b.be()) : ((QuickfiringBreechBlockEntity) b.be()).getOpenDirection(); }
    private static boolean isOpen(Breech b) { return b.dual() ? CrewQfBreechDual.isOpen(b.be()) : ((QuickfiringBreechBlockEntity) b.be()).isOpen(); }
    private static void toggle(Breech b) { if (b.dual()) CrewQfBreechDual.toggle(b.be()); else ((QuickfiringBreechBlockEntity) b.be()).toggleOpening(); }
    private static void tickAnimation(Breech b) { if (b.dual()) CrewQfBreechDual.tickAnimation(b.be()); else ((QuickfiringBreechBlockEntity) b.be()).tickAnimation(); }

    /** The gun's own kind of projectile: CBC's ProjectileBlock in a CBC breech, the dual-cannon projectile in a dual one. */
    private static boolean projectile(Breech b, Block block) {
        return b.dual() ? CrewQfBreechDual.isProjectile(block) : block instanceof ProjectileBlock;
    }

    /** Whether this munition block belongs in this breech: charges in either; projectiles only of the gun's own kind. */
    public static boolean fits(@Nullable Breech b, Block block) {
        if (b == null || !(block instanceof BigCannonMunitionBlock)) return false;
        if (block instanceof ProjectileBlock<?>) return !b.dual();
        if (CrewQfBreechDual.present() && CrewQfBreechDual.isProjectile(block)) return b.dual();
        return true;                                                        // propellant (cartridges, charges)
    }
}
