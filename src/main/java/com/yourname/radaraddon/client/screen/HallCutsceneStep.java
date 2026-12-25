package com.yourname.radaraddon.client.screen;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.Mth;

record HallCutsceneStep(ResourceLocation frame,int ms,float zoom,float u,float v,String text,String sound) {
    static HallCutsceneStep read(JsonObject obj) {
        String image=GsonHelper.getAsString(obj,"image");
        String sound=GsonHelper.getAsString(obj,"sound","");
        if(!sound.matches("[a-z0-9_.-]*")) sound="";
        if(!image.matches("[a-z0-9_]+")) throw new IllegalArgumentException("Invalid CHANNEL 07 frame");
        return new HallCutsceneStep(new ResourceLocation("radaraddon","textures/gui/hall/"+image+".png"),
                Mth.clamp(GsonHelper.getAsInt(obj,"ms"),100,15000),
                Mth.clamp(GsonHelper.getAsFloat(obj,"zoom",1.05f),1,1.5f),
                Mth.clamp(GsonHelper.getAsFloat(obj,"u",.5f),0,1),
                Mth.clamp(GsonHelper.getAsFloat(obj,"v",.5f),0,1),
                GsonHelper.getAsString(obj,"text",""),sound);
    }
}
