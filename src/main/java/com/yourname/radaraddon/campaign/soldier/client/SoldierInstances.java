package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL31;

/** Shared indexed geometry. The last row of an affine transform carries the two light coordinates. */
public final class SoldierInstances extends VertexBuffer {
    private static final int LIMIT=32;
    private static Batch used,free;
    private static int location;
    private final int indices;
    private Batch head,drawing;

    private static final class Batch {
        final float[] poses=new float[LIMIT*16];
        ResourceLocation texture;
        SoldierInstances owner;
        Batch sibling,next;
        int count,mode;
    }

    public SoldierInstances(BufferBuilder.RenderedBuffer data){
        super(Usage.STATIC);
        indices=data.drawState().indexCount();
        bind();
        upload(data);
    }

    public void append(Matrix4f pose,int light,int mode,ResourceLocation skin){
        Batch b=head;
        while(b!=null && (b.count==LIMIT || b.mode!=mode || !skin.equals(b.texture)))b=b.sibling;
        if(b==null){
            if(free==null)b=new Batch();
            else{b=free;free=free.next;}
            b.owner=this;b.mode=mode;b.texture=skin;
            b.sibling=head;head=b;
            b.next=used;used=b;
        }
        int offset=16*b.count++;
        pose.get(b.poses,offset);
        b.poses[offset+3]=light&65535;
        b.poses[offset+7]=light>>>16;
    }

    public static void flush(ShaderInstance shader){
        if(used==null)return;
        location=GL20.glGetUniformLocation(shader.getId(),"FieldPose[0]");
        if(location<0)throw new IllegalStateException("Missing field pose uniform");
        for(Batch b=used;b!=null;b=b.next){
            var v=b.owner;
            RenderSystem.setShaderTexture(0,b.texture);
            shader.safeGetUniform("DrawMode").set(b.mode);
            v.drawing=b;
            v.bind();
            v.drawWithShader(RenderSystem.getModelViewMatrix(),RenderSystem.getProjectionMatrix(),shader);
        }
    }

    @Override public void draw(){
        GL20.glUniformMatrix4fv(location,false,drawing.poses);
        var type=RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS).type();
        GL31.glDrawElementsInstanced(GL31.GL_TRIANGLES,indices,type.asGLType,0L,drawing.count);
    }

    public static void clear(){
        while(used!=null){
            Batch b=used;used=b.next;
            b.owner.head=b.owner.drawing=b.sibling=null;
            b.owner=null;b.texture=null;b.count=0;
            b.next=free;free=b;
        }
    }
}
