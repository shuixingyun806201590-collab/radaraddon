"""CHUNK-R1 production policy and queue tests, with a runnable old-queue counterexample."""
import pathlib, subprocess, tempfile, shutil

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon/world'
JAVA = r'''
package com.yourname.radaraddon.world;
public class RadiusProbe {
    static int checks;
    static void ok(boolean v, String message) { checks++; if (!v) throw new AssertionError(message); }
    static void step(FlightRadiusState s, int t, boolean on, boolean mounted, double speed, double height) {
        s.step(t,on,mounted,speed,height,13,5,7,600,50,10,2,60,10);
    }
    static int take(ChunkSendQueue q, boolean landing, long[] out) throws Exception {
        try { return (int)ChunkSendQueue.class.getMethod("takeFlight",int.class,int.class,double.class,double.class,
                boolean.class,int.class,int.class,int.class,long[].class).invoke(q,0,0,1.,0.,landing,6,0,out.length,out); }
        catch (NoSuchMethodException legacy) { return q.take(0,0,out.length,out); }
    }
    public static void main(String[] args) throws Exception {
        ChunkSendQueue q=new ChunkSendQueue();
        q.offer(ChunkSendQueue.key(-4,0)); q.offer(ChunkSendQueue.key(4,0));
        long[] out=new long[1]; take(q,false,out);
        ok(ChunkSendQueue.x(out[0])==4,"same-distance forward chunk must beat rear chunk (legacy fails)");
        if(args.length>0) {System.out.println("COUNTEREXAMPLE unexpectedly passed");return;}
        q.clear();q.offer(ChunkSendQueue.key(3,0));q.offer(ChunkSendQueue.key(-2,0));take(q,false,out);
        ok(ChunkSendQueue.x(out[0])==-2,"near ring precedes farther heading");
        q.clear();q.offer(ChunkSendQueue.key(0,-3));q.offer(ChunkSendQueue.key(6,1));take(q,true,out);
        ok(ChunkSendQueue.x(out[0])==6,"landing area prioritized");
        q.clear();q.offer(ChunkSendQueue.key(3,3));q.offer(ChunkSendQueue.key(4,4));
        ok(take(q,false,out)==1 && q.size()==1,"send cap retains debt");
        FlightRadiusState s=new FlightRadiusState(13,0), groundPlayer=new FlightRadiusState(13,0);
        step(s,1,true,true,20,120);ok(s.effective==7,"low flight contracts immediately");
        step(groundPlayer,1,true,false,4,0);ok(groundPlayer.effective==13,"other player unaffected");
        step(s,2,true,true,200,660);ok(s.effective==5,"high flight contracts");
        for(int t=3;t<30;t++)step(s,t,true,true,200,t%2==0?590:610);
        ok(s.effective==5,"height threshold oscillation must not flap");
        step(s,30,true,true,20,540);ok(s.effective==5 && s.target==7,"low altitude expansion waits");
        step(s,39,true,true,20,540);ok(s.effective==6,"at most one ring per interval");
        step(s,40,true,true,20,540);ok(s.effective==6,"no second ring next tick");
        step(s,49,true,true,20,540);ok(s.effective==7,"second ring after interval");
        var h=new FlightRadiusState(13,0);h.step(1,true,true,20,120,13,5,7,600,50,10,2,60,10);ok(h.effective==7,"hold case contracts");
        for(int t=2;t<80;t++)h.step(t,true,true,3,120,13,5,7,600,50,10,2,60,10,false);int at=h.effective;ok(!h.flying&&at>7,"stopped pilot starts growing");
        for(int t=80;t<200;t++)h.step(t,true,true,3,120,13,5,7,600,50,10,2,60,10,true);ok(h.effective==at,"undelivered ring or busy server holds growth");
        h.step(205,true,true,3,120,13,5,7,600,50,10,2,60,10,false);ok(h.effective==at,"after a hold the next ring still waits one interval");
        h.step(210,true,true,3,120,13,5,7,600,50,10,2,60,10,false);ok(h.effective==at+1,"growth resumes once delivered");
        h.step(211,true,true,200,660,13,5,7,600,50,10,2,60,10,true);h.step(212,true,true,200,660,13,5,7,600,50,10,2,60,10,true);ok(h.effective==5,"contraction is never held");
        for(int t=50;t<100;t++)step(s,t,true,true,9,120);
        ok(s.flying,"brief slowdown retains flight radius");
        step(s,100,true,true,11,120);
        for(int t=101;t<=160;t++)step(s,t,true,true,9,120);
        ok(s.flying,"three seconds must be continuous below slow threshold");
        step(s,161,true,true,9,120);ok(!s.flying && s.effective==7,"slow restoration starts without burst");
        for(int t=162;t<=221;t++)step(s,t,true,true,0,0);
        ok(s.effective==13 && !s.active(13),"full radius restored after six paced rings");
        step(s,222,true,true,100,900);ok(s.effective==5,"new flight shrinks");
        step(s,223,true,false,100,900);ok(!s.flying && s.target==13,"dismount restores even while inertia persists");
        step(s,224,true,false,100,900);ok(!s.flying,"dismount does not reenter flight next tick");
        step(s,225,true,true,100,Double.NaN);ok(s.target==7,"unknown ground uses conservative low-flight radius");
        step(s,226,false,true,100,900);ok(s.target==13,"off restores original radius");
        for(int t=227;t<=310;t++)step(s,t,false,true,100,900);
        ok(s.effective==13,"off drains restoration");
        for (int i=311;i<510;i++) {
            s.gearUp(i);
            ok(s.effective==0 && s.target==0 && s.active(13), "closed gear must hold zero terrain indefinitely");
        }
        step(s,510,true,true,0,0);
        ok(s.effective==2 && s.target==13, "stationary deployment immediately restores near terrain");
        for(int t=511;t<=620;t++)step(s,t,true,true,0,0);
        ok(s.effective==13 && !s.active(13),"full restoration after gear deployment");
        s.gearUp(621);
        step(s,622,true,true,200,0);
        ok(s.effective==2 && s.target==7,"fast low flight restores terrain when opening");
        s.gearUp(623);
        step(s,624,true,false,200,900);
        ok(s.effective==2 && s.target==13 && !s.flying,"ejection restores near terrain even at speed");
        System.out.println("PASS "+checks+" flight policy / priority scenarios");
    }
}
'''

