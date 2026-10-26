package com.yourname.radaraddon.client.worldmap;

/** DH wrapper identity is part of ownership even when dimension names happen to match. */
final class WorldMapDhKey {
    final long epoch;final Object wrapper;final int x,z;
    WorldMapDhKey(long epoch,Object wrapper,int x,int z){this.epoch=epoch;this.wrapper=wrapper;this.x=x;this.z=z;}
    @Override public boolean equals(Object other){return other instanceof WorldMapDhKey k&&epoch==k.epoch&&wrapper==k.wrapper&&x==k.x&&z==k.z;}
    @Override public int hashCode(){return 31*(31*(31*Long.hashCode(epoch)+System.identityHashCode(wrapper))+x)+z;}
}
