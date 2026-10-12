package com.yourname.radaraddon.magazine;

import com.cainiao1053.cbcmoreshells.cannon_control.contraption.MountedDualCannonContraption;
import com.cainiao1053.cbcmoreshells.cannons.dual_cannon.IDualCannonBlockEntity;
import com.cainiao1053.cbcmoreshells.cannons.dual_cannon.breeches.quick_firing_breech.DualCannonMountPoint;
import com.cainiao1053.cbcmoreshells.cannons.dual_cannon.breeches.quick_firing_breech.DualCannonQuickfiringBreechBlock;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.DualCannonProjectileBlock;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBehavior;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonMunitionBlock;

/**
 * cbcmoreshells 双管炮。弹头走 {@code loadProjectile}，药包走 {@code loadCartridge}。
 * 只在模组已加载时由 {@link MagazineBreechLoad} 调用，避免没装这个模组时去加载它的类。
 */
public final class MagazineDualBore {

    private MagazineDualBore() {}

    public static MagazineBoreView inspect(BlockEntity mount) {
        MagazineBoreView view = new MagazineBoreView();
        MountedDualCannonContraption dual = dualOf(mount);
        if (dual == null) return view;
        view.cannon = true;
        view.quickfire = quickfire(dual);
        Direction push = dual.initialOrientation();
        BlockPos start = dual.getStartPos();
        if (push == null || start == null) return view;
        BlockPos cursor = start;
        for (int i = 0; i < 8 && cursor != null; i++) {
            int kind = kindAt(dual, cursor);
            if (i == 0) {
                view.seatKind = kind;
                view.seatPropellant = kind == 2;
                view.power = kind == 2 ? powerAt(dual, cursor) : 0;
                view.damp = kind == 2 && dampAt(dual, cursor);
            }
            if (kind == 1) view.hasShell = true;
            if (kind == 0 && i > 0) break;
            cursor = cursor.relative(push);
        }
        if (!view.hasShell) {
            ItemStack loaded = loaded(dual);
            if (loaded != null && !loaded.isEmpty()) {
                view.hasShell = true;
                if (view.seatKind == 0) view.seatKind = 1;
            }
        }
        view.full = view.hasShell && view.seatPropellant;
        return view;
    }

    public static int fingerprint(BlockEntity mount) {
        MountedDualCannonContraption dual = dualOf(mount);
        if (dual == null) return 0;
        Direction push = dual.initialOrientation();
        BlockPos cursor = dual.getStartPos();
        if (cursor == null) return 0;
        int hash = 1;
        for (int i = 0; i < 8; i++) {
            StructureTemplate.StructureBlockInfo info = infoAt(dual, cursor);
            hash = hash * 31 + (info == null || info.state() == null || info.state().isAir()
                    ? 0 : info.state().hashCode());
            if (push == null) break;
            cursor = cursor.relative(push);
        }
        return hash;
    }

    public static boolean loadShell(BlockEntity mount, ItemStack stack) {
        MountedDualCannonContraption dual = dualOf(mount);
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(mount);
        BigCannonMunitionBlock munition = shellOf(stack);
        if (dual == null || poce == null || !poce.isAlive() || munition == null) return false;
        try {
            DualCannonMountPoint.loadProjectile(stack, munition, poce, dual);
        } catch (Throwable ignored) {
            return false;
        }
        return inspect(mount).hasShell;
    }

    public static boolean loadPowder(BlockEntity mount, ItemStack one) {
        MountedDualCannonContraption dual = dualOf(mount);
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(mount);
        BigCannonMunitionBlock munition = powderOf(one);
        if (dual == null || poce == null || !poce.isAlive() || munition == null) return false;
        int before = fingerprint(mount);
        try {
            DualCannonMountPoint.loadCartridge(one, munition, poce, dual);
        } catch (Throwable ignored) {
            return false;
        }
        return fingerprint(mount) != before;
    }

