package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import java.util.List;

/** Small descriptor. Materialize the blocks of a strip only when it actually has work. */
final class FrontStrip {
    final FrontEdge edge;
    final int index, side, stage, band;
    final long id;
    List<FrontPiece> parts;
    int current;

    FrontStrip(FrontEdge edge,int index,int side,int stage) {
        this(edge,index,side,stage,0);
    }
    FrontStrip(FrontEdge edge,int index,int side,int stage,int band) {
        this.edge=edge;this.index=index;this.side=side;this.stage=stage;this.band=band;
        this.id=edge.key(index,side,band);
    }
    static int seal(int stage) { return 1<<(20+stage); }
    // Only the primary path has more work after its first stage. Finishing
    // another path once is sufficient, including when first visited at day 7.
    static int seal(int band,int stage){return seal(band==0?stage:FrontPlan.firstStage(band));}
    FrontPiece next(long done) {
        if(parts==null) {
            // The first city survey lays the entire firing lane, without the later craters or shelters.
            if((edge.city()>=0 || edge.drill()) && band==0 && stage==1)
                parts=FrontPlan.band(edge,index,side,2,0).stream().filter(p->p.part()<8).toList();
            else parts=FrontPlan.band(edge,index,side,stage,band);
        }
        while(current<parts.size()) {
            FrontPiece p=parts.get(current);
            if((done&(1L<<p.part()))==0) return p;
            current++;
        }
        return null;
    }
}
