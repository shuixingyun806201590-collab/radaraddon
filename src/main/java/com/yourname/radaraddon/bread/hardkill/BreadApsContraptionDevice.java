package com.yourname.radaraddon.bread.hardkill;

import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.contraption.weapon.WeaponDevice;
import com.yourname.radaraddon.contraption.weapon.WeaponMount;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Runs the existing vehicle APS once in its captured Create frame; the inventory remains the captured BE. */
public final class BreadApsContraptionDevice implements WeaponDevice {
    @Override
    public boolean supports(BlockState state) {
        return state.getBlock() instanceof BreadApsLauncherBlock || state.getBlock() instanceof BreadApsBaseBlock;
    }

    @Override
    public boolean permitsMissingNbt(BlockState state) {
        // Old sand bases had no BE. A fresh empty base is safe; a launcher must keep its original ammunition/FE.
        return state.getBlock() instanceof BreadApsBaseBlock;
    }

    @Override
    public void tick(WeaponMount mount) {
        if (!(mount.blockEntity() instanceof BreadApsBlockEntity be)) return;
        ContraptionWeapons.run(mount, () -> {
            BlockState state = mount.state();
            if (!(state.getBlock() instanceof BreadApsLauncherBlock launcher)) return;
            if (!mount.level().isClientSide()) be.syncRoundsIfNeeded();
            state = mount.state();
            if (!state.getValue(BreadApsLauncherBlock.POWERED)) return;
            if (mount.level().isClientSide()) {
                if (launcher.kind() == BreadApsKind.ROTATING) be.turnHead();
            } else {
                BreadApsEngage.tick(mount.level(), mount.original(), state, be);
            }
        });
    }

    @Override
    public boolean interact(WeaponMount mount, Player player, InteractionHand hand, Direction side) {
        if (!supports(mount.state()) || !(mount.blockEntity() instanceof BreadApsBlockEntity)) return false;
        return ContraptionWeapons.call(mount, () -> mount.state().use(mount.level(), player, hand,
                new BlockHitResult(Vec3.atCenterOf(mount.original()), side, mount.original(), false)).consumesAction());
    }
}
