"""Run the production armour wear state machine without Forge or a world."""
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'
TEST = """
package com.yourname.radaraddon.campaign;
import java.util.Arrays;
public final class Wear100 {
    static int count;
    static void check(boolean ok, String why){
        if(!ok)throw new AssertionError(why);
        count++;
    }
    static FrontWear reload(FrontWear w){
        var n=new FrontWear();
        n.restore(w.loss(),w.snapshot());
        return n;
    }
    public static void main(String[] args){
        var w=new FrontWear();
        check(w.canFire() && !w.canRequest() && !w.request(),"fresh vehicle");
        w.impact(.2,false);
        check(w.canRequest() && w.request() && !w.request(),"one repair order");
        check(!w.canFire() && w.busy(),"stop during service");
        w.advance(120);
        w.impact(.21,false);
        check(!w.advance(439) && w.advance(1),"repair after quiet period");
        check(w.loss()==0 && w.canFire(),"debit cleared");
        w.impact(.18,false);
        check(!w.request(),"cooldown");
        w.advance(900);
        check(reload(w).canRequest(),"cooldown clears");
        w.modules(1,180);
        check(!w.canFire() && !w.busy(),"gun out only");
        w=reload(w);
        w.advance(180);
        check(w.canFire() && w.tracks()==1,"worn tracks are mobile");
        w.modules(2,0);
        check(w.busy() && w.state()==FrontWear.FIELD,"broken track");
        w.impact(.7,true);
        check(w.state()==FrontWear.TOW && !w.pulling(),"winch waits");
        int pulls=0,repairs=0;
        for(int tick=0;tick<860;tick++){
            w=reload(w);
            if(w.advance(1))repairs++;
            pulls+=w.pull();
            if(tick<859)check(!w.canFire(),"recovered early");
        }
        check(pulls==16 && repairs==1,"one tow and recovery");
        check(Math.abs(w.loss()-.05)<.0001 && w.canFire(),"partial recovery");
        w.impact(1,true);
        check(!w.advance(5000) && !w.canFire() && !w.request(),"no dead recovery");
        var old=new FrontWear();
        old.restore(.6,new int[0]);
        check(old.busy() && old.state()==FrontWear.FIELD,"legacy hull");
        var a=new FrontWear();
        var b=new FrontWear();
        for(int i=1;i<=5000;i++){
            if(i%101==0){
                a.impact(.71,true);
                b.impact(.71,true);
            }
            if(i%67==0){a.modules(2,180);b.modules(2,180);}
            int n=i%43;
            check(a.advance(n)==b.advance(n),"completion changed");
            check(a.pull()==b.pull(),"tow drift");
            b=reload(b);
            check(Arrays.equals(a.snapshot(),b.snapshot()) && a.loss()==b.loss(),"park changed state");
        }
        System.out.println("FrontWear checks "+count);
    }
}
"""

def test_front_wear():
    with TemporaryDirectory() as target:
        probe = Path(target) / 'Wear100.java'
        probe.write_text(TEST, encoding='utf-8')
        run(['javac', '-J-Xmx48m', '-J-XX:+UseSerialGC', '-proc:none', '-encoding', 'UTF-8',
             '-d', target, str(SRC / 'FrontWear.java'), str(probe)], check=True)
        run(['java', '-Xmx32m', '-XX:+UseSerialGC', '-cp', target,
             'com.yourname.radaraddon.campaign.Wear100'], check=True)


if __name__ == '__main__':
    test_front_wear()
