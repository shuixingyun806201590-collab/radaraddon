package com.yourname.radaraddon.client.thermal;

import com.mojang.blaze3d.vertex.VertexConsumer;

/** Retains silhouette/UV/alpha; normals provide readable shape without optical light dependence. */
public final class ThermalVertexConsumer implements VertexConsumer {
    private final VertexConsumer out;
    private final int heat;
    private double x,y,z;
    private float u,v,shade=1;
    public ThermalVertexConsumer(VertexConsumer out,int heat){this.out=out;this.heat=heat;}
    @Override public VertexConsumer vertex(double x,double y,double z){this.x=x;this.y=y;this.z=z;return this;}
    @Override public VertexConsumer color(int r,int g,int b,int a){return this;}
    @Override public VertexConsumer uv(float u,float v){this.u=u;this.v=v;return this;}
    @Override public VertexConsumer overlayCoords(int u,int v){return this;}
    @Override public VertexConsumer uv2(int u,int v){return this;}
    @Override public VertexConsumer normal(float x,float y,float z){shade=.86f+.14f*Math.abs(y);return this;}
    @Override public void endVertex(){if(out!=null){int c=Math.min(255,Math.round(heat*shade));out.vertex(x,y,z).color(c,c,c,255).uv(u,v).endVertex();}shade=1;}
    @Override public void defaultColor(int r,int g,int b,int a){}
    @Override public void unsetDefaultColor(){}
}
