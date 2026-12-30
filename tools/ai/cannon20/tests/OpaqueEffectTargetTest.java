package com.yourname.radaraddon.dhground.client.cloud;

import org.lwjgl.opengl.GL;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

/** Hidden GL context. Uses the shipped shaders and depth target, no game runtime. */
public final class OpaqueEffectTargetTest {
    private static final Path SHADERS = Path.of("src/main/resources/assets/radaraddon/shaders");
    private static final float[] IDENTITY = {1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1};
    private static final OpaqueEffectTarget target = new OpaqueEffectTarget();
    private static int comparisons;

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private static int shader(int type, String file) throws IOException {
        int id = glCreateShader(type);
        String src = Files.readString(SHADERS.resolve("core/" + file));
        for (String inc : new String[]{"far_fx_depth", "cloud_prefix"})
            src = src.replace("#moj_import <radaraddon:" + inc + ".glsl>",
                    Files.readString(SHADERS.resolve("include/" + inc + ".glsl")));
        glShaderSource(id, src);
        glCompileShader(id);
        check(glGetShaderi(id, GL_COMPILE_STATUS) != 0, glGetShaderInfoLog(id));
        return id;
    }

    private static int program(String name) throws IOException {
        int id = glCreateProgram();
        for (int part : new int[]{shader(GL_VERTEX_SHADER, name+".vsh"), shader(GL_FRAGMENT_SHADER, name+".fsh")}) {
            glAttachShader(id, part);
            glDeleteShader(part);
        }
        glBindAttribLocation(id, 0, "Position");
        glBindAttribLocation(id, 1, "Color");
        glBindAttribLocation(id, 2, "UV0");
        glBindAttribLocation(id, 3, "UV2");
        glLinkProgram(id);
        check(glGetProgrami(id, GL_LINK_STATUS) != 0, glGetProgramInfoLog(id));
        glUseProgram(id);
        glUniformMatrix4fv(glGetUniformLocation(id,"ModelViewMat"), false, IDENTITY);
        glUniform2f(glGetUniformLocation(id,"MeshPlanes"), 1, 1000);
        glUniform2f(glGetUniformLocation(id,"DhPlanes"), 1, 1000);
        String[] samplers = {"Sampler0","Sampler1","Sampler2","DhDepth","CloudSceneDepth","CloudPrefix"};
        for (int i = 0; i < samplers.length; i++) glUniform1i(glGetUniformLocation(id,samplers[i]), i);
        // An active cloud prefix whose own scene depth already contains the canopy.
        glUniform2f(glGetUniformLocation(id,"CloudPrefixSize"), 1, 1);
        glUniform1f(glGetUniformLocation(id,"CloudPrefixRange"), 512);
        glUniformMatrix4fv(glGetUniformLocation(id,"CloudInverseProjection"),false,IDENTITY);
        if (name.equals("far_fx_particle"))
            check(glGetUniformLocation(id,"OpaqueSceneTest") >= 0, "no opaque depth selection");
        return id;
    }

    private static int texture(int unit, int format, int w, int h, int pixel, int type, float... data) {
        int t = glGenTextures();
        glActiveTexture(GL_TEXTURE0+unit);
        glBindTexture(GL_TEXTURE_2D,t);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
        glTexImage2D(GL_TEXTURE_2D,0,format,w,h,0,pixel,type,data.length == 0 ? null : data);
        return t;
    }

    private static void draw(int program, float depth, float red, float blue, float alpha) {
        glUseProgram(program);
        // Project one oversized triangle at axial distance 256. Force z=1 for the far-clip equality case.
        float[] m = {256,0,0,0, 0,256,0,0, 0,0,1,0, 0,0,256*(2*depth-1),256};
        glUniformMatrix4fv(glGetUniformLocation(program,"ProjMat"), false, m);
        glVertexAttrib4f(1,red,0,blue,alpha);
        glDrawArrays(GL_TRIANGLES,0,3);
    }

    // Four vertical bands: clear behind glass, solid plate, DH ridge, mesh ridge.
    private static void pixels(int w, int h, float visible, String pass) {
        float[] rgba = new float[w*h*4];
        glReadPixels(0,0,w,h,GL_RGBA,GL_FLOAT,rgba);
        for (int i=0; i<w*h; i++) {
            boolean lit = visible>0 && i%w < w/4;
            if (Math.abs(rgba[4*i] - (lit ? visible : 0)) > .01 || Math.abs(rgba[4*i+2] - (lit ? 0 : .5)) > .01)
                throw new AssertionError(pass+" pixel "+(i%w)+","+(i/w)+" red="+rgba[4*i]+" blue="+rgba[4*i+2]);
        }
        comparisons+=w*h;
    }

