package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.ReconPhotoTextures;
import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.strike.StrikeContractData;
import com.yourname.radaraddon.company.strike.StrikeTarget;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;

import java.util.ArrayList;

/** A square contact print on the 07-OPS sheet. The contour sketch never reads a world or the photo cache. */
final class HallReconPrint {
    private static final int RED = 0xff9e2a22;
    private static final int MAP = 160;
    private static final Matrix4f[] CONTOURS = contours();

    private HallReconPrint() {}

    static void draw(GuiGraphics g, Font font, int x, int y, int side, StrikeTarget target, CompanyContract contract) {
        if (side < 32 || target == null) return;
        g.fill(x+2,y+2,x+side,y+side,0x5540392d);
        g.fill(x,y,x+side-1,y+side-1,0xfffaf9f2);
        int pad = Math.max(4,side/24);
        int left = x+pad, top = y+pad, size = side-2*pad-1;
        StrikeContractData d = contract == null ? null : contract.strike;
        // A light sync deliberately omits bytes. Keep using the last full print for this contract.
        byte[] bytes = d == null ? null : d.photo;
        if (d != null && (bytes == null || bytes.length == 0)) bytes = ReconPhotoTextures.bytes(contract.id);
        var image = bytes == null ? null : ReconPhotoTextures.texture(contract.id,bytes,target.seed);
        if (image == null) {
            sketch(g,left,top,size,target.seed);
        } else {
            g.flush();
            int frame = target.frameSize;
            g.blit(image,left,top,size,size,0f,0f,frame,frame,frame,frame);
        }
        mark(g,left,top,size,target);
        if (image != null) {
            hits(g,left,top,size,target,d);
            if (d.photoState != StrikeContractData.PHOTO_READY)
                caption(g,font,left,top+size,size,d.photoState == StrikeContractData.PHOTO_FAILED
                        ? "重拍失败，保留原照" : "侦察机重拍中…");
        } else {
            String note = d == null ? "接单后侦察机抵近实拍"
                    : d.photoState == StrikeContractData.PHOTO_FAILED ? "冲洗失败，请补领照片"
                    : d.photoState != StrikeContractData.PHOTO_READY ? "侦察照片冲洗中…"
                    : bytes == null || bytes.length == 0 ? "正在取回侦察照片…" : "底片损坏，请补领照片";
            caption(g,font,left,top+size,size,note);
        }
        clip(g,x+1,y,side);
    }

    // Trace a notional relief map once, keeping each stroke as a transformed unit
    // rectangle. The small and large paper sizes share the same vector plate.
    private static Matrix4f[] contours() {
        int step=8, cells=MAP/step;
        float[][] height = new float[cells+1][cells+1];
        for (int z=0; z<=cells; z++) for (int x=0; x<=cells; x++) {
            double u=x*7.1/cells, v=z*7.0/cells;
            height[z][x] = (float)(2.4*Math.sin(u+.6*Math.sin(v*1.8)) + 1.7*Math.cos(v+u*.45)
                    + .8*Math.sin(2*v-u*.95) + .23*Math.sin(4*u+v*1.9));
        }
        var strokes = new ArrayList<Matrix4f>();
        int[] dx={0,1,1,0}, dz={0,0,1,1};
        for (int z=0; z<cells; z++) for (int x=0; x<cells; x++) {
            for (int level=-5; level<=5; level++) {
                float a=0,b=0;
                boolean first=true;
                for (int i=0; i<4; i++) {
                    int j=(i+1)%4;
                    float h=height[z+dz[i]][x+dx[i]], k=height[z+dz[j]][x+dx[j]];
                    if ((h<level)==(k<level)) continue;
                    float t=(level-h)/(k-h);
                    float u=step*(x+dx[i]+t*(dx[j]-dx[i])), v=step*(z+dz[i]+t*(dz[j]-dz[i]));
                    if (first) { a=u; b=v; first=false; continue; }
                    first=true;
                    float len=(float)Math.hypot(u-a,v-b);
                    if (len<.01f) continue;
                    float width=level%3==0 ? 1.7f : .9f;
                    strokes.add(new Matrix4f().translation(a,b,0).rotateZ((float)Math.atan2(v-b,u-a))
                            .scale(len+.4f,width,1).translate(0,-.5f,0));
                }
            }
        }
        return strokes.toArray(Matrix4f[]::new);
    }

