package com.yourname.radaraddon.ai.coordination;

/** Block coordinates; an unbound point has no town or sector. */
public record RegionGoal(int x, int z, int town, int sector, int stepX, int stepZ) {
    public RegionGoal(int x,int z,int town,int sector){this(x,z,town,sector,0,0);}
    public boolean line(){return stepX!=0 || stepZ!=0;}
    public double slotX(int i,int n){return x+.5+(i-(n-1)*.5)*stepX/100.;}
    public double slotZ(int i,int n){return z+.5+(i-(n-1)*.5)*stepZ/100.;}
    public RegionGoal shift(int dx,int dz){return new RegionGoal(dx,dz,-1,-1,stepX,stepZ);}
    public double distance(double px, double pz) { return Math.hypot(px - x - .5, pz - z - .5); }
}
