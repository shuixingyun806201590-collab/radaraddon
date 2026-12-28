package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.company.tech.TechSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.Locale;

/** The OKB-07 drawing sheet. All controls and server actions remain in CompanyHallScreen. */
public final class TechBlueprintRenderer {
    private static final int BG=0xff04100c, GRID=0xff092019, RULE=0xff1c7152, INK=0xff61ffc4;
    private static final int DIM=0xff60ab91, GOLD=0xffffce64, PALE=0xffd5ffef;
    private final GuiGraphics g;
    private final Font font;
    private final TechSnapshot.NodeView node;
    private final TechBlueprintAtlas atlas;
    private final int width, height;
    private final boolean detailed;
    private final float progress;
    private final String name, id, station;
    private final boolean reference;

    private TechBlueprintRenderer(GuiGraphics g, TechSnapshot.NodeView n, int width, int height) {
        this.g = g;
        this.font = Minecraft.getInstance().font;
        this.node = n;
        this.atlas = TechBlueprintAtlas.get(n);
        this.width = width;
        this.height = height;
        this.detailed = width >= 540 && height >= 300;
        this.progress = progress(n);
        this.name=n.name; this.id=n.id; this.station=""; this.reference=false;
    }

    private TechBlueprintRenderer(GuiGraphics g,int width,int height,String subject,String name,String id,
                                  String bay,float fraction,String alternate) {
        this.g=g;
        this.font=Minecraft.getInstance().font;
        this.width=width; this.height=height;
        this.detailed=height>=300;
        this.node=null;
        this.name=name; this.id=id; this.station=bay;
        this.progress=Math.max(0,Math.min(1,fraction));
        var primary=TechBlueprintAtlas.product(subject);
        reference=primary!=null && primary.fallback;
        if (reference && !alternate.isBlank() && !alternate.equals(subject))
            primary=TechBlueprintAtlas.product(alternate);
        this.atlas=primary;
    }

    /** Same drawing and async texture atlas as research. No synthetic tech state or tick-based keys. */
    public static void production(GuiGraphics g,int x,int y,int w,int h,String subject,String name,String id,
                                  String bay,float progress,String alternate) {
        sheet(g,x,y,w,h,subject,name,id,bay,progress,alternate,false);
    }

    public static void preview(GuiGraphics g,int x,int y,int w,int h,String subject,String name,String measurement) {
        sheet(g,x,y,w,h,subject,name,measurement,"",1,"",true);
    }

    private static void sheet(GuiGraphics g,int x,int y,int w,int h,String subject,String name,String id,
                               String bay,float progress,String alternate,boolean small) {
        if (w<=0 || h<=0) return;
        float scale=small?w/270f:w/546f;
        g.pose().pushPose();
        try {
            g.pose().translate(x,y,0);
            g.pose().scale(scale,scale,1);
            var page=new TechBlueprintRenderer(g,Math.round(w/scale),(int)(h/scale),subject,name,id,bay,progress,alternate);
            g.drawManaged(small?page::compact:page::draw);
        } finally {
            g.pose().popPose();
        }
    }

    public static float progress(TechSnapshot.NodeView n) {
        if (n == null) return 0;
        if (n.complete) return 1;
        int total = 0;
        float sum = 0;
        if (n.chequeNeed > 0) { total++; sum += ratio(n.cheque,n.chequeNeed); }
        if (n.rpNeed > 0) { total++; sum += ratio(n.rp,n.rpNeed); }
        if (n.matNeed > 0) { total++; sum += ratio(n.mat,n.matNeed); }
        if (n.questNeed > 0) { total++; sum += ratio(n.quest,n.questNeed); }
        if (n.displayedTimeNeed() > 0) { total++; sum += ratio(n.time,n.displayedTimeNeed()); }
        return total == 0 ? 0 : sum / total;
    }

    private static float ratio(int current, int need) {
        return Math.max(0, Math.min(1, current / (float) need));
    }

    public static void render(GuiGraphics g, TechSnapshot.NodeView n, int x, int y, int width, int height) {
        if (n == null || width <= 0 || height <= 0) return;
        float scale = Math.min(Math.min(width/344f,height/228f),
                Math.max(.55f,Math.min(width/648f,height/376f)));
        g.pose().pushPose();
        try {
            g.pose().translate(x,y,0);
            g.pose().scale(scale,scale,1);
            var page = new TechBlueprintRenderer(g,n,(int)(width/scale),(int)(height/scale));
            g.drawManaged(page::draw);
        } finally {
            g.pose().popPose();
        }
    }

