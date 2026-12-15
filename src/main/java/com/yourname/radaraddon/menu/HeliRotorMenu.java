package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;

/** 旋翼：推力百分比 + 倾角，对齐控制学喷气。 */
public class HeliRotorMenu extends AbstractContainerMenu {
    public static final int DATA_TARGET = 0;   // 指令推力 0..1000
    public static final int DATA_THROTTLE = 1; // 实际推力 0..1000
    public static final int DATA_RPM = 2;      // Create RPM * 10
    public static final int DATA_AUTO = 3;     // 过载=1（旧 AUTO 槽）
    public static final int DATA_CONNECTED = 4;
    public static final int DATA_KIND = 5;
    public static final int DATA_H_TILT = 6;   // deg * 10
    public static final int DATA_V_TILT = 7;
    public static final int DATA_KINETIC = 8;  // 0..1500
    public static final int DATA_DELIVERED = 9;
    public static final int DATA_MAX = 10;
    private static final int DATA_DELIVERED_HIGH = 11;
    private static final int DATA_MAX_HIGH = 12;
    public static final int DATA_COUNT = 13;

    private final BlockPos pos;
    private final ContainerData data;

    public HeliRotorMenu(int id, BlockPos pos, ContainerData data) {
        super(RadarAddonMod.HELI_ROTOR_MENU.get(), id);
        this.pos = pos;
        this.data = data;
        addDataSlots(this.data);
    }

    public HeliRotorMenu(int id, Inventory inv, FriendlyByteBuf buf) {
        this(id, buf.readBlockPos(), new SimpleContainerData(DATA_COUNT));
    }

    public BlockPos getBlockPos() { return pos; }
    public ContainerData getData() { return data; }

    public float getTargetThrottle() { return data.get(DATA_TARGET) / 1000.0f; }
    public float getThrottle() { return data.get(DATA_THROTTLE) / 1000.0f; }
    public float getRpm() { return data.get(DATA_RPM) / 10.0f; }
    public boolean isOverstressed() { return data.get(DATA_AUTO) != 0; }
    public boolean isAuto() { return false; }
    public boolean isConnected() { return data.get(DATA_CONNECTED) != 0; }
    public int getKindOrdinal() { return data.get(DATA_KIND); }
    public float getHorizontalTiltDeg() { return data.get(DATA_H_TILT) / 10.0f; }
    public float getVerticalTiltDeg() { return data.get(DATA_V_TILT) / 10.0f; }
    public float getKineticFactor() { return data.get(DATA_KINETIC) / 1000.0f; }
    // Container property updates may narrow to signed shorts. Preserve full newtons and reverse thrust.
    public static void writeThrust(ContainerData slots, int delivered, int max) {
        slots.set(DATA_DELIVERED, delivered & 0xffff);
        slots.set(DATA_DELIVERED_HIGH, delivered >> 16);
        slots.set(DATA_MAX, max & 0xffff);
        slots.set(DATA_MAX_HIGH, max >> 16);
    }

    public int getDeliveredNewtons() { return (data.get(DATA_DELIVERED) & 0xffff) | (data.get(DATA_DELIVERED_HIGH) << 16); }
    public int getMaxNewtons() { return (data.get(DATA_MAX) & 0xffff) | (data.get(DATA_MAX_HIGH) << 16); }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        if (player == null || player.level() == null) return false;
        return ShipBlockAccess.isPlayerNear(player, player.level(), pos, 12.0);
    }
}
