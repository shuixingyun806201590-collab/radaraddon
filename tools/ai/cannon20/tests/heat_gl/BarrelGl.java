package com.yourname.radaraddon.cannon.client;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;
import static com.yourname.radaraddon.cannon.AircraftCannonProfile.SINGLE_20;

/** One strip, six axial subdivisions, with foreground armour on the upper half. */
public class BarrelGl {
    static final int W=120,H=12;
    static final float[] I={1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1};
    static void check(boolean ok,String message) { if(!ok) throw new AssertionError(message); }

    static void run() throws Exception {
        int p=glCreateProgram();
        for(String file:new String[]{"vsh","fsh"}) {
            int s=glCreateShader(file.equals("vsh")?GL_VERTEX_SHADER:GL_FRAGMENT_SHADER);
            glShaderSource(s,Files.readString(Path.of(file)));
            glCompileShader(s);
            check(glGetShaderi(s,GL_COMPILE_STATUS)!=0,glGetShaderInfoLog(s));
            glAttachShader(p,s);
            glDeleteShader(s);
        }
        glBindAttribLocation(p,0,"Position");
        glBindAttribLocation(p,1,"Color");
        glBindAttribLocation(p,2,"UV2");
        glLinkProgram(p);
        check(glGetProgrami(p,GL_LINK_STATUS)!=0,glGetProgramInfoLog(p));
        glUseProgram(p);
        for(String id:new String[]{"ModelViewMat","ProjMat"}) glUniformMatrix4fv(glGetUniformLocation(p,id),false,I);
        glUniformMatrix3fv(glGetUniformLocation(p,"IViewRotMat"),false,new float[]{1,0,0,0,1,0,0,0,1});
        glUniform4f(glGetUniformLocation(p,"FogColor"),0,0,0,1);
        glUniform1i(glGetUniformLocation(p,"Sampler2"),2);
        glActiveTexture(GL_TEXTURE2);
        glBindTexture(GL_TEXTURE_2D,glGenTextures());
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
        int[] map=new int[256];
        map[255]=-1;
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,16,16,0,GL_RGBA,GL_UNSIGNED_BYTE,map);
        glBindVertexArray(glGenVertexArrays());
        glBindBuffer(GL_ARRAY_BUFFER,glGenBuffers());
        ByteBuffer points=org.lwjgl.BufferUtils.createByteBuffer(14*20);
        int[] weights=new int[7];
        for(int i=0;i<=6;i++) {
            int w=weights[i]=Math.round(CannonHeatMask.weight(SINGLE_20,.54f,.5f,(20-5*i)/16f)*255);
            for(int y:new int[]{-1,1}) points.putFloat(i/3f-1).putFloat(y).putFloat(0)
                    .put((byte)w).put((byte)w).put((byte)w).put((byte)255).putShort((short)240).putShort((short)240);
        }
        check(weights[0]==0 && weights[6]==255,"root or tip");
        glBufferData(GL_ARRAY_BUFFER,points.flip(),GL_STATIC_DRAW);
        glVertexAttribPointer(0,3,GL_FLOAT,false,20,0L);
        glVertexAttribPointer(1,4,GL_UNSIGNED_BYTE,true,20,12L);
        glVertexAttribIPointer(2,2,GL_SHORT,20,16L);
        for(int i=0;i<3;i++) glEnableVertexAttribArray(i);
        glViewport(0,0,W,H);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glEnable(GL_POLYGON_OFFSET_FILL);
        glPolygonOffset(-.15f,-1f);
        glEnable(GL_BLEND);
        glBlendFuncSeparate(GL_SRC_ALPHA,GL_ONE,GL_ZERO,GL_ONE);
        int tested=0;
        for(float h:new float[]{.30f,.70f,1,1}) {
            boolean fog=tested==3*W*H;
            glUniform1f(glGetUniformLocation(p,"FogStart"),fog?-2:2);
            glUniform1f(glGetUniformLocation(p,"FogEnd"),fog?-1:3);
            glDepthMask(true);
            glClearDepth(.5);
            glClearColor(.05f,.1f,.2f,.4f);
            glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
            glEnable(GL_SCISSOR_TEST);
            glScissor(0,H/2,W,H/2);
            glClearDepth(.25);
            glClear(GL_DEPTH_BUFFER_BIT);
            glDisable(GL_SCISSOR_TEST);
            glDepthMask(false);
            int rgb=CannonHeatMask.colour(h);
            float amount=CannonHeatMask.intensity(h)/255;
            float[] add={(rgb>>16)*amount,((rgb>>8)&255)*amount,(rgb&255)*amount,0};
            glUniform4f(glGetUniformLocation(p,"ColorModulator"),add[0],add[1],add[2],1);
            glDrawArrays(GL_TRIANGLE_STRIP,0,14);
            float[] rgba=new float[W*H*4],z=new float[W*H];
            glReadPixels(0,0,W,H,GL_RGBA,GL_FLOAT,rgba);
            glReadPixels(0,0,W,H,GL_DEPTH_COMPONENT,GL_FLOAT,z);
            float[] base={.05f,.1f,.2f,.4f};
            for(int k=0;k<W*H;k++) {
                int x=k%W,i=x/20;
                boolean blocked=k>=W*H/2;
                float t=(x%20+.5f)/20;
                float w=fog||blocked?0:((1-t)*weights[i]+t*weights[i+1])/255;
                for(int c=0;c<4;c++)
                    check(Math.abs(rgba[k*4+c]-base[c]-add[c]*w)<.007,"pixel "+k+" channel "+c+" value "+rgba[k*4+c]);
                check(Math.abs(z[k]-(blocked?.25:.5))<.0001,"depth");
                tested++;
            }
            System.out.printf("heat=%.2f fog=%s red root=%.3f tip=%.3f behind=%.3f%n",h,fog,rgba[0],rgba[4*(W-1)],rgba[4*(W*H-1)]);
        }
        check(glGetError()==GL_NO_ERROR,"GL error");
        System.out.println("BarrelGl PASS "+tested+" RGBA + depth checks");
    }

    public static void main(String[] args) throws Exception {
        check(glfwInit(),"GLFW");
        glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,3);
        glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
        long window=glfwCreateWindow(W,H,"Barrel test",0,0);
        check(window!=0,"GL 3.3");
        try { glfwMakeContextCurrent(window); GL.createCapabilities(); run(); }
        finally { glfwDestroyWindow(window); glfwTerminate(); }
    }
}
