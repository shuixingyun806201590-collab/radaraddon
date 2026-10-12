package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.menu.NavalFireComputerMenu;
import com.yourname.radaraddon.navalfc.NavalFcBoard;
import com.yourname.radaraddon.navalfc.NavalFcPlotFxServer;
import com.yourname.radaraddon.navalfc.NavalFcSavedData;
import com.yourname.radaraddon.navalfc.NavalFcSlewBridge;
import com.yourname.radaraddon.network.NavalFcSyncPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public class NavalFireComputerBlockEntity extends BlockEntity implements MenuProvider {

    public NavalFireComputerBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.NAVAL_FIRE_COMPUTER_BE.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, NavalFireComputerBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;
        long sid = NavalFcSlewBridge.shipIdAt(sl, pos);
        if (sid == 0L) return;
        NavalFcSlewBridge.noteConsole(sid, pos);
        NavalFcBoard board = NavalFcSavedData.get(sl).board(sid);
        long t = sl.getGameTime();
        for (ServerPlayer p : sl.players()) {
            if (!(p.containerMenu instanceof NavalFireComputerMenu m) || !pos.equals(m.getBlockPos())) continue;
            if (t % 5 == 0) {
                RadarAddonNetwork.sendToClient(p, new NavalFcSyncPacket(board));
            }
            if (t % 2 == 0) {
                RadarAddonNetwork.sendToClient(p, NavalFcPlotFxServer.build(sl, sid, board.ownWorld));
            }
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.radaraddon.naval_fire_computer");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp) {
            long sid = NavalFcSlewBridge.shipIdAt(sl, worldPosition);
            if (sid != 0L) {
                NavalFcSlewBridge.noteConsole(sid, worldPosition);
                NavalFcSlewBridge.refreshShip(sl, sid);
                RadarAddonNetwork.sendToClient(sp, new NavalFcSyncPacket(NavalFcSavedData.get(sl).board(sid)));
                RadarAddonNetwork.sendToClient(sp, NavalFcPlotFxServer.build(sl, sid,
                        NavalFcSavedData.get(sl).board(sid).ownWorld));
            }
        }
        return new NavalFireComputerMenu(id, inv, worldPosition);
    }
}
