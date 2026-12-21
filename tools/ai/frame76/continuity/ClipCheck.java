package haihou.frame.continuity;

import java.util.Random;
import java.lang.reflect.InvocationTargetException;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

public final class ClipCheck {
    public static void main(String[] args) throws Exception {
        var inverse=Class.forName("io.homo.superresolution.common.framegeneration.constants.FGConstantsBuilder")
                .getDeclaredMethod("inverse", Matrix4fc.class,String.class);
        inverse.setAccessible(true);
        Random rng=new Random(77);
        int oldFail=0,cut=0,regression=0;
        Matrix4f identity=new Matrix4f();
        for(int i=0;i<24000;i++){
            float step=(i%6==0?40:i%6==1?12:i%6==2?6:i%6==3?3:i%6==4?1:.1f);
            var projection=new Matrix4f().perspective((float)Math.toRadians(55+rng.nextFloat()*35),16f/9,.05f,512);
            var view=new Matrix4f().rotateY(rng.nextFloat()*.16f).translate(step*rng.nextFloat(),step*.05f,-step*rng.nextFloat());
            var forward=new Matrix4f(projection).mul(view).mul(new Matrix4f(projection).invert());
            boolean failed=false;
            try{inverse.invoke(null,forward,"clipToPrevClip");}catch(InvocationTargetException e){
                if(!(e.getCause() instanceof IllegalArgumentException))throw e;
                oldFail++;failed=true;
            }
            Matrix4f original=new Matrix4f(forward),back=new Matrix4f();
            if(StableCamera.derive(back,forward,"clipToPrevClip")){
                if(!back.equals(identity)||!forward.equals(identity))throw new AssertionError("not reset");
                cut++;
                if(!failed)regression++;
            } else if(!original.equals(forward)||!new Matrix4f(forward).mul(back).equals(identity,.001f))
                throw new AssertionError("bad reprojection");
        }
        for(Matrix4f bad:new Matrix4f[]{new Matrix4f().zero(),new Matrix4f().m00(Float.NaN)}){
            if(!StableCamera.derive(new Matrix4f(),bad,"clipToPrevClip")||!bad.equals(identity))
                throw new AssertionError("singular or NaN");
        }
        if(regression!=0 || cut>=oldFail)throw new AssertionError("history regressions");
        System.out.println("PASS pairs=24000 oldFail="+oldFail+" cut="+cut+" formerlyValidCut="+regression);
    }
}
