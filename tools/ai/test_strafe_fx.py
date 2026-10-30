"""Actual Java display budget + CBC target ABI. Does not claim a rendered game test."""
from pathlib import Path
import json, os, subprocess, tempfile, sys

ROOT = Path(__file__).resolve().parents[2]
JAVA = Path(os.environ.get('JAVA_HOME', 'C:/Program Files/BellSoft/LibericaJDK-17')) / 'bin'
SOURCE = ROOT / 'src/main/java/com/yourname/radaraddon'

HARNESS = '''
import com.yourname.radaraddon.client.StrafeFxBudget;
public class Probe {
 static int n;
 static void ok(boolean x) {n++;if(!x)throw new AssertionError("case "+n);}
 public static void main(String[] a) {
  StrafeFxBudget b=new StrafeFxBudget();
  for(int i=0;i<8;i++)ok(b.admit(100,i));
  ok(!b.admit(100,8)); ok(b.admit(101,8));
  ok(!b.admit(102,96)); ok(b.admit(102,95));
  b.clear();ok(b.admit(100,0));
  ok(StrafeFxBudget.fade(0,.5)==0); ok(StrafeFxBudget.fade(0,10)==1);
  ok(StrafeFxBudget.fade(8,10)==.5f); ok(StrafeFxBudget.fade(16,10)==0);
  ok(StrafeFxBudget.fade(0,256)==0);ok(StrafeFxBudget.fade(0,240)>0);
  ok(StrafeFxBudget.fade(-1,10)==0);ok(StrafeFxBudget.fade(Double.NaN,10)==0);
  ok(StrafeFxBudget.fade(1,Double.POSITIVE_INFINITY)==0);
  float last=1;for(int i=0;i<=16;i++){float f=StrafeFxBudget.fade(i,10);ok(f<=last);last=f;}
  System.out.println("Java budget/fade "+n+" PASS");
 }
}
'''

def run(*args):
    return subprocess.run([str(x) for x in args], check=True, capture_output=True, text=True, encoding='utf-8', errors='replace').stdout

with tempfile.TemporaryDirectory() as td:
    p=Path(td); (p/'Probe.java').write_text(HARNESS, encoding='utf-8')
    run(JAVA/'javac.exe','-encoding','UTF-8','-d',p,SOURCE/'client/StrafeFxBudget.java',p/'Probe.java')
    print(run(JAVA/'java.exe','-cp',p,'Probe').strip())

cbc = Path(sys.argv[1]) if len(sys.argv)>1 else ROOT/'libs/createbigcannons-5.8.3edited.jar'
targets = [('block_hit_effects.BlockHitEffect','playEffect(net.minecraft.world.level.Level, boolean, boolean, double, double, double, double, double, double, net.minecraft.world.entity.EntityType<?>, net.minecraft.world.level.block.state.BlockState, rbasamoyai.createbigcannons.block_hit_effects.ProjectileHitEffect)'),
           ('munitions.autocannon.flak.FlakExplosion','protected void spawnParticles()')]
for cls, method in targets:
    text=run(JAVA/'javap.exe','-p','-classpath',cbc,'rbasamoyai.createbigcannons.'+cls)
    assert method in text, method
print('CBC target signatures PASS:',cbc.name)

mixins=json.loads((ROOT/'src/main/resources/mixins.radaraddon.json').read_text())
for name in ['MixinAutocannonImpactVisual','MixinFlakImpactVisual']:
    key='cbc.'+name
    assert key in mixins['client'] and key not in mixins['mixins']
    s=(SOURCE/'mixin/cbc'/f'{name}.java').read_text(encoding='utf-8')
    assert 'import com.yourname.radaraddon' not in s and 'Class.forName(' in s
    assert 'calculateBlockPenetration' not in s and 'detonate' not in s
print('Client-only hooks / foreign classloader bridge PASS')
s=(SOURCE/'client/StrafeImpactFx.java').read_text(encoding='utf-8')
assert 'ParticleTypes' not in s and '.addParticle(' not in s and '.sendParticles(' not in s
assert 'ImmediateMeshGuard' in s and 'RenderSystem.enableDepthTest()' in s
assert 'RenderSystem.depthMask(false)' in s and 'RenderSystem.depthMask(true)' in s
assert 'hit.deflectSound() : hit.impactSound()' in s
print('Independent mesh, depth, sound contracts PASS')
# Server weapon code is byte-for-byte identical to the reviewed integration.
for rel in ['ai/AiNoseGun.java','ai/tac/GaWeapons.java','ai/tac/GaPlanner.java','mixin/cbc/MixinAbstractAutocannonProjectile.java']:
    # HA-3 deliberately changes GA aiming; keep the FX/server-isolation guard against that feature commit.
    baseline='f32e100d' if rel in ['ai/tac/GaWeapons.java','ai/tac/GaPlanner.java'] else 'f46f64e1'
    old=subprocess.run(['git','show',baseline+':src/main/java/com/yourname/radaraddon/'+rel],cwd=ROOT,capture_output=True,check=True).stdout
    assert old.replace(b'\r\n',b'\n')==(SOURCE/rel).read_bytes().replace(b'\r\n',b'\n'),rel
print('Server trajectory / fire rate / damage files unchanged PASS')
