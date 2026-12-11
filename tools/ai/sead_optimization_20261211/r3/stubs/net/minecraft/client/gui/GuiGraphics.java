package net.minecraft.client.gui;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.item.ItemStack;
public final class GuiGraphics {
  public int scissorOn,scissorOff,draws,fills;public int sx,sy,ex,ey,dimColor;public boolean active,throwNext;
  private final PoseStack pose=new PoseStack();
  public PoseStack pose(){return pose;}
  public void enableScissor(int x,int y,int right,int bottom){active=true;scissorOn++;sx=x;sy=y;ex=right;ey=bottom;}
  public void disableScissor(){if(!active)throw new AssertionError("imbalanced scissor");active=false;scissorOff++;}
  public void renderItem(ItemStack stack,int x,int y){if(!active||pose.depth!=1||x!=0||y!=0)throw new AssertionError("bad render state");draws++;if(throwNext)throw new IllegalStateException("renderer failed");}
  public void fill(int x,int y,int x2,int y2,int color){if(active||pose.depth!=0)throw new AssertionError("dim draw during scissor");fills++;dimColor=color;}
}