def run(queue, old=False):
    with tempfile.TemporaryDirectory(prefix='chunk-r1-') as tmp:
        tmp=pathlib.Path(tmp)
        for name,text in {'ChunkSendQueue':queue,'FlightRadiusState':(SRC/'FlightRadiusState.java').read_text(encoding='utf8'),'RadiusProbe':JAVA}.items():
            (tmp/(name+'.java')).write_text(text,encoding='utf8')
        subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',str(tmp),*[str(p) for p in tmp.glob('*.java')]],check=True,capture_output=True)
        return subprocess.run([shutil.which('java'),'-cp',str(tmp),'com.yourname.radaraddon.world.RadiusProbe',*(['old'] if old else [])],capture_output=True,text=True)

if __name__=='__main__':
    candidate=run((SRC/'ChunkSendQueue.java').read_text(encoding='utf8'))
    print(candidate.stdout+candidate.stderr,end=''); assert candidate.returncode==0
    legacy=subprocess.check_output(['git','show','179b4c7cc:src/main/java/com/yourname/radaraddon/world/ChunkSendQueue.java'],cwd=ROOT,text=True,encoding='utf8')
    before=run(legacy,True)
    assert before.returncode!=0 and 'same-distance forward chunk' in before.stderr, before.stdout+before.stderr
    print('EXPECTED FAIL baseline 179b4c7cc: '+before.stderr.splitlines()[0])
