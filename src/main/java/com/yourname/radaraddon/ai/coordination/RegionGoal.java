package com.yourname.radaraddon.ai.coordination;

/** Block coordinates; an unbound point has no town or sector. */
public record RegionGoal(int x, int z, int town, int sector, int stepX, int stepZ,java.util.UUID batch,boolean building) {
    public RegionGoal(int x,int z,int town,int sector,int sx,int sz){this(x,z,town,sector,sx,sz,null,false);}
    public boolean fast(){return batch!=null;}
    public RegionGoal rapid(java.util.UUID id){return new RegionGoal(x,z,town,sector,0,0,id,false);}
    public RegionGoal enter(){return new RegionGoal(x,z,town,sector,0,0,null,true);}
    public RegionGoal(int x,int z,int town,int sector){this(x,z,town,sector,0,0);}
    public boolean line(){return stepX!=0 || stepZ!=0;}
    public double slotX(int i,int n){return x+.5+(i-(n-1)*.5)*stepX/100.;}
    public double slotZ(int i,int n){return z+.5+(i-(n-1)*.5)*stepZ/100.;}
    public RegionGoal shift(int dx,int dz){return new RegionGoal(dx,dz,-1,-1,stepX,stepZ,batch,false);}
    public double distance(double px, double pz) { return Math.hypot(px - x - .5, pz - z - .5); }
}
