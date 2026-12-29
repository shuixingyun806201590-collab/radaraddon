"""Offline T view. Run production math without starting the game."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
PROBE = """package com.yourname.radaraddon.client;
import com.yourname.radaraddon.client.eo.EoTgpLayout;
import com.yourname.radaraddon.testflight.craft.CraftAim;

public class SightCheck {
    static int checks;
    static void ok(boolean v) { if(!v)throw new AssertionError("case "+checks); ++checks; }
    static void near(double a,double b) { ok(Math.abs(a-b)<1e-6); }
    static RackClearance fly(int fps,int frames,double wing,RackClearance.Ray ray) {
        var c=new RackClearance();
        for(int i=0;i<frames;i++)c.update(7,8,wing,1.0/fps,ray);
        return c;
    }
    static void box(int w,int h,int half,double sx,double sy,int fw,int fh,int x,int y,int width,int height) {
        ok(EoTgpLayout.interior(w,h,half,sx,sy,fw,fh).equals(new EoTgpLayout.Clip(x,y,width,height)));
    }
    public static void main(String[] args) {
        var open=fly(60,1,-4,(x,y)->{ok(x==0 && y==0);return false;});
        near(open.side,0);near(open.down,0);
        RackClearance.Ray hull=(x,y)->Math.abs(x)<1.8;
        near(fly(60,90,-4,hull).side,-2);
        near(fly(60,90,4,hull).side,2);
        near(fly(60,90,.1,(x,y)->x>-1&&x<2).side,-1);
        near(fly(60,90,0,(x,y)->x>-2&&x<1).side,1);
        var belly=fly(60,90,3,(x,y)->y<1 || x<.5);
        near(belly.side,.5);near(belly.down,1);
        var stuck=fly(60,1,0,(x,y)->{ok(Math.abs(x)<=5&&y>=0&&y<=1.5);return true;});
        near(stuck.side,0);near(stuck.down,0);
        var a=fly(30,6,3,hull);
        ok(a.side>0&&a.side<2);near(a.side,fly(120,24,3,hull).side);
        for(int i=0;i<80;i++)a.update(7,8,3,1./60,(x,y)->false);
        near(a.side,0);
        belly.update(7,9,3,0,hull);near(belly.side,0);near(belly.down,0);
        a.update(7,9,4,.1,hull);a.reset();near(a.side,0);
        var goal=new CraftAim();var command=new CraftAim();
        goal.move(38,-22);
        for(int i=0;i<30;i++){
            double y=command.yaw(),p=command.pitch();
            command.follow(goal);
            ok(command.yaw()>=y && command.pitch()<=p && Math.hypot(command.yaw()-y,command.pitch()-p)<=4.50001);
        }
        near(command.yaw(),38);near(command.pitch(),-22);
        command.set(179,0);goal.set(-179,21);command.follow(goal);
        ok(command.yaw()>179&&command.pitch()>0);
        goal.set(-30,110);near(goal.pitch(),89);
        box(960,540,170,2,2,1920,1080,622,200,678,678);
        box(854,480,150,3,3,2560,1440,834,270,897,897);
        box(641,361,77,3,3,1921,1081,732,310,459,459);
        box(800,450,101,1.5,1.5,1200,675,450,186,301,301);
        box(800,450,101,1,2,800,900,300,248,201,402);
        box(60,42,48,2,2,120,84,0,0,120,84);
        System.out.println("PASS "+checks+" rack, world aim and scissor checks");
    }
}"""


def main():
    # Route checks pair the pure math with the actual view, input and composite call sites.
    pod = (ROOT / "client/LaserPodClientController.java").read_text(encoding="utf-8")
    craft = (ROOT / "testflight/craft/client/CraftClient.java").read_text(encoding="utf-8")
    optic = (ROOT / "client/WorldOpticPass.java").read_text(encoding="utf-8")
    keys = pod.split("boolean n = EoKeys.down(EoKeys.CHANNEL)", 1)[1].split("wasNDown = n;", 1)[0]
    assert "KeyBindings.HUD_STORE_NEXT" not in keys and "flirMode || equippedPod()" in keys
    assert keys.index("equippedPod()") < keys.index("else if (n && !wasNDown)") < keys.index("EoAction.CHANNEL")
    assert "airborneSeat = requestedSeat = -1" in pod and "if (!localSight() && thermal != flirMode)" in pod
    assert "cameraTip = clearRackCamera(tipPos," in pod and "clipShipyard(mc.level, id," in pod
    assert "isRocketKind(rack.kind())" in pod and "isDumbBombKind(rack.kind())" in pod
    assert "noseRack = key;" in pod and pod.count("CraftClient.releasePodAim();") >= 2
    assert "podGoal.move(yaw*factor,pitch*factor)" in craft and "releasePodAim(){podGoal=null;}" in craft
    assert craft.index("aim.follow(podGoal)") < craft.index("new CraftInputPacket(")
    assert optic.index("chain.process(") < optic.index("RenderSystem.enableScissor(") < optic.index("GL30.glBlitFramebuffer(")
    with tempfile.TemporaryDirectory() as tmp:
        p = Path(tmp) / "SightCheck.java"
        p.write_text(PROBE, encoding="utf-8")
        sources = [ROOT / "client/RackClearance.java", ROOT / "client/eo/EoTgpLayout.java"]
        sources += [ROOT / "testflight/craft" / (n + ".java") for n in ("CraftAim", "CraftMix", "CraftFrame")]
        subprocess.run(["javac", "-encoding", "UTF-8", "-d", tmp, p, *sources], check=True)
        subprocess.run(["java", "-cp", tmp, "com.yourname.radaraddon.client.SightCheck"], check=True)


if __name__ == "__main__":
    main()
