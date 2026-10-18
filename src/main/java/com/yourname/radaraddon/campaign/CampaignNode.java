package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public final class CampaignNode {
    public int id,faction,reserve=4;
    public Vec3 pos=Vec3.ZERO;
    public boolean placed,disabled,placing;
    public long nextPatrol,recoverAt,battleStart=-1,lastCombat,nextReinforcement,cooldownUntil;
    public int reinforcementBudget=-1,dispatched;
    public UUID inTransit;
    public String diagnostic="";
    /** Only blocks installed by the campaign. Never sweep a rectangular area on removal. */
    public final Map<BlockPos,UUID> blocks=new LinkedHashMap<>();
    public CompoundTag save(){CompoundTag t=new CompoundTag();t.putInt("id",id);t.putInt("faction",faction);t.putInt("reserve",reserve);CampaignUnit.vector(t,"p",pos);
        t.putBoolean("placing",placing);t.putBoolean("placed",placed);t.putBoolean("disabled",disabled);t.putLong("patrol",nextPatrol);t.putLong("recovery",recoverAt);t.putLong("battle",battleStart);t.putLong("combat",lastCombat);
        t.putLong("nextReinforcement",nextReinforcement);t.putLong("cooldown",cooldownUntil);t.putInt("budget",reinforcementBudget);t.putInt("dispatched",dispatched);if(inTransit!=null)t.putUUID("transit",inTransit);t.putString("diagnostic",diagnostic);
        ListTag bs=new ListTag();blocks.forEach((p,u)->{CompoundTag b=new CompoundTag();b.putLong("p",p.asLong());b.putUUID("u",u);bs.add(b);});t.put("blocks",bs);return t;}
    public static CampaignNode load(CompoundTag t){CampaignNode n=new CampaignNode();n.id=t.getInt("id");n.faction=t.getInt("faction");n.reserve=t.getInt("reserve");n.pos=CampaignUnit.vector(t,"p");
        n.placing=t.getBoolean("placing");n.placed=t.getBoolean("placed");n.disabled=t.getBoolean("disabled");n.nextPatrol=t.getLong("patrol");n.recoverAt=t.getLong("recovery");n.battleStart=t.getLong("battle");n.lastCombat=t.getLong("combat");n.nextReinforcement=t.getLong("nextReinforcement");n.cooldownUntil=t.getLong("cooldown");n.reinforcementBudget=t.getInt("budget");n.dispatched=t.getInt("dispatched");if(t.hasUUID("transit"))n.inTransit=t.getUUID("transit");n.diagnostic=t.getString("diagnostic");
        for(Tag a:t.getList("blocks",Tag.TAG_COMPOUND)){CompoundTag b=(CompoundTag)a;n.blocks.put(BlockPos.of(b.getLong("p")),b.getUUID("u"));}if(n.id<0||n.id>=12||n.faction<0||n.faction>=4||n.reserve<0||n.dispatched<0||n.dispatched>2||n.reinforcementBudget < -1||n.reinforcementBudget>2||!Double.isFinite(n.pos.lengthSqr()))throw new IllegalArgumentException("Invalid campaign node");return n;}
}
