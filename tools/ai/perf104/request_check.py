"""Compile the actual request scan in isolation. Supply the mapped fastutil jar as argv[1]."""
from pathlib import Path
from tempfile import TemporaryDirectory
import os, re, subprocess as sp, sys

root = Path(__file__).resolve().parents[3]
src = (root/"src/main/java/com/yourname/radaraddon/dhground/client/DhGroundMesh.java").read_text("utf8")
decl = [line for line in src.splitlines() if "private static final" in line
        and re.search(r" (ASK_AGAIN|OWED|ASKED) =", line)]
scan = src[src.index("for (var it = ASKED.values()"):src.index("int allowance =",src.index("private static void ask(long"))]
assert "return ASKED.containsKey(k);" in src
assert "Math.min(DhGroundAskPacket.MOST, OWED - owed)" in src
assert "ASKED.remove(key);" in src and "ASKED.clear();" in src
java = """import java.util.*;
class Probe {
""" + "\n".join(decl) + """
 static int expire(long now) {
 """ + scan + """
 return owed;
 }
 public static void main(String[] args) {
    assert OWED==256 && ASK_AGAIN==4_000_000_000L;
    ASKED.put(0L,0L);
    assert expire(ASK_AGAIN-1)==1 && expire(ASK_AGAIN)==0;
    Map<Long,Long> old = new HashMap<>();
    int peak=0;
    long t=Long.MAX_VALUE-ASK_AGAIN;
    Random rnd=new Random(104);
    for(int i=0;i<6000;i++,t+=100_000_000L) {
        if(i>=2000){
            for(int j=0;j<3;j++) {
                long answer=rnd.nextInt(1024);
                ASKED.remove(answer); old.remove(answer);
            }
            if(i%173==0){
                ASKED.keySet().removeIf((long k)->k>512);
                old.keySet().removeIf(k->k>512);
            }
        }
        if(i%19==0)continue;
        int owed=expire(t);
        int prior=0;
        for(long since:old.values())if(t-since<ASK_AGAIN)prior++;
        assert prior==owed;
        int quota=Math.min(OWED-owed,16);
        for(int j=0;j<1024;j++){
            long k=(j+i*37)&1023;
            Long since=old.get(k);
            boolean pending=since!=null && t-since<ASK_AGAIN;
            assert pending==ASKED.containsKey(k);
            if(!pending && quota>0) { ASKED.put(k,t); old.put(k,t); quota--; }
        }
        peak=Math.max(peak,ASKED.size());
        assert ASKED.size()<=OWED;
    }
    assert peak==256 && expire(t+ASK_AGAIN)==0;
    System.out.println("PASS 600 s retry/missing/late/prune, same admission and order, peak="+peak+" idle=0");
 }
}
"""
with TemporaryDirectory() as d:
    f=Path(d)/"Probe.java"
    f.write_text(java,encoding="utf8")
    cp=os.pathsep.join([d,sys.argv[1]])
    sp.run(["javac","-proc:none","-encoding","UTF-8","-cp",cp,str(f)],check=True)
    sp.run(["java","-ea","-cp",cp,"Probe"],check=True)
