package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.contraption.weapon.WeaponDevice;
import com.yourname.radaraddon.contraption.weapon.WeaponMount;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkHooks;

/** Create's own click packet, exact clicked cell, and the gun's original ammo/control logic. */
public final class BreadHmgContraptionDevice implements WeaponDevice {
    @Override public boolean supports(BlockState state) { return state.getBlock() instanceof BreadHmgBlock; }
    @Override public boolean permitsMissingNbt(BlockState state) {
        return state.getBlock() instanceof BreadHmgStandBlock && !state.getValue(BreadHmgStandBlock.ANIMATED);
    }
    private static void activate(WeaponMount mount) {
        var state=mount.state();
        if(state.getBlock() instanceof BreadHmgStandBlock && !state.getValue(BreadHmgStandBlock.ANIMATED))
            ContraptionWeapons.setState(mount.level(),mount.original(),state.setValue(BreadHmgStandBlock.ANIMATED,true),3);
    }
    @Override public void tick(WeaponMount mount) {
        if(!(mount.level() instanceof ServerLevel level) || !(mount.blockEntity() instanceof BreadHmgGun gun)) return;
        activate(mount);
        // A structure is serviced each tick; successful shots retain the world's original three-tick cadence.
        BreadHmgControl.tick(level,mount.original(),gun);
    }
    @Override public boolean interact(WeaponMount mount,Player player,InteractionHand hand,Direction side) {
        if(!(mount.blockEntity() instanceof BreadHmgGun)) return false;
        var held=player.getItemInHand(hand);
        if(!BreadHmgAmmo.isBox(held)&&!held.isEmpty()&&!player.isShiftKeyDown()) return false;
        if(mount.level().isClientSide) return true;
        if(!(player instanceof ServerPlayer sp)) return false;
        activate(mount);
        if(BreadHmgAmmo.isBox(held)) BreadHmgAmmo.use(mount.level(),mount.original(),player,held);
        else if(player.isShiftKeyDown() && mount.blockEntity() instanceof net.minecraft.world.MenuProvider provider) {
            ContraptionWeapons.sync(mount,sp);
            NetworkHooks.openScreen(sp,provider,buf->{buf.writeBlockPos(mount.original());buf.writeBoolean(true);mount.address().write(buf);});
        }
        else if(held.isEmpty()) BreadHmgControl.mount(sp,mount.original());
        return true;
    }
}
