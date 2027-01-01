package com.yourname.radaraddon.dhground;

import com.yourname.radaraddon.campaign.CampaignRoadStyle;
import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.worldgen.continent.RuralRoadTest;
import com.yourname.radaraddon.worldgen.continent.TrunkSegment;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import org.junit.Test;
import static org.junit.Assert.*;

public class RuralMaterialTest {
    @Test public void everyRuralSampleCarriesTheActualBlockMapColourAndNoWaterFlag() {
        var biomes=RuralRoadTest.registry();
        var segment=new TrunkSegment(-64,0,64,0,70,70,0,false,null,TrunkSegment.RURAL);
        var codes=new byte[DhGroundColours.SAMPLES*2];
        for(int i=0;i<biomes.size();i++) for(int x=-32;x<32;x++) for(int z=-4;z<=4;z++) {
            int side=Math.abs(z);
            int op=side==4?RoadKind.OP_SHOULDER:side==3?RoadKind.OP_SURFACE_EDGE:RoadKind.OP_SURFACE;
            var block=CampaignRoadStyle.block(i,op,x,70,z,side==2?1:side,63);
            int material=DhGroundMaker.ruralMaterial(biomes.getHolder(i).orElseThrow(),segment,x,z);
            DhGroundColours.put(codes,0,i,material);
            assertEquals(i,DhGroundColours.palette(codes,0));
            assertEquals(block.getMapColor(EmptyBlockGetter.INSTANCE,BlockPos.ZERO).id,
                    DhGroundColours.kind(codes,0)-DhGroundMaterial.RURAL_BASE);
            assertTrue(DhGroundMaterial.rural(material));
            assertFalse(DhGroundColours.wet(material));
        }
        assertFalse(DhGroundMaterial.rural(DhGroundMaterial.BALLAST));
        assertFalse(DhGroundMaterial.rural(128));
    }
}
