package com.yourname.radaraddon.destruction;



/** One object, one destruction request. Never sum unrelated fire or count reported hit cells as mass. */
final class AirframeLoss {
    final Object hull;
    final double initial;
    double removed;
    int pendingBlocks;
    boolean resolved;
    AirframeLoss(Object hull,double initial){this.hull=hull;this.initial=initial;}
    boolean lost(Object ship,double before,double after){
        if(resolved || ship!=hull || !(initial>0) || !Double.isFinite(initial)
                || !(after>0) || !(before>after) || !Double.isFinite(before))return false;
        removed+=before-after;
        return resolved=removed>initial*.70 && after<initial*.30;
    }
}
