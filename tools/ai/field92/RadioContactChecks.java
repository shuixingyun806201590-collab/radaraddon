package com.yourname.radaraddon.client.worldmap;

import net.minecraft.nbt.CompoundTag;

public final class RadioContactChecks {
    static int n;
    static void check(boolean ok){if(!ok)throw new AssertionError("radio step "+n);n++;}
    public static void main(String[] args){
        var layer=new RadioContacts();
        check(layer.hit(0,0,true)<0);
        check(RadioContacts.priority(1)>RadioContacts.priority(0));
        for(int frame=0;frame<120;frame++){
            layer.clear();
            layer.add(42,54,-260,83,1,false);
            for(int i=1;i<64;i++)layer.add(42+i%15,54+i%8,-260+i,83+i,0,i>4 && frame%2==0);
            check(layer.size==1 && layer.live==1);
            check(layer.count(0)==(frame%2==0?5:64));
            check(layer.glyph(0).equals("坦") && layer.hover(0).contains("步兵×") && !layer.hover(0).contains("?"));
            check(layer.hit(42,54,false)==0 && layer.hit(53,49,false)==0);
            check(layer.worldX(0)==-260 && layer.worldZ(0)==83);
        }
        layer.clear();
        for(int i=0;i<64;i++)layer.add(45+i*32,55,i*180,34,i%5,false);
        check(layer.size==64 && layer.live==64);
        for(int i=0;i<64;i++)check(layer.hit(45+i*32,55,false)==i);
        layer.clear();
        layer.add(40,32,800,640,99,true);
        layer.add(50,32,850,640,1,true);
        check(layer.size==1 && layer.live==0 && layer.hit(40,32,false)<0);
        check(layer.hit(40,32,true)==0 && layer.hover(0).startsWith("最后目击"));
        layer.clear();
        check(layer.hit(40,32,true)<0);
        var u=new CompoundTag();
        u.putString("state","压制 · 49 HP · 交战");u.putString("detail",u.getString("state"));
        u.putString("activity","远距 · 交战 · 压制");
        check(RadioContacts.remoteStatus(u).equals("受压 · 交战"));
        check(RadioContacts.describe(u).equals("远距 · 交战 · 压制 · 49 HP"));
        u.putString("activity","远距 · 驻守 · 平静");
        check(RadioContacts.remoteStatus(u).equals("驻守"));
        u.putString("activity","近战");
        check(RadioContacts.remoteStatus(u).isBlank());
        System.out.println("Radio map PASS "+n+" checks");
    }
}
