package com.yourname.radaraddon.campaign.client;

/** Adjacent district polygons enumerate the same edge in opposite directions. */
record XaeroDistrictEdge(int ax,int az,int bx,int bz) {
    static XaeroDistrictEdge of(int ax,int az,int bx,int bz) {
        return ax<bx || ax==bx && az<bz ? new XaeroDistrictEdge(ax,az,bx,bz) : new XaeroDistrictEdge(bx,bz,ax,az);
    }
}
