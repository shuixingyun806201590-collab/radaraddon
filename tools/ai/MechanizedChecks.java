package com.yourname.radaraddon.campaign.soldier;

import java.util.HashSet;

public final class MechanizedChecks {
    public static void main(String[] args) {
        for (int n=-1; n<=25; n++)
            if (MechanizedSquad.roster(n).length != (n>=0 && n<=18 ? 6 : 0)) throw new AssertionError(n);
        int props=0;
        for (int i=0;i<6;i++) if (MechanizedSquad.hasProp(i)) props++;
        if (props!=4 || MechanizedSquad.hasProp(0) || MotorSquad.roster(0).length!=13) throw new AssertionError();
        SoldierGround ground=new SoldierGround(){
            public boolean solid(int x,int y,int z){return y==0;}
            public boolean standable(int x,int y,int z){return y==1 && x>=0 && x<3 && z>=0 && z<2;}
        };
        int[][] cells=MotorSquad.cells(ground,0,1,0,MechanizedSquad.SIZE);
        var unique=new HashSet<String>();
        for (int[] p:cells) unique.add(p[0]+","+p[1]);
        if (unique.size()!=6 || MotorSquad.cells(ground,0,1,0)!=null || MotorSquad.cells(ground,0,2,0,6)!=null)
            throw new AssertionError();
        System.out.println("PASS: capacity, props, separate motor roster, six-cell and blocked spawns");
    }
}
