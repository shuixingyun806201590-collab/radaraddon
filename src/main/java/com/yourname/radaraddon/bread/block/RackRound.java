package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.fleet.FleetRound;
import com.yourname.radaraddon.fleet.FleetRegistry;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import java.util.function.Supplier;

public enum RackRound implements StringRepresentable {
    EMPTY("empty", 2, null),
    CLOSE1("close1", 13, MianbaosModernwarfareModItems.CLOSEMISSILE_1),
    CLOSE2("close2", 16, MianbaosModernwarfareModItems.CLOSEMISSILE_2),
    MEDIUM("medium", 20, MianbaosModernwarfareModItems.MEDIUM_MISSILE),
    FAR1("far1", 14, MianbaosModernwarfareModItems.FAR_MISSILE_1),
    FAR2("far2", 17, MianbaosModernwarfareModItems.FAR_MISSILE_2),
    AIM54(FleetRound.AIM54), AIM260(FleetRound.AIM260), R37M(FleetRound.R37M),
    LIGHT_IR_A("light_ir_a",80,MianbaosModernwarfareModItems.LIGHT_IR_A),
    LIGHT_IR_B("light_ir_b",81,MianbaosModernwarfareModItems.LIGHT_IR_B),
    LIGHT_IR_C("light_ir_c",82,MianbaosModernwarfareModItems.LIGHT_IR_C),
    MEDIUM_RADAR_A("medium_radar_a",83,MianbaosModernwarfareModItems.MEDIUM_RADAR_A),
    AIR_MEDIUM_ANTISHIP(FleetRound.AIR_MEDIUM_ANTISHIP,84);

    public final FleetRound fleet;
    private final String name;
    public final byte kind;
    private final Supplier<Item> item;
    private static final RackRound[] ROUNDS = values();

    RackRound(String name, int kind, Supplier<Item> item) {
        this.fleet = null;
        this.name = name;
        this.kind = (byte) kind;
        this.item = item;
    }

    RackRound(FleetRound fleet) { this(fleet,fleet.rackKind()); }

    RackRound(FleetRound fleet,int kind) {
        this.fleet = fleet;
        this.name = fleet.id;
        this.kind = (byte)kind;
        this.item = () -> FleetRegistry.AMMO.get(fleet).get();
    }

    public String getSerializedName() { return name; }
    public Item item() { return item == null ? null : item.get(); }
    public static RackRound byKind(int kind) {
        for(RackRound r:ROUNDS)if(r.kind==kind)return r;return EMPTY;
    }

    public static RackRound of(ItemStack stack) {
        for (RackRound round : ROUNDS)
            if (round.item != null && stack.is(round.item.get())) return round;
        return EMPTY;
    }
}
