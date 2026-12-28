package com.yourname.radaraddon.campaign.soldier;

public final class FormationCheck {
    public static void main(String[] args){
        int checks=0;
        for(boolean close:new boolean[]{false,true})for(int q=0;q<4;q++){
            for(int i=0;i<5;i++){
                double[] a={0,0};
                SquadLayout.fan(a,i,q,close);
                if(Math.hypot(a[0],a[1])>5)throw new AssertionError("outside recovery radius");
                for(int j=0;j<i;j++){
                    double[] b={0,0};
                    SquadLayout.fan(b,j,q,close);
                    double d=Math.hypot(a[0]-b[0],a[1]-b[1]);
                    if(d<(close?2:2.5))throw new AssertionError("overlap "+d);
                    checks++;
                }
            }
        }
        for(int n=0;n<=4;n++){
            if(SoldierYield.spacing(true,n)>=SoldierYield.spacing(false,n))throw new AssertionError("cover");
            if(SoldierYield.push(0,3)>.12||SoldierYield.push(3,3)!=0||SoldierYield.push(1,3)<=0)throw new AssertionError("impulse");
            checks+=2;
        }
        if(SoldierYield.spacing(false,4)!=3||SoldierYield.spacing(true,0)!=1)throw new AssertionError("gap");
        System.out.println("FormationCheck passed "+(checks+2));
    }
}
