import subprocess, tempfile
from pathlib import Path
root=Path(__file__).resolve().parents[3]
s=(root/'src/main/java/com/yourname/radaraddon/world/FlightWorkPressure.java').read_text(encoding='utf8')
body=s[s.index("    public static boolean readSavedRegion"):s.index("        mapReads++;")]
mixin=(root/'src/main/java/com/yourname/radaraddon/mixin/xaero/MixinXaeroFlightSave.java').read_text(encoding='utf8')
assert 'import com.yourname.' not in mixin and 'invokeExact(level)' in mixin
assert 'lambda$buildRegion$1(Lnet/minecraft/server/level/ServerLevel;)V' in mixin
test='''class Test {
 record ServerPlayer(boolean mounted,boolean fast,boolean moving,boolean flight) {
    Object getVehicle(){return mounted?this:null;}
 }
 record ServerLevel(boolean isSameThread, boolean isDedicatedServer, boolean isRunning,ServerPlayer[] players){
    ServerLevel getServer(){return this;}
 }
 static boolean state; static boolean active(){return state;}
 static class RiderChunkGate {
    static boolean tooFast(ServerPlayer p){return p.fast;}
    static boolean movingSeat(ServerPlayer p,Object s){return p.moving;}
 }
 static class RiderWorldHeight {static boolean isFlightSeat(Object seat){return ((ServerPlayer)seat).flight;}}
 '''+body+'''
        return true;
 }
 public static void main(String[] args) {
    for(int mask=0; mask<256; mask++){
       var level=new ServerLevel((mask&1)!=0,(mask&2)!=0,(mask&4)!=0,new ServerPlayer[]{new ServerPlayer(false,false,false,false),new ServerPlayer((mask&8)!=0,(mask&16)!=0,(mask&64)!=0,(mask&128)!=0)});
       state=(mask&32)!=0;
       boolean expected=(mask&7)==5 && ((mask&24)==24 || (mask&232)==232);
       if(readSavedRegion(level)!=expected) throw new AssertionError(mask);
    }
    System.out.println("PASS 256 map preview guards");
 }
}'''
with tempfile.TemporaryDirectory() as d:
    src=Path(d)/"Test.java"
    src.write_text(test,encoding="utf8")
    subprocess.run(["java",str(src)],check=True)
