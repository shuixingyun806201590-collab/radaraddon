"""Compile and execute the shipped GLSL on a hidden local OpenGL context.

Not a Minecraft/Oculus integration test. Exercises compositing and occlusion fixtures;
uses the installation's existing LWJGL binaries, never changes a game/save or shows a window.
"""
from pathlib import Path
import os, subprocess, tempfile

ROOT = Path(__file__).resolve().parents[2]
JAVA = r'''import java.nio.*;import java.nio.file.*;
import org.lwjgl.*;import org.lwjgl.glfw.*;import org.lwjgl.opengl.*;
import static org.lwjgl.opengl.GL33C.*;import static org.lwjgl.glfw.GLFW.*;
public class ThermalGpuProbe {
 static int checks;
 static void ok(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 static int shader(int kind,String text){int s=glCreateShader(kind);glShaderSource(s,text);glCompileShader(s);
  if(glGetShaderi(s,GL_COMPILE_STATUS)==0)throw new AssertionError(glGetShaderInfoLog(s));return s;}
 static int program(Path root,String fragment)throws Exception{
  int p=glCreateProgram();int v=shader(GL_VERTEX_SHADER,Files.readString(root.resolve(fragment.equals("thermal_surface")?"thermal_surface.vsh":"flir.vsh")));
  int f=shader(GL_FRAGMENT_SHADER,Files.readString(root.resolve(fragment+".fsh")));
  glAttachShader(p,v);glAttachShader(p,f);glBindAttribLocation(p,0,"Position");glBindAttribLocation(p,1,"Color");glBindAttribLocation(p,2,"UV0");glLinkProgram(p);
  if(glGetProgrami(p,GL_LINK_STATUS)==0)throw new AssertionError(glGetProgramInfoLog(p));
  glDeleteShader(v);glDeleteShader(f);return p;
 }
 static void texture(int unit,float... values){glActiveTexture(GL_TEXTURE0+unit);int t=glGenTextures();glBindTexture(GL_TEXTURE_2D,t);
  glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
  glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA32F,1,1,0,GL_RGBA,GL_FLOAT,values);}
 static int[] pixel(int p,float[] color,float heat,float alpha,float hd,float sd){
  glUseProgram(p);glUniformMatrix4fv(glGetUniformLocation(p,"ProjMat"),false,new float[]{2,0,0,0,0,2,0,0,0,0,1,0,-1,-1,0,1});
  glUniform2f(glGetUniformLocation(p,"OutSize"),1,1);glUniform2f(glGetUniformLocation(p,"InSize"),4,4);
  String[] names={"DiffuseSampler","HeatSampler","HeatDepth","SceneDepth"};for(int i=0;i<4;i++)glUniform1i(glGetUniformLocation(p,names[i]),i);
  glUniform1i(glGetUniformLocation(p,"DhDepth"),3); // Same depth input as the shipped no-DH fallback.
  texture(0,color[0],color[1],color[2],1);texture(1,heat,heat,heat,alpha);texture(2,hd,hd,hd,1);texture(3,sd,sd,sd,1);
  glDrawArrays(GL_TRIANGLES,0,6);ByteBuffer bytes=BufferUtils.createByteBuffer(4);glReadPixels(1,1,1,1,GL_RGBA,GL_UNSIGNED_BYTE,bytes);
  ok(glGetError()==GL_NO_ERROR,"GL render error");return new int[]{bytes.get(0)&255,bytes.get(1)&255,bytes.get(2)&255};
 }
 public static void main(String[]args)throws Exception{
  if(!glfwInit())throw new AssertionError("OpenGL unavailable");glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
  glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,3);glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
  long w=glfwCreateWindow(16,16,"thermal-test-hidden",0,0);if(w==0)throw new AssertionError("hidden context unavailable");
  try{glfwMakeContextCurrent(w);GL.createCapabilities();glViewport(0,0,4,4);glDisable(GL_DEPTH_TEST);glDisable(GL_BLEND);glDisable(GL_DITHER);
   int vao=glGenVertexArrays();glBindVertexArray(vao);int vbo=glGenBuffers();glBindBuffer(GL_ARRAY_BUFFER,vbo);
   glBufferData(GL_ARRAY_BUFFER,new float[]{0,0,1,0,1,1,0,0,1,1,0,1},GL_STATIC_DRAW);glVertexAttribPointer(0,2,GL_FLOAT,false,8,0);glEnableVertexAttribArray(0);
   int thermal=program(Path.of(args[0]),"flir"),preview=program(Path.of(args[0]),"seeker_preview");
   // The game loads these defaults from flir.json. A raw GLSL link otherwise leaves Tint at zero.
   glUseProgram(thermal);int tint=glGetUniformLocation(thermal,"Tint"),polarity=glGetUniformLocation(thermal,"Polarity");
   glUniform3f(tint,1,1,1);
   var hot=pixel(thermal,new float[]{0,0,0},.875f,1,.5f,.5f);
   // Current FLIR applies a 0.78 shadow factor, S curve, grain (+/-0.017) and optical fall-off.
   // At sample (1.5,1.5) in a 4x4 viewport texCoord is (0.375,0.375).
   double h=.875*.78, signal=.65*h+.35*h*h*(3-2*h);
   double vignette=1-.44*2*.125*.125;
   ok(Math.abs(hot[0]-255*signal*vignette)<=5,"actual heat remains visible in darkness");
   ok(hot[0]==hot[1]&&hot[1]==hot[2],"white-hot grayscale");
   glUniform1f(polarity,1);
   var cold=pixel(thermal,new float[]{0,0,0},.875f,1,.5f,.5f);
   ok(cold[0]<hot[0] && cold[0]>50 && cold[0]==cold[2],"black-hot");
   glUniform1f(polarity,0);glUniform3f(tint,.42f,1,.36f);
   glUniform1f(glGetUniformLocation(thermal,"Cell"),2);glUniform1f(glGetUniformLocation(thermal,"Scan"),.06f);
   var m1=pixel(thermal,new float[]{0,0,0},.875f,1,.5f,.5f);
   ok(m1[1]>120 && m1[1]>2*m1[0] && m1[1]>2*m1[2],"M1 full-screen tint");
   glUniform3f(tint,1,1,1);glUniform1f(glGetUniformLocation(thermal,"Cell"),0);glUniform1f(glGetUniformLocation(thermal,"Scan"),0);
   var paint=pixel(thermal,new float[]{1,0,1},0,0,.5f,.5f);ok(paint[0]<100,"magenta paint is not a hot object");
   var hidden=pixel(thermal,new float[]{0,0,0},1,1,.8f,.5f);ok(hidden[0]<30,"occluded geometry cannot shine through wall");
   var removed=pixel(thermal,new float[]{0,0,0},1,1,.2f,.5f);ok(removed[0]<30,"stale near geometry rejected");
   var cutout=pixel(thermal,new float[]{0,0,0},1,0,.5f,.5f);ok(cutout[0]<30,"transparent texture holes stay cold");
   var sky=pixel(thermal,new float[]{0,0,0},1,1,1,1);ok(sky[0]<30,"sky does not inherit hull mask");
   var video=pixel(preview,new float[]{1,0,0},0,0,0,0);ok(Math.abs(video[0]-54)<=2&&video[0]==video[1]&&video[1]==video[2],"seeker preview grayscale");
   int material=program(Path.of(args[0]).resolveSibling("core"),"thermal_surface");glUseProgram(material);
   glUniformMatrix4fv(glGetUniformLocation(material,"ModelViewMat"),false,new float[]{1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1});
   glUniformMatrix4fv(glGetUniformLocation(material,"ProjMat"),false,new float[]{2,0,0,0,0,2,0,0,0,0,1,0,-1,-1,0,1});
   glUniform1i(glGetUniformLocation(material,"Sampler0"),0);glVertexAttrib4f(1,.875f,.875f,.875f,1);glVertexAttrib2f(2,.5f,.5f);
   texture(0,1,0,1,1);glClearColor(0,0,0,0);glClear(GL_COLOR_BUFFER_BIT);glDrawArrays(GL_TRIANGLES,0,6);
   ByteBuffer materialPixel=BufferUtils.createByteBuffer(4);glReadPixels(1,1,1,1,GL_RGBA,GL_UNSIGNED_BYTE,materialPixel);
   ok(Math.abs((materialPixel.get(0)&255)-223)<=2,"actual model mask uses temperature instead of painted color");
   texture(0,1,1,1,0);glClear(GL_COLOR_BUFFER_BIT);glDrawArrays(GL_TRIANGLES,0,6);glReadPixels(1,1,1,1,GL_RGBA,GL_UNSIGNED_BYTE,materialPixel);
   ok((materialPixel.get(0)&255)==0,"actual model shader respects alpha cutout");glDeleteProgram(material);
   // Final swap -> main blit. The border + outside remain in the original colour.
   int swap=glGenFramebuffers(),tex=glGenTextures();
   glBindTexture(GL_TEXTURE_2D,tex);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,4,4,0,GL_RGBA,GL_UNSIGNED_BYTE,0L);
   glBindFramebuffer(GL_FRAMEBUFFER,swap);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,tex,0);
   ok(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"swap");
   pixel(thermal,new float[]{0,0,0},.875f,1,.5f,.5f);
   glBindFramebuffer(GL_DRAW_FRAMEBUFFER,0);glClearColor(1,0,0,1);glClear(GL_COLOR_BUFFER_BIT);
   glEnable(GL_SCISSOR_TEST);glScissor(1,1,2,2);
   glBlitFramebuffer(0,0,4,4,0,0,4,4,GL_COLOR_BUFFER_BIT,GL_NEAREST);
   glDisable(GL_SCISSOR_TEST);glBindFramebuffer(GL_READ_FRAMEBUFFER,0);
   ByteBuffer rgb=BufferUtils.createByteBuffer(64);glReadPixels(0,0,4,4,GL_RGBA,GL_UNSIGNED_BYTE,rgb);
   for(int y=0;y<4;y++)for(int x=0;x<4;x++){
    int i=(4*y+x)*4,r=rgb.get(i)&255,g=rgb.get(i+1)&255,b=rgb.get(i+2)&255;
    ok(x==0||y==0||x==3||y==3 ? r==255&&g==0&&b==0 : r==g&&g==b&&g>120,"thermal box "+x+","+y);
   }
   glDeleteFramebuffers(swap);glDeleteTextures(tex);
   System.out.println("Thermal GPU: "+checks+" checks passed; renderer="+glGetString(GL_RENDERER));
   glDeleteProgram(thermal);glDeleteProgram(preview);glDeleteBuffers(vbo);glDeleteVertexArrays(vao);
  }finally{glfwDestroyWindow(w);glfwTerminate();}
 }
}'''