    private static MountedDualCannonContraption dualOf(BlockEntity mount) {
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(mount);
        if (poce == null || !poce.isAlive()) return null;
        if (!(poce.getContraption() instanceof MountedDualCannonContraption dual)) return null;
        return dual;
    }

    private static boolean quickfire(MountedDualCannonContraption dual) {
        Direction push = dual.initialOrientation();
        BlockPos start = dual.getStartPos();
        if (push == null || start == null) return false;
        BlockPos breech = start.relative(push.getOpposite());
        BlockEntity be = dual.presentBlockEntities.get(breech);
        if (be != null && be.getClass().getName().contains("QuickfiringBreech")) return true;
        StructureTemplate.StructureBlockInfo info = dual.getBlocks().get(breech);
        return info != null && info.state() != null
                && info.state().getBlock() instanceof DualCannonQuickfiringBreechBlock;
    }

    private static int kindAt(MountedDualCannonContraption dual, BlockPos pos) {
        StructureTemplate.StructureBlockInfo info = infoAt(dual, pos);
        if (info == null || info.state() == null || info.state().isAir()) return 0;
        Block block = info.state().getBlock();
        if (block instanceof DualCannonProjectileBlock) return 1;
        if (block instanceof rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlock
                || block instanceof rbasamoyai.createbigcannons.munitions.big_cannon.propellant.PowderChargeBlock) {
            return 2;
        }
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
        String path = id == null ? "" : id.getPath();
        if (path.contains("powder") || path.contains("propellant") || path.contains("cartridge")
                || path.contains("charge")) {
            return 2;
        }
        if (block instanceof BigCannonMunitionBlock) return 1;
        return 3;
    }

    private static int powerAt(MountedDualCannonContraption dual, BlockPos pos) {
        StructureTemplate.StructureBlockInfo info = infoAt(dual, pos);
        if (info == null) return 1;
        int power = info.nbt() == null ? 0 : info.nbt().getInt("Power");
        return power > 0 ? power : 1;
    }

    private static boolean dampAt(MountedDualCannonContraption dual, BlockPos pos) {
        StructureTemplate.StructureBlockInfo info = infoAt(dual, pos);
        if (info == null) return false;
        if (info.nbt() != null && info.nbt().getBoolean("Damp")) return true;
        return info.state() != null && info.state().getOptionalValue(
                rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlock.DAMP).orElse(false);
    }

    private static StructureTemplate.StructureBlockInfo infoAt(MountedDualCannonContraption dual, BlockPos pos) {
        if (pos == null || dual.presentBlockEntities == null) return null;
        BlockEntity raw = dual.presentBlockEntities.get(pos);
        if (!(raw instanceof IDualCannonBlockEntity cbe)) return null;
        BigCannonBehavior behavior = cbe.cannonBehavior();
        if (behavior == null) return null;
        return behavior.block();
    }

    private static ItemStack loaded(MountedDualCannonContraption dual) {
        try {
            ItemStack stack = dual.getLoadedMunition();
            return stack == null ? ItemStack.EMPTY : stack;
        } catch (Throwable ignored) {
            return ItemStack.EMPTY;
        }
    }

    private static BigCannonMunitionBlock shellOf(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof BlockItem item)) return null;
        if (!(item.getBlock() instanceof BigCannonMunitionBlock munition)) return null;
        if (munition instanceof DualCannonProjectileBlock) return munition;
        String name = munition.getClass().getName();
        if (name.contains("dual_cannon") && (name.contains("shell") || name.contains("shot") || name.contains("round"))) {
            return munition;
        }
        return null;
    }

    private static BigCannonMunitionBlock powderOf(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof BlockItem item)) return null;
        if (!(item.getBlock() instanceof BigCannonMunitionBlock munition)) return null;
        if (munition instanceof DualCannonProjectileBlock) return null;
        return munition;
    }
}
