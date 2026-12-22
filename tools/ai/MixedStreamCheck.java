package com.yourname.radaraddon.client.perf;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL45.*;

/** Standalone hidden GL context. Compare nonzero offsets, reversed transparent
 * draw order, triangle HUD and mixed page rollover to native GL submissions. */
public final class MixedStreamCheck {
    private static ByteBuffer bytes(int size) {
        return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
    }
    private static int shader(int kind, String src) {
        int shader = glCreateShader(kind);
        glShaderSource(shader, "#version 330 core\n" + src);
        glCompileShader(shader);
        if (glGetShaderi(shader,GL_COMPILE_STATUS)==0) throw new AssertionError(glGetShaderInfoLog(shader));
        return shader;
    }
    private static void setup(int stride, int vbo, int ebo) {
        glBindBuffer(GL_ARRAY_BUFFER,vbo);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,ebo);
        glVertexAttribPointer(0,3,GL_FLOAT,false,stride,0L);
        glVertexAttribPointer(1,4,GL_UNSIGNED_BYTE,true,stride,12L);
    }
    private static void capture(ByteBuffer result) {
        glReadPixels(0,0,32,32,GL_RGBA,GL_UNSIGNED_BYTE,result);
        if (result.get(4*(32*14+17))==0) throw new AssertionError("no coverage");
        if (glGetError()!=GL_NO_ERROR) throw new AssertionError("GL error");
    }
    public static void main(String[] args) {
        if (!glfwInit()) throw new AssertionError();
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        long win = glfwCreateWindow(32,32,"mixed upload",0,0);
        if (win==0) throw new AssertionError();
        glfwMakeContextCurrent(win);
        org.lwjgl.opengl.GL.createCapabilities();
        System.out.println(glGetString(GL_RENDERER));
        int program=glCreateProgram();
        glAttachShader(program,shader(GL_VERTEX_SHADER,"layout(location=0) in vec3 p;layout(location=1) in vec4 c;out vec4 color;void main(){gl_Position=vec4(p,1);color=c;}"));
        glAttachShader(program,shader(GL_FRAGMENT_SHADER,"in vec4 color;out vec4 o;void main(){o=color;}"));
        glLinkProgram(program);
        glUseProgram(program);
        glViewport(0,0,32,32);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA);
        glBindVertexArray(glGenVertexArrays());
        glEnableVertexAttribArray(0);
        glEnableVertexAttribArray(1);
        int vbo=glCreateBuffers(), ebo=glCreateBuffers();
        ByteBuffer expected=bytes(4096),actual=bytes(4096),v=bytes(3<<20),ix=bytes(512<<10);
        int draws=0;
        try (QuadStream stream=new QuadStream(4<<20)) {
            if (stream.append(bytes(48),16,bytes(12),true)>=0 ||
                    stream.append(bytes(80),16,null,true)>=0 ||
                    stream.append(bytes(64),16,ByteBuffer.allocate(12),false)>=0) throw new AssertionError();
            int[] order={0,1,2,2,3,0};
            for (int pass=0;pass<4;pass++) for (int stride : new int[]{16,20,24,28,32,36})
                for (int n : new int[]{3,8,69,224,2252,5067,65540}) {
                    boolean triangles=n%3==0;
                    if (triangles && stride!=16) continue;
                    int indexBytes=n>=65536 ? 4 : 2;
                    int indexType=indexBytes==4 ? GL_UNSIGNED_INT : GL_UNSIGNED_SHORT;
                    v.clear().position(12).limit(12+n*stride);
                    ix.clear().position(8).limit(8+n/4*6*indexBytes);
                    for (int i=0;i<n;i++) {
                        int p=12+i*stride, k=triangles ? i%3 : i%4;
                        boolean last=i>=n-(triangles ? 3 : 4);
                        float width=last||i<4 ? .85f : 0f;
                        v.putFloat(p,k==0||k==3 ? -width : width);
                        v.putFloat(p+4,k<2 ? -width : width);
                        v.putFloat(p+8,0f);
                        v.putInt(p+12, last ? 0x880000ff : 0x88ff0000);
                    }
                    if (!triangles) for (int j=n-4;j>=0;j-=4) for (int k:order) {
                        if(indexBytes==4) ix.putInt(j+k); else ix.putShort((short)(j+k));
                    }
                    ix.position(8);
                    setup(stride,vbo,ebo);
                    glBufferData(GL_ARRAY_BUFFER,v,GL_DYNAMIC_DRAW);
                    glClear(GL_COLOR_BUFFER_BIT);
                    if (triangles) glDrawArrays(GL_TRIANGLES,0,n);
                    else {
                        glBufferData(GL_ELEMENT_ARRAY_BUFFER,ix,GL_DYNAMIC_DRAW);
                        glDrawElements(GL_TRIANGLES,n/4*6,indexType,0L);
                    }
                    capture(expected);
                    int base=stream.append(v,stride,triangles ? null : ix,triangles);
                    if (base<0 || v.position()!=12 || ix.position()!=8) throw new AssertionError("reservation");
                    setup(stride,stream.buffer(),stream.buffer());
                    glClear(GL_COLOR_BUFFER_BIT);
                    if (triangles) glDrawArrays(GL_TRIANGLES,base,n);
                    else QuadStream.drawSorted(base,n,stride,indexType);
                    capture(actual);
                    if (!actual.equals(expected)) throw new AssertionError("pixels " + stride + "/" + n);
                    draws++;
                }
        } finally {
            glfwDestroyWindow(win);
            glfwTerminate();
        }
        System.out.println("PASS " + draws + " mixed 32x32 raster comparisons");
    }
}
