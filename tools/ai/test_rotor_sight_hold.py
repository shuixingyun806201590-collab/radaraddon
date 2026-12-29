"""Offline rotary T view test. Real input gating and flight law, synthetic physics timesteps."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2] / "src/main"
SRC = ROOT / "java/com/yourname/radaraddon"
PROBE = """package com.yourname.radaraddon.testflight.craft;

public class SightHoverCheck {
    static int count;
    static void check(boolean c){ if(!c) throw new AssertionError("case "+count);count++; }

    static void run(int hz,double speedY,double yaw){
        int keys=RotorLaw.sightKey(true,true);
        double y=150, x=28, z=-12, v=speedY;
        double h=RotorLaw.sightHeight(Double.NaN,y,keys,true);
        check(h==150);
        double dt=1.0/hz;
        for(int i=0;i<20*hz;i++){
            check(RotorLaw.sightHeight(h,Double.NaN,keys,true)==150);
            double climb=RotorLaw.sightClimb(h,y);
            check(Math.abs(climb)<=2.5);
            var a=RotorLaw.hover(23000,1000,yaw,0,0,x,v,z,climb,1);
            double drag=RotorLaw.dragRate(x,z);
            double before=Math.hypot(x,z);
            x+=(a[0]-drag*x)*dt;z+=(a[2]-drag*z)*dt;
            v+=(a[1]-RotorLaw.GRAVITY)*dt;y+=v*dt;
            check(Math.hypot(x,z)<=before+1e-10);
            check((y-h)*speedY>=-1e-8);
        }
        check(Math.abs(y-h)<.001&&Math.abs(v)<.001&&Math.hypot(x,z)<.001);
        check(Double.isNaN(RotorLaw.sightHeight(h,y,0,true)));
        check(Double.isNaN(RotorLaw.sightHeight(h,y,keys,false)));
        check(RotorLaw.sightHeight(Double.NaN,98,keys,true)==98);
    }

    public static void main(String[] args){
        check(RotorLaw.sightKey(false,true)==0);
        check(RotorLaw.sightKey(true,false)==0);
        check(Double.isNaN(RotorLaw.sightHeight(Double.NaN,90,4095,true)));
        check(Double.isNaN(RotorLaw.sightHeight(Double.NaN,Double.NaN,RotorLaw.SIGHT_HOLD,true)));
        check(RotorLaw.sightClimb(130,20)==2.5&&RotorLaw.sightClimb(10,95)==-2.5);
        for(int hz:new int[]{20,60,120})for(double vy:new double[]{-9,0,9})for(double yaw:new double[]{0,1.57,-2.8})
            run(hz,vy,yaw);
        check(RotorLaw.hover(8000,1000,0,0,0,0,0,0,0,1)[1] < RotorLaw.GRAVITY);
        System.out.println("PASS 27 rotary cases, "+count+" assertions and key routing");
    }
}"""

def main():
    keys=(SRC/"client/KeyBindings.java").read_text(encoding="utf8")
    eo=(SRC/"client/eo/EoKeys.java").read_text(encoding="utf8")
    assert "GLFW.GLFW_KEY_N," not in keys and keys.count("GLFW.GLFW_KEY_PERIOD,")==1
    assert "GLFW.GLFW_KEY_PERIOD," in keys.split("HUD_STORE_NEXT =",1)[1].split(");",1)[0]
    assert "GLFW.GLFW_KEY_N)" in eo.split("CHANNEL =",1)[1].split(";",1)[0] and "GLFW.GLFW_KEY_PERIOD)" not in eo
    hud=(SRC/"client/screen/HeadTrackRenderer.java").read_text(encoding="utf8")
    assert "HudStoresBar.cycle(1, pylons)" in hud.split("HUD_STORE_NEXT.consumeClick()",2)[2]
    craft=SRC/"testflight/craft"
    with tempfile.TemporaryDirectory() as tmp:
        p=Path(tmp)/"SightHoverCheck.java"
        p.write_text(PROBE,encoding="utf8")
        subprocess.run(["javac","-encoding","UTF-8","-d",tmp,p,craft/"RotorLaw.java",craft/"FlightLaw.java"],check=True)
        subprocess.run(["java","-cp",tmp,"com.yourname.radaraddon.testflight.craft.SightHoverCheck"],check=True)

if __name__=="__main__":
    main()
