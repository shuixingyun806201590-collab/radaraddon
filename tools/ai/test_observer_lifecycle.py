"""Run the production client lifecycle against delayed/rejected/repeated server replies (no game runtime)."""
from pathlib import Path
import subprocess
import tempfile
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2]
HARNESS = r'''
import com.yourname.radaraddon.client.observer.ObserverLifecycle;
public class ObserverLifecycleChecks {
 static int checks;static void check(boolean b,String why){if(!b)throw new AssertionError(why);checks++;}
 public static void main(String[]args){
  ObserverLifecycle s=new ObserverLifecycle();
  check(s.start(),"START1 accepted");check(!s.start(),"duplicate START blocked while pending");
  check(s.stop(),"cancel pending sends STOP1");check(s.awaitingStopAck(),"cancel keeps barrier despite local camera restore");
  check(!s.start(),"rapid START2 blocked until STOP1 acknowledgement");check(!s.stop(),"duplicate Escape does not send STOP2");
  check(s.activeReply()==ObserverLifecycle.IGNORE,"late active1 cannot reopen cancelled camera");
  check(!s.inactiveReply(false),"START rejection/automatic target loss cannot stand in for STOP ack");
  check(s.awaitingStopAck()&&!s.start(),"ordinary inactive did not release barrier");
  check(!s.stop(),"second late active/timeout does not emit another STOP");
  check(s.inactiveReply(true),"explicit STOP1 ack releases barrier");check(!s.awaitingStopAck(),"barrier open after server restoration");
  check(s.start(),"START2 now allowed");check(!s.inactiveReply(true),"duplicate old STOP ack cannot cancel new START");
  check(s.activeReply()==ObserverLifecycle.ACCEPT,"new active2 opens correct camera");
  check(s.activeReply()==ObserverLifecycle.ACCEPT,"periodic active roster accepted");check(!s.start(),"active session cannot START again");
  check(s.stop(),"active cancellation emits one STOP");check(!s.start(),"reopen blocked during active cancellation");
  check(s.activeReply()==ObserverLifecycle.IGNORE,"periodic roster in flight does not break barrier");
  check(s.inactiveReply(true)&&s.start(),"next session allowed after active STOP ack");
  check(s.inactiveReply(false),"uncancelled START rejection accepted");check(s.start(),"rejected session can retry");
  check(s.activeReply()==ObserverLifecycle.ACCEPT,"retry opens camera");
  check(s.inactiveReply(false),"server target loss closes active session");
  check(s.activeReply()==ObserverLifecycle.SEND_STOP,"unsolicited late activation requests cleanup once");
  check(s.activeReply()==ObserverLifecycle.IGNORE&&!s.stop(),"unsolicited repeats do not flood STOP or unlock");
  check(!s.start(),"unsolicited activation cleanup also blocks new START");
  s.disconnected();check(!s.awaitingStopAck()&&s.start(),"disconnect clears abandoned barrier for next connection");
  s.disconnected();check(s.start(),"disconnect clears pending request");
  check(s.activeReply()==ObserverLifecycle.ACCEPT,"new connection active");s.disconnected();check(s.start(),"disconnect clears active session");
  System.out.println("PASS "+checks+" production observer lifecycle assertions; delayed replies and cancellation ordering");
 }
}
'''

def main():
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix='observer-lifecycle-') as folder:
        work = Path(folder)
        harness = work/'ObserverLifecycleChecks.java'; harness.write_text(HARNESS, encoding='utf-8')
        source = ROOT/'src/main/java/com/yourname/radaraddon/client/observer/ObserverLifecycle.java'
        subprocess.run([javac, '-encoding', 'UTF-8', '-d', str(work/'out'), str(source), str(harness)], check=True)
        subprocess.run([java, '-cp', str(work/'out'), 'ObserverLifecycleChecks'], check=True)

if __name__ == '__main__': main()
