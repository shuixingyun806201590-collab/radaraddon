package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.siege.*;
import java.util.*;
import net.minecraft.nbt.CompoundTag;

/** Mapped offline checks, no game saves or game startup. */
public final class FieldChecks {
    static int cases;
    static void check(boolean b,String message){cases++;if(!b)throw new AssertionError(message);}
    static BitSet reference(int w,int h,BitSet set,BitSet seeds){
        var mask=(BitSet)set.clone();mask.and(seeds);
        for(int pass=0;pass<w*h;pass++){
            int count=mask.cardinality();
            for(int i=set.nextSetBit(0);i>=0;i=set.nextSetBit(i+1)){
                if(mask.get(i))continue;
                for(int j=mask.nextSetBit(0);j>=0;j=mask.nextSetBit(j+1)){
                    if(Math.abs(j/w-i/w)+Math.abs(j%w-i%w)==1){mask.set(i);break;}
                }
            }
            if(count==mask.cardinality())break;
        }
        return mask;
    }
    static ProvinceGrid province(){
        CampaignRegion r=new CampaignRegion();
        r.x=new double[]{-320,320,320,-320};r.z=new double[]{-160,-160,160,160};
        return new ProvinceGrid(r,null,new int[]{0,-208,16,64,4,208,16,64},42);
    }
    static void map(){
        Random dice=new Random(92);
        for(int i=0;i<4096;i++){
            int w=1+dice.nextInt(12),h=1+dice.nextInt(12);
            var mask=new BitSet();var seeds=new BitSet();
            for(int k=0;k<w*h;k++){if(dice.nextInt(3)>0)mask.set(k);if(dice.nextInt(8)==0)seeds.set(k);}
            check(ControlGrid.connected(mask,seeds,w,h).equals(reference(w,h,mask,seeds)),"connectivity "+i);
        }
        var g=province();g.cities(1L);
        check(g.controls(-208,16)&&!g.controls(-32,16),"only town");
        check(!g.path(4,208,16,64),"adjacent district is not ground access");
        for(int px=-208;px<144;px+=32)g.set(g.index(px,16),true);
        check(g.path(4,208,16,64),"road reaches edge");
        g.set(g.index(16,16),false);check(!g.path(4,208,16,64)&&g.controls(112,16),"cut off without erase");
        g.set(g.index(16,16),true);check(g.path(4,208,16,64),"reconnect");
        var legacy=new BitSet();legacy.set(0);g=province();
        g.node(320,16,4);check(g.set(g.index(320,16),true),"coastal node on water cell");
        g.restore(new CompoundTag(),legacy);g.cities(1);
        check(g.controls(-16,16)&&!g.controls(16,16),"inherit province once");
        g.set(g.index(-16,16),false);
        var previous=g.snapshot().copy();g=province();g.restore(previous,new BitSet());g.cities(1);
        check(!g.controls(-16,16)&&g.controls(-16,48),"retake survives reload");
        g.cities(1L|1L<<4);check(g.controls(208,16)&&!g.controls(16,16),"new capture restricted");
        g.cities(1);check(!g.controls(208,16)&&g.controls(-208,16),"counterattack");
        check(!ControlGrid.liberated(true,true,899,1000),"below");
        check(ControlGrid.liberated(true,true,900,1000),"exact");
        check(!ControlGrid.liberated(true,false,999,1000),"missing node");
        check(!ControlGrid.liberated(false,true,1000,1000),"missing city");
        check(!ControlGrid.liberated(true,true,0,0),"empty");
        var root=new CompoundTag();var s=new CompoundTag();s.putBoolean("taken",true);root.put("s0",s);
        var data=CampaignSiegeData.load(root);
        var migrated=data.save(new CompoundTag());
        check(BitSet.valueOf(migrated.getCompound("territory92").getLongArray("inherit")).get(0),"migration survives pending survey");
        data=CampaignSiegeData.load(migrated);data.taken.add(4);
        var again=data.save(new CompoundTag());
        check(!BitSet.valueOf(again.getCompound("territory92").getLongArray("inherit")).get(4),"new towns never inherit");
    }
    static void operations(){
        check(OperationGeometry.mode(false,false,true,true,true).equals("地面战"),"ground");
        check(OperationGeometry.mode(false,false,false,true,true).equals("登陆战"),"beach");
        check(OperationGeometry.mode(false,false,false,false,true).equals("空降作战"),"air");
        UUID a=UUID.randomUUID(),b=UUID.randomUUID();
        var t=new CompoundTag();var plan=new CompoundTag();t.put("draft",plan);
        plan.putBoolean("active",true);plan.putInt("target",4);plan.putInt("left",7000);
        plan.putString("battle92","登陆战");plan.putBoolean("landing",true);
        var board=OperationBoard.load(t);
        board.deployed(a,5);board.deployed(a,5);
        check(board.remaining(a)==5&&board.remaining(b)==15,"shared budget");
        board.firstTake(4,1);check(!board.expired(),"timer");
        board.firstTake(4,1);
        board.credits(Map.of(a,12,b,18),List.of(Map.of(a,2,b,3)),true);
        var save=board.save(new CompoundTag());
        check(save.getCompound("draft").getInt("left")==7199,"first capture only");
        board=OperationBoard.load(save);check(board.remaining(a)==5&&board.landing(4)&&board.mode().equals("登陆战"),"reload mode");
        var town=new HashMap<UUID,Integer>();var recent=new HashMap<UUID,Integer>();
        board.credits(town,List.of(recent),false);check(town.get(a)==12&&recent.get(b)==3,"contribution");
        var city=new SiegeCity(4,false,new int[]{0,4},new double[]{0,48},new boolean[][]{{false,true},{true,false}},92L);
        for(int step=0;step<150&&!city.won();step++){
            int[] foot=step<64?new int[]{5,0}:new int[]{3,5};
            city.step(foot,new int[2],true,true,1);
            if(step==48)check(city.unpack(city.pack()),"reload siege");
        }
        check(city.won(),"AI-only capture");
    }
    public static void main(String[] args){
        map();operations();
        for(int r=1;r<=96;r++){
            check(FieldDamage.explosion(r,0)>FieldDamage.explosion(r,r*.85),"falloff");
            check(FieldDamage.explosion(r,r)==0&&FieldDamage.explosion(r,Double.NaN)==0,"outside");
        }
        System.out.println("FieldChecks passed "+cases);
    }
}
