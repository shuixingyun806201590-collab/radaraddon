package com.yourname.radaraddon.item;

import com.yourname.radaraddon.client.N001ItemClient;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import java.util.function.Consumer;

public final class N001BlockItem extends BlockItem {

    public N001BlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new N001ItemClient());
    }
}
