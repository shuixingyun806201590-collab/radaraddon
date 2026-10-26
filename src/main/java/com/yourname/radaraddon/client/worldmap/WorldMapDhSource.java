package com.yourname.radaraddon.client.worldmap;

/** Only raw DH API operations. Implementations must not capture a Minecraft ClientLevel or renderer. */
public interface WorldMapDhSource {
    Object createCache() throws Exception;
    Object[] query(Object wrapper,int x,int z,Object cache) throws Exception;
    void clearCache(Object cache) throws Exception;
}
