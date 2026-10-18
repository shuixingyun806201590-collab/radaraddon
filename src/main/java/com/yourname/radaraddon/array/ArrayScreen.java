package com.yourname.radaraddon.array;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import java.util.Locale;

/** Direct numeric editing, with clipboard copying and one-degree angle entry. */
public final class ArrayScreen extends Screen {
    private final BlockPos pos;
    private final ArrayPose initial;
    private final boolean patriot;
    private final boolean core;
    private boolean deployed;
    private final EditBox[] fields=new EditBox[10];
    private static final String[] KEYS={"yaw","pitch","roll","x","y","z","width","height","head_yaw","head_pitch"};
    private int left,top;
    private Component message=Component.empty();
    public ArrayScreen(BlockPos p,ArrayPart part,boolean patriot){super(Component.translatable("array.radaraddon.title"));pos=p.immutable();initial=part.pose();deployed=part.deployed();this.patriot=patriot;core=part instanceof ArrayCoreEntity;}
    @Override protected void init(){
        left=(width-310)/2;top=Math.max(5,(height-234)/2);
        for(int i=0;i<10;i++){
            int col=i%2,row=i/2;
            fields[i]=new EditBox(font,left+80+col*150,top+32+row*20,65,18,Component.translatable("array.radaraddon."+KEYS[i]));
            fields[i].setMaxLength(12);if(i<8||patriot)addRenderableWidget(fields[i]);
        }
        fill(initial);
        addRenderableWidget(Button.builder(Component.translatable("array.radaraddon.copy"),b->{ArrayPose p=read();if(p!=null){minecraft.keyboardHandler.setClipboard(serialize(p));message=Component.translatable("array.radaraddon.copied");}}).bounds(left+8,top+141,68,20).build());
        addRenderableWidget(Button.builder(Component.translatable("array.radaraddon.paste"),b->paste()).bounds(left+82,top+141,68,20).build());
        addRenderableWidget(Button.builder(Component.translatable("array.radaraddon.reset"),b->fill(ArrayPose.DEFAULT)).bounds(left+156,top+141,68,20).build());
        Button toggle=Button.builder(stateLabel(),b->{deployed=!deployed;b.setMessage(stateLabel());}).bounds(left+230,top+141,72,20).build();toggle.active=core;addRenderableWidget(toggle);
        addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->apply()).bounds(left+158,top+207,144,20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"),b->onClose()).bounds(left+8,top+207,142,20).build());
    }
    private Component stateLabel(){return Component.translatable("array.radaraddon."+(patriot?(deployed?"deployed":"folded"):(deployed?"enabled":"disabled")));}
    private static String serialize(ArrayPose p){return String.format(Locale.ROOT,"%.3f %.3f %.3f %.4f %.4f %.4f %.4f %.4f %.3f %.3f",p.yaw(),p.pitch(),p.roll(),p.x(),p.y(),p.z(),p.width(),p.height(),p.headYaw(),p.headPitch());}
    private void fill(ArrayPose p){String[] values=serialize(p).split(" ");for(int i=0;i<10;i++)fields[i].setValue(values[i]);}
    private ArrayPose read(){
        try{
            float[] v=new float[10];for(int i=0;i<10;i++)v[i]=Float.parseFloat(fields[i].getValue());
            ArrayPose p=new ArrayPose(v[0],v[1],v[2],v[3],v[4],v[5],v[6],v[7],v[8],v[9]);
            if(p.valid())return p;
        }catch(NumberFormatException ignored){}
        message=Component.translatable("array.radaraddon.invalid");return null;
    }
    private void paste(){
        String value=minecraft.keyboardHandler.getClipboard();if(value.length()>200){message=Component.translatable("array.radaraddon.invalid");return;}
        String[] tokens=value.trim().split("\\s+");
        if(tokens.length!=10){message=Component.translatable("array.radaraddon.invalid");return;}
        String[] old=new String[10];for(int i=0;i<10;i++){old[i]=fields[i].getValue();fields[i].setValue(tokens[i]);}
        if(read()==null)for(int i=0;i<10;i++)fields[i].setValue(old[i]);
    }
    private void apply(){ArrayPose p=read();if(p==null||minecraft.level==null)return;ArrayNetwork.CHANNEL.sendToServer(new ArrayEditPacket(minecraft.level.dimension().location(),pos,p,deployed));onClose();}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        renderBackground(g);g.fill(left,top,left+310,top+234,0xee17212a);g.drawCenteredString(font,title,left+155,top+10,0xe5e7d8);
        for(int i=0;i<(patriot?10:8);i++)g.drawString(font,Component.translatable("array.radaraddon."+KEYS[i]),left+8+(i%2)*150,top+37+(i/2)*20,0xc5cccb,false);
        g.drawString(font,Component.translatable("array.radaraddon.limits"),left+8,top+168,0x9baeb4,false);
        g.drawString(font,Component.translatable("array.radaraddon.bind_hint"),left+8,top+181,0x9baeb4,false);
        g.drawString(font,message,left+8,top+194,0xffbd86,false);super.render(g,mx,my,partial);
    }
    @Override public boolean isPauseScreen(){return false;}
}
