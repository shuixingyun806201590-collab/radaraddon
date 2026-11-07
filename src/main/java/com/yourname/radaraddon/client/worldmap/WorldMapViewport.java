package com.yourname.radaraddon.client.worldmap;
/** Short-lived request for one panel; other panels cannot overwrite its work. */
final class WorldMapViewport {
    double left,top,right,bottom,scanLeft,scanTop,scanWidth,scanHeight;
    int lod,cursor,farCursor,seedPass,dhCursor,sharedCursor,sharedPass;long lastTick,finishedAt,sharedFinishedAt;
    boolean initialized;
    boolean recorded;
    /** Stable centre-out permutation of one axis; no gaps or duplicate cells on either parity. */
    static int centred(int index,int count){return (count-1)/2+((index&1)==1?(index+1)/2:-(index/2));}
    void update(WorldMapView view,int w,int h,long tick) {
        double ppb=Math.max(.008,Math.min(8,view.pxPerBlock));
        double l=view.camX-w*.5/ppb,t=view.camZ-h*.5/ppb;
        int nextLod=view.chooseLod(w,h);double quantum=256L<<nextLod;
        // Compare against the beginning of this scan, not the preceding frame: slow pans
        // must eventually restart completed work just like one large drag does.
        double width=w/ppb,height=h/ppb;
        if(!initialized||nextLod!=lod||Math.abs(l-scanLeft)>quantum*.25||Math.abs(t-scanTop)>quantum*.25
                ||Math.abs(width-scanWidth)>quantum*.25||Math.abs(height-scanHeight)>quantum*.25){
            cursor=farCursor=seedPass=dhCursor=sharedCursor=sharedPass=0;finishedAt=sharedFinishedAt=0;
            scanLeft=l;scanTop=t;scanWidth=width;scanHeight=height;initialized=true;
        }
        left=l;top=t;right=view.camX+w*.5/ppb;bottom=view.camZ+h*.5/ppb;lod=nextLod;lastTick=tick;
    }
}
