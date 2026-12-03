package com.yourname.radaraddon.item;

import com.yourname.radaraddon.client.Sapfir23ItemClient;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import java.util.function.Consumer;

public final class Sapfir23BlockItem extends BlockItem {

    public Sapfir23BlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new Sapfir23ItemClient());
    }
}
