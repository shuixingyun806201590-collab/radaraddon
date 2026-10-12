package com.yourname.radaraddon.flight.prediction;

/** Frozen coarse height field only. NaN/outside = unknown; never claims precise block/ship collision. */
public final class PredictionTerrain {
    public static final PredictionTerrain UNKNOWN=new PredictionTerrain(0,0,1,1,1,new double[]{Double.NaN});
    private final double originX,originZ,cellSize;
    private final int width,depth;
    private final double[] heights;
    public PredictionTerrain(double originX,double originZ,double cellSize,int width,int depth,double[] heights) {
        if(!Double.isFinite(originX)||!Double.isFinite(originZ)||!Double.isFinite(cellSize)||cellSize<=0
                ||width<1||depth<1||width>64||depth>64||heights==null||heights.length!=width*depth)
            throw new IllegalArgumentException("Invalid prediction height field");
        this.originX=originX; this.originZ=originZ; this.cellSize=cellSize;
        this.width=width; this.depth=depth; this.heights=heights.clone();
        for(double height:this.heights)if(Double.isInfinite(height))throw new IllegalArgumentException("Infinite height");
    }
    /** First intersection fraction; -1 = known clear; NaN = unknown before a possible hit. */
    double intersect(double x0,double y0,double z0,double x1,double y1,double z1) {
        double ux=(x0-originX)/cellSize,uz=(z0-originZ)/cellSize;
        double dx=(x1-x0)/cellSize,dz=(z1-z0)/cellSize,dy=y1-y0;
        int cx=(int)Math.floor(ux),cz=(int)Math.floor(uz);
        if(dx<0&&ux==cx)cx--; if(dz<0&&uz==cz)cz--;
        double enter=0;
        for(int i=0;i<=width+depth+2;i++) {
            if(cx<0||cz<0||cx>=width||cz>=depth)return Double.NaN;
            double h=heights[cx+cz*width];
            if(Double.isNaN(h))return Double.NaN;
            double tx=dx>0?(cx+1-ux)/dx:dx<0?(cx-ux)/dx:Double.POSITIVE_INFINITY;
            double tz=dz>0?(cz+1-uz)/dz:dz<0?(cz-uz)/dz:Double.POSITIVE_INFINITY;
            double end=Math.min(1,Math.min(tx,tz));
            if(y0+dy*enter<=h)return enter;
            if(dy<0&&y0+dy*end<=h)return Math.max(enter,(h-y0)/dy);
            if(end>=1)return -1;
            if(tx<=tz)cx+=dx>0?1:-1;
            if(tz<=tx)cz+=dz>0?1:-1;
            enter=end;
        }
        return Double.NaN;
    }
}
