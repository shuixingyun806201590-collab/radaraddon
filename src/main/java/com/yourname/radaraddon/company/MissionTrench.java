package com.yourname.radaraddon.company;

import com.yourname.radaraddon.campaign.DailyTrenchSite;
import com.yourname.radaraddon.campaign.DailyWorksDesign;
import com.yourname.radaraddon.campaign.front.FrontBlock;
import com.yourname.radaraddon.campaign.front.FrontEdge;
import com.yourname.radaraddon.campaign.front.FrontPlan;

import java.util.Comparator;
import java.util.List;

/** One compact drill strip. Keep the field's ditch, spurs, wire and shelter as a single unit. */
final class MissionTrench {
    static final int HALF=16, FRONT=-14, REAR=13;
    static final String SEATS="trenchSeats";
    // This seed has two firing steps, both wire belts and a connected spur behind the firing line.
    private static final FrontEdge EDGE=new FrontEdge(-1,-2,0,0,32,0,1,2,true);
    private static final int CENTER_Z=47;
    private static final List<FrontBlock> BLOCKS=FrontPlan.band(EDGE,0,1,4,0).stream()
            .filter(p -> p.part()<12 || p.part()==13 || p.part()==14 || p.part()==16)
            .flatMap(p -> p.blocks().stream())
            .sorted(Comparator.comparingInt(FrontBlock::dy)).toList();

    private MissionTrench() {}

    private static boolean board(FrontBlock b) {
        return b.dy()==-2 && b.state().equals("spruce_planks") && b.z()==FrontPlan.center(EDGE,b.x(),1,0);
    }

    static void visit(DailyWorksDesign.Sink sink) {
        // FrontBlock.dy is relative to the top soil. The mission root is the first block above it.
        for (var b:BLOCKS) sink.put(b.x()-HALF,b.dy()-1,b.z()-CENTER_Z,
                DailyTrenchSite.material(b.state()),board(b));
    }
}