    private void grid(int left,int top,int right,int bottom) {
        g.fill(0,0,width,height,BG);
        for (int x=left+16; x<right; x+=16) line(x,top,x,bottom,GRID);
        for (int y=top+16; y<bottom; y+=16) line(left,y,right,y,GRID);
        frame(0,0,width-1,height-1);
        frame(left,top,right,bottom);
        for (int i=0; i<6; i++) {
            int x=left+(right-left)*i/6, mid=left+(right-left)*(2*i+1)/12;
            if (i!=0) { line(x,0,x,top,RULE); line(x,bottom,x,height-1,RULE); }
            center(""+(i+1),mid,2,DIM);
            center(""+(i+1),mid,bottom+2,DIM);
        }
        for (int i=0; i<4; i++) {
            int y=top+(bottom-top)*i/4, mid=top+(bottom-top)*(2*i+1)/8;
            if (i!=0) { line(0,y,left,y,RULE); line(right,y,width-1,y,RULE); }
            String tag = ""+(char)('A'+i);
            center(tag,6,mid-4,DIM);
            center(tag,width-6,mid-4,DIM);
        }
    }

    private void compact() {
        int right=width-12,bottom=height-12;
        grid(12,12,right,bottom);
        label("OKB-07",18,18,50,INK);
        fit(name,68,18,right-74,PALE);
        line(12,30,right,30,RULE);
        if (atlas==null) {
            center("正在生成投影…",width/2,height/2,INK);
            return;
        }
        boolean site=!id.isEmpty();
        view(2,22,35,right-11,bottom-29);
        String measure=site?id:hundredths(atlas.drawing.length/16)+" m";
        hDimension(22,right-10,bottom-21,atlas.fallback?"缺少模型":measure);
        line(12,bottom-14,right,bottom-14,RULE);
        label(atlas.fallback?"模型缺失 · 参考框架":site?"设施布置示意":"编制参考模型",18,bottom-10,119,reference?GOLD:DIM);
        if (!atlas.fallback) label(atlas.drawing.faces()+" 面   /   ISO",141,bottom-10,right-144,INK);
    }

    private void draw() {
        int left=12, top=12, right=width-12, bottom=height-12;
        int splitX=left+(right-left)*68/100, splitY=top+(bottom-top)*44/100;
        grid(left,top,right,bottom);
        line(left,splitY,right,splitY,RULE);
        line(splitX,top,splitX,splitY,RULE);
        label(detailed ? "VIEW 01  /  俯视图   TOP PLAN VIEW" : "01  /  俯视图",left+7,top+6,splitX-left-12,INK);
        label(detailed ? "VIEW 02  /  横截面   A-A" : "02  /  剖面 A-A",splitX+7,top+6,right-splitX-12,GOLD);
        int headingX = left+7;
        if (atlas != null && atlas.nuclear) {
            int size = detailed ? 56 : 36;
            emblem(headingX,splitY+6,size);
            headingX += size+6;
        }
        label(detailed ? "VIEW 03  /  等轴测    ISOMETRIC" : "03  /  左上俯视图",headingX,splitY+6,splitX-headingX-5,INK);
        if (atlas == null) {
            center("正在生成投影…",width/2,(splitY+bottom)/2,INK);
            return;
        }
        if (detailed) {
            String source = atlas.fallback ? "无可用模型  /  参考框架" : atlas.concept ? "工业概念图" : "模型  /  "+atlas.source;
            if (node==null && !atlas.fallback) {
                String kind=reference?"缺模型 · 关联参考":atlas.source.startsWith("unit/")?"编制参考模型":"模型";
                source=kind+"  /  "+atlas.source;
            }
            fit(source,left+7,top+18,splitX-left-12,reference?GOLD:DIM);
            label("中段剖切   /   45° 剖面线",splitX+7,top+18,right-splitX-12,DIM);
            label("方位 "+atlas.drawing.yaw+"°   /   俯角 +"+atlas.drawing.pitch+"°",headingX,splitY+18,splitX-headingX-5,DIM);
        }
        int midY = top+(splitY-top)/2;
        for (int x=left+5; x<right-6; x+=16) {
            line(x,midY,x+8,midY,0xff174734);
            line(x+11,midY,x+12,midY,0xff174734);
        }
        int pad = detailed ? 29 : 18;
        view(0,left+8,top+pad,splitX-9,splitY-pad);
        view(1,splitX+7,top+pad,right-7,splitY-pad);
        int stampX=left+(right-left)*64/100;
        // Keep the warning clear of the entire projection, even on the narrowest page.
        view(2,headingX+1,splitY+pad,stampX-5,bottom-7);
        titleBlock(stampX,splitY+7,right,bottom);
    }

