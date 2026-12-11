package com.yourname.radaraddon.client.hmd;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import java.util.*;
public final class R3ProductionCheck {
  static int checks;static void ok(boolean v,String m){checks++;if(!v)throw new AssertionError(m);}
  static void drawTests(){
    var rng=new Random(0x5140aL);
    for(int i=0;i<1200;i++){
      var graphics=new GuiGraphics();var stack=new ItemStack(false);
      ShaderPipelineCompat.pack=i%2==0;ShaderPipelineCompat.calls=0;Lighting.flat=Lighting.three=0;RenderSystem.enabled=RenderSystem.disabled=0;
      int x=rng.nextInt(400)-100,y=rng.nextInt(350)-80,size=18+rng.nextInt(32);boolean dim=i%3==0;
      StoresIconDraw.draw(graphics,stack,x,y,size,dim);
      ok(graphics.draws==1&&graphics.scissorOn==1&&graphics.scissorOff==1&&!graphics.active,"one real item/scissor");
      ok(graphics.pose().push==1&&graphics.pose().pop==1&&graphics.pose().depth==0,"pose restored");
      ok(graphics.pose().translation==1&&graphics.pose().x==x&&graphics.pose().y==y&&graphics.pose().z==150,"position");
      ok(graphics.pose().scales==1&&Math.abs(graphics.pose().scale-size/16f)<0.000001,"scale");
      ok(graphics.sx==x&&graphics.sy==y&&graphics.ex==x+size&&graphics.ey==y+size,"clip bounds");
      ok(graphics.fills==(dim?1:0)&&(!dim||graphics.dimColor==0x33020810),"dim overlay");
      ok(RenderSystem.enabled==(StoresIconDraw.LEGACY_STATE?1:0)&&RenderSystem.disabled==(StoresIconDraw.LEGACY_STATE?1:0),"outer depth states");
      int lit=StoresIconDraw.LEGACY_STATE&&!ShaderPipelineCompat.pack?1:0;
      ok(Lighting.flat==lit&&Lighting.three==lit,"conditional outer lighting");
      ok(ShaderPipelineCompat.calls==(StoresIconDraw.LEGACY_STATE?2:0),"shader reflection calls");
    }
    var g=new GuiGraphics();StoresIconDraw.draw(g,null,10,10,20,true);StoresIconDraw.draw(g,new ItemStack(true),10,10,20,true);
    ok(g.draws==0&&g.scissorOn==0&&g.fills==0,"empty items skip");
    g.throwNext=true;try{StoresIconDraw.draw(g,new ItemStack(false),1,2,20,false);throw new AssertionError("expected renderer exception");}catch(IllegalStateException expected){}
    ok(!g.active&&g.pose().depth==0&&g.scissorOn==g.scissorOff,"exception restores scissor/pose");
  }
  static void snapshotTests(){
    var cache=new StoresGroupSnapshotCache();var one=List.of(new AirbornePylonSnap(3),new AirbornePylonSnap(7));
    int count=StoresVisuals.groupCalls;var first=cache.get(one);ok(StoresVisuals.groupCalls==count+1&&first.size()==2,"build once");
    for(int i=0;i<1000;i++)ok(cache.get(one)==first,"same S2C snapshot reuses result");
    var changed=List.of(new AirbornePylonSnap(3),new AirbornePylonSnap(9));var next=cache.get(changed);
    ok(next!=first&&next.get(1).id()==9&&StoresVisuals.groupCalls==count+2,"replaced feed regrouped");
    cache.clear();ok(cache.get(changed)!=next&&StoresVisuals.groupCalls==count+3,"logout invalidation");
  }
  public static void main(String[] args){drawTests();snapshotTests();System.out.println("PASS "+checks+" R3 real icon-wrapper and packet-snapshot cache checks; legacy="+StoresIconDraw.LEGACY_STATE);}
}
