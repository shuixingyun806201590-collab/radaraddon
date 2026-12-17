package com.yourname.radaraddon.worldgen.continent;

import static java.lang.Math.*;

/** Immutable anchor and aspect, stable across every chunk of one landform. */
record WonderSite(int index,int x,int z,int radius,int height,int base,long key,double cos,double sin, WonderHaven haven, boolean exposedStream, boolean weathered) {
    WonderSite(int index,int x,int z,int radius,int height,int base,long key,double cos,double sin,WonderHaven haven,boolean exposedStream){
        this(index,x,z,radius,height,base,key,cos,sin,haven,exposedStream,true);
    }
    WonderSite legacy(){
        return new WonderSite(index,x,z,radius,height,base,key,cos,sin,haven,exposedStream,false);
    }
    static final String[] FAMILIES={"冰川雪岭","火山荒原","丹霞峡谷","石门天桥","喀斯特峰林","远古巨林","海岸断崖","晶簇秘境"};
    static WonderSite create(int index,int x,int z,long key,double angle){
        int family=index/8;
        int radius=(family==5||family==7?216:family==3?248:276)+(int)(key>>>18&63);
        int height=(family==0?195:family==5?160:family==6?142:174)+(int)(key>>>32&27);
        return new WonderSite(index,x,z,radius,height,family==6?65:72,key,Math.cos(angle),Math.sin(angle),null,index==34);
    }
    String name(){return index<32?WonderMassifs.NAMES[index]:WonderWilds.NAMES[index-32];}
    String note(){return index<32?WonderMassifs.NOTES[index]:WonderWilds.NOTES[index-32];}
    boolean near(int px,int pz,int pad){return abs(x-px)<=radius+pad && abs(z-pz)<=radius+pad;}
    static long hash(long seed,int x,int z){
        long h=seed^((long)x*0x9e3779b97f4a7c15L)^((long)z*0xc2b2ae3d27d4eb4fL);
        h=(h^h>>>30)*0xbf58476d1ce4e5b9L;
        h=(h^h>>>27)*0x94d049bb133111ebL;
        return h^h>>>31;
    }
    static double rand(long h){return (h>>>11)*0x1.0p-53;}
    static double smooth(double lo,double hi,double x){
        double a=max(0,min(1,(x-lo)/(hi-lo)));return a*a*(3-2*a);
    }
    static double noise(long key,double x,double z){
        int i=(int)floor(x),j=(int)floor(z);
        double a=x-i,b=z-j;
        a*=a*(3-2*a);b*=b*(3-2*b);
        double n=rand(hash(key,i,j))*(1-a)+rand(hash(key,i+1,j))*a;
        double m=rand(hash(key,i,j+1))*(1-a)+rand(hash(key,i+1,j+1))*a;
        return 2*(n+(m-n)*b)-1;
    }
}