def main():
    libs=Path(os.environ.get('RADAR_MINECRAFT_LIBRARIES',str(Path.home()/'Desktop/mcmc/.minecraft/libraries')))/'org/lwjgl'
    jars=[]
    for module in ('lwjgl','lwjgl-glfw','lwjgl-opengl'):
        directory=libs/module/'3.3.1'
        jars.extend([directory/(module+'-3.3.1.jar'),directory/(module+'-3.3.1-natives-windows.jar')])
    assert all(p.is_file() for p in jars),'Set RADAR_MINECRAFT_LIBRARIES to the existing game libraries'
    java=Path('C:/Program Files/BellSoft/LibericaJDK-17/bin')
    with tempfile.TemporaryDirectory(prefix='eo-thermal-gpu-') as tmp:
        folder=Path(tmp);source=folder/'ThermalGpuProbe.java';source.write_text(JAVA,encoding='utf-8')
        cp=os.pathsep.join(map(str,jars))
        subprocess.run([str(java/'javac.exe'),'-cp',cp,'-d',tmp,str(source)],check=True)
        subprocess.run([str(java/'java.exe'),'-cp',tmp+os.pathsep+cp,'ThermalGpuProbe',str(ROOT/'src/main/resources/assets/radaraddon/shaders/program')],check=True,timeout=60)

if __name__=='__main__':main()
