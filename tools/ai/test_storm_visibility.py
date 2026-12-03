from pathlib import Path
import subprocess,tempfile,os
ROOT=Path(__file__).resolve().parents[2]
B=Path('D:/CodexBuilds/radar-bench-1129')
context={'__file__':str(B/'chunk-r1-1201/build.py')}
exec((B/'chunk-r1-1201/build.py').read_text().split('cls=p/')[0],context)
cp=os.pathsep.join(map(str,context['cp']))
source=r'''import org.joml.Matrix4f;import org.joml.Vector3f;import org.joml.Vector4f;
import com.yourname.radaraddon.dhground.client.cloud.StormBoltVisibility;
public final class VisibilityCheck {
 static int n;static void ok(boolean v,String s){n++;if(!v)throw new AssertionError(s);}
 static boolean visible(Matrix4f m,double x,double y,double z,float span){return StormBoltVisibility.visible(m,x,y,z,span,1600);}
 public static void main(String[] a){
  Matrix4f p=new Matrix4f().perspective((float)Math.toRadians(70),1.6f,.05f,256);
  ok(visible(p,0,0,-14000,600),"far bolt retained beyond vanilla far plane");
  ok(!visible(p,0,0,14000,600),"entirely behind camera rejected");
  ok(!visible(p,20000,0,-1500,600),"offscreen right rejected");
  ok(!visible(p,-20000,0,-1500,600),"offscreen left rejected");
  ok(!visible(p,0,20000,-1500,600),"offscreen above rejected");
  ok(!visible(p,0,-20000,-1500,600),"offscreen below rejected");
  ok(visible(p,0,0,-1,600),"camera inside bounds retained");
  ok(visible(p,500,0,-700,600),"partly visible wide branches retained");
  for(int angle=0;angle<360;angle+=5){Matrix4f v=new Matrix4f().rotateY((float)Math.toRadians(angle));Matrix4f m=new Matrix4f(p).mul(v);
   Vector3f front=new Vector3f(0,0,-5000);new Matrix4f(v).invert().transformPosition(front);
   ok(visible(m,front.x,front.y,front.z,600),"rotated ahead retained");
   ok(!visible(m,-front.x,front.y,-front.z,600),"rotated behind rejected");
  }
  // Every test point inside the real homogeneous side planes must remain visible.
  java.util.Random random=new java.util.Random(42);
  for(int i=0;i<10000;i++){float z=-(100+random.nextFloat()*13900),x=(random.nextFloat()-.5f)*-z,y=(random.nextFloat()-.5f)*-z;
   Vector4f q=new Vector4f(x,y,z,1);p.transform(q);
   if(q.w>0&&Math.abs(q.x)<=q.w&&Math.abs(q.y)<=q.w)ok(visible(p,x,y,z,600),"visible centre cannot be removed");
  }
  System.out.println("PASS "+n+" storm visibility checks; no far-plane rejection, all yaw rotations, conservative branch bounds");
 }
}'''
with tempfile.TemporaryDirectory(prefix='weather-visibility-') as d:
 d=Path(d);java=d/'VisibilityCheck.java';java.write_text(source)
 subprocess.run(['javac','-proc:none','--release','17','-cp',cp,'-d',str(d),str(ROOT/'src/main/java/com/yourname/radaraddon/dhground/client/cloud/StormBoltVisibility.java'),str(java)],check=True)
 subprocess.run(['java','-cp',str(d)+os.pathsep+cp,'VisibilityCheck'],check=True)
