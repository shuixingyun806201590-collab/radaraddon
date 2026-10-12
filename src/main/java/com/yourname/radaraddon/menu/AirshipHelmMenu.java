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

/** 飞艇驾驶台：前进/转向/高度/总距/诊断。 */
public class AirshipHelmMenu extends AbstractContainerMenu {

    public static final int DATA_THRUST = 0;
    public static final int DATA_PIVOT = 1;
    public static final int DATA_POWER = 2;
    public static final int DATA_LIFT_KN = 3;
    public static final int DATA_THRUST_KN = 4;
    public static final int DATA_ROTORS = 5;
    public static final int DATA_CONNECTED = 6;
    public static final int DATA_TARGET_ALT = 7;
    public static final int DATA_CURRENT_ALT = 8;
    public static final int DATA_ALT_AUTO = 9;
    public static final int DATA_ALT_FORCE_KN = 10;
    public static final int DATA_COLLECTIVE = 11;
    public static final int DATA_AUTO_ROTORS = 12;
    public static final int DATA_COLLECTIVE_ON = 13;
    public static final int DATA_POWER_WARN = 14;
    public static final int DATA_OVERSTRESS = 15;
    public static final int DATA_LIFT_MARGIN = 16;   // ×100
    public static final int DATA_ECCENTRICITY = 17;  // ×10
    public static final int DATA_STRESS_SU = 18;
    public static final int DATA_STABILIZE = 19;
    public static final int DATA_BOOST = 20;
    public static final int DATA_INTEGRITY = 21;     // ×1000
    public static final int DATA_MANUAL_COLL = 22;
    public static final int DATA_FORM_CH = 23;
    public static final int DATA_PITCH_CMD = 24;
    public static final int DATA_ROLL_CMD = 25;
    public static final int DATA_ATT_PITCH = 26;   // ° ×10
    public static final int DATA_ATT_ROLL = 27;    // ° ×10
    public static final int DATA_ATT_HEADING = 28; // ° ×10 0..3600
    public static final int DATA_HDG_TGT = 29;     // °×10；负数=无航向保持
    public static final int DATA_GYRO_ON = 30;     // 0/1
    public static final int DATA_COUNT = 31;

    private final BlockPos pos;
    private final ContainerData data;

    public AirshipHelmMenu(int id, BlockPos pos, ContainerData data) {
        super(RadarAddonMod.AIRSHIP_HELM_MENU.get(), id);
        this.pos = pos;
        this.data = data;
        addDataSlots(this.data);
    }

    public AirshipHelmMenu(int id, Inventory inv, FriendlyByteBuf buf) {
        this(id, buf.readBlockPos(), new SimpleContainerData(DATA_COUNT));
    }

    public BlockPos getBlockPos() { return pos; }
    public ContainerData getData() { return data; }

    public float getThrust() { return data.get(DATA_THRUST) / 1000.0f; }
    public float getPivot() { return data.get(DATA_PIVOT) / 1000.0f; }
    public float getPower() { return data.get(DATA_POWER) / 1000.0f; }
    public int getLiftKN() { return data.get(DATA_LIFT_KN); }
    public int getThrustKN() { return data.get(DATA_THRUST_KN); }
    public int getRotors() { return data.get(DATA_ROTORS); }
    public boolean isConnected() { return data.get(DATA_CONNECTED) != 0; }
    public double getTargetAltitude() { return data.get(DATA_TARGET_ALT) / 10.0; }
    public double getCurrentAltitude() { return data.get(DATA_CURRENT_ALT) / 10.0; }
    public boolean isAltitudeAuto() { return data.get(DATA_ALT_AUTO) != 0; }
    public int getAltForceKN() { return data.get(DATA_ALT_FORCE_KN); }
    public float getCollective() { return data.get(DATA_COLLECTIVE) / 1000.0f; }
    public int getAutoRotors() { return data.get(DATA_AUTO_ROTORS); }
    public boolean isCollectiveDriving() { return data.get(DATA_COLLECTIVE_ON) != 0; }
    public boolean isPowerWarn() { return data.get(DATA_POWER_WARN) != 0; }
    public boolean isOverstressed() { return data.get(DATA_OVERSTRESS) != 0; }
    public float getLiftMargin() { return data.get(DATA_LIFT_MARGIN) / 100.0f; }
    public float getEccentricity() { return data.get(DATA_ECCENTRICITY) / 10.0f; }
    public int getStressSU() { return data.get(DATA_STRESS_SU); }
    public boolean isStabilize() { return data.get(DATA_STABILIZE) != 0; }
    public boolean isBoost() { return data.get(DATA_BOOST) != 0; }
    public float getIntegrityAvg() { return data.get(DATA_INTEGRITY) / 1000.0f; }
    public boolean isManualCollective() { return data.get(DATA_MANUAL_COLL) != 0; }
    public int getFormationChannel() { return data.get(DATA_FORM_CH); }
    public float getPitchCmd() { return data.get(DATA_PITCH_CMD) / 1000.0f; }
    public float getRollCmd() { return data.get(DATA_ROLL_CMD) / 1000.0f; }
    public float getAttPitchDeg() { return data.get(DATA_ATT_PITCH) / 10.0f; }
    public float getAttRollDeg() { return data.get(DATA_ATT_ROLL) / 10.0f; }
    public float getAttHeadingDeg() { return data.get(DATA_ATT_HEADING) / 10.0f; }
    /** 航向保持目标；无保持则 NaN */
    public float getHeadingHoldTargetDeg() {
        int v = data.get(DATA_HDG_TGT);
        return v < 0 ? Float.NaN : v / 10.0f;
    }
    public boolean hasHeadingHold() { return data.get(DATA_HDG_TGT) >= 0; }
    public boolean isGyroActive() { return data.get(DATA_GYRO_ON) != 0; }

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
