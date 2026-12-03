package rainperf;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.*;
import static org.lwjgl.opengl.GL43.*;
public final class RainDriverWatchCheck {
 static int checks,forwarded;static void ok(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 public static void main(String[] args){
  ok(GLFW.glfwInit(),"glfw");GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE,0);long w=GLFW.glfwCreateWindow(32,32,"Driver callback test",0,0);ok(w!=0,"window");
  try{GLFW.glfwMakeContextCurrent(w);GL.createCapabilities();
   GLDebugMessageCallback original=GLDebugMessageCallback.create((source,type,id,severity,length,message,user)->{if(type==GL_DEBUG_TYPE_PERFORMANCE&&(id==200312||id==200313)){ok(user==123,"old user pointer preserved");forwarded++;}});
   glDebugMessageCallback(original,123);glEnable(GL_DEBUG_OUTPUT);glEnable(GL_DEBUG_OUTPUT_SYNCHRONOUS);int depth=glGetInteger(GL_DEBUG_GROUP_STACK_DEPTH);
   RainDriverWatch.start();glDebugMessageInsert(GL_DEBUG_SOURCE_APPLICATION,GL_DEBUG_TYPE_PERFORMANCE,200313,GL_DEBUG_SEVERITY_MEDIUM,"native diagnostic check");String report=RainDriverWatch.stop();
   ok(report.contains("isolated callback control sample")&&report.contains("native diagnostic check"),"captures messages");ok(forwarded==2,"forwards old callback");
   ok(GL11.glGetPointer(GL_DEBUG_CALLBACK_FUNCTION)==original.address(),"restores old pointer");ok(GL11.glGetPointer(GL_DEBUG_CALLBACK_USER_PARAM)==123,"restores old user");
   ok(glGetInteger(GL_DEBUG_GROUP_STACK_DEPTH)==depth,"restores filter scope");ok(glIsEnabled(GL_DEBUG_OUTPUT),"preserves output state");ok(glGetError()==0,"GL clean");
   System.out.println("PASS "+checks+" native diagnostic callback checks");System.out.println(report);glDebugMessageCallback(null,0);original.free();
  }finally{GLFW.glfwDestroyWindow(w);GLFW.glfwTerminate();}
 }
}
