package com.yourname.radaraddon.testflight.craft.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.client.screen.EcsButton;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Edits a private draft. The lamps always show the seat's actual outputs. */
public final class SeatWireScreen extends Screen {
    private static final int MINT=0xff71efbf, TEXT=0xffe1f8ef, DIM=0xff91b9ac, AMBER=0xffffc66b;
    private static final int EDGE=0xff31574e, WELL=0xff04100e;
    private final SeatWireSave save;
    private final int[] keys;
    private final String[] notes;
    private final EcsButton[] binds=new EcsButton[4], modes=new EcsButton[4], clears=new EcsButton[4];
    private final EditBox[] fields=new EditBox[4];
    private final String[] shared=new String[4];
    private int toggles, lamps, recording=-1, conflict=-1;
    private int x,y,w,h,row,bindX,modeX,noteX,lightX;
    private boolean specialDown;

    public SeatWireScreen(int[] keys,int toggleMask,String[] notes,int signals,SeatWireSave save) {
        super(Component.literal("飞行座椅  /  线控设置"));
        this.keys=keys.clone();
        this.notes=notes.clone();
        this.save=save;
        toggles=toggleMask & 15;
        signals(signals);
    }

    public void signals(int mask) { lamps=mask & 15; }

    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        w=Math.min(468,width-12);
        row=Math.max(22,Math.min(34,(height-112)/4));
        h=100+row*4;
        x=(width-w)/2;
        y=(height-h)/2;
        int keyWidth=Math.max(48,Math.min(90,(w-72)/4));
        bindX=x+40;
        modeX=bindX+keyWidth+34;
        noteX=modeX+72;
        lightX=x+w-40;
        for (int i=0;i<4;i++) {
            int index=i, top=rowY(i);
            binds[i]=button(bindX,top,keyWidth,"",()->{
                recording=index;
                conflict=-1;
                specialDown=specialKey()!=-1;
                refresh(index);
            });
            clears[i]=button(bindX+keyWidth+4,top,26,"清除",()->{
                keys[index]=-1;
                refresh(index);
            });
            modes[i]=button(modeX,top,68,"",()->{
                toggles^=1<<index;
                refresh(index);
            });
            EditBox box=new EditBox(font,noteX+4,top+6,lightX-noteX-12,10,Component.literal("通道 "+(i+1)+" 备注"));
            box.setBordered(false);
            box.setTextColor(TEXT);
            box.setMaxLength(16);
            box.setValue(notes[i]);
            box.setResponder(value->notes[index]=value);
            fields[i]=addRenderableWidget(box);
            refresh(i);
        }
        button(x+w-130,y+h-30,52,"取消",this::onClose);
        button(x+w-72,y+h-30,62,"保存",()->{
            save.apply(keys.clone(),toggles,notes.clone());
            onClose();
        }).selected=true;
    }

    private EcsButton button(int left,int top,int width,String label,Runnable action) {
        return addRenderableWidget(new EcsButton(left,top,width,label,b->action.run()).accent(MINT));
    }

    private int rowY(int i) { return y+46+i*row+(row-20)/2; }

    private void refresh(int i) {
        boolean toggle=(toggles & 1<<i)!=0;
        modes[i].setMessage(Component.literal(toggle ? "切换 TOGGLE" : "按住 HOLD"));
        modes[i].selected=toggle;
        modes[i].accent(0xff75caff);
        clears[i].active=keys[i]!=-1;
        String label="未绑定";
        shared[i]=null;
        if (keys[i]!=-1) {
            InputConstants.Key key=keys[i]<-1 ? InputConstants.Type.MOUSE.getOrCreate(-2-keys[i])
                    : InputConstants.Type.KEYSYM.getOrCreate(keys[i]);
            label=key.getDisplayName().getString();
            for (KeyMapping mapping:minecraft.options.keyMappings) {
                if (mapping.getKey().equals(key)) {
                    shared[i]=Component.translatable(mapping.getName()).getString();
                    break;
                }
            }
        }
        boolean waiting=i==recording;
        binds[i].selected=waiting;
        binds[i].accent(waiting || shared[i]!=null ? AMBER : MINT);
        binds[i].setMessage(Component.literal(waiting ? "请按键" : label));
        binds[i].setTooltip(waiting || font.width(label)<=binds[i].getWidth()-6 ? null : Tooltip.create(Component.literal(label)));
    }

    private void capture(int key) {
        for (int i=0;i<4;i++) {
            if (i!=recording && keys[i]==key) {
                conflict=i;
                return;
            }
        }
        keys[recording]=key;
        stopRecording();
    }

    private void stopRecording() {
        int index=recording;
        recording=conflict=-1;
        setFocused(null);
        refresh(index);
    }

    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if (recording<0) return super.keyPressed(key,scan,modifiers);
        if (key==GLFW.GLFW_KEY_ESCAPE) stopRecording();
        else if (key>=GLFW.GLFW_KEY_SPACE && key<=GLFW.GLFW_KEY_LAST) capture(key);
        return true;
    }

    @Override public boolean mouseClicked(double mx,double my,int button) {
        if (recording>=0) {
            if (button>=0 && button<=GLFW.GLFW_MOUSE_BUTTON_LAST) capture(-2-button);
            return true;
        }
        // Extend the borderless edit box hit area to the whole recessed field.
        if (button==0 && mx>=noteX && mx<lightX-4) {
            for (EditBox field:fields) {
                if (my>=field.getY()-6 && my<field.getY()+14) {
                    setFocused(field);
                    field.onClick(mx,my);
                    return true;
                }
            }
        }
        return super.mouseClicked(mx,my,button);
    }

    // KeyboardHandler consumes screenshot and fullscreen presses before dispatching to Screen.
    private int specialKey() {
        int full=pressed(minecraft.options.keyFullscreen);
        return full<0 ? pressed(minecraft.options.keyScreenshot) : full;
    }

    private int pressed(KeyMapping mapping) {
        InputConstants.Key key=mapping.getKey();
        return key.getType()==InputConstants.Type.KEYSYM && key.getValue()>=GLFW.GLFW_KEY_SPACE
                && key.getValue()!=GLFW.GLFW_KEY_ESCAPE
                && InputConstants.isKeyDown(minecraft.getWindow().getWindow(),key.getValue()) ? key.getValue() : -1;
    }

    @Override public void tick() {
        for (EditBox field:fields) field.tick();
        if (recording>=0) {
            int key=specialKey();
            if (!specialDown && key!=-1) capture(key);
            specialDown=key!=-1;
        }
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        g.fill(0,0,width,height,0x99010809);
        g.fill(x+3,y+3,x+w+3,y+h+3,0x80000000);
        g.fill(x,y,x+w,y+h,EDGE);
        g.fill(x+1,y+1,x+w-1,y+h-1,0xff091917);
        g.fill(x+1,y+1,x+w-1,y+26,0xff122d27);
        g.fill(x,y,x+38,y+2,MINT);
        // Stepped signal trace beside the title.
        g.fill(x+9,y+16,x+15,y+18,MINT);
        g.fill(x+14,y+10,x+16,y+18,MINT);
        g.fill(x+15,y+10,x+21,y+12,MINT);
        g.fill(x+20,y+10,x+22,y+18,MINT);
        g.fill(x+21,y+16,x+27,y+18,MINT);
        g.drawString(font,title,x+34,y+10,TEXT,false);
        String count="信号接通  "+Integer.bitCount(lamps)+" / 4";
        g.drawString(font,count,x+w-11-font.width(count),y+10,MINT,false);
        header(g,"通道",x+10);
        header(g,"按键 / 鼠标",bindX);
        header(g,"触发方式",modeX);
        header(g,"备注",noteX);
        header(g,"信号",lightX+4);
        String hint="点击按键录制，保存后生效";
        int color=DIM;
        for (int i=0;i<4;i++) {
            int top=rowY(i);
            boolean live=(lamps & 1<<i)!=0;
            int ink=live ? MINT : DIM;
            boolean hover=my>=top-1 && my<top+21 && mx>=x+5 && mx<x+w-5;
            g.fill(x+5,top-1,x+w-5,top+21,hover ? 0xff193931 : 0xff0e251f);
            g.fill(x+5,top-1,x+7,top+21,i==recording || i==conflict ? AMBER : live ? MINT : EDGE);
            g.drawString(font,"0"+(i+1),x+15,top+6,TEXT,false);
            g.fill(noteX,top,lightX-4,top+20,WELL);
            g.fill(noteX,top+19,lightX-4,top+20,fields[i].isFocused() ? MINT : EDGE);
            if (notes[i].isEmpty() && !fields[i].isFocused()) g.drawString(font,"可选",noteX+4,top+6,0xff60877b,false);
            g.fill(lightX+4,top+5,lightX+14,top+15,live ? 0xff245f48 : EDGE);
            g.fill(lightX+6,top+7,lightX+12,top+13,live ? MINT : WELL);
            g.drawString(font,live ? "通" : "断",lightX+18,top+6,ink,false);
            if (fields[i].isFocused()) hint="备注  "+notes[i].length()+" / 16";
            if (hover && mx>=modeX && mx<noteX) {
                hint=modes[i].selected ? "每按一次切换通断" : "按住时接通，松开即断开";
            } else if (shared[i]!=null && (binds[i].isFocused() || hover && mx>=bindX && mx<modeX)) {
                hint="共用按键  /  "+shared[i];
                color=AMBER;
            }
        }
        if (recording>=0) {
            color=AMBER;
            hint=conflict>=0 ? "通道 "+(conflict+1)+" 已占用，换键或 Esc 退出" : "按键或点击鼠标，Esc 取消录制";
        }
        g.drawString(font,font.plainSubstrByWidth(hint,w-20),x+10,y+h-46,color,false);
        g.fill(x+10,y+h-35,x+w-10,y+h-34,EDGE);
        g.drawString(font,"飞行座椅  /  04 CH",x+10,y+h-24,DIM,false);
        super.render(g,mx,my,partial);
        for (var child:children()) {
            if (child instanceof EcsButton button && button.isFocused())
                g.fill(button.getX(),button.getY()+19,button.getX()+button.getWidth(),button.getY()+20,MINT);
        }
    }

    private void header(GuiGraphics g,String text,int left) {
        g.drawString(font,text,left,y+32,DIM,false);
    }
}
