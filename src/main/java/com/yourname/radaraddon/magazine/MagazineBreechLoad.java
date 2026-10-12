package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraftforge.items.ItemStackHandler;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBehavior;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.IBigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.AbstractBigCannonBreechBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonMunitionBlock;

import java.util.HashSet;
import java.util.Set;

/**
 * 螺闩、滑闩巨炮从药室装填。速射闩仍走 {@link MagazineTaovBridge}。
 * 船上炮架的方块在船坞，不能只按主世界坐标取。
 */
public final class MagazineBreechLoad {

    private MagazineBreechLoad() {}

    public static BlockEntity findMount(ServerLevel level, MagazineMountBind bind) {
        if (level == null || bind == null || bind.pos == null) return null;
        BlockEntity be = ExistingBlockEntities.sensorAt(level, bind.pos);
        if (be != null) return be;
        if (bind.shipId == 0L) return null;
        Object ship = shipOf(level, bind.shipId);
        if (ship == null) return null;
        ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
        BlockPos yardPos = VS2ReflectionHelper.worldToShipyard(ship, bind.pos);
        if (yard != null) {
            be = ExistingBlockEntities.sensorAt(yard, bind.pos);
            if (be == null) be = ExistingBlockEntities.sensorAt(yard, yardPos);
        }
        if (be == null && yardPos != null) be = ExistingBlockEntities.sensorAt(level, yardPos);
        return be;
    }

    /** 药室里现在装着什么。变了就说明这一发已经进膛。 */
    public static int boreFingerprint(BlockEntity mount) {
        MountedBigCannonContraption cannon = cannonOf(mount);
        if (cannon == null) return dualFingerprint(mount);
        Direction push = cannon.initialOrientation();
        BlockPos cursor = cannon.getStartPos();
        if (cursor == null) return 0;
        int hash = 1;
        for (int i = 0; i < 8; i++) {
            BlockEntity raw = cannon.presentBlockEntities.get(cursor);
            if (raw instanceof IBigCannonBlockEntity cbe && cbe.cannonBehavior() != null) {
                StructureTemplate.StructureBlockInfo info = cbe.cannonBehavior().block();
                hash = hash * 31 + (info == null || info.state() == null || info.state().isAir()
                        ? 0 : info.state().hashCode());
            }
            if (push == null) break;
            cursor = cursor.relative(push);
        }
        return hash;
    }

    /** 弹药库方块在船坞里 tick，绑定时记下的是主世界坐标。要到每张图里把船找回来。 */
    private static Object shipOf(ServerLevel level, long shipId) {
        Object ship = VS2ReflectionHelper.getShipById(level, shipId);
        if (ship != null) return ship;
        if (level.getServer() == null) return VS2ReflectionHelper.getLoadedShipById(shipId);
        for (ServerLevel other : level.getServer().getAllLevels()) {
            if (other == level) continue;
            ship = VS2ReflectionHelper.getShipById(other, shipId);
            if (ship != null) return ship;
        }
        return VS2ReflectionHelper.getLoadedShipById(shipId);
    }

    /**
     * 把一发推进药室。速射闩成功时不会再走这里。
     *
     * @return false 炮架不是螺闩/滑闩巨炮，或药室塞不进去
     */
    public static boolean loadIntoBore(BlockEntity mount, ItemStack stack) {
        MountedBigCannonContraption cannon = cannonOf(mount);
        if (cannon == null) return dualShell(mount, stack);
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(mount);
        if (poce == null || !poce.isAlive()) return false;
        if (quickfiring(cannon)) return false;
        BigCannonMunitionBlock munition = munitionOf(stack);
        if (munition == null) return false;
        Direction push = cannon.initialOrientation();
        BlockPos start = cannon.getStartPos();
        if (push == null || start == null) return false;
        BlockPos cursor = start;
        for (int i = 0; i < 24; i++) {
            BlockEntity raw = cannon.presentBlockEntities.get(cursor);
            if (!(raw instanceof IBigCannonBlockEntity cbe)) return false;
            if (isBreech(raw)) {
                cursor = cursor.relative(push);
                continue;
            }
            if (!isEmpty(cbe)) {
                cursor = cursor.relative(push);
                continue;
            }
            return place(cannon, poce, cursor, cbe, stack, munition, push);
        }
        return false;
    }

