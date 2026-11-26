package com.yourname.radaraddon.dhground.client;

public final class HighAirDepthCheck {
    private static int n;
    private static void check(boolean b){n++;if(!b)throw new AssertionError("case "+n);}
    public static void main(String[] args){
        for(int h=0;h<=250000;h+=125) for(double high:new double[]{0,.25,.5,1})
            for(double reach:new double[]{32000,64000,128000}){
                double far=DhGroundHighAir.meshFarPlane(reach,h,1e-7,0,high);
                double near=DhGroundHighAir.meshNearPlane(h,high,far);
                check(Double.isFinite(near)&&near>=16&&near<=8192&&near<far);
                if(h<=16000||high==0)check(near==16);
                if(h>=24000&&high==1)check(near<=h/16.0&&near<=far/32);
            }
        check(DhGroundHighAir.meshNearPlane(Double.NaN,1,100000)==16);
        check(DhGroundHighAir.meshNearPlane(120000,1,200000)==6250);
        System.out.println("HighAirDepthCheck passed "+n+" assertions");
    }
}
