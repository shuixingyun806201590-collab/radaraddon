package com.yourname.radaraddon.item;

import com.yourname.radaraddon.block.AirborneRadarHardware;
import com.yourname.radaraddon.client.TieredAirborneRadarItemClient;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import java.util.function.Consumer;

public final class TieredAirborneRadarBlockItem extends BlockItem {
    private final AirborneRadarHardware hardware;

    public TieredAirborneRadarBlockItem(Block block, Properties properties, AirborneRadarHardware hardware) {
        super(block, properties);
        this.hardware = hardware;
    }

    public AirborneRadarHardware hardware() {
        return hardware;
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        // Forge may invoke this from Item's constructor. The renderer reads the
        // finished item's hardware from the stack, never from a half-built item.
        consumer.accept(new TieredAirborneRadarItemClient());
    }
}
