#!/usr/bin/env python3
"""PL-008 joystick mouse control (10-31): REAL ConsoleStickCapture on stubs.

  A  right-click enters; mouse turn (degrees) -> deflection, FULL_DEG = full, right / up positive, clamped; view consumed
  B  one STICK_TO per tick while held; position kept when the mouse stops
  C  exit = recentre (0.5, 0.5); leaving 8 blocks / a screen opening / panel unpowered / part removed exits by itself
  D  wiring: EoMouseInput asks the stick first; the joystick right-click enters; the use key exits and is cancelled
--mutate: each source mutation must make the harness fail. Static + stub harness only; feel in game is "运行待验".
"""
import sys
import console_fixtures as fx

STUBS = {
    "net.minecraft.network.chat.Component": "public class Component{public final String key;Component(String k){key=k;}public static Component translatable(String k){return new Component(k);}}",
    "net.minecraft.world.phys.Vec3": "public class Vec3{public final double x,y,z;public Vec3(double a,double b,double c){x=a;y=b;z=c;}public double distanceToSqr(Vec3 o){double a=x-o.x,b=y-o.y,c=z-o.z;return a*a+b*b+c*c;}}",
    "net.minecraft.client.player.LocalPlayer": "public class LocalPlayer{public boolean swinging;public int swingTime;public boolean alive=true;public net.minecraft.world.phys.Vec3 eye=new net.minecraft.world.phys.Vec3(0,0,0);"
        "public java.util.List<String> msgs=new java.util.ArrayList<>();public boolean isAlive(){return alive;}public net.minecraft.world.phys.Vec3 getEyePosition(){return eye;}"
        "public void displayClientMessage(net.minecraft.network.chat.Component c,boolean bar){msgs.add(c.key);}}",
    "net.minecraft.client.gui.screens.Screen": "public class Screen{}",
    "net.minecraft.client.Minecraft": "public class Minecraft{static final Minecraft I=new Minecraft();public net.minecraft.client.player.LocalPlayer player;public net.minecraft.world.level.Level level;"
        "public net.minecraft.client.gui.screens.Screen screen;public static Minecraft getInstance(){return I;}}",
    "com.yourname.radaraddon.client.display.SensorDisplayRenderer": "public final class SensorDisplayRenderer{public static net.minecraft.world.phys.Vec3 blockWorldCenter(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){"
        "return new net.minecraft.world.phys.Vec3(p.getX()+0.5,p.getY()+0.5,p.getZ()+0.5);}}",
    "com.yourname.radaraddon.world.ExistingBlockEntities": "import java.util.*;public final class ExistingBlockEntities{public static final Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> BE=new HashMap<>();"
        "public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return BE.get(p);}}",
    "com.yourname.radaraddon.console.ConsolePanelBlockEntity": "public class ConsolePanelBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity{public final ConsolePanelParts parts=new ConsolePanelParts();public boolean on=true;"
        "public ConsolePanelParts parts(){return parts;}public boolean powered(){return on;}public net.minecraft.core.BlockPos getBlockPos(){return null;}public net.minecraft.core.BlockPos corePos(){return null;}}",
    "com.yourname.radaraddon.client.console.ConsoleClientInteract": "import java.util.*;public final class ConsoleClientInteract{public static final List<float[]> SENT=new ArrayList<>();"
        "static boolean send(net.minecraft.core.BlockPos p,int cell,int action,float value){SENT.add(new float[]{cell,action,value});return true;}}",
}

