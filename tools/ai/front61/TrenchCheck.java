package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.FrontSector;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;

/** Exercise the actual Brigadier node and the isolated saved data on the mapped classpath. */
public final class TrenchCheck {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var node=TrenchTest.node().build();
        assert node.getName().equals("trench") && node.getCommand()!=null;
        for(var name:new String[]{"1","2","3","4","battle","clear"})
            assert node.getChild(name).getCommand()!=null;
        for(int i=0;i<256;i++){
            var e=TrenchField.edge(-31+i,333,(i&1)==0,(i&2)==0?-1:1,i);
            var section=FrontSector.at(e,e.lo()+96);
            assert section.strength(50)==50;
            int a=section.tanks(true,1), b=section.tanks(false,1);
            assert a>0 && b>0 && a+b<=3;
            var tag=new CompoundTag();
            tag.putUUID("owner",java.util.UUID.randomUUID());
            tag.put("field",new TrenchField(e,4).save());
            tag.putBoolean("battle",true);
            var saved=TrenchTest.load(tag).save(new CompoundTag());
            assert saved.getBoolean("battle") && saved.getUUID("owner").equals(tag.getUUID("owner"));
            assert TrenchField.load(saved.getCompound("field")).edge.equals(e);
        }
        System.out.println("TrenchCheck PASS six commands, status, 256 fields and forced matchups");
    }
}
