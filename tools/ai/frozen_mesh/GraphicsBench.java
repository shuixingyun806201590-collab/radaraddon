import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static org.lwjgl.opengl.GL45.*;
import static org.lwjgl.glfw.GLFW.*;
import org.joml.Matrix4f;
import org.joml.Matrix3f;
import com.mojang.blaze3d.vertex.PoseStack;

class GraphicsBench extends Bench {
 static ZipFile game;
 static String asset(String key)throws Exception{
  try(var stream=game.getInputStream(game.getEntry("assets/minecraft/shaders/"+key))){return new String(stream.readAllBytes());}
 }
 static int compile(int type,String src)throws Exception{
  for(String key:new String[]{"fog","light"})
   src=src.replace("#moj_import <"+key+".glsl>",asset("include/"+key+".glsl").replace("#version 150",""));
  int s=glCreateShader(type);glShaderSource(s,src);glCompileShader(s);
  if(glGetShaderi(s,GL_COMPILE_STATUS)==0)throw new Error(glGetShaderInfoLog(s));
  return s;
 }
 static final String[] names={"Position","Color","UV0","UV1","UV2","Normal"};
 static int program(String vertex)throws Exception{
  int p=glCreateProgram();
  glAttachShader(p,compile(GL_VERTEX_SHADER,vertex));
  glAttachShader(p,compile(GL_FRAGMENT_SHADER,asset("core/rendertype_entity_cutout.fsh")));
  for(int i=0;i<6;i++)glBindAttribLocation(p,i,names[i]);
  glLinkProgram(p);
  if(glGetProgrami(p,GL_LINK_STATUS)==0)throw new Error(glGetProgramInfoLog(p));
  glUseProgram(p);
  glUniformMatrix4fv(glGetUniformLocation(p,"ModelViewMat"),false,new Matrix4f().get(new float[16]));
  glUniformMatrix4fv(glGetUniformLocation(p,"ProjMat"),false,new Matrix4f().ortho(-2,34,-2,70,-50,50).get(new float[16]));
  glUniformMatrix3fv(glGetUniformLocation(p,"IViewRotMat"),false,new Matrix3f().get(new float[9]));
  glUniform3f(glGetUniformLocation(p,"Light0_Direction"),0,1,1);
  glUniform3f(glGetUniformLocation(p,"Light1_Direction"),1,0,1);
  glUniform4f(glGetUniformLocation(p,"ColorModulator"),1,1,1,1);
  glUniform1f(glGetUniformLocation(p,"FogStart"),30);
  glUniform1f(glGetUniformLocation(p,"FogEnd"),100);
  for(int i=0;i<3;i++)glUniform1i(glGetUniformLocation(p,"Sampler"+i),i);
  return p;
 }
 static int vao(int v,int e){
  int id=glGenVertexArrays();glBindVertexArray(id);glBindBuffer(GL_ARRAY_BUFFER,v);glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,e);
  for(int i=0;i<6;i++)glEnableVertexAttribArray(i);
  glVertexAttribPointer(0,3,GL_FLOAT,false,36,0L);
  glVertexAttribPointer(1,4,GL_UNSIGNED_BYTE,true,36,12L);
  glVertexAttribPointer(2,2,GL_FLOAT,false,36,16L);
  glVertexAttribIPointer(3,2,GL_SHORT,36,24L);
  glVertexAttribIPointer(4,2,GL_SHORT,36,28L);
  glVertexAttribPointer(5,3,GL_BYTE,true,36,32L);
  return id;
 }
 int[] programs=new int[2],vaos=new int[2];int dyn,locPose,locNorm,locLight;
 float[] mat=new float[16],normal=new float[9];
 PoseStack.Pose pose=new PoseStack.Pose(new Matrix4f(),new Matrix3f());
 void draw(int mode,int frame){
  float a=(frame%10)*.02f;
  pose.m_252922_().rotationY(a).translate(.03f*frame,0,0);
  pose.m_252943_().rotationY(a);
  int light=(frame%16)*16|((frame*3)%16)<<20;
  glUseProgram(programs[mode]);glBindVertexArray(vaos[mode]);
  if(mode==0){
   old(pose,light);
   glNamedBufferData(dyn,out,GL_DYNAMIC_DRAW);
  }else{
   glUniformMatrix4fv(locPose,false,pose.m_252922_().get(mat));
   glUniformMatrix3fv(locNorm,false,pose.m_252943_().get(normal));
   glUniform2i(locLight,light&65535,light>>>16);
  }
  glDrawElements(GL_TRIANGLES,size*6,GL_UNSIGNED_SHORT,0L);
  glBindVertexArray(0);glUseProgram(0);
 }
 void check(String vsh)throws Exception{
  programs[0]=program(asset("core/rendertype_entity_cutout.vsh"));
  programs[1]=program(Files.readString(Path.of(vsh)));
  locPose=glGetUniformLocation(programs[1],"LocalPose");locNorm=glGetUniformLocation(programs[1],"LocalNormal");
  locLight=glGetUniformLocation(programs[1],"OutsideLight");
  for(int i=0;i<3;i++){
   glActiveTexture(GL_TEXTURE0+i);glBindTexture(GL_TEXTURE_2D,glGenTextures());
   glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
   int[] pix=new int[256];for(int j=0;j<256;j++)pix[j]=i==1?-1:i==2?(0xff000000|j*65793):0xffc0d0ff;
   glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,16,16,0,GL_RGBA,GL_UNSIGNED_BYTE,pix);
  }
  int e=glCreateBuffers(),fixed=glCreateBuffers();dyn=glCreateBuffers();
  short[] indices=new short[6*size];int k=0;
  for(int i=0;i<4*size;i+=4)for(int j:new int[]{0,1,2,2,3,0})indices[k++]=(short)(i+j);
  glNamedBufferData(e,indices,GL_STATIC_DRAW);
  old(pose,0);glNamedBufferData(fixed,out,GL_STATIC_DRAW);
  vaos[0]=vao(dyn,e);vaos[1]=vao(fixed,e);
  glViewport(0,0,128,128);
  int max=0,lit=0;int[][] pixels=new int[2][128*128];
  for(int f=0;f<16;f++){
   for(int m=0;m<2;m++){
    glClear(GL_COLOR_BUFFER_BIT);draw(m,f);
    glReadPixels(0,0,128,128,GL_RGBA,GL_UNSIGNED_BYTE,pixels[m]);
   }
   for(int i=0;i<128*128;i++){
    if((pixels[0][i]&255)>0)lit++;
    for(int shift=0;shift<32;shift+=8)max=Math.max(max,Math.abs((pixels[0][i]>>>shift&255)-(pixels[1][i]>>>shift&255)));
   }
  }
  System.out.println("lit="+lit+" maxChannelDiff="+max+" glError="+glGetError());
  if(lit==0||max>3)throw new AssertionError();
  long[][] times=new long[2][21];
  for(int r=-5;r<21;r++)for(int j=0;j<2;j++){
   int m=(r+6+j)%2;glFinish();long start=System.nanoTime();
   for(int i=0;i<100;i++)draw(m,i%16);
   glFinish();long ns=(System.nanoTime()-start)/100;
   if(r>=0)times[m][r]=ns;
  }
  for(long[] row:times)Arrays.sort(row);
  System.out.println("ns old="+times[0][10]+" resident="+times[1][10]+" ratio="+(double)times[0][10]/times[1][10]+" GL="+glGetError());
 }
 public static void main(String[] args){
  try{
   game=new ZipFile(args[0]);if(!glfwInit())throw new Error();glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
   long w=glfwCreateWindow(128,128,"check",0,0);glfwMakeContextCurrent(w);
   org.lwjgl.opengl.GL.createCapabilities();System.out.println(glGetString(GL_RENDERER));
   new GraphicsBench().check(args[1]);glfwDestroyWindow(w);glfwTerminate();game.close();
  }catch(Exception e){throw new RuntimeException(e);}
 }
}
