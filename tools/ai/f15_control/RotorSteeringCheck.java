package com.yourname.radaraddon.testflight.craft;

public final class RotorSteeringCheck {
    private static int checks;
    private static void check(boolean ok){
        if(!ok)throw new AssertionError("rotor steering "+checks);
        checks++;
    }
    private static double delta(double a,double b){return Math.IEEEremainder(a-b,360);}
    public static void main(String[] args){
        for(double factor:new double[]{1,1.1,1.2,1.3,1.4,1.85,2.05,2.25,2.45,2.65}){
            double old=750000*factor;
            double lift=RotorLaw.ratedThrust(old,false);
            check(lift==old*3);
            check(!RotorLaw.insufficient(lift,old*2.99));
            check(RotorLaw.insufficient(lift,old*3));
            check(Math.abs(RotorLaw.manual(lift,100000,.4,0,1,0)[1]-old*1.2/100000)<1e-9);
        }
        check(RotorLaw.ratedThrust(337500,true)==337500);
        RotorSteering s=new RotorSteering();
        CraftAim aim=new CraftAim();
        for(double yaw:new double[]{-179,0,179})for(double pitch:new double[]{-30,0,30}){
            for(int q=-1;q<=1;q++)for(int w=-1;w<=1;w++){
                aim.set(yaw,pitch);
                s.start(yaw,pitch);
                for(int i=1;i<=10;i++){
                    s.update(aim.yaw(),aim.pitch(),q,w,false,false);
                    check(aim.yaw()==yaw && aim.pitch()==pitch);
                    check(delta(s.yaw,yaw)==3*q*i && s.pitch==pitch+3*w*i);
                }
                for(int i=0;i<10;i++){
                    double before=s.yaw,tilt=s.pitch;
                    s.update(aim.yaw(),aim.pitch(),0,0,false,false);
                    check(Math.abs(delta(before,s.yaw))<=3 && Math.abs(tilt-s.pitch)<=3);
                }
                check(delta(s.yaw,yaw)==0 && s.pitch==pitch);
            }
        }
        s.start(0,0);
        s.update(60,30,0,1,false,false);
        check(s.yaw==60 && s.pitch==3);
        s.start(0,0);
        s.update(60,30,-1,0,false,false);
        check(s.yaw==-3 && s.pitch==30);
        s.start(0,0);
        s.update(0,0,1,1,false,true);
        check(s.yaw==3 && s.pitch==0);
        s.start(0,0);
        for(int i=0;i<40;i++)s.update(50,0,-1,-1,true,false);
        s.update(50,0,0,0,true,false);
        check(s.yaw==-120 && s.pitch==-65);
        System.out.println("rotor steering and lift "+checks+" PASS");
    }
}
