package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.contraption.weapon.WeaponDevice;
import com.yourname.radaraddon.contraption.weapon.WeaponMount;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkHooks;

/** Exact moving machine-gun station. Ammo, controls and cooldown remain the original RCWS implementation. */
public final class RcwsContraptionDevice implements WeaponDevice {
    @Override public boolean supports(BlockState state) {return state.getBlock() instanceof MgRcwsBlock;}
    @Override public boolean permitsMissingNbt(BlockState state) {return state.getBlock() instanceof LegacyMgRcwsBlock&&!state.getValue(LegacyMgRcwsBlock.ANIMATED);}
    private static void activate(WeaponMount mount) {
        if(mount.state().getBlock() instanceof LegacyMgRcwsBlock&&!mount.state().getValue(LegacyMgRcwsBlock.ANIMATED))
            ContraptionWeapons.setState(mount.level(),mount.original(),mount.state().setValue(LegacyMgRcwsBlock.ANIMATED,true),3);
    }
    @Override public void tick(WeaponMount mount) {
        if(mount.level().isClientSide||!(mount.blockEntity() instanceof RcwsStationBlockEntity station))return;
        activate(mount);station.serviceAim();station.serviceSync();
    }
    @Override public boolean interact(WeaponMount mount,Player player,InteractionHand hand,Direction side) {
        if(!(mount.blockEntity() instanceof RcwsStationBlockEntity station))return false;
        var stack=player.getItemInHand(hand);
        boolean ammo=MgRcwsBlock.isAmmoBox(stack);
        if(!ammo&&!stack.isEmpty())return false;
        if(mount.level().isClientSide)return true;
        if(!(player instanceof ServerPlayer sp))return false;
        activate(mount);
        if(ammo) {
            int rounds=MgRcwsBlock.boxRounds(stack);
            if(rounds<=0)sp.displayClientMessage(net.minecraft.network.chat.Component.literal("§e弹箱已经用空"),true);
            else if(station.loadGun(rounds)) {
                if(!player.getAbilities().instabuild)stack.shrink(1);
                sp.displayClientMessage(net.minecraft.network.chat.Component.literal("§a机枪已装填 "+station.gunAmmo()+" 发"),true);
            } else sp.displayClientMessage(net.minecraft.network.chat.Component.literal("§e弹箱还没打完"),true);
        } else {
            ContraptionWeapons.sync(mount,sp);
            NetworkHooks.openScreen(sp,new RcwsStationOpener(mount.original(),mount.original(),mount.state().getBlock().getName(),mount.address()),
                buf->{buf.writeBlockPos(mount.original());buf.writeBlockPos(mount.original());buf.writeBoolean(true);mount.address().write(buf);});
        }
        return true;
    }
}
