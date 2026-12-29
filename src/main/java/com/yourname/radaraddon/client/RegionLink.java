package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import java.util.UUID;

/** Only one input surface is active. Discard any reply belonging to an earlier opening. */
public final class RegionLink {
    public static final String[] PRESETS={"推进","驻留","集结","撤回"};
    public static final String[] ORDERS={"advance","hold","gather","return"};
    private static RegionLink current;
    private final UUID id=UUID.randomUUID();
    private final int source;
    private final BlockPos radio;
    private final UUID player;
    public CompoundTag data=new CompoundTag(),plan=new CompoundTag();
    public boolean received;
    public int generation;
    private int since=100;
    private long sent;
    private String pending="";
    public RegionLink(int source,BlockPos station) {
        this.source=source;radio=station==null?BlockPos.ZERO:station;
        player=Minecraft.getInstance().player.getUUID();
        current=this;
        send("read",null,"");
    }
    public boolean active(){return plan.hasUUID("id");}
    public boolean leader(){return data.getBoolean("leader");}
    public boolean ready(){return received && !data.contains("error");}
    public boolean mayOrder(){return ready() && (!active() || leader());}
    public ListTag options(){return data.getList("options",10);}
    public ListTag members(){return data.getList("members",10);}
    public ListTag queue(){return plan.getList("queue",10);}
    public String status() {
        if(!received)return "同步中…";
        if(!ready())return data.getString("error");
        if(!active())return "待命";
        return PRESETS[plan.getInt("order")]+" · "+plan.getString("phase")+" · "+plan.getInt("size")+" 组";
    }
    public void tick() {
        if(++since>=(received?10:5) && !busy())send("read",null,"");
    }
    public CompoundTag preview=new CompoundTag(),lots=new CompoundTag();
    public String surveyStatus="";
    public double surveyProgress;
    public boolean surveyActive,surveyComplete;

    public void survey(BlockPos from,BlockPos to){
        if(current!=this || source!=RegionRequest.RADIO)return;
        surveyProgress=0;
        surveyComplete=false;
        surveyActive=to!=null;
        surveyStatus=surveyActive?"等待航测":"已请求停止";
        RadioNetChannel.sendToServer(new RegionRequest(source,radio,id,to==null?"surveyStop":"survey",
            from.getX(),from.getZ(),RegionRequest.NEW,0,to==null?"":to.getX()+","+to.getZ()));
    }
    public void buildings(BlockPos at){
        if(current!=this || !ready() || source!=RegionRequest.RADIO)return;
        RadioNetChannel.sendToServer(new RegionRequest(source,radio,id,"lots",at.getX(),at.getZ(),RegionRequest.NEW,0,""));
    }
    public void probe(BlockPos at,String key){
        if(current!=this || !mayOrder() || busy() || source!=RegionRequest.RADIO)return;
        RadioNetChannel.sendToServer(new RegionRequest(source,radio,id,"probe",at.getX(),at.getZ(),RegionRequest.NEW,0,key));
    }
    public boolean startingRoute(){return pending.equals("advance") && busy();}
    public boolean busy() {
        return !pending.isEmpty() && net.minecraft.Util.getMillis()-sent<1800;
    }
    public boolean send(String action,BlockPos goal,String arg) {
        return send(action,goal,arg,plan);
    }
    public boolean join(CompoundTag option){return send("join",null,"",option);}
    private boolean send(String op,BlockPos goal,String arg,CompoundTag task) {
        if(current!=this || busy())return false;
        if(!op.equals("read")) {
            pending=op;
            sent=net.minecraft.Util.getMillis();
        }
        since=0;
        if(goal==null)goal=BlockPos.ZERO;
        RadioNetChannel.sendToServer(new RegionRequest(source,radio,id,op,goal.getX(),goal.getZ(),
            task.hasUUID("id")?task.getUUID("id"):RegionRequest.NEW,task.getLong("version"),arg));
        return true;
    }
    public static void receive(RegionSnapshot response) {
        RegionLink link=current;
        var p=Minecraft.getInstance().player;
        if(link==null || !link.id.equals(response.screen()) || p==null || !p.getUUID().equals(link.player))return;
        CompoundTag data=response.data();
        if(data.contains("survey")){
            String status=data.getString("survey");
            int total=data.getInt("total"),count=data.getInt("count"),skip=data.getInt("skip"),paid=data.getInt("paid");
            var tiles=data.getList("tiles",10);
            for(int i=0;i<tiles.size();i++)
                com.yourname.radaraddon.client.worldmap.WorldMapEngine.INSTANCE.surveyTile(tiles.getCompound(i));
            link.surveyActive=status.equals("等待航测") || status.equals("航测中");
            link.surveyComplete=status.equals("航测结束");
            link.surveyProgress=paid>0 && total>0?(double)count/total:0;
            link.surveyStatus=status+(total==0 || paid==0?"":"  "+count+"/"+total+" · "+paid+" 券")
                +(skip==0?"":"  跳过 "+skip);
            return;
        }
        if(data.contains("lots")){link.lots=data;return;}
        if(data.contains("probe")){link.preview=data;return;}
        if(data.contains("error") || data.getString("op").equals(link.pending))link.pending="";
        link.data=data;link.plan=data.getCompound("plan");link.received=true;link.generation++;
        String reply=data.getString("reply");
        if(!reply.isEmpty())p.displayClientMessage(Component.literal(reply),true);
    }
}