    private static void scene(int w, int h, int format, int[] programs) {
        boolean packed = format == GL_DEPTH24_STENCIL8 || format == GL_DEPTH32F_STENCIL8;
        int main=glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER,main);
        int color = texture(6,GL_RGBA8,w,h,GL_RGBA,GL_UNSIGNED_BYTE);
        int depth = texture(7,format,w,h,packed ? GL_DEPTH_STENCIL : GL_DEPTH_COMPONENT,
                !packed ? GL_FLOAT : format == GL_DEPTH24_STENCIL8 ? GL_UNSIGNED_INT_24_8 : GL_FLOAT_32_UNSIGNED_INT_24_8_REV);
        glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,color,0);
        glFramebufferTexture2D(GL_FRAMEBUFFER,packed ? GL_DEPTH_STENCIL_ATTACHMENT : GL_DEPTH_ATTACHMENT,GL_TEXTURE_2D,depth,0);
        check(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"source FBO");
        glViewport(0,0,w,h);
        for (int p : programs) {
            glUseProgram(p);
            glUniform2f(glGetUniformLocation(p,"FxViewport"), w, h);
        }
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glDepthMask(true);
        glClearColor(0,0,0,1);
        glClearDepth(1);
        glClearStencil(73);
        glClear(GL_DEPTH_BUFFER_BIT|GL_COLOR_BUFFER_BIT|(packed ? GL_STENCIL_BUFFER_BIT : 0));
        glEnable(GL_SCISSOR_TEST);
        glScissor(w/4,0,w/4,h);
        glClearDepth(.4);
        glClear(GL_DEPTH_BUFFER_BIT);
        // Real uploads can leave active PBO/skip/scissor state and distinct draw/read targets.
        int unpack = glGenBuffers();
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER,unpack);
        glPixelStorei(GL_UNPACK_SKIP_ROWS,3);
        glBindFramebuffer(GL_READ_FRAMEBUFFER,0);
        glScissor(0,0,1,1);
        target.capture(main,color,w,h);
        int error=glGetError();
        if(error!=GL_NO_ERROR) throw new AssertionError("capture GL 0x"+Integer.toHexString(error)
                +" source="+main+" color="+color+" depth="+depth+" format=0x"+Integer.toHexString(format));
        check(glIsEnabled(GL_SCISSOR_TEST) && glGetInteger(GL_TEXTURE_BINDING_2D)==depth
                && glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING)==unpack && glGetInteger(GL_UNPACK_SKIP_ROWS)==3,
                "capture state");
        check(glGetInteger(GL_READ_FRAMEBUFFER_BINDING)==0 && glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)==main,
                "capture FBO");
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER,0);
        glDeleteBuffers(unpack);
        glPixelStorei(GL_UNPACK_SKIP_ROWS,0);
        glDisable(GL_SCISSOR_TEST);
        glBindFramebuffer(GL_READ_FRAMEBUFFER,main);
        glUseProgram(programs[0]);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA);
        for(String planes : new String[]{"DhPlanes","MeshPlanes"}) glUniform2f(glGetUniformLocation(programs[0],planes),0,0);
        draw(programs[0],.125f,0,1,.5f);
        for(String planes : new String[]{"DhPlanes","MeshPlanes"}) glUniform2f(glGetUniformLocation(programs[0],planes),1,1000);
        glDisable(GL_BLEND);
        float[] original=new float[w*h], result=new float[w*h];
        glReadPixels(0,0,w,h,GL_DEPTH_COMPONENT,GL_FLOAT,original);
        for (float d:original) check(Math.abs(d-.125)<.0001,"glass did not write foreground depth");
        draw(programs[0],.75f,1,0,1);
        pixels(w,h,0,"original");

        glBindFramebuffer(GL_DRAW_FRAMEBUFFER,0);
        check(!target.begin(main,color,w+1,h) && !target.begin(main,depth,w,h),"stale target accepted");
        for (int pass=0;pass<4;pass++) {
            check(target.begin(main,color,w,h), "missing opaque target");
            check(glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)!=main && glGetInteger(GL_READ_FRAMEBUFFER_BINDING)==main,
                    "shared draw FBO");
            check(!target.begin(main,color,w,h), "nested binding");
            glClearColor(0,0,.5f,1);
            glClear(GL_COLOR_BUFFER_BIT);
            glDepthMask(pass==3);
            int p=programs[Math.min(2,pass)];
            if (pass>=2) {
                glUseProgram(p);
                glUniform1i(glGetUniformLocation(p,"CloudPrefixReady"),pass==3 ? 1 : 0);
                if (pass==3) {
                    glUniform1i(glGetUniformLocation(p,"OpaqueSceneTest"),0);
                    draw(p,.75f,1,0,1);
                    pixels(w,h,0,"cloud depth control");
                    glUniform1i(glGetUniformLocation(p,"OpaqueSceneTest"),1);
                }
            }
            draw(p,pass==0?1:.75f,1,0,1);
            target.end();
            check(glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)==0 && glGetInteger(GL_READ_FRAMEBUFFER_BINDING)==main,
                    "draw FBO restoration");
            pixels(w,h,pass==3?.75f:1,"effect "+pass);
            glReadPixels(0,0,w,h,GL_DEPTH_COMPONENT,GL_FLOAT,result);
            check(Arrays.equals(original,result),"main depth changed");
            if (packed) {
                int[] bits=new int[w*h];
                glReadPixels(0,0,w,h,GL_STENCIL_INDEX,GL_UNSIGNED_INT,bits);
                for (int b:bits) check(b==73,"main stencil changed");
            }
            check(glGetError()==GL_NO_ERROR,"GL error during pass "+pass);
        }
        if (format==GL_DEPTH_COMPONENT32F) {
            target.release();
            check(!target.begin(main,color,w,h),"released target");
        }
        glBindFramebuffer(GL_FRAMEBUFFER,0);
        glDeleteFramebuffers(main);
        glDeleteTextures(color);
        glDeleteTextures(depth);
        System.out.printf("PASS %dx%d depth=0x%04x glass, armor, DH, mesh, cloud, LEQUAL, FBO and upload state%n",w,h,format);
    }

    private static void run() throws IOException {
        int[] programs={program("far_fx_color"),program("far_fx_tex"),program("far_fx_particle")};
        int vao=glGenVertexArrays(), vbo=glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER,vbo);
        glBufferData(GL_ARRAY_BUFFER,new float[]{-1,-1,0, 3,-1,0, -1,3,0},GL_STATIC_DRAW);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0,3,GL_FLOAT,false,0,0);
        glVertexAttribI2i(3,0,0);
        float[] prefix=new float[64*4];
        for (int i=3;i<prefix.length;i+=4) prefix[i]=.75f;
        int[] textures={
                texture(0,GL_RGBA8,1,1,GL_RGBA,GL_FLOAT,1,1,1,1),
                texture(1,GL_R32F,4,1,GL_RED,GL_FLOAT,0,0,0,.98f),
                texture(2,GL_RGBA8,1,1,GL_RGBA,GL_FLOAT,1,1,1,1),
                texture(3,GL_R32F,4,1,GL_RED,GL_FLOAT,1,1,.98f,1),
                texture(4,GL_R32F,1,1,GL_RED,GL_FLOAT,.125f),
                texture(5,GL_RGBA8,1,64,GL_RGBA,GL_FLOAT,prefix)};
        scene(32,8,GL_DEPTH_COMPONENT24,programs);
        scene(68,11,GL_DEPTH24_STENCIL8,programs);
        // On some drivers this recreates all three objects with identical GL names.
        scene(68,11,GL_DEPTH32F_STENCIL8,programs);
        scene(68,11,GL_DEPTH_COMPONENT24,programs);
        scene(68,11,GL_DEPTH_COMPONENT24,programs);
        scene(48,12,GL_DEPTH_COMPONENT32F,programs);
        target.release();
        for(int p:programs) glDeleteProgram(p);
        glDeleteTextures(textures);
        glDeleteBuffers(vbo);
        glDeleteVertexArrays(vao);
        check(glGetError()==GL_NO_ERROR,"GL error during cleanup");
        System.out.println("OpaqueEffectTargetTest PASS "+comparisons+" pixel checks");
    }

    public static void main(String[] args) throws IOException {
        check(glfwInit(),"GLFW");
        glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,3);
        glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
        long window=glfwCreateWindow(16,16,"Opaque effect test",0,0);
        check(window!=0,"OpenGL 3.3");
        try {
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            run();
        } finally {
            glfwDestroyWindow(window);
            glfwTerminate();
        }
    }
}
