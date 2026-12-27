"""Statistical checks on the shipped Java clock and the registered one-shots."""
import json
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'src/main/java/com/yourname/radaraddon'
ASSETS = ROOT / 'src/main/resources/assets/radaraddon'

CHECK = """
package com.yourname.radaraddon.client;

public class PulseTest {
    public static void main(String[] args) {
        assert FalloutAcoustics.delay(0)==1;
        assert FalloutAcoustics.delay(340)==20;
        assert FalloutAcoustics.delay(680)==40;
        assert FalloutAcoustics.delay(2040)==120;
        assert FalloutAcoustics.delay(4000)==120;
        for(int d=1;d<=4000;d++) {
            assert FalloutAcoustics.force(d)>0 && FalloutAcoustics.force(d)<FalloutAcoustics.force(d-1);
            assert FalloutAcoustics.delay(d)==Math.min(120,(d+16)/17);
        }
        var rng = new java.util.Random(17325);
        for(float dose : new float[]{0,.05f,.1f,.5f,.8f,1}) {
            int[] counts=new int[4];
            final int TICKS=600000;
            for(int i=0;i<TICKS;i++) counts[FalloutAcoustics.clicks(dose,rng.nextDouble())]++;
            double lambda=(3+61*dose*dose)/20;
            double p=dose==0?1:Math.exp(-lambda);
            for(int k=0;k<3;k++) {
                assert Math.abs(counts[k]/(double)TICKS-p)<.0025;
                p*=dose==0?0:lambda/(k+1);
            }
            double rate=20.*(counts[1]+2*counts[2]+3*counts[3])/TICKS;
            assert dose==0 ? rate==0 : dose<.2 ? rate>=2&&rate<=5 :
                   dose<.8f ? rate>=12&&rate<=24 : rate>=35&&rate<=60;
            System.out.printf(java.util.Locale.ROOT,"dose=%.2f -> %.3f cps %s%n",dose,rate,
                java.util.Arrays.toString(counts));
        }
    }
}
"""


def test_pulses():
    with TemporaryDirectory() as folder:
        src = Path(folder) / 'PulseTest.java'
        src.write_text(CHECK, encoding='utf8')
        run(['javac', '-encoding', 'UTF-8', '-d', folder, JAVA/'client/FalloutAcoustics.java', src], check=True)
        run(['java', '-ea', '-cp', folder, 'com.yourname.radaraddon.client.PulseTest'], check=True)
    registry = (JAVA/'init/ModSounds.java').read_text('utf8')
    sound_map = json.loads((ASSETS/'sounds.json').read_text('utf8'))
    for i in range(1, 8):
        event = 'fallout.pressure' if i == 7 else 'fallout.geiger' + ('' if i==1 else f'_{i}')
        name = 'pressure' if i == 7 else f'geiger_click_{i}'
        assert registry.count(f'register("{event}")') == 1
        assert sound_map[event]['sounds'] == ['radaraddon:fallout/'+name]
        assert (ASSETS/f'sounds/fallout/{name}.ogg').read_bytes().startswith(b'OggS')
    hooks = (JAVA/'client/ClientPacketHooks.java').read_text('utf8')
    assert hooks.count('NukePressure.afterSpectacle(msg)') == 1
    assert hooks.index('NukeSpectacleRenderer.spawn(msg)') < hooks.index('NukePressure.afterSpectacle(msg)')
    assert not (ASSETS/'textures/particle/fallout_cloud.png').exists()
    sky = (JAVA/'client/FalloutSky.java').read_text('utf8')
    assert 'groundHaze(' not in sky and 'deck(' not in sky
    print('PASS one post-event hook, registration, removal of spherical overlays')


if __name__ == '__main__':
    test_pulses()