    private static void sketch(GuiGraphics g, int x, int y, int size, long seed) {
        g.fill(x,y,x+size,y+size,0xffb8bbb5);
        for (int i=1; i<6; i++) {
            int a = i*size/6;
            g.fill(x+a,y,x+a+1,y+size,0xff989e98);
            g.fill(x,y+a,x+size,y+a+1,0xff989e98);
        }
        var pose = g.pose();
        pose.pushPose();
        try {
            boolean flip=(seed&1)!=0;
            float scale=(flip ? -size : size)/(float)MAP;
            pose.translate(flip ? x+size : x,flip ? y+size : y,0);
            pose.scale(scale,scale,1);
            // Keep the parent transform intact and reuse one pose for every segment.
            Matrix4f base = pose.last().pose();
            pose.pushPose();
            try {
                Matrix4f m=pose.last().pose();
                for (var line : CONTOURS) {
                    m.set(base).mul(line);
                    g.fill(0,0,1,1,0xff353a37);
                }
            } finally {
                pose.popPose();
            }
        } finally {
            pose.popPose();
        }
    }

    private static void caption(GuiGraphics g, Font font, int left, int bottom, int size, String text) {
        int width = font.width(text);
        float scale = Math.min(1f,(size-4f)/Math.max(1,width));
        int band = (int)Math.ceil(font.lineHeight*scale)+6;
        g.fill(left,bottom-band,left+size,bottom,0xff202421);
        var pose=g.pose();
        pose.pushPose();
        try {
            pose.translate(left+(size-width*scale)/2,bottom-band+3,0);
            pose.scale(scale,scale,1);
            g.drawString(font,text,0,0,0xfffaf9f2,false);
        } finally {
            pose.popPose();
        }
    }

    // Keep the original chalk polygon in the photograph. Enclose it using the same
    // world-to-film orientation as the large viewer, never a hard-coded screen centre.
    private static void mark(GuiGraphics g, int x, int y, int size, StrikeTarget t) {
        double k = size/(double)t.frameSize;
        int left=size, top=size, right=0, bottom=0;
        for (int i=0; i<t.verts(); i++) {
            int a=(int)Math.round((t.px[i]-(double)t.frameX0)*k);
            int b=(int)Math.round((t.pz[i]-(double)t.frameZ0)*k);
            left=Math.min(left,a); right=Math.max(right,a);
            top=Math.min(top,b); bottom=Math.max(bottom,b);
        }
        if (right<1 || bottom<1 || left>=size || top>=size) return;
        left=x+Math.max(2,left-2); right=x+Math.min(size-3,right+2);
        top=y+Math.max(2,top-2); bottom=y+Math.min(size-3,bottom+2);
        g.fill(left-1,top,right+2,top+2,RED);
        g.fill(left,bottom-1,right+3,bottom+1,RED);
        g.fill(left,top-2,left+2,bottom+2,RED);
        g.fill(right-1,top-1,right+1,bottom+1,RED);
        g.fill(left+3,top-1,right-2,top,0x849e2a22);
        g.fill(right+1,top+4,right+2,bottom-3,0x849e2a22);
    }

    private static void hits(GuiGraphics g, int x, int y, int size, StrikeTarget t, StrikeContractData d) {
        double k = size/(double)t.frameSize;
        for (var hit : d.hits) {
            int a=(int)Math.round((hit.x-t.frameX0)*k), b=(int)Math.round((hit.z-t.frameZ0)*k);
            if (a<0 || b<0 || a>=size || b>=size) continue;
            int r=Math.max(1,(int)Math.round(Math.sqrt(Math.max(1,hit.power))*k*.6));
            for (int layer=0; layer<2; layer++, r--) {
                g.fill(x+Math.max(0,a-r),y+Math.max(0,b-r),x+Math.min(size,a+r+1),y+Math.min(size,b+r+1),
                        layer==0 ? 0xff15100b : 0xffe8dcc0);
            }
        }
    }

    private static void clip(GuiGraphics g, int x, int y, int size) {
        int h=Math.min(30,size/5);
        for (int i=1; i>=0; i--) {
            int ink=i==1 ? 0xff41433e : 0xffa6aaa6;
            g.fill(x+i,y+3,x+i+1,y+h-2,ink);
            g.fill(x+i+1,y+h-2,x+i+8,y+h,ink);
            g.fill(x+i+8,y+2,x+i+9,y+h-2,ink);
            g.fill(x+i+4,y+1,x+i+8,y+3,ink);
            g.fill(x+i+3,y+3,x+i+4,y+h-6,ink);
            g.fill(x+i+4,y+h-7,x+i+6,y+h-5,ink);
        }
    }
}
