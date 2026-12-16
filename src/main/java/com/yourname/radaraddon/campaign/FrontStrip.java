package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import java.util.List;

/** Small descriptor. Materialize the blocks of a strip only when it actually has work. */
final class FrontStrip {
    final FrontEdge edge;
    final int index, side, stage;
    final long id;
    List<FrontPiece> parts;
    int current;

    FrontStrip(FrontEdge edge,int index,int side,int stage) {
        this.edge=edge;this.index=index;this.side=side;this.stage=stage;
        this.id=edge.key(index,side,0);
    }
    static int seal(int stage) { return 1<<(20+stage); }
    FrontPiece next(int done) {
        if(parts==null) parts=FrontPlan.strip(edge,index,side,stage);
        while(current<parts.size()) {
            FrontPiece p=parts.get(current);
            if((done&(1<<p.part()))==0) return p;
            current++;
        }
        return null;
    }
}
