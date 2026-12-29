package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.ai.ground.guards.GroundGuardRules;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargets;
import com.yourname.radaraddon.campaign.LogisticsRoster;
import com.yourname.radaraddon.campaign.soldier.SoldierKind;
import com.yourname.radaraddon.campaign.soldier.SquadTemplate;
import com.yourname.radaraddon.radionet.AirSupportCatalog;
import java.util.LinkedHashMap;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

final class UnitReadout {
    private UnitReadout(){}
    static void append(ServerLevel l,SupplyPost p,SupplyUnit u,CompoundTag row){
        var missing=new CompoundTag();
        if("WAIT_STOCK".equals(u.state)){
            var cost=u.roster.getCompound("returnCost");
            for(String key:cost.getAllKeys()){
                int deficit=cost.getInt(key)-p.get(key);
                if(deficit>0)missing.putInt(key,deficit);
            }
        }
        row.put("missing",missing);
        row.putString("status",!missing.isEmpty()?"缺补给":u.parked()?"待命":
                row.getBoolean("deployed")||"AIRLIFT".equals(u.state)?"出战中":"整备中");
        row.putInt("group",u.type());
        Vec3 pos=row.getBoolean("deployed")?(u.type()==2?Supplies.airPosition(l,p,u):LogisticsRoster.position(u.roster))
                :p.world(l,p.point(u.type()));
        if(pos!=null&&Double.isFinite(pos.lengthSqr())){
            row.putDouble("x",pos.x);row.putDouble("y",pos.y);row.putDouble("z",pos.z);
        }
        row.put("kit",kit(u));
    }
    static ListTag kit(SupplyUnit u){
        var lines=new ListTag();
        if(u.type()==0){
            var template=SquadTemplate.common(u.roster.getInt("squadLot"));
            var roles=template.roster(0);
            var resting=u.roster.getList("resting",10);
            var counts=new LinkedHashMap<Integer,Integer>();
            for(int i=0;i<(resting.isEmpty()?roles.length:Math.min(resting.size(),roles.length));i++){
                var member=resting.getCompound(i);
                int kind=member.contains("FsKind")?SoldierKind.clamp(member.getInt("FsKind")):roles[i];
                int kit=member.contains("kit74")?member.getInt("kit74"):template.equipment(i);
                counts.merge(kind*16+(kit&15),1,Integer::sum);
            }
            counts.forEach((code,n)->lines.add(weapon(code/16,code%16,n)));
        }else{
            var line=new CompoundTag();String model=u.model;
            if(GroundGuardRules.supports(model)){
                boolean gun=GroundGuardRules.cannon(model);
                line.putString("name",gun?"主炮":"机枪");
                line.putDouble("range",gun?GroundIfvTargets.FRONT_ARMOR_REACH:GroundGuardRules.RANGE);
                line.putInt("reload",gun?GroundGuardRules.CANNON_RELOAD:GroundGuardRules.MACHINE_GUN_RELOAD);
            }else if("ifv8".equals(model)){
                line.putString("name","步战车");line.putDouble("range",GroundIfvTargets.MAX_REACH);
            }else for(int i=0;i<AirSupportCatalog.BLUEPRINTS.size();i++){
                if(model.equals(AirSupportCatalog.model(i))||model.equals(AirSupportCatalog.BLUEPRINTS.get(i))){
                    line.putString("name",AirSupportCatalog.LABELS.get(i));break;
                }
            }
            if(line.isEmpty())line.putString("name","配装未配置");
            lines.add(line);
        }
        return lines;
    }
    private static CompoundTag weapon(int kind,int kit,int count){
        var line=new CompoundTag();
        String name=switch(kit){
            case 1,2->"霰弹枪 "+kit;
            case 3->"远射步枪";
            case 4->"TOW";
            case 5->"重机枪";
            default->switch(kind){
                case SoldierKind.RIFLE->"步枪";
                case SoldierKind.LMG->"轻机枪";
                case SoldierKind.SNIPER->"精确步枪";
                case SoldierKind.VERBA->"Verba";
                case SoldierKind.RPG->"RPG";
                default->SoldierKind.WORDS[kind];
            };
        };
        line.putString("name",name);line.putInt("count",count);
        if(SoldierKind.PLAYER_DAMAGE[kind]>0){
            float power=SoldierKind.kitPower(kit);
            line.putFloat("player",SoldierKind.PLAYER_DAMAGE[kind]*power);
            line.putFloat("monster",SoldierKind.DAMAGE[kind]*power);
            line.putBoolean("pellets",kit==1||kit==2);
        }
        line.putDouble("range",SoldierKind.kitRange(kind,kit));
        line.putInt("mag",SoldierKind.MAGAZINE[kind]);line.putInt("reload",SoldierKind.kitReload(kind,kit));
        return line;
    }
}
