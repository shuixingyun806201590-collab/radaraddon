package com.yourname.radaraddon.client.observer.replay;

import java.util.List;

/** Initial hull appearance. originOffset is minBlock minus the frozen local centre used by every pose. */
public record ReplayBody(long id, String name, double sizeX, double sizeY, double sizeZ, int facing,
                         ReplayVec3 originOffset, List<ReplayBlock> blocks,
                         boolean appearanceComplete, String appearanceNote,long airframeId) {
    public ReplayBody { blocks = List.copyOf(blocks); }
    public ReplayBody(long id,String name,double sizeX,double sizeY,double sizeZ,int facing,ReplayVec3 originOffset,
                      List<ReplayBlock> blocks,boolean appearanceComplete,String appearanceNote){
        this(id,name,sizeX,sizeY,sizeZ,facing,originOffset,blocks,appearanceComplete,appearanceNote,id);
    }
}
