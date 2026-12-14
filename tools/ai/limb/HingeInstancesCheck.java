package com.yourname.radaraddon.limb.art;

import com.google.gson.JsonParser;
import java.nio.*;
import java.nio.file.*;
import java.util.zip.ZipFile;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33.*;

/** Offline: actual shader, Minecraft includes, both exported meshes, all indexed vertices. */
public final class HingeInstancesCheck {
    static String asset(ZipFile z,String file)throws Exception {
        return new String(z.getInputStream(z.getEntry("assets/minecraft/shaders/"+file)).readAllBytes());
    }
    static int compile(ZipFile z,int type,String src)throws Exception {
        for(String name:new String[]{"light","fog"})
            src=src.replace("#moj_import <"+name+".glsl>",asset(z,"include/"+name+".glsl").replace("#version 150",""));
        int shader=glCreateShader(type);
        glShaderSource(shader,src);glCompileShader(shader);
        if(glGetShaderi(shader,GL_COMPILE_STATUS)==0)throw new AssertionError(glGetShaderInfoLog(shader));
        return shader;
    }
    static int uniform(int program,String name) {
        int u=glGetUniformLocation(program,name);
        if(u<0)throw new AssertionError(name);
        return u;
    }
    public static void main(String[] args)throws Exception {
        if(!glfwInit())throw new AssertionError();
        glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
        long win=glfwCreateWindow(32,32,"isolated",0,0);
        if(win==0)throw new AssertionError();
        glfwMakeContextCurrent(win);
        org.lwjgl.opengl.GL.createCapabilities();
        System.out.println(glGetString(GL_RENDERER));
        Path root=Path.of("src/main/resources/assets/radaraddon");
        try(var z=new ZipFile(args[0])) {
            int program=glCreateProgram();
            glAttachShader(program,compile(z,GL_VERTEX_SHADER,Files.readString(root.resolve("shaders/core/hinge_instances.vsh"))));
            glAttachShader(program,compile(z,GL_FRAGMENT_SHADER,asset(z,"core/rendertype_entity_cutout.fsh")));
            glTransformFeedbackVaryings(program,new String[]{"gl_Position","normal"},GL_INTERLEAVED_ATTRIBS);
            glLinkProgram(program);
            if(glGetProgrami(program,GL_LINK_STATUS)==0)throw new AssertionError(glGetProgramInfoLog(program));
            glUseProgram(program);
            for(String name:new String[]{"LocalPose","ModelViewMat","ProjMat"})
                glUniformMatrix4fv(uniform(program,name),false,new float[]{1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1});
            glUniformMatrix3fv(uniform(program,"LocalNormal"),false,new float[]{1,0,0,0,1,0,0,0,1});
            glUniform2i(uniform(program,"OutsideLight"),240,240);
            var kinds=JsonParser.parseString(Files.readString(root.resolve("limb/hinge_art.json"))).getAsJsonObject().getAsJsonObject("kinds");
            for(String kind:new String[]{"std","wide"}) check(program,LimbHingeArt.parse(kinds.getAsJsonObject(kind)),kind);
        } finally {glfwDestroyWindow(win);glfwTerminate();}
    }
    static void check(int program,LimbHingeArt art,String kind) {
        int count=art.bodies.stream().mapToInt(q->q.size()*4).sum();
        var buf=ByteBuffer.allocateDirect(count*36).order(ByteOrder.nativeOrder());
        short[] ix=new short[count/4*6];int at=0;
        for(int id=0;id<12;id++)for(var q:art.bodies.get(id)){
            int first=buf.position()/36;
            for(int k:new int[]{0,1,2,2,3,0})ix[at++]=(short)(first+k);
            for(int k=0;k<4;k++){
                for(int j=0;j<3;j++)buf.putFloat((float)q.pos[3*k+j]);
                buf.putInt(-1).putFloat(0).putFloat(0).putInt(0).putInt(id);
                for(double n:q.normal)buf.put((byte)(n*127));
                buf.put((byte)0);
            }
        }
        glBindVertexArray(glGenVertexArrays());
        glBindBuffer(GL_ARRAY_BUFFER,glGenBuffers());glBufferData(GL_ARRAY_BUFFER,buf.flip(),GL_STATIC_DRAW);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,glGenBuffers());glBufferData(GL_ELEMENT_ARRAY_BUFFER,ix,GL_STATIC_DRAW);
        int v=glGetAttribLocation(program,"Position"),u=glGetAttribLocation(program,"UV2"),n=glGetAttribLocation(program,"Normal");
        glEnableVertexAttribArray(v);glVertexAttribPointer(v,3,GL_FLOAT,false,36,0L);
        glEnableVertexAttribArray(u);glVertexAttribIPointer(u,2,GL_SHORT,36,28L);
        glEnableVertexAttribArray(n);glVertexAttribPointer(n,3,GL_BYTE,true,36,32L);
        int target=glGenBuffers();
        glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER,target);
        glBufferData(GL_TRANSFORM_FEEDBACK_BUFFER,ix.length*4L*32,GL_STREAM_READ);
        glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER,0,target);
        glEnable(GL_RASTERIZER_DISCARD);
        float[] rows=new float[4*144];
        double[][][] poses=new double[4][][];
        for(int j=0;j<4;j++){
            var pose=art.pose.inChild(-30+j*20,-12+j*8);
            if(j%2==1)pose=LimbHingePose.turnedOver(pose);
            poses[j]=pose;
            for(int i=0;i<12;i++)if(pose[i]!=null){
                pose[i]=LimbHingePose.mul(LimbHingePose.translate(new double[]{j,1,-6}),pose[i]);
                LimbJointRows.write(rows,j,i,pose[i]);
            }
        }
        glUniform4fv(uniform(program,"JointRows[0]"),rows);
        glBeginTransformFeedback(GL_TRIANGLES);
        glDrawElementsInstanced(GL_TRIANGLES,ix.length,GL_UNSIGNED_SHORT,0L,4);
        glEndTransformFeedback();
        float[] out=new float[ix.length*4*8];
        glGetBufferSubData(GL_TRANSFORM_FEEDBACK_BUFFER,0,out);
        if(glGetError()!=0)throw new AssertionError("GL error");
        int index=0;double worst=0;
        for(var pose:poses)for(int i=0;i<12;i++)for(var q:art.bodies.get(i))for(int k:new int[]{0,1,2,2,3,0}){
            double[] point=pose[i]==null ? new double[3] : LimbHingePose.apply(pose[i],q.pos[k*3],q.pos[k*3+1],q.pos[k*3+2]);
            for(int c=0;c<3;c++)worst=Math.max(worst,Math.abs(point[c]-out[index+c]));
            if(pose[i]!=null){
                var axis=LimbHingePose.applyDir(pose[i],q.normal[0],q.normal[1],q.normal[2]);
                for(int c=0;c<3;c++)if(Math.abs(axis[c]-out[index+4+c])>.015)throw new AssertionError("normal mismatch");
            }
            if(out[index+3]!=1)throw new AssertionError("missing vertex");
            index+=8;
        }
        if(!(worst<0.00001))throw new AssertionError("mismatch "+worst);
        System.out.println(kind+" vertices="+(index/8)+" max position error="+worst);
    }
}
