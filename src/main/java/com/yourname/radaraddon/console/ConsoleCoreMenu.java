package com.yourname.radaraddon.console;

import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/**
 * 核心面板菜单（无物品槽）：天线页 + 诊断。开着它即 {@code AntennaBindOps.operatesConsole} 的"开着界面"。
 * 诊断数字是打开那一刻的快照。
 */
public class ConsoleCoreMenu extends AbstractContainerMenu {

    private final BlockPos pos;
    public final int panels;
    public final int frames;
    public final int members;
    public final int cables;
    public final boolean conflict;
    public final boolean hasLayout;

    public ConsoleCoreMenu(int id, Inventory inv, BlockPos pos, int panels, int frames, int members, int cables,
                           boolean conflict, boolean hasLayout) {
        super(ConsoleContent.CORE_MENU, id);
        this.pos = pos.immutable();
        this.panels = panels;
        this.frames = frames;
        this.members = members;
        this.cables = cables;
        this.conflict = conflict;
        this.hasLayout = hasLayout;
    }

    public static ConsoleCoreMenu read(int id, Inventory inv, FriendlyByteBuf buf) {
        return new ConsoleCoreMenu(id, inv, buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readBoolean(), buf.readBoolean());
    }

    public BlockPos getBlockPos() {
        return pos;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return ShipBlockAccess.isPlayerNear(player, player.level(), pos, NetworkGuards.DEFAULT_BLOCK_RANGE);
    }
}
