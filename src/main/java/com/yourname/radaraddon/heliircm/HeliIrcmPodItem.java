package com.yourname.radaraddon.heliircm;

import java.util.function.Consumer;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/** Client initialization must not depend on fields initialized after the Item constructor. */
public final class HeliIrcmPodItem extends HeliIrcmItem {
    public HeliIrcmPodItem(Block block, Properties properties) { super(block, properties); }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new com.yourname.radaraddon.heliircm.client.HeliIrcmItemExtension());
    }
}
