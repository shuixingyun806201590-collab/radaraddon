package com.yourname.radaraddon.linecharge;

import com.yourname.radaraddon.contraption.weapon.WeaponDevice;
import com.yourname.radaraddon.contraption.weapon.WeaponMount;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;

/** Both clicked halves route to one BACK block entity; the FRONT never owns a second charge or inventory. */
public final class LineChargeContraptionDevice implements WeaponDevice {
    @Override public boolean supports(BlockState state){return state.getBlock() instanceof LineChargeLauncherBlock;}
    @Override public BlockPos interactionRoot(BlockState state,BlockPos clickedLocal){return LineChargeLauncherBlock.backOf(state,clickedLocal);}
    @Override public void tick(WeaponMount mount) { /* Flight and detonation already have one native SavedData service. */ }
    @Override public boolean interact(WeaponMount mount,Player player,InteractionHand hand,Direction side){
        if(!(mount.blockEntity() instanceof LineChargeLauncherBlockEntity))return false;
        var stack=player.getItemInHand(hand);
        if(!stack.isEmpty()&&!stack.is(LineChargeRegistry.CHARGE.get()))return false;
        return mount.state().use(mount.level(),player,hand,new net.minecraft.world.phys.BlockHitResult(
                mount.point(net.minecraft.world.phys.Vec3.atCenterOf(mount.original())),side,mount.original(),false)).consumesAction();
    }
}
