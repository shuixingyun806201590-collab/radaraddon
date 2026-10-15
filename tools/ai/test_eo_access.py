"""Run the production takeover policy and session invalidation on JDK 17."""
from pathlib import Path
import os, shutil, subprocess, tempfile


def jdk_tools():
    javac = os.environ.get('RADAR_JAVAC') or shutil.which('javac') or r'C:\Program Files\BellSoft\LibericaJDK-17\bin\javac.exe'
    java = str(Path(javac).with_name('java.exe' if str(javac).lower().endswith('.exe') else 'java'))
    return javac, java


def main():
    root = Path(__file__).resolve().parents[2]
    source = root / 'src/main/java/com/yourname/radaraddon/eo'
    javac, runner = jdk_tools()
    probe = '''import java.util.UUID; import com.yourname.radaraddon.eo.*;
public class AccessProbe {
 static int n; static void ok(boolean value,String reason){n++;if(!value)throw new AssertionError(reason);}
 public static void main(String[] args){
  ok(!EoControlAccessPolicy.mayTakeover(false,true,true,true,true),"ordinary click never takes control");
  ok(!EoControlAccessPolicy.mayTakeover(true,false,true,true,true),"op still requires physical access");
  ok(!EoControlAccessPolicy.mayTakeover(true,true,false,false,false),"stranger cannot take station");
  ok(EoControlAccessPolicy.mayTakeover(true,true,false,true,false),"explicit teammate allowed");
  ok(EoControlAccessPolicy.mayTakeover(true,true,false,false,true),"explicit same carrier allowed");
  ok(EoControlAccessPolicy.mayTakeover(true,true,true,false,false),"explicit op allowed");
  var old=UUID.randomUUID();var next=UUID.randomUUID();var session=new EoControlSession();
  var oldNonce=session.open(old);ok(session.accept(old,oldNonce,3),"old owner can initially act");
  session.close();var nextNonce=session.open(next);
  ok(!session.accept(old,oldNonce,4),"late old fire rejected after takeover");
  ok(!session.accept(next,oldNonce,4),"new operator cannot reuse old nonce");
  ok(!session.accept(old,nextNonce,0),"old operator cannot use new nonce");
  ok(session.accept(next,nextNonce,0),"new operator starts independent stream");
  ok(!session.accept(next,nextNonce,0),"duplicate new fire rejected");
  System.out.println("PASS EO access/session "+n+" checks");
 }
}'''
    with tempfile.TemporaryDirectory(prefix='eo-access-') as folder:
        work = Path(folder)
        test = work / 'AccessProbe.java'
        test.write_text(probe, encoding='utf-8')
        subprocess.run([javac, '-encoding', 'UTF-8', '-d', str(work),
                        str(source / 'EoControlAccessPolicy.java'), str(source / 'EoControlSession.java'), str(test)], check=True)
        subprocess.run([runner, '-cp', str(work), 'AccessProbe'], check=True)


if __name__ == '__main__':
    main()
