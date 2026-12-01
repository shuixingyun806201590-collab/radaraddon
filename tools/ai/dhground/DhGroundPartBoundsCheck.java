package com.yourname.radaraddon.dhground.client;
import java.nio.*;
import java.util.Random;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.joml.FrustumIntersection;

/** Randomized comparison against the vertex shader's transform, plus clipping edge cases. */
public final class DhGroundPartBoundsCheck {
    public static void main(String[] args) {
        Random r=new Random(12012026); int visible=0, rejected=0;
        for(int test=0;test<30000;test++) {
            float ox=(r.nextFloat()-.5f)*200000, oz=(r.nextFloat()-.5f)*200000;
            float height=r.nextFloat()*80000, curve=r.nextFloat()*0.000005f, from=r.nextFloat()*8000;
            if(test%3==0)curve=0;
            Matrix4f clip=new Matrix4f().perspective((float)Math.toRadians(100),16f/9f,.05f,test%2==0?1000000:1000000000)
                .rotateX((r.nextFloat()-.5f)*3).rotateY(r.nextFloat()*6.28f).translate(ox,-height,oz);
            FrustumIntersection f=new FrustumIntersection(clip,false);
            ByteBuffer b=ByteBuffer.allocate(32*8).order(ByteOrder.nativeOrder());
            float[] xs=new float[8],ys=new float[8],zs=new float[8]; short[] morph=new short[8];
            for(int i=0;i<8;i++) {
                xs[i]=(i%2==0?-1:1)*r.nextFloat()*20000;
                ys[i]=r.nextFloat()*8000-2000; zs[i]=(i<4?-1:1)*r.nextFloat()*20000;
                morph[i]=(short)r.nextInt(65536);
                b.putFloat(i*32,xs[i]).putFloat(i*32+4,ys[i]).putFloat(i*32+8,zs[i]);
                b.putShort(i*32+28,morph[i]).putShort(i*32+30,(short)32767);
            }
            DhGroundPartBounds bounds=DhGroundPartBounds.read(b,32);
            boolean draw=bounds.visible(f,ox,oz,curve,from); if(!draw)rejected++;
            for(int i=0;i<8;i++) for(float fade:new float[]{0,.5f,1}) {
                float rx=xs[i]+ox,rz=zs[i]+oz;
                float past=Math.max((float)Math.sqrt(rx*rx+rz*rz)-from,0);
                float sag=(from>0?past*past:rx*rx+rz*rz)*curve;
                Vector4f p=clip.transform(new Vector4f(xs[i],ys[i]+(1-fade)*morph[i]/4f-sag,zs[i],1));
                if(p.w>0 && Math.abs(p.x)<=p.w && Math.abs(p.y)<=p.w && Math.abs(p.z)<=p.w) {
                    visible++; if(!draw)throw new AssertionError("Visible vertex culled: "+test);
                }
            }
        }
        if(visible<1000||rejected<1000)throw new AssertionError("Coverage too low");
        ByteBuffer invalid=ByteBuffer.allocate(32).order(ByteOrder.nativeOrder()); invalid.putFloat(0,Float.NaN);
        if(DhGroundPartBounds.read(invalid,32)!=null||DhGroundPartBounds.read(invalid,24)!=null)throw new AssertionError("Unknown data must draw");
        System.out.println("PASS: 30000 transformed bounds, visible vertices="+visible+", rejected parts="+rejected+"; unknown format/NaN conservative");
    }
}
