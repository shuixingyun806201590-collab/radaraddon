package com.yourname.radaraddon.dhground.client;

import net.minecraft.client.multiplayer.ClientLevel;
import org.joml.Vector3f;

/** Oculus 1.20.1 CelestialUniforms world-space sun convention.
 * Optional reflection: an unknown pack never gets a guessed directional mask. */
final class DhGroundPackSun {
    private DhGroundPackSun(){}
    static Vector3f direction(ClientLevel level){
        try {
            Class<?> iris=Class.forName("net.irisshaders.iris.Iris");
            Object manager=iris.getMethod("getPipelineManager").invoke(null);
            Object pipeline=manager.getClass().getMethod("getPipelineNullable").invoke(manager);
            if(pipeline==null)return null;
            var field=pipeline.getClass().getDeclaredField("packDirectives");
            if(!field.trySetAccessible())return null;
            Object directives=field.get(pipeline);
            float rotation=((Number)directives.getClass().getMethod("getSunPathRotation").invoke(directives)).floatValue();
            Class<?> state=Class.forName("net.irisshaders.iris.uniforms.CapturedRenderingState");
            Object captured=state.getField("INSTANCE").get(null);
            float partial=((Number)state.getMethod("getTickDelta").invoke(captured)).floatValue();
            if(!Float.isFinite(rotation)||!Float.isFinite(partial))return null;
            double t=2*Math.PI*level.getTimeOfDay(partial), r=Math.toRadians(rotation);
            if(!Double.isFinite(t))return null;
            // Ry(-90) * Rz(rotation) * Rx(skyAngle) * (0,1,0).
            return new Vector3f((float)-Math.sin(t),(float)(Math.cos(t)*Math.cos(r)),(float)(-Math.cos(t)*Math.sin(r)));
        } catch(ReflectiveOperationException | RuntimeException | LinkageError ignored){return null;}
    }
}
