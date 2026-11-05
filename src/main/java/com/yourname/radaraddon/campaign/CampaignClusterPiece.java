package com.yourname.radaraddon.campaign;

/** One independently founded scenery module, with an entrance onto the common access lane. */
public record CampaignClusterPiece(String id,int x,int z,int quarter,int group,int width,int depth,int doorX) {
    public int minX(){return x-width/2;} public int maxX(){return x+width/2;}
    public int minZ(){return z-depth/2;} public int maxZ(){return z+depth/2;}
    public int entranceX(){return x+(quarter==0?doorX-width/2:width/2-doorX);}
    public int entranceZ(){return z+(quarter==0?-depth/2:depth/2);}
}
