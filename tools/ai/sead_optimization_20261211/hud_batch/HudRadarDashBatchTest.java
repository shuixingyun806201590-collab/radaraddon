package com.yourname.radaraddon.client.hmd;

import java.util.Random;
import java.util.List;
import java.util.ArrayList;
import net.minecraft.client.gui.GuiGraphics;
import com.yourname.radaraddon.client.GuiShaderSafeMesh;

public final class HudRadarDashBatchTest {
    private static int checks;
    private static final GuiGraphics GRAPHICS = new GuiGraphics();

    private static GuiShaderSafeMesh.Rect expected(int left,int top,int right,int bottom,int argb) {
        float r = ((argb >>> 16) & 0xFF) / 255f;
        float g = ((argb >>> 8) & 0xFF) / 255f;
        float b = (argb & 0xFF) / 255f;
        float a = ((argb >>> 24) & 0xFF) / 255f;
        return new GuiShaderSafeMesh.Rect(right,bottom, right,top, left,top, left,bottom, r,g,b,a);
    }
    private static List<GuiShaderSafeMesh.Rect> oldV(int x,int from,int to,int argb) {
        List<GuiShaderSafeMesh.Rect> result = new ArrayList<>();
        for(int y=from; y<to; y+=4) result.add(expected(x,y,x+1,Math.min(to,y+2),argb));
        return result;
    }
    private static List<GuiShaderSafeMesh.Rect> oldH(int from,int to,int y,int argb) {
        List<GuiShaderSafeMesh.Rect> result = new ArrayList<>();
        for(int x=from; x<to; x+=4) result.add(expected(x,y,Math.min(to,x+2),y+1,argb));
        return result;
    }
    private static void checkV(int x,int y0,int y1,int color) {
        GuiShaderSafeMesh.RECTS.clear(); GuiShaderSafeMesh.bufferLookups=0;
        HudRadarDashBatch.vertical(GRAPHICS,x,y0,y1,color);
        if (!oldV(x,y0,y1,color).equals(GuiShaderSafeMesh.RECTS)) throw new AssertionError("V differs: "+x+" "+y0+" "+y1+" "+Integer.toHexString(color));
        if (GuiShaderSafeMesh.bufferLookups != (y0<y1?1:0)) throw new AssertionError("V buffer lookup count");
        checks++;
    }
    private static void checkH(int x0,int x1,int y,int color) {
        GuiShaderSafeMesh.RECTS.clear(); GuiShaderSafeMesh.bufferLookups=0;
        HudRadarDashBatch.horizontal(GRAPHICS,x0,x1,y,color);
        if (!oldH(x0,x1,y,color).equals(GuiShaderSafeMesh.RECTS)) throw new AssertionError("H differs: "+x0+" "+x1+" "+y+" "+Integer.toHexString(color));
        if (GuiShaderSafeMesh.bufferLookups != (x0<x1?1:0)) throw new AssertionError("H buffer lookup count");
        checks++;
    }
    public static void main(String[] args) {
        Random random = new Random(0xAC71E20L);
        for (int i=0;i<12000;i++) {
            int x=random.nextInt(1024)-256;
            int y=random.nextInt(512)-128;
            int length=random.nextInt(170)-25;
            int color=random.nextInt();
            checkV(x,y,y+length,color);
            checkH(x,x+length,y,color);
        }
        for (int color : new int[]{0,0xffffffff,0x00abcdef,0x010000ff,0x80112233,0xff000000}) {
            checkV(10,5,5,color);checkV(10,5,6,color);checkV(10,5,7,color);checkV(10,5,8,color);
            checkV(10,5,9,color);checkV(10,-5,21,color);checkH(5,5,10,color);checkH(5,6,10,color);
            checkH(5,7,10,color);checkH(5,8,10,color);checkH(5,9,10,color);checkH(-5,21,10,color);
        }
        System.out.println("PASS "+checks+" cases, exact dash rectangles, ARGB, winding, one buffer lookup per line; not game FPS");
    }
}