    /** 药包顶到炮闩这一头，把已经在膛里的弹往炮口推。塞不进的不算消耗。 */
    public static int loadPowder(BlockEntity mount, ItemStackHandler items, int max) {
        if (items == null || max <= 0) return 0;
        int placed = 0;
        for (int i = 0; i < items.getSlots() && placed < max; i++) {
            ItemStack slot = items.getStackInSlot(i);
            if (!MagazineAmmoSize.isPowder(slot)) continue;
            while (placed < max && !slot.isEmpty()) {
                ItemStack one = slot.copy();
                one.setCount(1);
                if (!pushPowder(mount, one) && !dualPowder(mount, one) && !taovPowder(mount, one)) return placed;
                if (slot.getCount() <= 1) {
                    items.setStackInSlot(i, ItemStack.EMPTY);
                    slot = items.getStackInSlot(i);
                } else {
                    ItemStack left = slot.copy();
                    left.shrink(1);
                    items.setStackInSlot(i, left);
                    slot = left;
                }
                placed++;
            }
        }
        return placed;
    }

    private static boolean taovPowder(BlockEntity mount, ItemStack one) {
        int before = boreFingerprint(mount);
        ItemStack via = MagazineTaovBridge.tryReload(mount, one, false);
        if (via != null && via != ItemStack.EMPTY && via.getCount() < one.getCount()) return true;
        return boreFingerprint(mount) != before;
    }

    private static boolean pushPowder(BlockEntity mount, ItemStack one) {
        MountedBigCannonContraption cannon = cannonOf(mount);
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(mount);
        if (cannon == null || poce == null || !poce.isAlive()) return false;
        BigCannonMunitionBlock munition = munitionOf(one);
        Direction push = cannon.initialOrientation();
        BlockPos start = cannon.getStartPos();
        if (munition == null || push == null || start == null) return false;
        BlockPos seat = chamberSeat(cannon, start, push);
        if (seat == null) return false;
        if (!clearTowardMuzzle(cannon, poce, seat, 0)) return false;
        BlockEntity raw = cannon.presentBlockEntities.get(seat);
        if (!(raw instanceof IBigCannonBlockEntity cbe) || !isEmpty(cbe)) return false;
        return place(cannon, poce, seat, cbe, one, munition, push);
    }

    private static boolean clearTowardMuzzle(MountedBigCannonContraption cannon, PitchOrientedContraptionEntity poce,
                                             BlockPos pos, int depth) {
        if (depth > 24) return false;
        BlockEntity raw = cannon.presentBlockEntities.get(pos);
        if (!(raw instanceof IBigCannonBlockEntity src)) return false;
        if (isEmpty(src)) return true;
        Direction push = cannon.initialOrientation();
        if (push == null) return false;
        BlockPos next = pos.relative(push);
        if (!clearTowardMuzzle(cannon, poce, next, depth + 1)) return false;
        BlockEntity dstRaw = cannon.presentBlockEntities.get(next);
        if (!(dstRaw instanceof IBigCannonBlockEntity dst) || !isEmpty(dst)) return false;
        StructureTemplate.StructureBlockInfo moving = src.cannonBehavior().block();
        dst.cannonBehavior().loadBlock(moving);
        src.cannonBehavior().removeBlock();
        Set<BlockPos> changed = new HashSet<>();
        changed.add(pos);
        changed.add(next);
        BigCannonBlock.writeAndSyncMultipleBlockData(changed, poce, cannon);
        return true;
    }

    private static boolean place(MountedBigCannonContraption cannon, PitchOrientedContraptionEntity poce,
                                 BlockPos pos, IBigCannonBlockEntity cbe, ItemStack stack,
                                 BigCannonMunitionBlock munition, Direction push) {
        if (!isEmpty(cbe)) return false;
        StructureTemplate.StructureBlockInfo load = munition.getHandloadingInfo(stack, pos, push);
        BigCannonBehavior behavior = cbe.cannonBehavior();
        if (behavior == null || !behavior.canLoadBlock(load)) return false;
        StructureTemplate.StructureBlockInfo old = cannon.getBlocks().get(pos);
        if (old == null) return false;
        if (!behavior.tryLoadingBlock(load)) return false;
        BigCannonBlock.writeAndSyncSingleBlockData((BlockEntity) cbe, old, poce, cannon);
        return true;
    }

    private static BlockPos chamberSeat(MountedBigCannonContraption cannon, BlockPos start, Direction push) {
        BlockPos cursor = start;
        for (int i = 0; i < 24; i++) {
            BlockEntity raw = cannon.presentBlockEntities.get(cursor);
            if (!(raw instanceof IBigCannonBlockEntity)) return null;
            if (!isBreech(raw)) return cursor;
            cursor = cursor.relative(push);
        }
        return null;
    }

    private static boolean quickfiring(MountedBigCannonContraption cannon) {
        Direction push = cannon.initialOrientation();
        BlockPos start = cannon.getStartPos();
        if (push == null || start == null) return false;
        BlockEntity breech = cannon.presentBlockEntities.get(start.relative(push.getOpposite()));
        return breech instanceof QuickfiringBreechBlockEntity;
    }