HARNESS = r'''
package com.yourname.radaraddon.client.console;
import com.yourname.radaraddon.console.*;import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;import net.minecraft.core.BlockPos;import java.util.*;
public class StickChecks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static float[] last(){List<float[]> s=ConsoleClientInteract.SENT;return s.get(s.size()-1);}
 static float[] uv(){float[] u=ConsoleAct.unpackUv(last()[2]);return new float[]{u[0]*2-1,u[1]*2-1};}
 public static void main(String[] a){
  Minecraft mc=Minecraft.getInstance();mc.player=new net.minecraft.client.player.LocalPlayer();mc.level=new net.minecraft.world.level.Level();
  BlockPos pp=new BlockPos(0,64,0);ConsolePanelBlockEntity panel=new ConsolePanelBlockEntity();ExistingBlockEntities.BE.put(pp,panel);
  ConsolePart stick=panel.parts().place(ConsolePartTypes.JOYSTICK,0,0,2,2,"TRK");req(stick!=null,"stick placed");
  mc.player.eye=new net.minecraft.world.phys.Vec3(0.5,65.5,2);
  // ---- A
  req(!ConsoleStickCapture.captureMouse(10,0),"not active: mouse turns the view");
  ConsoleStickCapture.enter(pp,stick.cell);req(ConsoleStickCapture.active()&&mc.player.msgs.contains("console.stick.enter"),"right-click enters, told how to leave");
  req(ConsoleStickCapture.captureMouse(ConsoleStickCapture.FULL_DEG/2,0),"active: view consumed");
  ConsoleStickCapture.tick();float[] d=uv();req(Math.abs(d[0]-0.5f)<0.01f&&Math.abs(d[1])<0.01f,"half the full turn to the right -> x 0.5: "+d[0]+","+d[1]);
  req(last()[1]==ConsoleAct.STICK_TO&&last()[0]==stick.cell,"STICK_TO for this stick");
  ConsoleStickCapture.captureMouse(0,-ConsoleStickCapture.FULL_DEG);ConsoleStickCapture.tick();d=uv();req(Math.abs(d[1]-1f)<0.01f,"mouse up (pitch down) -> stick forward y +1: "+d[1]);
  ConsoleStickCapture.captureMouse(500,500);ConsoleStickCapture.tick();d=uv();req(Math.abs(d[0]-1f)<0.01f&&Math.abs(d[1]+1f)<0.01f,"clamped to +-1: "+d[0]+","+d[1]);
  ConsoleStickCapture.captureMouse(-ConsoleStickCapture.FULL_DEG/2,0);ConsoleStickCapture.tick();d=uv();req(Math.abs(d[0]-0.5f)<0.01f,"pushed past the stop, coming back responds at once (no dead travel): "+d[0]);
  // ---- B
  int k=ConsoleClientInteract.SENT.size();ConsoleStickCapture.tick();ConsoleStickCapture.tick();d=uv();
  req(ConsoleClientInteract.SENT.size()==k+2&&Math.abs(d[0]-0.5f)<0.01f,"one packet per tick, position held while the mouse rests");
  // ---- C
  ConsoleStickCapture.exit();req(!ConsoleStickCapture.active()&&last()[1]==ConsoleAct.STICK_TO&&Math.abs(uv()[0])<0.01f&&Math.abs(uv()[1])<0.01f,"exit recentres");
  req(!ConsoleStickCapture.captureMouse(10,0),"after exit the mouse turns the view again");
  ConsoleStickCapture.enter(pp,stick.cell);mc.player.eye=new net.minecraft.world.phys.Vec3(0.5,65.5,20);ConsoleStickCapture.tick();req(!ConsoleStickCapture.active()&&mc.player.msgs.contains("console.stick.exit"),"walked > 8 blocks away: exits");
  mc.player.eye=new net.minecraft.world.phys.Vec3(0.5,65.5,2);
  ConsoleStickCapture.enter(pp,stick.cell);mc.screen=new net.minecraft.client.gui.screens.Screen();req(ConsoleStickCapture.captureMouse(30,0),"screen open: mouse still not turning the player");
  ConsoleStickCapture.tick();req(!ConsoleStickCapture.active(),"a screen opened: exits");mc.screen=null;
  ConsoleStickCapture.enter(pp,stick.cell);panel.on=false;ConsoleStickCapture.tick();req(!ConsoleStickCapture.active(),"panel lost power: exits");panel.on=true;
  ConsoleStickCapture.enter(pp,stick.cell);panel.parts().remove(stick.cx(),stick.cy());ConsoleStickCapture.tick();req(!ConsoleStickCapture.active(),"stick removed: exits");
  System.out.println("STICK OK "+n+" checks");
 }
}
'''

