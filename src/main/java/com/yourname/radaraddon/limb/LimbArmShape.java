package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.rig.CranePartEntity;
import java.util.List;

/** Cache the cross sections (including glued cells) and IK samples across rigid rotations. */
final class LimbArmShape {
    private final Object[] blocks;
    private final int[] sizes;
    private double[][][] samples;
    private int layout;
    private int full;

    boolean squarePair() { return full==3; }

    LimbArmShape(int n) { blocks=new Object[n]; sizes=new int[n]; }

    double[][][] update(int facing,int[][] h,List<CranePartEntity> parts,double[] radius) {
        int key=31*facing+java.util.Arrays.deepHashCode(h);
        boolean geometry=layout!=key;
        boolean rebuild=geometry;
        for (int j=0;j<h.length;j++) {
            var part=j<parts.size() ? parts.get(j) : null;
            var map=part==null || part.getContraption()==null ? null : part.getContraption().getBlocks();
            int count=map==null ? 0 : map.size();
            if (!geometry && map==blocks[j] && count==sizes[j] && radius[j]>0) continue;
            blocks[j]=map; sizes[j]=count;
            rebuild=true;
            double half=h[j][3]*.5;
            double r2=2*half*half;
            boolean member=j<2 && count==9*(8+j);
            if (map!=null) {
                double shift=h[j][3]%2==0 ? .5 : 0;
                for (var cell:map.keySet()) {
                    if (member) member=S50TailSocket.member(j,cell.getX(),cell.getY(),cell.getZ());
                    double u=Math.abs((facing%2==0 ? cell.getX() : cell.getZ())-shift)+.5;
                    double v=Math.abs(cell.getY()-shift)+.5;
                    r2=Math.max(r2,u*u+v*v);
                }
            }
            if (j<2) full=member ? full | (1<<j) : full & ~(1<<j);
            radius[j]=Math.sqrt(r2);
        }
        layout=key;
        if (rebuild) samples=LimbTentacleClearance.restCells(facing,h,parts);
        return samples;
    }
}
