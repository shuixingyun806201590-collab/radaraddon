"""Side attribution of the real offline duel adapter; no Minecraft flight claim."""
import pathlib
import subprocess
import tempfile
import acm_train_offline as offline

PROBE = r'''
import com.yourname.radaraddon.ai.acm.*;
public class OfflineSideProbe {
 static void ck(boolean b,String m){if(!b)throw new AssertionError(m);System.out.println("PASS "+m);}
 public static void main(String[] args) {
  DuelResult r=new DuelResult();r.killA=1;r.killB=2;r.crashA=1;r.attemptsA=5;r.attemptsB=7;
  r.ticks=900;r.engageTicks=800;r.yoyoTicks=11;r.lagTicks=13;r.scissorsTicks=17;
  r.yoyoTicksB=19;r.lagTicksB=23;r.scissorsTicksB=29;
  var red=r.toRound(true,false);var blue=r.toRound(true,true);
  ck(red.kills==3&&red.losses==1&&red.hits==2&&red.launched==7&&red.inbound==5&&red.survived==4,"red outcome from red physical counters");
  ck(red.yoyoTicks==19&&red.lagTicks==23&&red.scissorsTicks==29,"red tactics never borrow blue counters");
  ck(blue.kills==1&&blue.losses==3&&blue.yoyoTicks==11,"original blue view retained");
  AcmGenome g=AcmGenome.defaults();
  for(int i=0;i<8;i++) {
   var a=AcmDuelSim.duel(i,g,false,g,true);
   var b=AcmDuelSim.duel(i,g,true,g,false,true);
   ck(a.czA==b.czA&&a.czB==b.czB&&a.ticks==b.ticks,"legacy public duel API preserved seed="+i);
   var both=AcmDuelSim.duel(i,g,false,g,false,true);
   ck(both.yoyoTicks==0&&both.yoyoTicksB==0&&both.scissorsTicks==0&&both.scissorsTicksB==0,"ACM disabled independently on both sides seed="+i);
   var redOnly=AcmDuelSim.duel(i,g,false,g,true,true);
   ck(redOnly.yoyoTicks==0&&redOnly.lagTicks==0&&redOnly.scissorsTicks==0,"red ACM vs blue legacy does not train blue seed="+i);
   ck(AcmGenomes.assigned(AcmDuelSim.idA(i))==null&&AcmGenomes.assigned(AcmDuelSim.ID_B)==null,"duel releases both physical assignments seed="+i);
  }
 }
}
'''

if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as d:
        root = pathlib.Path(d)
        out = offline.compile_to(root)
        probe = root/'OfflineSideProbe.java'
        probe.write_text(PROBE, encoding='utf-8')
        subprocess.run([offline.tool('javac'), '--release', '17', '-cp', str(out), '-d', str(out), str(probe)], check=True)
        subprocess.run([offline.tool('java'), '-cp', str(out), 'OfflineSideProbe'], check=True, timeout=30)
