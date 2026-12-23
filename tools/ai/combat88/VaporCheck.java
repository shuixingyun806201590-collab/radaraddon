package com.yourname.radaraddon.client.vapor;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.reflect.Proxy;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public class VaporCheck {
    static int vertices;
    static WingPanel panel() {
        return new WingPanel(0,new WingStrip[0],new WingTip(1,1,2,2),new int[0],new float[0]);
    }
    static WingGeometry geo(WingPanel p,int n,int c,int s) {
        return new WingGeometry(n,c,s,new int[3],new int[3],new WingPanel[]{p,null});
    }
    static int draw(VaporPreviewMesh mesh,VaporTrail history,WingPanel head,WingGeometry geometry) {
        vertices = 0;
        mesh.trail(history,head,geometry,1,3,1);
        return vertices;
    }
    public static void main(String[] args) {
        VertexConsumer sink=(VertexConsumer)Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(),
                new Class<?>[]{VertexConsumer.class},(p,m,a)-> {
                    if (m.getName().equals("endVertex")) vertices++;
                    return m.getReturnType()==void.class?null:p;
                });
        WingPanel left=panel();
        WingGeometry good=geo(left,1,2,0);
        for(int mode=0;mode<3;mode++) {
            var mesh=mode==2?VaporPreviewMesh.beginColour(sink,new Matrix4f(),Vec3.ZERO)
                    :VaporPreviewMesh.begin(sink,new Matrix4f(),Vec3.ZERO,mode==1);
            mesh.setFrame(new double[]{0,0,10,1,0,0,0,1,0,0,0,1});
            VaporTrail t=new VaporTrail();
            t.push(2,2,10,1,2,1);
            t.push(3,2,10,2,2,1);
            int old=draw(mesh,t,null,null);
            if(old<=0||draw(mesh,t,left,good)<=old) throw new AssertionError("live head missing");
            for (var broken : new WingGeometry[]{WingGeometry.NONE,null,geo(panel(),1,2,0),
                    geo(left,-1,-1,-1),geo(left,1,2,2),geo(left,0,1,3),geo(null,1,2,0)}) {
                if(draw(mesh,t,left,broken)!=old || t.count!=2) throw new AssertionError("ghost head or erased history");
            }
            t.prune(45);
            if(draw(mesh,t,left,WingGeometry.NONE)!=0 || t.count!=0) throw new AssertionError("not expired");
        }
        System.out.println("PASS live / rescan / destroyed / bad axis / fade, all 3 vapor render paths");
    }
}
