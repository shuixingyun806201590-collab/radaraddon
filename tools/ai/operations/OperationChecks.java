package com.yourname.radaraddon.campaign;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import io.netty.buffer.Unpooled;
import com.yourname.radaraddon.campaign.city.*;
import com.yourname.radaraddon.campaign.road.*;
import static com.yourname.radaraddon.campaign.OperationRequest.*;

public class OperationChecks {
    static int count;
    static void check(boolean condition,String msg){
        if(!condition)throw new AssertionError(msg);
        count++;
    }
    static OperationRequest req(int kind,long key,int id,int[] points,String text){
        return new OperationRequest(BlockPos.ZERO,kind,17,key,id,points,text);
    }
    static CompoundTag draft(OperationBoard b){return b.save(new CompoundTag()).getCompound("draft");}
    public static void main(String[] args){
        int[] border={-90,-90,90,-90,90,90,-90,90};
        List<int[]> towns=List.of(new int[]{-30,-30},new int[]{30,-30},new int[]{-30,30},new int[]{30,30});
        int[] a=OperationGeometry.district(border,-30,-30,towns);
        check(OperationGeometry.borders(a,OperationGeometry.district(border,30,-30,towns)),"side");
        check(!OperationGeometry.borders(a,OperationGeometry.district(border,30,30,towns)),"corner");
        check(OperationGeometry.mode(false,true,true,true,true).equals("首都未解锁"),"capital");
        check(OperationGeometry.mode(false,false,true,true,true).equals("地面战"),"land first");
        check(OperationGeometry.mode(false,false,false,true,true).equals("登陆战"),"coastal");
        check(OperationGeometry.mode(false,false,false,false,true).equals("空降作战"),"inland");
        check(OperationGeometry.mode(true,false,true,true,true).equals("已占领"),"held");
        RoadGraph g=new RoadGraph(); RoadEdge e=new RoadEdge();
        e.a=CampaignCities.CITY_ID;e.b=e.a+4;e.px=new int[]{0,1};e.pz=new int[]{1,2};g.edges.add(e);
        check(OperationAtlas.connected(g,0,4),"connected");
        e.state=RoadEdge.FERRY;check(!OperationAtlas.connected(g,0,4),"water");
        CityPlan p=new CityPlan(50,-25,96);
        p.seaPort=true;p.quay.add(CityPlan.cell(50,-25));p.street.put(CityPlan.cell(80,-25),1);
        CompoundTag tile=OperationAtlas.tile(p,null);
        byte[] image=tile.getByteArray("tile");
        check(image[72*144+72]==5&&image[72*144+73]==6&&image[72*144+87]==3,"quay/outline/street");
        check(tile.getBoolean("coast"),"port");
        var b=new OperationBoard();b.map.version=17;
        var atlas=b.map.atlas;atlas.putBoolean("enabled",true);
        var list=new ListTag();atlas.put("cities",list);tile.putInt("id",4);list.add(tile);
        UUID alice=UUID.randomUUID(),bob=UUID.randomUUID();
        int[] empty={};var create=req(CREATE,0,4,empty,"");
        tile.putBoolean("locked",true);b.edit(alice,"A",create,0);
        check(!draft(b).hasUUID("owner"),"locked");
        tile.putBoolean("locked",false);b.edit(alice,"A",create,0);b.edit(bob,"B",create,0);
        check(draft(b).getUUID("owner").equals(alice),"first wins");
        long key=draft(b).getUUID("key").getLeastSignificantBits();
        var label=req(LABEL,key,0,new int[]{-500,420},"港口 A");
        FriendlyByteBuf buf=new FriendlyByteBuf(Unpooled.buffer());
        OperationRequest.encode(label,buf);var decoded=OperationRequest.decode(buf);
        check(decoded.text().equals(label.text())&&Arrays.equals(decoded.points(),label.points()),"wire");
        b.edit(bob,"B",decoded,0);
        b.edit(alice,"A",req(ARROW,key,0,new int[]{0,0,10,12},""),0);
        b.edit(bob,"B",req(ERASE,key,2,empty,""),0);
        b.edit(bob,"B",req(CANCEL,key,0,empty,""),0);
        b.edit(bob,"B",req(TAKE,key,0,empty,""),0);
        check(draft(b).getList("marks",10).size()==2&&draft(b).getUUID("owner").equals(alice),"roles");
        var saved=b.save(new CompoundTag());buf.writeNbt(saved);
        b=OperationBoard.load(buf.readNbt());b.map.atlas=atlas;b.map.version=17;
        check(draft(b).getList("marks",10).getCompound(0).getString("label").equals("港口 A"),"save");
        b.edit(bob,"B",req(UNDO,key,0,empty,""),0);
        check(draft(b).getList("marks",10).getCompound(0).getInt("kind")==ARROW,"own undo");
        b.edit(bob,"B",req(INK,key,0,new int[194],""),0);
        b.edit(bob,"B",req(BOX,key,0,new int[3],""),0);
        check(draft(b).getList("marks",10).size()==1,"bounds");
        b.edit(alice,"A",req(CANCEL,key,0,empty,""),0);b.edit(bob,"B",create,0);
        b.edit(alice,"A",label,0);
        check(draft(b).getList("marks",10).isEmpty(),"stale edit");
        OperationSnapshot.encode(new OperationSnapshot(atlas),buf);
        check(OperationSnapshot.decode(buf).data().equals(atlas),"snapshot");
        check(!OperationGeometry.borders(a,OperationGeometry.district(border,30,-30,towns),(x,z)->false),"sea boundary");
        long next=draft(b).getUUID("key").getLeastSignificantBits();
        for(int k=INK;k<=STAMP;k++){
            int[] pts=k>=LABEL?new int[]{-1,4}:k==ARROW?new int[]{2,4,5,9,11,14}:new int[]{0,1,2,3};
            b.edit(alice,"A",req(k,next,0,pts,"集合"),0);
            check(draft(b).getList("marks",10).size()==k-INK+1,"tool "+k);
        }
        for(int i=0;i<130;i++) b.edit(alice,"A",req(INK,next,0,new int[192],""),0);
        check(draft(b).getList("marks",10).size()==128,"cap");
        b.edit(bob,"B",req(ERASE,next,1,empty,""),0);
        check(draft(b).getList("marks",10).size()==127,"owner erase");
        buf.clear();
        CompoundTag payload=new CompoundTag();payload.put("plan",draft(b));
        ListTag many=new ListTag();for(int i=0;i<24;i++)many.add(tile.copy());payload.put("cities",many);
        payload.putByteArray("relief",new byte[384*384]);
        OperationSnapshot.encode(new OperationSnapshot(payload),buf);
        check(OperationSnapshot.decode(buf).data().equals(payload),"max payload");
        buf.release();
        System.out.println("PASS operations "+count);
    }
}
