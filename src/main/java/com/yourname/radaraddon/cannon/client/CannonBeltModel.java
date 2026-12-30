package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.cannon.AircraftCannonBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/** Only live rounds move. The clips and tip band share each case's four longitudinal facets. */
final class CannonBeltModel {
    private static final RenderType TYPE = RenderType.entityCutoutNoCull(
            new ResourceLocation("radaraddon","textures/cannon_world/belt.png"));

    static void draw(AircraftCannonBlockEntity gun, float partial, PoseStack stack,
                     MultiBufferSource buffers, int light, int overlay) {
        if (gun.rounds()<=0) return;
        // The translated render pose already includes the ship transform and wrench offsets.
        var pose=stack.last();
        var matrix=pose.pose();
        float dx=matrix.m30(),dy=matrix.m31(),dz=matrix.m32();
        if (dx*dx+dy*dy+dz*dz>48*48) return;
        var path=BeltPath.of(gun.profile);
        float advance=gun.beltAdvance(partial), quiver=gun.beltQuiver(partial);
        float half=path.length/32, pitch=path.pitch/16;
        VertexConsumer out=buffers.getBuffer(TYPE);
        int first=(int)advance;
        for (int i=first;i<=first+path.open;i++) {
            var round=gun.beltRound(i);
            if (round==null) break;
            float s=path.open-.5f+advance-i;
            if (s<=-.45f || s>=path.open+.45f) continue;
            float rib=(float)Math.cos(Math.PI*s);
            float depth=quiver-.33f*rib*rib;
            if (s<0 || s>path.open) depth-=Math.min(.65f,Math.max(-s,s-path.open)*1.5f);
            float angle=path.angle(s);
            float nx=(float)Math.cos(angle),ny=(float)Math.sin(angle);
            float x=path.x(s)/16+nx*depth*pitch,y=path.y(s)/16+ny*depth*pitch,z=path.z(s)/16;
            float row=(round.code-1)*.2f;
            for (int j=0;j<4;j++) {
                float ax=x+(nx+ny)*.375f*pitch, ay=y+(ny-nx)*.375f*pitch;
                float bx=x+(nx-ny)*.375f*pitch, by=y+(ny+nx)*.375f*pitch;
                vertex(out,pose,ax,ay,z-half,.01f,row+.0125f,nx,ny,light,overlay);
                vertex(out,pose,bx,by,z-half,.01f,row+.1875f,nx,ny,light,overlay);
                vertex(out,pose,bx,by,z+half,.99f,row+.1875f,nx,ny,light,overlay);
                vertex(out,pose,ax,ay,z+half,.99f,row+.0125f,nx,ny,light,overlay);
                float prev=nx;
                nx=-ny;
                ny=prev;
            }
        }
    }

    private static void vertex(VertexConsumer out,PoseStack.Pose pose,float x,float y,float z,float u,float v,
                               float nx,float ny,int light,int overlay) {
        out.vertex(pose.pose(),x,y,z).color(255,255,255,255).uv(u,v).overlayCoords(overlay).uv2(light)
                .normal(pose.normal(),nx,ny,0).endVertex();
    }
}
