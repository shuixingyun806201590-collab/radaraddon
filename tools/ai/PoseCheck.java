package com.yourname.radaraddon.client.screen;
public class PoseCheck {
 public static void main(String[] args){
 MiluRig r=new MiluRig();
 int[][] pt={{362,166,1},{659,93,1},{510,444,2},{651,413,2},{595,525,3},{610,727,4},{439,605,5},{574,256,6}};
 int bad=0, folded=0; double lo=100; int bu=0,bv=0;
 for(int f=0;f<900;f++){
 double t=f*.05;
 r.advance(f*16,600+900*Math.sin(t),430+700*Math.cos(t),f%300>250);
 if(f%120==0)r.touch(1+f/120%6,f%240==0?369:669);
 for(int[] p:pt){
 r.pose(p[0],p[1]); if(r.hit(r.x,r.y)!=p[2])bad++;
 }
 if(f%3==0)for(int v=20;v<1580;v+=v>=340&&v<=540?5:20)for(int u=40;u<1160;u+=u>=440&&u<=720?5:20){
 r.pose(u,v);double x=r.x,y=r.y;
 r.pose(u+5,v);double a=r.x-x,b=r.y-y;
 r.pose(u,v+5);double det=(a*(r.y-y)-b*(r.x-x))/25;
 if(det<lo){lo=det;bu=u;bv=v;}
 if(det<=0)folded++;
 }
 }
 System.out.println("bad landmarks="+bad+" folded="+folded+" min determinant="+lo+" at "+bu+","+bv);
 if(bad+folded>0)throw new AssertionError();
 }
}
