package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.CampaignSite;
import com.yourname.radaraddon.campaign.OperationGeometry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/** Mapped client projection checks with ordinary snapshot NBT, no world or server required. */
public final class HallDeskIntelChecks {
    private static int count;
    private static void check(boolean pass) {
        if (!pass) throw new AssertionError("desk intel " + (count + 1));
        count++;
    }
    private static CompoundTag row(CompoundTag root, String name) {
        var list=root.getList(name,10);
        var item=new CompoundTag();
        list.add(item);
        root.put(name,list);
        return item;
    }
    private static boolean within(float p) { return p>=0 && p<=1; }
    public static void main(String[] args) {
        var intel=new CompoundTag();
        var atlas=new CompoundTag();
        var result=HallDeskIntel.read(intel,atlas,false);
        check(result.total()==0 && result.held()==0 && result.contours().isEmpty());
        check(result.focusU()<0 && result.focusV()<0);
        var region=row(intel,"regions");
        var live=new int[16*3];
        atlas.putInt("expected",16);
        CompoundTag capital=null;
        for (int i=0;i<16;i++) {
            var city=row(atlas,"cities");
            city.putInt("id",i);
            city.putInt("x",live[3*i]=i*100-700);
            city.putInt("z",live[3*i+1]=700-i*100);
            live[3*i+2]=i==15 ? 0 : 1;
            city.putBoolean("held",i!=15);
            city.putBoolean("capital",i==15);
            city.putBoolean("locked",i==15);
            capital=city;
        }
        region.putIntArray("districtSites",live);
        check(!HallDeskIntel.read(intel,atlas,false).capitalReady());
        capital.putBoolean("locked",false);
        result=HallDeskIntel.read(intel,atlas,false);
        check(result.capitalReady() && result.held()==15 && result.total()==16);
        check(result.flags().get(15).capital() && !result.flags().get(15).held());
        check(result.flags().get(0).held() && result.flags().get(0).x()==-700);
        check(result.flags().get(0).u()<result.flags().get(15).u());
        check(result.flags().get(0).v()>result.flags().get(15).v());
        check(HallDeskIntel.read(new CompoundTag(),atlas,false).total()==16);
        var siege=new CompoundTag();
        intel.put("siege",siege);
        siege.putInt("town",15);
        siege.putBoolean("capital",true);
        result=HallDeskIntel.read(intel,atlas,false);
        check(result.capitalSiege() && !result.counterattack());
        check(result.flags().get(15).u()==result.focusU() && result.flags().get(15).v()==result.focusV());
        siege.putInt("defenseLeft",123);
        result=HallDeskIntel.read(intel,atlas,false);
        check(result.counterattack() && result.alert()==2);
        var previous=intel.copy();
        intel.remove("siege");
        check(!HallDeskIntel.lost(previous,intel));
        live[2]=0;
        region.putIntArray("districtSites",live);
        check(HallDeskIntel.lost(previous,intel));
        result=HallDeskIntel.read(intel,atlas,true);
        check(result.justLost() && !result.capitalReady() && result.held()==14 && result.alert()==2);
        check(!result.enemyBuff() && !result.offlinePlanFull() && !result.buffExpiring());
        var site=row(intel,"sites");
        site.putInt("id",2);
        site.putInt("state",CampaignSite.CONTESTED);
        site.putInt("phase",CampaignSite.SIDE);
        previous=intel.copy();
        site.putInt("phase",CampaignSite.REPAIR);
        check(HallDeskIntel.lost(previous,intel));
        check(!HallDeskIntel.lost(new CompoundTag(),intel));
        check(!HallDeskIntel.lost(intel,intel.copy()));
        int n=OperationGeometry.RELIEF;
        byte[] bands=new byte[n*n];
        for (int y=0;y<n;y++) for(int x=0;x<n;x++)
            bands[y*n+x]=(byte)(x<n/2 ? 1 : x<3*n/4 ? 2 : 4);
        CompoundTag relief=new CompoundTag();
        relief.putDouble("x",-1000);
        relief.putDouble("z",-1000);
        relief.putDouble("w",2000);
        relief.putDouble("h",2000);
        relief.putByteArray("image",bands);
        atlas.put("relief",relief);
        result=HallDeskIntel.read(intel,atlas,false);
        check(result.contours().stream().anyMatch(HallContour::coast));
        check(result.contours().stream().anyMatch(c->!c.coast()));
        check(result.contours().stream().allMatch(c->within(c.u1()) && within(c.u2()) && within(c.v1()) && within(c.v2())));
        check(result.contours().stream().filter(HallContour::coast).allMatch(c->Math.abs(c.u1()-.5)<.03));
        new java.util.Random(7).nextBytes(bands);
        relief.putByteArray("image",bands);
        check(HallDeskIntel.read(intel,atlas,false).contours().size()<=144);
        atlas.remove("relief");
        var polygons=new ListTag();
        polygons.add(new net.minecraft.nbt.IntArrayTag(new int[]{0,0,10,10,10,0}));
        atlas.put("regions",polygons);
        check(HallDeskIntel.read(intel,atlas,false).contours().size()==3);
        region.putIntArray("districtSites",new int[0]);
        check(HallDeskIntel.read(intel,atlas,false).flags().isEmpty());
        System.out.println(count+" desk intel checks passed");
    }
}
