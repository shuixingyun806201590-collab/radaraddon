package com.yourname.radaraddon.campaign;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;

/** Independent regression: the production incremental loader must accept the real shipped resource metadata. */
public final class ActualVillageTemplateCheck {
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        try (var loader = new CampaignVillageTemplateLoad(Files.newBufferedReader(Path.of(args[0])), value -> Blocks.STONE.defaultBlockState())) {
            int steps = 0;
            while (!loader.step()) if (++steps > 100_000) throw new AssertionError("template decode did not finish within its finite input bound");
            if (loader.result == null || loader.result.blocks.isEmpty()) throw new AssertionError("shipped building has no decoded blocks");
            System.out.println("PASS actual shipped template: " + args[0] + "; blocks=" + loader.result.blocks.size() + "; steps=" + steps);
        }
    }
}
