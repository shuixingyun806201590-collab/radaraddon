package com.yourname.radaraddon.client;

import com.yourname.radaraddon.block.entity.RadarFeedBlockEntity;
import com.yourname.radaraddon.client.screen.RadarFeedScreen;
import com.yourname.radaraddon.radar.RadarFeedOpenSnap;
import com.yourname.radaraddon.radar.RadarFeedOps;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** 馈源开屏。独立顶层类。 */
@OnlyIn(Dist.CLIENT)
public final class RadarFeedClientHooks {

    private RadarFeedClientHooks() {}

    public static void openWorld(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof RadarFeedScreen) {
            return;
        }
        float ghz = RadarFeedOps.DEFAULT_GHZ;
        float hpbw = RadarFeedOps.DEFAULT_HPBW;
        int w = 1;
        int h = 1;
        int blocks = 1;
        float along = 4f;
        if (mc.level != null && pos != null) {
            BlockEntity be = ExistingBlockEntities.get(mc.level, pos);
            if (be instanceof RadarFeedBlockEntity feed) {
                ghz = feed.ghz();
                hpbw = feed.hpbw();
            }
            var ant = RadarFeedOps.nearestAntenna(mc.level, pos);
            if (ant != null) {
                ant.refreshAperturePublic();
                w = Math.max(1, ant.apertureW());
                h = Math.max(1, ant.apertureH());
                blocks = Math.max(1, ant.apertureBlocks());
                along = ant.feedAlong();
            }
        }
        RadarFeedOpenSnap snap = new RadarFeedOpenSnap(pos, 0, BlockPos.ZERO, ghz, hpbw, w, h, blocks, along);
        mc.setScreen(new RadarFeedScreen(snap));
    }

    public static void open(RadarFeedOpenSnap snap) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof RadarFeedScreen) {
            return;
        }
        mc.setScreen(new RadarFeedScreen(snap != null ? snap
                : new RadarFeedOpenSnap(BlockPos.ZERO, 0, BlockPos.ZERO,
                RadarFeedOps.DEFAULT_GHZ, RadarFeedOps.DEFAULT_HPBW, 1, 1, 4f)));
    }
}
