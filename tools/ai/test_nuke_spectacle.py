"""Client timeline probe and production packet/render checks. Does not need a live world or graphics driver."""
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory
from gen_nuke_plume import TARGET, atlas

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
PROBE = '''
package com.yourname.radaraddon.client;

class BurstProbe {
    static void check(boolean value,String label) {
        if(!value) throw new AssertionError(label);
    }
    public static void main(String[] args) {
        NukeBurst near=new NukeBurst(0,0,0,343,1L<<26,true);
        NukeBurst far=new NukeBurst(0,0,0,4000,0,true);
        NukeBurst silent=new NukeBurst(0,0,0,0,0,false);
        check(near.arrival==20 && !near.due(19.99) && near.due(20) && !near.due(21),"one sound at 1 s");
        check(!far.due(233) && far.due(234) && !silent.due(300),"4km arrival, silent flag");
        check(near.flash(0)>far.flash(0) && far.flash(0)>0 && near.flash(16)==0 && near.flash(-1)==0,"flash range/lifetime");
        check(near.shake(19)==0 && near.shake(20)>far.shake(far.arrival) && near.shake(42)==0,"shake");
        check(near.volume()>far.volume() && far.volume()>0,"boom attenuation");
        check(NukeBurst.wave(8)==0 && NukeBurst.wave(34)==1 && NukeBurst.wave(90)==0,"pressure window");
        check(NukeBurst.persistence(30)==0 && NukeBurst.persistence(120)==1 && NukeBurst.persistence(900)==0,"cloud window");
        near.previous[0]=-2; near.floor[0]=2;
        check(near.ground(0,.75f)==1 && near.ground(96,.75f)==1,"closed ring and interpolation");
        int peak=0;
        for(int tick=0;tick<=3600;tick++) {
            double age=tick*.25;
            if(age>8 && age<90) check(NukeBurst.radius(age)>NukeBurst.radius(age-.25),"expanding wave");
            if(age>30) check(NukeBurst.height(age)>NukeBurst.height(age-.25),"rising plume");
            for(int lod=0;lod<2;lod++) {
                near.gather(age,.5f,lod==1);
                near.sort(.3f,.2f,-.9f);
                peak=Math.max(peak,near.count);
                check(near.count<=NukeBurst.MAX_SPRITES,"sprite cap");
                if(age<884) check(near.count>0,"no gap in visible lifetime");
                if(age>=900) check(near.count==0,"cleanup");
                int hottest=0;
                for(int i=0;i<near.count;i++) {
                    int j=near.order[i];
                    check(Double.isFinite(near.px[j]+near.py[j]+near.pz[j]+near.spin[j]) && near.half[j]>0,"finite geometry");
                    check(near.tile[j]>=0 && near.tile[j]<=6 && (near.tint[j]>>>24)>0,"atlas and alpha");
                    if(near.tile[j]==NukeBurst.FLAME || near.tile[j]==NukeBurst.CORE) hottest++;
                    if(i>0) check(near.depth[near.order[i-1]]>=near.depth[j],"sprite order");
                }
                if(age<75) check(hottest>0,"fire");
                if(age>330) check(hottest==0,"cooled smoke");
            }
        }
        System.out.println("PASS 7202 time/LOD samples, 343 and 4000 block delay, peak sprites "+peak);
    }
}
'''


def test_spectacle():
    with TemporaryDirectory() as dst:
        path = Path(dst)/'BurstProbe.java'
        path.write_text(PROBE,encoding='utf-8')
        run(['javac', '-encoding', 'UTF-8', '-d', dst, SRC/'client/NukeBurst.java',path],check=True)
        run(['java','-cp',dst,'com.yourname.radaraddon.client.BurstProbe'],check=True)
    assert TARGET.read_bytes() == atlas(), "plume material atlas differs from generator"
    proc = (SRC/'bread/procedures/Nuke_dynamite_explodeProcedure.java').read_text('utf-8')
    render = (SRC/'client/NukeSpectacleRenderer.java').read_text('utf-8')
    service = (SRC/'munitions/WeaponSpectacle.java').read_text('utf-8')
    assert "getEntitiesOfClass(LivingEntity.class" in proc and "!(entity instanceof ArmorStand)" in proc
    assert proc.count("WeaponSpectacle.visualOnly(")==1
    assert proc.index('claimTerminal(')<proc.index('WeaponSpectacle.visualOnly(')
    assert all(s not in proc+render for s in ['.setBlock(','.removeBlock(','.explode(','.destroyBlock(',
                                           'playHearFalloff(', 'flashNearbyPlayers(', 'NUKE_EXPLODE', 'performPrefixedCommand'])
    assert 'case NUKE -> 4000.0' in service and 'VsPhysics.viewerPosition' in service
    assert 'if (b.due(age)) NukeAudio.boom(b.volume());' in render
    assert 'getChunkNow(' in render and 'Heightmap.Types.MOTION_BLOCKING,' in render
    assert 'FarEffectView.begin(event)' in render and 'FarFxDepth.shader(true, 0)' in render
    assert 'if (event.getLevel() == level) clearAll();' in render and 'if (mc.level != level) clearAll();' in render
    assert render.count("FAR_MESH.beginWorldTexture(")==2 and 'Tesselator.getInstance' not in render
    assert 'if (!ShaderPipelineCompat.packInUse()) mc.getMainRenderTarget().bindWrite(false);' in render
    print('PASS atlas, one terminal packet, no terrain write, bounded draw paths, cleanup')


if __name__ == '__main__':
    test_spectacle()
