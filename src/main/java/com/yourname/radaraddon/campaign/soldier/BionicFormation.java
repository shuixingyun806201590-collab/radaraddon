package com.yourname.radaraddon.campaign.soldier;

/** Test patrol frontage. Face back toward the observer, leaving room for the pointing and throwing arms. */
final class BionicFormation {
    private static final int[][] HERD={{0,2},{-3,1},{3,0},{5,2},{-5,0}};
    private static final int[][] FOG={{-1,0},{3,2},{-3,1},{5,0},{-5,2},{1,3}};
    private BionicFormation(){}

    static int[][] spread(SoldierGround world,int x,int y,int z,int sign,int fx,int fz){
        int[][] layout=sign>0?HERD:FOG;
        int[][] cells=new int[layout.length][2];
        for(int i=0;i<layout.length;i++){
            int side=layout[i][0]*sign,advance=layout[i][1];
            int cx=x+side*fz-advance*fx,cz=z-side*fx-advance*fz;
            if(!world.standable(cx,y,cz))return null;
            cells[i][0]=cx;
            cells[i][1]=cz;
        }
        return cells;
    }
}
