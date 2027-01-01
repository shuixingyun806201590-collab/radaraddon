package com.yourname.radaraddon.worldgen.continent;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;

/** Lazily resolved once on first placement. Planning and offline shape checks need no registries. */
final class BridgeBlocks {
    private BridgeBlocks() {}
    static final BlockState[] STATES = new BlockState[BridgeMaterial.values().length];

    static {
        for (BridgeMaterial material : BridgeMaterial.values()) {
            try {
                STATES[material.ordinal()] = BlockStateParser.parseForBlock(
                        BuiltInRegistries.BLOCK.asLookup(), material.state, false).blockState();
            } catch (CommandSyntaxException e) {
                throw new IllegalStateException("Invalid bridge block " + material.state, e);
            }
        }
    }
}
