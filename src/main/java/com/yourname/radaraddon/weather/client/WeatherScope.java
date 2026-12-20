package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.weather.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class WeatherScope extends Screen {
    private static final int N=WeatherChart.SIZE;
    private static final int WHITE=0xffdeeff1,MINT=0xff68e1c0,MUTED=0xff8baab8;
    private static final String[] SCALE={"干燥 → 暴雨","弱 → 强对流","0 → 30 m/s","高 → 低云","通透 → 浓雾","平静 → 大浪"};
    private final WeatherSample sample=new WeatherSample();
    private int layer,lead,span=24000,left,top,side,panel;
    private int cx,cz,sea;
    private long tick,day;
    private DynamicTexture texture;
    private ResourceLocation id;
    private boolean dirty=true;
    private final int[] markers=new int[72];
    private int marks;
    private final StormCell cell=new StormCell();
    public WeatherScope(){super(Component.literal("战区气象图"));}
    @SubscribeEvent public static void commands(RegisterClientCommandsEvent event){
        event.getDispatcher().register(net.minecraft.commands.Commands.literal("weatherchart").executes(c->{
            var mc=Minecraft.getInstance();
            mc.tell(()->{
                if(mc.player==null)return;
                if(RegionalWeatherAccess.enabled(mc.level))mc.setScreen(new WeatherScope());
                else mc.player.displayClientMessage(Component.literal("主世界区域天气未启用或尚未同步"),true);
            });
            return 1;
        }));
    }
    private void button(int x,int y,int w,String text,Runnable click){
        addRenderableWidget(Button.builder(Component.literal(text),b->click.run()).bounds(x,y,w,17).build());
    }
    @Override protected void init(){
        side=Math.max(96,Math.min(360,Math.min(height-58,width-163)));
        left=(width-side-140)/2;top=(height-side)/2;panel=left+side+10;
        if(texture==null){
            texture=new DynamicTexture(N,N,false);
            id=minecraft.getTextureManager().register("weather_scope",texture);
        }
        button(panel,top,128,"图层 · 切换",()->{layer=(layer+1)%6;dirty=true;});
        button(panel,top+20,128,"时间 · 切换",()->{lead=(lead+1)%4;dirty=true;});
        button(panel,top+40,128,"范围 · 切换",()->{span=span==48000?6000:span*2;dirty=true;});
        button(panel,top+side+3,128,"关闭",this::onClose);
        dirty=true;
    }
    @Override public void removed(){
        if(texture!=null){minecraft.getTextureManager().release(id);texture=null;}
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void tick(){
        if(minecraft.level==null||!RegionalWeatherAccess.enabled(minecraft.level)){onClose();return;}
        if(minecraft.level.getGameTime()-tick>=40 || minecraft.level.getGameTime()<tick)dirty=true;
    }
    private void rebuild(){
        var l=minecraft.level;
        var p=minecraft.gameRenderer.getMainCamera().getPosition();
        cx=(int)Math.floor(p.x);cz=(int)Math.floor(p.z);sea=l.getSeaLevel();
        tick=l.getGameTime();day=l.getDayTime();
        long when=tick+1200L*WeatherChart.TIMES[lead];
        for(int row=0;row<N;row++)for(int col=0;col<N;col++){
            double x=cx+((col+.5)/N-.5)*span,z=cz+((row+.5)/N-.5)*span;
            RegionalWeatherField.sample(when,0,x,z,sample);
            int c=WeatherChart.color(WeatherChart.intensity(layer,sample,when,x,z,sea+2,sea));
            texture.getPixels().setPixelRGBA(col,row,0xff000000|(c>>16)|(c&0xff00)|((c&255)<<16));
        }
        // Bake vector glyphs into the wind chart. No per-arrow draw calls.
        if(layer==2)for(int row=6;row<N;row+=12)for(int col=6;col<N;col+=12){
            double x=cx+((col+.5)/N-.5)*span,z=cz+((row+.5)/N-.5)*span;
            RegionalWeatherField.sample(when,0,x,z,sample);
            double u=Atmosphere.meanX(when,sea+2,sample),v=Atmosphere.meanZ(when,sea+2,sample);
            double len=Math.hypot(u,v);if(len<1)continue;
            u/=len;v/=len;
            for(int i=-3;i<=3;i++)mark(col+i*u,row+i*v);
            for(int j:new int[]{-1,1})for(int i=1;i<=2;i++)
                mark(col+(3-i)*u-j*i*v,row+(3-i)*v+j*i*u);
        }
        marks=0;
        for(int dz=-span/2;dz<=span/2+6000;dz+=6000)for(int dx=-span/2;dx<=span/2+6000;dx+=6000){
            cell.locate(when,0,cx+dx,cz+dz);
            double fx=(cell.x-cx)/span+.5,fz=(cell.z-cz)/span+.5;
            if(cell.power<.42||fx<0||fz<0||fx>=1||fz>=1||marks>=markers.length)continue;
            int px=(int)Math.round(fx*side),pz=(int)Math.round(fz*side);
            boolean known=false;
            for(int i=0;i<marks;i+=2)if(Math.abs(markers[i]-px)+Math.abs(markers[i+1]-pz)<3)known=true;
            if(!known){markers[marks++]=px;markers[marks++]=pz;}
        }
        texture.upload();dirty=false;
    }
    private void mark(double u,double v){
        texture.getPixels().setPixelRGBA((int)Math.round(u),(int)Math.round(v),0xffedffff);
    }
    private void text(GuiGraphics g,String s,int x,int y,int color){g.drawString(font,s,x,y,color,false);}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        if(minecraft.level==null || texture==null)return;
        if(dirty)rebuild();
        g.fill(0,0,width,height,0xe308111a);
        g.fill(left-6,top-23,panel+134,top+side+24,0xf4132631);
        text(g,"战 区 气 象    /    "+WeatherChart.LAYERS[layer]+"    "+(lead==0?"现在":"+"+WeatherChart.TIMES[lead]+" 分钟"),left,top-16,MINT);
        text(g,"北 ↑    "+span/1000+" km",panel,top-16,WHITE);
        g.blit(id,left,top,side,side,0,0,N,N,N,N);
        for(int i=1;i<6;i++){
            int d=side*i/6;
            g.fill(left+d,top,left+d+1,top+side,0x2fffffff);
            g.fill(left,top+d,left+side,top+d+1,0x2fffffff);
        }
        for(int i=0;i<marks;i+=2){
            int px=left+markers[i],pz=top+markers[i+1];
            g.renderOutline(px-4,pz-4,9,9,0xff311627);
            g.renderOutline(px-3,pz-3,7,7,0xffffdf97);
        }
        if(marks>0)text(g,"□ 云柱",panel+86,top-16,0xffffdf97);
        boolean hover=mx>=left && mx<left+side && my>=top && my<top+side;
        int x=hover?cx+(int)((mx-left-side*.5)*span/side):cx;
        int z=hover?cz+(int)((my-top-side*.5)*span/side):cz;
        int a=left+side/2,b=top+side/2;
        g.fill(a-4,b,a+5,b+1,WHITE);g.fill(a,b-4,a+1,b+5,WHITE);
        if(hover)g.renderOutline(mx-3,my-3,7,7,0xffffdd77);
        long offset=1200L*WeatherChart.TIMES[lead],t=tick+offset;
        RegionalWeatherField.sample(t,0,x,z,sample);
        double u=Atmosphere.meanX(t,sea+2,sample),v=Atmosphere.meanZ(t,sea+2,sample);
        int heading=Math.floorMod((int)Math.round(Math.toDegrees(Math.atan2(u,-v))),360);
        int r=top+65;
        String[] lines={hover?"游标  /  海平面估算":"本地  /  海平面估算","X "+x+"   Z "+z,
            Atmosphere.name(sample,day+offset,sea,sea)+"    "+(int)Math.round(Atmosphere.temperature(sample,day+offset,sea,sea))+" °C",
             "风吹向 "+heading+"°   "+Math.round(Math.hypot(u,v))+" m/s",
            "气压   "+Math.round(Atmosphere.pressure(sample))+" hPa",
            sample.coverage<.22 && sample.rain<.01?"少云":"云底   Y "+Math.round(sample.cloudBase),
            "视程   "+Math.round(Atmosphere.visibility(sample,sea,sea))+" m",
            "降水   "+Math.round(100*sample.rain)+"%    雷暴 "+Math.round(100*sample.storm)+"%",
             "浪势   "+Math.round(6*Atmosphere.swell(t,x,z,sample))+" / 6"};
        for(int i=0;i<lines.length && r+10<=top+side;i++,r+=12)
            text(g,lines[i],panel,r,i==0?MUTED:i==2?MINT:WHITE);
        int bar=side-78;
        for(int i=0;i<bar;i++)g.fill(left+i,top+side+7,left+i+1,top+side+14,0xff000000|WeatherChart.color(i/(double)bar));
        text(g,SCALE[layer],left+bar+5,top+side+6,WHITE);
        super.render(g,mx,my,partial);
    }
}
