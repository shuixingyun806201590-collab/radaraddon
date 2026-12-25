package com.yourname.radaraddon.client.screen;

import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.Mth;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** One pending action, consumed on natural completion or skip, cancelled on closing. */
final class HallCutscenePlayer {
    private final Set<String> seen=new HashSet<>();
    private final Path history;
    private List<HallCutsceneStep> frames=List.of();
    private String id;
    private int length;
    private long start;
    private int lastSound=-1;
    private Runnable action;
    private boolean quick;

    HallCutscenePlayer() {
        Minecraft mc=Minecraft.getInstance();
        history=mc.gameDirectory.toPath().resolve("config/radaraddon/channel07-"+mc.getUser().getProfileId()+".txt");
        try {
            if(Files.isRegularFile(history)) seen.addAll(Files.readAllLines(history));
        } catch(IOException ex) {
            LogUtils.getLogger().warn("Could not read CHANNEL 07 playback history",ex);
        }
    }

    boolean playing() { return action!=null; }
    boolean seen(String key) { return seen.contains(key); }

    void play(String key,Runnable onEnd) {
        if(playing()) return;
        var script=new ResourceLocation("radaraddon","hall_cutscenes/"+key+".json");
        var list=new ArrayList<HallCutsceneStep>();
        try(var reader=Minecraft.getInstance().getResourceManager().openAsReader(script)) {
            for(var entry:GsonHelper.parseArray(reader)) {
                list.add(HallCutsceneStep.read(entry.getAsJsonObject()));
                if(list.size()>=32) break;
            }
        } catch(IOException | RuntimeException ex) {
            LogUtils.getLogger().warn("Skipping unreadable CHANNEL 07 script {}",script,ex);
            list.clear();
        }
        if(list.isEmpty()) { onEnd.run(); return; }
        id=key;
        quick=seen(key);
        frames=quick ? List.of(list.get(list.size()-1)) : list;
        length=quick ? 350 : frames.stream().mapToInt(HallCutsceneStep::ms).sum();
        start=Util.getMillis();
        lastSound=-1;
        action=onEnd;
    }

    void cancel() { action=null; frames=List.of(); }
    void finish() {
        if(!playing()) return;
        Runnable next=action;
        cancel();
        if(seen.add(id)) {
            try {
                Files.createDirectories(history.getParent());
                Files.write(history,seen);
            } catch(IOException ex) {
                LogUtils.getLogger().warn("Could not save CHANNEL 07 playback history",ex);
            }
        }
        next.run();
    }

    void tick() {
        if(playing() && Util.getMillis()-start>=length) finish();
    }

    void render(GuiGraphics g,HallCanvas canvas,long now,int ink) {
        int elapsed=(int)Math.max(0,Math.min(length-1,now-start)), i=0;
        while(i+1<frames.size() && elapsed>=frames.get(i).ms()) elapsed-=frames.get(i++).ms();
        HallCutsceneStep step=frames.get(i);
        if(i!=lastSound) {
            lastSound=i;
            if(!step.sound().isEmpty()) {
                var event=ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("minecraft",step.sound()));
                if(event!=null) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event,1.18f,.28f));
            }
        }
        int duration=quick ? length : step.ms();
        float p=Mth.clamp(elapsed/(float)duration,0,1);
        float zoom=1+(step.zoom()-1)*p*p*(3-2*p);
        HallDeskArt.frame(g,canvas,step.frame(),zoom,step.u(),step.v(),ink,1);
        // Fade through a dark CRT sweep. Keep the previous caption through the following insert.
        int fade=(int)(180*Math.max(0,1-Math.min(elapsed,duration-elapsed)/80f));
        if(fade>0) g.fill(canvas.x(),canvas.y(),canvas.x(1),canvas.y(1),(fade<<24)|0x04100c);
        int age=elapsed;
        if(step.text().isEmpty() && i>0) { age+=frames.get(i-1).ms(); step=frames.get(i-1); }
        if(!quick && !step.text().isEmpty()) {
            var font=Minecraft.getInstance().font;
            int chars=Math.min(step.text().length(),1+age*step.text().length()/Math.min(650,step.ms()*2/3));
            var lines=font.split(Component.literal(step.text().substring(0,chars)),canvas.w()-48);
            int x=canvas.x()+10, y=canvas.y(1)-22-lines.size()*11;
            g.fill(x,y,canvas.x(1)-10,canvas.y(1)-10,0xe403100d);
            g.fill(x,y,x+2,canvas.y(1)-10,ink);
            for(var line:lines) { g.drawString(font,line,x+10,y+6,0xffe3fef1,false); y+=11; }
        }
    }
}