MUTATIONS = {
    "never consumes view": ("client/console/ConsoleStickCapture.java", "        if (!active) return false;\n        if (Minecraft.getInstance().screen != null) return true;", "        if (true) return false;"),
    "pitch sign": ("client/console/ConsoleStickCapture.java", "y = clamp(y - dPitchDeg / FULL_DEG);", "y = clamp(y + dPitchDeg / FULL_DEG);"),
    "no clamp": ("client/console/ConsoleStickCapture.java", "return v < -1 ? -1 : (v > 1 ? 1 : v);", "return v;"),
    "exit keeps deflection": ("client/console/ConsoleStickCapture.java", "ConsoleAct.STICK_TO, ConsoleAct.packUv(0.5f, 0.5f));", "ConsoleAct.STICK_TO, ConsoleAct.packUv((float) (x + 1) / 2f, (float) (y + 1) / 2f));"),
    "no distance exit": ("client/console/ConsoleStickCapture.java", "<= EXIT_DIST * EXIT_DIST", "<= 1e9"),
    "no screen exit": ("client/console/ConsoleStickCapture.java", "boolean ok = mc.screen == null\n", "boolean ok = true\n"),
}


def tree(mutations=None):
    t = fx.real_tree()
    for k, v in STUBS.items():
        t.add(k, v)
    mutations = mutations or {}
    t.real("client/console/ConsoleStickCapture.java", None, mutations.get("client/console/ConsoleStickCapture.java"))
    t.files["com/yourname/radaraddon/client/console/StickChecks.java"] = HARNESS
    return t


def wiring():
    rd = lambda rel: (fx.JAVA / fx.PKG / rel).read_text(encoding="utf-8")
    eo, ci, ev = rd("client/eo/EoMouseInput.java"), rd("client/console/ConsoleClientInteract.java"), rd("client/console/ConsoleClientEvents.java")
    body = eo[eo.index("public static boolean capture("):]
    fails = []
    if "ConsoleStickCapture.captureMouse(yaw * 0.15, pitch * 0.15)" not in body.split("ObserverController")[0]:
        fails.append("EoMouseInput must ask the stick first")
    j = ci[ci.index('case "joystick":'):]
    if "ConsoleStickCapture.enter(pos, part.cell);" not in j[:300] or "holdKind == 4" in ci:
        fails.append("joystick right-click must enter capture (no hold-drag)")
    if "e.isUseItem()) ConsoleStickCapture.exit();" not in ev or "e.setCanceled(true);" not in ev or "ConsoleStickCapture.tick();" not in ev:
        fails.append("use key exits + cancelled; tick wired")
    return fails


def main():
    if "--mutate" in sys.argv:
        killed = 0
        for label, (rel, old, new) in MUTATIONS.items():
            ok, out = fx.compile_run(tree({rel: (old, new)}), "com.yourname.radaraddon.client.console.StickChecks")
            tail = [x for x in out.strip().splitlines() if x.strip()][-1:] if out.strip() else []
            print(f"  mutation {label}: {'KILLED' if not ok else 'SURVIVED'} {' '.join(tail)[:140]}")
            killed += 0 if ok else 1
        print(f"MUTATION-KILLED {killed}/{len(MUTATIONS)}")
        sys.exit(0 if killed == len(MUTATIONS) else 3)
    fails = wiring()
    ok, out = fx.compile_run(tree(), "com.yourname.radaraddon.client.console.StickChecks")
    print(out.strip())
    if fails:
        print("FAIL " + "; ".join(fails))
    if ok and not fails:
        print("PASS console stick (enter/deflect/hold/exit/auto-exit/wiring; feel in game NOT_RUN)")
    sys.exit(0 if ok and not fails else 1)


if __name__ == "__main__":
    main()
