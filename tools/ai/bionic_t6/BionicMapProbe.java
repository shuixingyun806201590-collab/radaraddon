package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.BionicProbe;
import com.yourname.radaraddon.client.worldmap.WorldMapView;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.*;

public final class BionicMapProbe {
    public static void draw(GuiGraphics gfx) {
        var city=new CompoundTag();
        city.putInt("id",0);city.putLong("site",BionicProbe.site);city.putString("name","仿生驻防");
        city.putInt("extent",32);
        var list=new ListTag();list.add(city);
        var atlas=new CompoundTag();atlas.put("cities",list);
        var payload=new CompoundTag();payload.put("atlas",atlas);OperationView.receive(payload);
        var v=new WorldMapView();v.center(0,0);v.pxPerBlock=1;
        new OperationView(v,810,40,300,180).towns(gfx,0,true);
    }
}
