package com.yourname.radaraddon.gps;
record GpsSeedResult(GpsSeedWork work,byte status,int[] colors,short[] heights,String failure) {
    GpsSeedKey key(){return work.key();}
}
