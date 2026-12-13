"""Compile real GroundTacUnit.tick + telemetry + JSON + adapter against isolated game boundaries."""
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[3]
sys.dont_write_bytecode = True
sys.path.insert(0, str(ROOT / 'tools/ai/turret_weapons_20261213/secondary'))
from entry_facades import FACADES, java, G, N, T, U

java('net.minecraft.server.level', 'ServerLevel', 'class ServerLevel {public long getGameTime(){return 0;}}')
java('com.yourname.radaraddon.debug','WorldTelemetry','''class WorldTelemetry {
    public static boolean active=true;
    public static String line;
    public static boolean enabled(){return active;}
    public static void appendWorldLine(String text){line=text;}
}''')
java(N,'GroundNavPilot','''class GroundNavPilot {
    public Object map,rules; public int mode,stuckEventsTotal; public boolean partial;
    public GroundNavPilot follower=this; public double progress;
    public GroundRoute route(){return null;}
}''')
java(N,'GroundRoute','class GroundRoute {public int status; public double length(){return 1;}}')
java(U,'GroundGunHold','class GroundGunHold {public static boolean held(long id,long time){return false;}}')
java(U,'GroundGunEntry','class GroundGunEntry { public GroundGunnery gunnery(){return new GroundGunnery();} }')
java(U,'GroundGunnery','''class GroundGunnery {
    public int ammo(){return 17;} public String blockReason(){return "local";}
    public boolean ready(){return false;} public boolean fire(){return false;}
    public void hold(){} public void aimAt(Object... v){} public void loadHe(boolean v){}
    public double aimError(){return 0;} public double[] muzzle(){return null;}
    public boolean limited(){return false;} public double gunHeading(){return 0;}
}''')
java(G,'GroundCoaxFire','class GroundCoaxFire { public static boolean fire(Object... args){return false;} }')
java(G,'GroundRcwsGun','''class GroundRcwsGun {
    public double hullHeading; public int ammo(){return 43;} public int missiles(){return 0;}
    public String blockReason(){return "rcws";}
}''')
java(T,'GroundTactician','''class GroundTactician {
    public GroundMemory memory=new GroundMemory(1); public GroundOrder order=new GroundOrder();
    public GroundTacRules rules; public long missiles,shots;
    public GroundTactician(int id, GroundTacRules r){rules=r;}
    public void tick(Object... args){} public double msPerTick(){return 0;}
}''')
REAL = {
    G: ['GroundTacUnit','GroundTacGun','GroundTacTelemetry','GroundTacNoGun'],
    T: ['GroundGunPort','GroundTacStatusLine','GroundPicture','GroundMemory','GroundTrack','GroundOrder',
        'GroundMode','GroundTacRules']
}
BASE = '983729719587'

def run(old):
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        files = dict(FACADES)
        for package, names in REAL.items():
            for name in names:
                rel = package.replace('.', '/') + '/' + name + '.java'
                source = 'src/main/java/' + rel
                files[rel] = (subprocess.check_output(['git','show',BASE+':'+source],cwd=ROOT).decode('utf8')
                              if old else (ROOT/source).read_text(encoding='utf8'))
        paths = []
        for rel, code in files.items():
            path = tmp / rel
            path.parent.mkdir(parents=True,exist_ok=True)
            path.write_text(code,encoding='utf8')
            paths.append(str(path))
        subprocess.run(['javac','-encoding','UTF-8','-d',str(tmp),*paths,
                        str(Path(__file__).with_name('TelemetryChecks.java'))],check=True)
        result = subprocess.run(['java','-ea','-cp',str(tmp),'TelemetryChecks'],capture_output=True,
                                encoding='utf8',errors='replace')
        text = result.stdout + result.stderr
        if old:
            if not result.returncode or not all(s in text for s in ('NullPointerException','GroundTacGun.ammo(',
                                                                    'GroundTacTelemetry.sample(','GroundTacUnit.tick(')):
                raise AssertionError(text)
            print('Original build reproduces telemetry NPE on driver tick')
        elif result.returncode:
            raise AssertionError(text)
        else:
            print(text.strip())

if __name__ == '__main__':
    run(True)
    run(False)
