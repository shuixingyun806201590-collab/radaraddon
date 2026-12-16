package com.yourname.radaraddon.limb.core;

import java.io.*;
import java.util.Arrays;

/** Portable design only. Runtime contacts, owners and clocks never enter a preset. */
public final class GaitProfile {
    public static final int FRAMES=8, MAX_BYTES=24000;
    public static final int HEIGHT=0, WIDTH=1, STRIDE=2, TEMPO=3, LIFT=4, ADAPT=5, PITCH=6, BOB=7;
    public final double[] style={1,1,1,1,1,.75,0,0};
    public final double[][] mounts;
    public final double[] phase, offset, raise, spread, stride;
    public final double[][][] keys;
    // True for a user-shaped neutral chain. Old presets are phase-dependent offsets.
    public final boolean[] shaped;
    public GaitProfile(int n) {
        shaped=new boolean[n];
        mounts=new double[n][2]; phase=new double[n]; offset=new double[n]; raise=new double[n];
        keys=new double[n][][];
        spread=new double[n]; stride=new double[n];
        Arrays.fill(raise,1); Arrays.fill(stride,1);
    }
    public int size(){return phase.length;}
    public static GaitProfile capture(CorePlanner p) {
        GaitProfile g=new GaitProfile(p.legs.length);
        double w=.001,d=.001;
        for(int i=0;i<g.size();i++) {
            CoreLeg l=p.legs[i];
            double[] dir=p.direction();
            double x=l.hip[0]-p.comForGait(0), z=l.hip[2]-p.comForGait(2);
            g.mounts[i][0]=z*dir[0]-x*dir[2];
            g.mounts[i][1]=x*dir[0]+z*dir[2];
            w=Math.max(w,Math.abs(g.mounts[i][0]));
            d=Math.max(d,Math.abs(g.mounts[i][1]));
            g.phase[i]=p.group[i]*.5;
            g.keys[i]=new double[FRAMES][l.links.count()];
        }
        for(double[] a:g.mounts){a[0]/=w;a[1]/=d;}
        return g;
    }
    /** Mirror or retarget without aliasing the library. Angles are offsets in local hinge coordinates. */
    public void copyLeg(GaitProfile src,int a,int b,boolean rephase) {
        shaped[b]=src.shaped[a];
        if(!rephase) phase[b]=src.phase[a];
        offset[b]=src.offset[a]; raise[b]=src.raise[a];
        spread[b]=src.spread[a]; stride[b]=src.stride[a];
        for(int f=0;f<FRAMES;f++){
            double[] from=src.keys[a][f], to=keys[b][f];
            for(int j=0;j<to.length;j++){
                double u=j*(from.length-1.0)/(to.length-1);
                int k=Math.min(from.length-1,(int)u);
                to[j]=from[k]+(from[Math.min(k+1,from.length-1)]-from[k])*(u-k);
            }
        }
    }
    // Edit a joint throughout the stride. Keep variations in imported designs intact.
    public double bend(int leg,int joint){
        double sum=0;
        for(double[] sample:keys[leg])sum+=sample[joint];
        return sum/FRAMES;
    }
    public void bend(int leg,int joint,double degrees){
        double delta=degrees-bend(leg,joint);
        for(double[] sample:keys[leg])sample[joint]=Math.max(-180,Math.min(180,sample[joint]+delta));
    }
    public void resetLeg(int i){
        shaped[i]=false;
        spread[i]=offset[i]=0;
        stride[i]=raise[i]=1;
        for(double[] sample:keys[i])Arrays.fill(sample,0);
    }
    public int importFrom(GaitProfile src) {
        System.arraycopy(src.style,0,style,0,style.length);
        int changes=0;
        for(int i=0;i<size();i++){
            double best=Double.POSITIVE_INFINITY; int match=0;
            for(int j=0;j<src.size();j++){
                double score=Math.hypot(mounts[i][0]-src.mounts[j][0],mounts[i][1]-src.mounts[j][1]);
                if(score<best || score==best && i==j){best=score;match=j;}
            }
            if(best>.05 || keys[i][0].length!=src.keys[match][0].length || size()!=src.size()) changes++;
            copyLeg(src,match,i,size()!=src.size());
        }
        return changes;
    }
    public double[] sample(int i,double time) {
        double u=time-phase[i]; u=(u-Math.floor(u))*FRAMES;
        int k=(int)u; double t=u-k; t*=t*(3-2*t);
        double[] a=keys[i][k%FRAMES],b=keys[i][(k+1)%FRAMES],v=new double[a.length];
        for(int j=0;j<v.length;j++) v[j]=a[j]+(b[j]-a[j])*t;
        return v;
    }
    public byte[] encode(){
        try {
            ByteArrayOutputStream b=new ByteArrayOutputStream();
            DataOutputStream out=new DataOutputStream(b);
            boolean hasShape=false;
            for(boolean value:shaped)hasShape|=value;
            out.writeInt(hasShape?0x47545003:0x47545002); out.writeShort(size());
            for(double x:style) out.writeFloat((float)x);
            for(int i=0;i<size();i++){
                out.writeShort(keys[i][0].length | (shaped[i]?0x8000:0));
                for(double x:new double[]{mounts[i][0],mounts[i][1],phase[i],offset[i],raise[i],spread[i],stride[i]}) out.writeFloat((float)x);
                for(double[] row:keys[i]) for(double v:row) out.writeShort((int)Math.round(v*100));
            }
            if(b.size()>MAX_BYTES) throw new IllegalArgumentException("步态文件过大");
            return b.toByteArray();
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    private static double check(double x,double lo,double hi) throws IOException{
        if(!Double.isFinite(x)||x<lo-1e-5||x>hi+1e-5) throw new IOException("步态参数超出范围");
        return x;
    }
    public static GaitProfile decode(byte[] data) throws IOException{
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(data));
        int version=in.readInt();
        if(data.length>MAX_BYTES || (version!=0x47545001 && version!=0x47545002 && version!=0x47545003)) throw new IOException("无效的步态版本");
        int n=(int)check(in.readUnsignedShort(),1,MAX_BYTES/54);
        GaitProfile g=new GaitProfile(n);
        for(int j=0;j<8;j++) g.style[j]=check(in.readFloat(),j==PITCH?-15:j>=ADAPT?0:.5,j==PITCH?15:j>=ADAPT?1:1.5);
        for(int i=0;i<n;i++){
            int count=in.readUnsignedShort();
            if(version==0x47545003){
                g.shaped[i]=(count&0x8000)!=0;
                count&=0x7fff;
            }
            int m=(int)check(count,2,Math.max(0,(in.available()-(version==0x47545001?20:28))/16));
            for(int k=0;k<2;k++) g.mounts[i][k]=check(in.readFloat(),-1,1);
            g.phase[i]=check(in.readFloat(),0,1);
            g.offset[i]=check(in.readFloat(),-.35,.35);
            g.raise[i]=check(in.readFloat(),.5,2);
            if(version>=0x47545002){
                g.spread[i]=check(in.readFloat(),-.35,.35);
                g.stride[i]=check(in.readFloat(),.5,1.5);
            }
            g.keys[i]=new double[FRAMES][m];
            for(double[] row:g.keys[i]) for(int j=0;j<m;j++) row[j]=check(in.readShort()*.01,-180,180);
        }
        if(in.available()!=0) throw new IOException("步态数据不完整");
        return g;
    }
}
