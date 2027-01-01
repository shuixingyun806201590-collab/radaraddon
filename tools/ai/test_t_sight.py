"""Offline T view. Run production math without starting the game."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
PROBE = """package com.yourname.radaraddon.client;
import com.yourname.radaraddon.client.eo.RackSightClip;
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
        ok(RackSightClip.interior(w,h,half,sx,sy,fw,fh).equals(new RackSightClip(x,y,width,height)));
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
            double step=Math.hypot(command.yaw()-y,command.pitch()-p);
            ok(command.yaw()>=y && command.pitch()<=p && step<=8.00001);
            if(i==0)near(step,8);
        }
        near(command.yaw(),38);near(command.pitch(),-22);
        command.set(179,0);goal.set(-179,21);command.follow(goal);
        ok(command.yaw()>179&&command.pitch()>0);
        goal.set(-30,110);near(goal.pitch(),89);
        ok(RackSightClip.feed(1921,1080).equals(new RackSightClip(420,0,1080,1080)));
        ok(RackSightClip.feed(720,1280).equals(new RackSightClip(0,280,720,720)));
        box(960,540,170,2,2,1920,1080,622,200,678,678);
        box(854,480,150,3,3,2560,1440,834,270,897,897);
        box(641,361,77,3,3,1921,1081,732,310,459,459);
        box(800,450,101,1.5,1.5,1200,675,450,186,301,301);
        box(800,450,101,1,2,800,900,300,248,201,402);
        box(60,42,48,2,2,120,84,0,0,120,84);
        System.out.println("PASS "+checks+" rack, world aim and scissor checks");
    }
}"""


PRESS = """
package com.yourname.radaraddon.testflight.craft.client;
public class ShortPress {
    public static void main(String[] args) {
        for (boolean cinematic : new boolean[]{true, false}) {
            FlightPhotoMotion m = new FlightPhotoMotion(cinematic);
            long t=2_000_000_000L;
            assert !m.input(true,true,t) && !m.selected;
            assert !m.input(false,false,t+80_000_000L) && m.selected;
            assert !m.input(true,true,t+200_000_000L) && m.selected;
            assert !m.input(false,false,t+300_000_000L) && !m.selected;
            assert !m.input(true,true,t+400_000_000L);
            assert m.input(false,true,t+400_000_000L+FlightPhotoMotion.HOLD) && !m.selected;
            assert !m.input(false,false,t+2_000_000_000L) && !m.selected;
            assert !m.input(true,false,t+3_000_000_000L) && m.selected;
            assert !m.input(true,true,t+4_000_000_000L);
            assert m.input(false,true,t+4_000_000_000L+FlightPhotoMotion.HOLD) && !m.selected;
            m.reset();
            assert !m.selected;
        }
        System.out.println("PASS short/long T, release and reset in both styles");
    }
}
"""


def main():
    # Route checks pair the pure math with the actual view, input and composite call sites.
    pod = (ROOT / "client/LaserPodClientController.java").read_text(encoding="utf-8")
    craft = (ROOT / "testflight/craft/client/CraftClient.java").read_text(encoding="utf-8")
    optic = (ROOT / "client/WorldOpticPass.java").read_text(encoding="utf-8")
    tile = (ROOT / "client/eo/RackSeekerTile.java").read_text(encoding="utf-8")
    feed = (ROOT / "client/display/MissileChaseFeedCapture.java").read_text(encoding="utf-8")
    flir = (ROOT / "client/LaserPodFlirEffects.java").read_text(encoding="utf-8")
    assert "localSight" not in pod and "cameraTip" not in pod and "EoAction.CHANNEL" in pod
    assert "FlightPhotoSource.hasPod(mc, ship, id)" in tile and "getId() == thermalSeat" in tile
    assert "FlightPhotoView.selected() && (FlightPhotoView.cinematic() || flightFollowing)" in tile
    assert "clipShipyard(mc.level, id," in tile and "eye = clearCamera(" in tile and "RackSeekerTile.clearCamera(" in craft
    assert "isRocketKind(kind)" in tile and "isDumbBombKind(kind)" in tile
    assert "thermalPose = focusedPose &&" in feed and "thermalPose = false" in feed
    assert "RackSightClip.feed(" in flir and "FlightPhotoFrame.sightHalf(" in flir
    assert 'sightKey(layout.getBoolean("rotary"),RackSeekerTile.shortControl())' in craft
    assert "gimbal.inputYaw()" in craft and "gimbal.inputPitch()" in craft and "hold!=0?aim.pitch():pitch" in craft
    assert craft.index("RackSeekerTile.followNose()){") < craft.index("aim.follow(sightTarget)") < craft.index("new CraftInputPacket(state.token(),keys,steps,(float)aim.yaw(),(float)aim.pitch())")
    assert optic.index("chain.process(") < optic.index("RenderSystem.enableScissor(") < optic.index("GL30.glBlitFramebuffer(")
    with tempfile.TemporaryDirectory() as tmp:
        p = Path(tmp) / "SightCheck.java"
        p.write_text(PROBE, encoding="utf-8")
        press = Path(tmp) / "ShortPress.java"
        press.write_text(PRESS, encoding="utf8")
        sources = [ROOT / "client/RackClearance.java", ROOT / "client/eo/RackSightClip.java",
                   ROOT / "testflight/craft/client/FlightPhotoMotion.java", ROOT / "client/eo/EoCameraMath.java", ROOT / "client/eo/EoAngles.java", press]
        sources += [ROOT / "testflight/craft" / (n + ".java") for n in ("CraftAim", "CraftMix", "CraftFrame")]
        subprocess.run(["javac", "-encoding", "UTF-8", "-d", tmp, p, *sources], check=True)
        subprocess.run(["java", "-cp", tmp, "com.yourname.radaraddon.client.SightCheck"], check=True)
        subprocess.run(["java", "-ea", "-cp", tmp, "com.yourname.radaraddon.testflight.craft.client.ShortPress"], check=True)


if __name__ == "__main__":
    main()