    private void emblem(int x, int y, int size) {
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            g.blit(atlas.texture,x,y,size,size,TechProjection.MARK_X,TechProjection.MARK_Y,
                    TechProjection.MARK_SIZE,TechProjection.MARK_SIZE,TechProjection.WIDTH,TechProjection.HEIGHT);
        } finally {
            RenderSystem.disableBlend();
        }
    }

    private void view(int index, int x, int y, int right, int bottom) {
        var p = atlas.drawing;
        int reserve = index == 2 ? 0 : detailed ? 38 : 9;
        int maxWidth = Math.max(1,right-x-reserve), maxHeight = Math.max(1,bottom-y);
        float scale = Math.min(maxWidth/(float)p.w[index],maxHeight/(float)p.h[index]);
        int w = Math.max(1,Math.round(scale*p.w[index])), h = Math.max(1,Math.round(scale*p.h[index]));
        int a=x+(maxWidth-w)/2, b=y+(maxHeight-h)/2;
        if (index == 1) {
            for (int k=y; k<bottom-3; k+=7) line(a+w/2,k,a+w/2,k+3,RULE);
        }
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            if (index == 2 && progress < 1) g.setColor(.55f,.59f,.59f,1f);
            g.blit(atlas.texture,a,b,w,h,p.u[index],p.v[index],p.w[index],p.h[index],
                    TechProjection.WIDTH,TechProjection.HEIGHT);
            if (index == 2 && progress > 0 && progress < 1) {
                int edge = Math.round(w*progress);
                g.setColor(1f,1f,1f,1f);
                if (edge>0) g.blit(atlas.texture,a,b,edge,h,p.u[index],p.v[index],
                        Math.max(1,Math.round(p.w[index]*edge/(float)w)),p.h[index],
                        TechProjection.WIDTH,TechProjection.HEIGHT);
            }
        } finally {
            g.setColor(1f,1f,1f,1f);
            RenderSystem.disableBlend();
        }
        if (index == 2) {
            if (progress > 0 && progress < 1) {
                int edge = a + Math.round(w*progress);
                line(edge,b-2,edge,b+3,GOLD);
                line(edge,b+h-3,edge,b+h+2,GOLD);
            }
            return;
        }
        if (index == 0) {
            int cut=a+w/2;
            line(cut,b-2,cut,b+h+1,GOLD);
            label("A",cut+2,b-2,8,GOLD);
            if (h>22) label("A",cut+2,b+h-8,8,GOLD);
            if (detailed && (w>=136 || node==null)) {
                for (int step=0; step<=3; step++) {
                    int sx=a+w*step/3;
                    if (w<136) sx=x+19+(maxWidth-38)*step/3;
                    String mark=step==0?"00":Integer.toString(step*16);
                    String station="STA."+mark;
                    center(station,Math.max(x+font.width(station)/2,sx),bottom+3,DIM);
                }
            }
        }
        boolean measure = !atlas.concept && !atlas.fallback;
        String value = measure ? units(index==0?p.length:p.span) : index==0 ? "L" : "W";
        if (detailed && index==0 && measure && w>160) value+="  /  "+hundredths(p.length/16)+" m";
        int base = bottom+(detailed?18:8);
        hDimension(a,a+w,base,value);
        int vx=a+w+5;
        line(vx,b,vx,b+h,RULE);
        for (int j=1; j<=2; j++) {
            line(vx-j,b+j,vx+j,b+j,RULE);
            line(vx-j,b+h-j,vx+j,b+h-j,RULE);
        }
        if (detailed && measure) fit(units(index==0?p.span:p.height),vx+3,b+h/2-4,right-vx-3,DIM);
    }

    private void hDimension(int a, int b, int y, String text) {
        int middle=(a+b)/2;
        if (b-a>font.width(text)+15) {
            int pad=font.width(text)/2+3;
            line(a,y,middle-pad,y,RULE);
            line(middle+pad,y,b,y,RULE);
            for (int j=1; j<=2; j++) {
                line(a+j,y-j,a+j,y+j,RULE);
                line(b-j,y-j,b-j,y+j,RULE);
            }
        }
        center(text,middle,y-4,DIM);
    }

    private void titleBlock(int x, int y, int right, int bottom) {
        String percent=Math.round(progress*100)+"%";
        int gap = detailed ? 17 : 14, w=right-x-10;
        y=Math.max(y,bottom-(atlas.nuclear ? 7 : 6)*gap-5);
        g.fill(x,y,right,bottom,0xff061b14);
        frame(x,y,right,bottom);
        int row=y+5;
        if (atlas.nuclear) {
            line(x,y,right,y,TechProjection.AMBER);
            label("NUCLEAR / 核威慑",x+5,row,w,TechProjection.AMBER);
            row+=gap;
        }
        label("OKB-07   /   工程蓝图",x+5,row,w,INK);
        line(x,row+10,right,row+10,RULE);
        if (node==null) {
            fit(name,x+5,row+gap,w,PALE);
            fit("ID  /  "+id,x+5,row+gap*2,w,DIM);
            line(x,row+gap*2+10,right,row+gap*2+10,RULE);
            label(atlas.fallback?"模型缺失 · 参考框架":(reference?"参考  /  ":"")+atlas.drawing.faces()+" 面",x+5,row+gap*3,w,reference?GOLD:INK);
            label(station,x+5,row+gap*4,w,DIM);
            label("绘制进度    "+percent,x+5,row+gap*5,w,INK);
            gauge(x,right,bottom);
            return;
        }
        String name=node.name;
        if (atlas.nuclear && name.startsWith("战略") && font.width(name)>w) name=name.substring(2);
        label(name,x+5,row+gap,w,PALE);
        String product = atlas.product.isBlank() ? atlas.source : atlas.product;
        label(atlas.fallback ? "参考框架" : atlas.concept ? "工业概念图" : product,x+5,row+gap*2,w,DIM);
        line(x,row+gap*2+10,right,row+gap*2+10,RULE);
        label("RAD-"+node.id.toUpperCase(Locale.ROOT),x+5,row+gap*3,w,INK);
        String source=atlas.fallback ? "模型缺失" : atlas.concept ? "概念设计" : atlas.drawing.faces()+" 面";
        label(source,x+5,row+gap*4,w,DIM);
        label((node.complete ? "已定型   " : "绘制进度   ")+percent,x+5,row+gap*5,w,node.complete?INK:GOLD);
        gauge(x,right,bottom);
    }

    private void gauge(int x,int right,int bottom) {
        line(x+4,bottom-5,right-4,bottom-5,RULE);
        if (progress>0) line(x+4,bottom-5,x+4+Math.round((right-x-8)*progress),bottom-5,INK);
    }

    private static String units(float n) {
        int tenths=Math.round(n*10);
        return tenths/10+"."+tenths%10+" u";
    }

    private static String hundredths(float n) {
        int v=Math.round(n*100);
        return v/100+"."+(v%100<10?"0":"")+v%100;
    }

    private void line(int x, int y, int x2, int y2, int color) {
        g.fill(x,y,x2+1,y2+1,color);
    }

    private void frame(int x, int y, int x2, int y2) {
        line(x,y,x2,y,RULE); line(x,y2,x2,y2,RULE);
        line(x,y,x,y2,RULE); line(x2,y,x2,y2,RULE);
    }

    private void fit(String text,int x,int y,int width,int color) {
        int size=font.width(text);
        if (size<=width) { label(text,x,y,width,color); return; }
        g.pose().pushPose();
        try {
            g.pose().translate(x,y,0);
            g.pose().scale(width/(float)size,1,1);
            g.drawString(font,text,0,0,color,false);
        } finally { g.pose().popPose(); }
    }

    private void label(String text, int x, int y, int width, int color) {
        if (width>0) g.drawString(font,font.plainSubstrByWidth(text,width),x,y,color,false);
    }

    private void center(String text, int x, int y, int color) {
        g.drawString(font,text,x-font.width(text)/2,y,color,false);
    }
}
