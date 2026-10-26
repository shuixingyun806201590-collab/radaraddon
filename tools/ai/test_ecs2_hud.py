"""ECS-2 on-board HUD: REAL Ecs2HudPaint + EcsUi painted through the AWT fixture (in-bounds at 854x480 / 320x240,
previews docs/ai/assets/ecs/ecs2-hud-*.png, fixture renders not screenshots), arrow geometry (bearing vs the
player's yaw), and the graded sound-cue edges (inbound, terminal + 2 s repeat, confirm prompt, hit).
--old: the HUD does not exist on ddd81f49 (must fail).
"""
import sys
import test_ecs2_screen as s2
import test_ecs_radar as base
import ecs2_fixtures as fx

HARNESS = r'''
import com.yourname.radaraddon.client.ecs2.Ecs2HudPaint;import com.yourname.radaraddon.ecs2.*;import net.minecraft.client.gui.*;import java.util.*;
public class HudChecks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 public static void main(String[] a)throws Exception{
  // geometry: facing north (yaw 180), a threat due north is straight up, due east is to the right
  int[] up=Ecs2HudPaint.anchor(854,480,Ecs2HudPaint.relative(0,180f));req(up[0]==427&&up[1]<240,"north threat above the crosshair when facing north");
  int[] right=Ecs2HudPaint.anchor(854,480,Ecs2HudPaint.relative(90,180f));req(right[0]>427&&Math.abs(right[1]-240)<=1,"east threat to the right");
  int[] behind=Ecs2HudPaint.anchor(854,480,Ecs2HudPaint.relative(0,0f));req(behind[1]>240,"facing south, a north threat is behind (below)");
  var hud=new Ecs2Hud(1,3,2,4,List.of(new EcsHudThreat(10f,240f,2.1f,EcsThreatClass.ANTI_SHIP.code,150,true),new EcsHudThreat(135f,700f,9f,EcsThreatClass.CRUISE.code,95,true),
    new EcsHudThreat(250f,900f,-1f,EcsThreatClass.AIRCRAFT.code,60,false),new EcsHudThreat(330f,160f,1.3f,EcsThreatClass.SHELL.code,50,true)));
  Font f=net.minecraft.client.Minecraft.getInstance().font;
  for(int[] wh:new int[][]{{854,480},{320,240}}){
   GuiGraphics g=new GuiGraphics(wh[0],wh[1]);g.bounds=new java.awt.Rectangle(0,0,wh[0],wh[1]);
   Ecs2HudPaint.render(g,f,wh[0],wh[1],hud,200f,"\\",0);req(g.outside==0,"HUD inside the screen "+wh[0]+": "+g.firstOutside);req(g.texts>=6,"banner, prompt and 4 labels");
   java.nio.file.Path p=java.nio.file.Path.of("docs/ai/assets/ecs","ecs2-hud-"+wh[0]+".png");java.nio.file.Files.createDirectories(p.getParent());javax.imageio.ImageIO.write(g.image,"png",p.toFile());
  }
  GuiGraphics quiet=new GuiGraphics(320,240);Ecs2HudPaint.render(quiet,f,320,240,new Ecs2Hud(2,0,0,4,List.of()),0f,"\\",0);req(quiet.texts==0,"silent picture draws nothing");
  // cues
  var none=new Ecs2Hud(2,0,0,0,List.of());var inbound=new Ecs2Hud(2,2,0,0,List.of());var term=new Ecs2Hud(2,3,0,0,List.of());var pend=new Ecs2Hud(1,2,2,0,List.of());var hit=new Ecs2Hud(2,2,0,1,List.of());
  req(EcsHudCues.between(none,inbound,false).equals(List.of(EcsHudCue.INBOUND)),"inbound edge");
  req(EcsHudCues.between(inbound,inbound,true).isEmpty(),"no repeat while unchanged");
  req(EcsHudCues.between(inbound,term,false).equals(List.of(EcsHudCue.TERMINAL)),"terminal edge");
  req(EcsHudCues.between(term,term,false).isEmpty()&&EcsHudCues.between(term,term,true).equals(List.of(EcsHudCue.TERMINAL)),"terminal repeats only when the caller allows (2 s)");
  req(EcsHudCues.between(inbound,pend,false).contains(EcsHudCue.CONFIRM_PROMPT),"new card prompt");
  req(EcsHudCues.between(inbound,hit,false).equals(List.of(EcsHudCue.HIT)),"hit receipt chime");
  req(EcsHudCues.between(null,hit,false).equals(List.of(EcsHudCue.INBOUND)),"first picture: no hit chime for old hits");
  System.out.println("PASS ECS-2 HUD "+n+" assertions (paint in-bounds, arrow geometry, sound cues)");
 }
}
'''

if __name__ == "__main__":
    if "--old" in sys.argv:
        ok = fx.source("client/ecs2/Ecs2HudPaint.java", fx.OLD_REV) is not None
        print(("UNEXPECTED-PASS" if ok else "EXPECTED-FAIL") + " ECS-2 HUD absent on " + fx.OLD_REV)
        sys.exit(2 if ok else 1)
    f = s2.tree()
    for rel in ["client/ecs2/Ecs2HudPaint.java", "ecs2/EcsHudCues.java", "ecs2/EcsHudCue.java"]:
        f[base.BASE + rel] = (base.ROOT / "src/main/java" / base.BASE / rel).read_text(encoding="utf-8")
    f["HudChecks.java"] = HARNESS
    r = base.run(f, "HudChecks")
    print("\n".join(x for x in (r.stdout + r.stderr).splitlines() if "Picked up" not in x)[-2500:])
    sys.exit(r.returncode)
