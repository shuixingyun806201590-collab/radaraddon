package com.yourname.radaraddon.client.hmd;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class TurretProjectionTest {
    public static void main(String[] args) {
        for (float zoom:new float[]{1,2,4})
        for (int width:new int[]{1920,961,427}) {
            var camera=new Vec3(268123,111,-41582);
            var view=new Matrix4f().rotateZ(.22f).rotateX(-.78f).rotateY(1.3f).translate(.04f,0,-.01f);
            var proj=new Matrix4f().perspective(1.25f/zoom,16f/9,.05f,1000);
            proj.m20(.013f).m21(-.018f);
            var ray=HudWorldProjector.unprojectCenter(proj,view,camera);
            var p=ray.origin().add(ray.direction().scale(86)).subtract(camera);
            var ndc=new Matrix4f(proj).mul(view).transformProject(new Vector3f((float)p.x,(float)p.y,(float)p.z));
            if (!(Math.abs(ndc.x)*width<.01 && Math.abs(ndc.y)*width<.01)) throw new AssertionError(ndc);
        }
        System.out.println("TurretProjectionTest PASS 1x/2x/4x, GUI widths 1920/961/427, roll and shifted lens");
    }
}