    private static boolean isBreech(BlockEntity be) {
        return be instanceof QuickfiringBreechBlockEntity || be instanceof AbstractBigCannonBreechBlockEntity
                || be instanceof rbasamoyai.createbigcannons.cannons.big_cannons.breeches.screw_breech.ScrewBreechBlockEntity;
    }

    private static boolean isEmpty(IBigCannonBlockEntity cbe) {
        if (cbe == null || cbe.cannonBehavior() == null) return false;
        StructureTemplate.StructureBlockInfo info = cbe.cannonBehavior().block();
        return info == null || info.state() == null || info.state().isAir();
    }

    private static BigCannonMunitionBlock munitionOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        if (stack.getItem() instanceof BlockItem blockItem
                && blockItem.getBlock() instanceof BigCannonMunitionBlock munition) {
            return munition;
        }
        return null;
    }

    public static MagazineBoreView inspect(BlockEntity mount) {
        MagazineBoreView view = new MagazineBoreView();
        MountedBigCannonContraption cannon = cannonOf(mount);
        if (cannon == null) return dualView(mount);
        view.cannon = true;
        view.quickfire = quickfiring(cannon);
        Direction push = cannon.initialOrientation();
        BlockPos start = cannon.getStartPos();
        if (push == null || start == null) return view;
        BlockPos seat = chamberSeat(cannon, start, push);
        if (seat == null) return view;
        BlockPos cursor = seat;
        for (int i = 0; i < 8 && cursor != null; i++) {
            int kind = kindAt(cannon, cursor);
            if (i == 0) {
                view.seatKind = kind;
                view.seatPropellant = kind == 2;
                view.power = powerAt(cannon, cursor);
                view.damp = dampAt(cannon, cursor);
            }
            if (kind == 1) view.hasShell = true;
            if (kind == 0 && i > 0) break;
            cursor = cursor.relative(push);
        }
        view.full = view.hasShell && view.seatPropellant;
        return view;
    }

    private static int kindAt(MountedBigCannonContraption cannon, BlockPos pos) {
        StructureTemplate.StructureBlockInfo info = infoAt(cannon, pos);
        if (info == null || info.state() == null || info.state().isAir()) return 0;
        var block = info.state().getBlock();
        if (block instanceof rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlock
                || block instanceof rbasamoyai.createbigcannons.munitions.big_cannon.propellant.PowderChargeBlock) {
            return 2;
        }
        if (block instanceof rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlock
                || block instanceof BigCannonMunitionBlock) {
            return 1;
        }
        return 3;
    }

    private static int powerAt(MountedBigCannonContraption cannon, BlockPos pos) {
        StructureTemplate.StructureBlockInfo info = infoAt(cannon, pos);
        if (info == null || info.state() == null || info.state().isAir()) return 0;
        int power = info.nbt() == null ? 0 : info.nbt().getInt("Power");
        if (power > 0) return power;
        var block = info.state().getBlock();
        if (block instanceof rbasamoyai.createbigcannons.munitions.big_cannon.propellant.PowderChargeBlock
                || block instanceof rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlock) {
            return 1;
        }
        return 0;
    }

    private static boolean dampAt(MountedBigCannonContraption cannon, BlockPos pos) {
        StructureTemplate.StructureBlockInfo info = infoAt(cannon, pos);
        if (info == null) return false;
        if (info.nbt() != null && info.nbt().getBoolean("Damp")) return true;
        return info.state() != null && info.state().getOptionalValue(
                rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlock.DAMP).orElse(false);
    }

    private static StructureTemplate.StructureBlockInfo infoAt(MountedBigCannonContraption cannon, BlockPos pos) {
        BlockEntity raw = cannon.presentBlockEntities.get(pos);
        if (!(raw instanceof IBigCannonBlockEntity cbe) || cbe.cannonBehavior() == null) return null;
        return cbe.cannonBehavior().block();
    }

    private static int dualFingerprint(BlockEntity mount) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("cbcmoreshells")) return 0;
        return MagazineDualBore.fingerprint(mount);
    }

    private static boolean dualShell(BlockEntity mount, ItemStack stack) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("cbcmoreshells")) return false;
        return MagazineDualBore.loadShell(mount, stack);
    }

    private static boolean dualPowder(BlockEntity mount, ItemStack one) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("cbcmoreshells")) return false;
        return MagazineDualBore.loadPowder(mount, one);
    }

    private static MagazineBoreView dualView(BlockEntity mount) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("cbcmoreshells")) return new MagazineBoreView();
        return MagazineDualBore.inspect(mount);
    }

    private static MountedBigCannonContraption cannonOf(BlockEntity mount) {
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(mount);
        if (poce == null || !(poce.getContraption() instanceof MountedBigCannonContraption cannon)) return null;
        if (MagazineCannonFilter.containsNaval(cannon)) return null;
        return cannon;
    }
}
