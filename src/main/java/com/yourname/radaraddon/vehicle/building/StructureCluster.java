package com.yourname.radaraddon.vehicle.building;

/** A connected fragment, with world cell addresses in the same packed layout as the game. */
public final class StructureCluster {
    private final long[] blocks;
    private final double cx, cy, cz;

    public StructureCluster(long[] blocks) {
        if (blocks.length==0 || blocks.length>StructureScan.MAX_BLOCKS) throw new IllegalArgumentException("fragment size");
        this.blocks=blocks.clone();
        double sx=0,sy=0,sz=0;
        for(long p:blocks) {
            sx+=StructureScan.x(p); sy+=StructureScan.y(p); sz+=StructureScan.z(p);
        }
        cx=sx/blocks.length+.5; cy=sy/blocks.length+.5; cz=sz/blocks.length+.5;
    }
    public int size(){return blocks.length;}
    public long[] blocks(){return blocks.clone();}
    public double cx(){return cx;}
    public double cy(){return cy;}
    public double cz(){return cz;}

    public int[] relative(int ox,int oy,int oz) {
        int[] rel=new int[3*blocks.length];
        int i=0;
        for(long p:blocks) {
            rel[i++]=StructureScan.x(p)-ox; rel[i++]=StructureScan.y(p)-oy; rel[i++]=StructureScan.z(p)-oz;
        }
        return rel;
    }
}
