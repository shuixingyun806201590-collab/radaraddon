package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.RoomStep;

/** An interior floor cell and a one-block-wide, planned opening in its wall. */
record RoomWindow(int x,int y,int z,int dir,int sill,boolean tall) {
    private static final int[] D={0,1,0,-1,0};
    int dx(){return D[dir];}
    int dz(){return D[dir+1];}
    int columnX(){return x+dx();}
    int columnZ(){return z+dz();}
    boolean sameCell(int[] cell){return cell!=null && cell[0]==x && cell[1]==y && cell[2]==z;}
    boolean overlaps(RoomWindow other){
        return x==other.x && y==other.y && z==other.z ||
            columnX()==other.columnX() && columnZ()==other.columnZ() && y==other.y;
    }
    RoomStep view(boolean edge){
        return new RoomStep(edge?columnX():x,edge?y+sill:y,edge?columnZ():z,1,null,0,dir);
    }
    // Only the actual window block(s) may be skipped by the preview. Both wall faces
    // must fit, including the top/bottom edge. The rest of the path is clipped in-world.
    double fraction(boolean edge,double eye,double tx,double ty,double tz){
        if(edge && !tall)return -1;
        double vx=tx-x-.5-(edge?dx():0),vz=tz-z-.5-(edge?dz():0);
        double forward=vx*dx()+vz*dz();
        double far=edge?.501:1.501;
        if(forward<=far || Math.abs(vx*dz()-vz*dx())*far>=.495*forward)return -1;
        double start=eye+(edge?sill:0);
        double rise=ty-y-start;
        double in=start+rise*(edge?0:.499)/forward;
        double out=start+rise*far/forward;
        double bottom=edge?sill:1;
        if(Math.min(in,out)<=bottom+.005 || Math.max(in,out)>=(edge?sill+2:2)-.005)return -1;
        return far/forward;
    }
}
