package com.yourname.radaraddon.factory.client;

import net.minecraft.nbt.CompoundTag;
import static com.yourname.radaraddon.radionet.RadioMarkSnap.*;

/** A screen-local contact. Only the symbol moves when several units share an intake point. */
final class FobContact {
    final CompoundTag row;
    final String id,kind,name,status;
    final double x,y,z;
    final byte symbol;
    int sx,sy;
    boolean visible;
    FobContact(CompoundTag row,String kind){
        this.row=row;this.kind=kind;id=row.getString("id");
        x=row.getDouble("x");y=row.getDouble("y");z=row.getDouble("z");
        if(kind.equals("pool")){
            name=DepotPanel.poolName(row);status=row.getString("status");
            symbol=switch(row.getInt("group")){case 0->FN_INF;case 1->FN_ARMOR;default->FN_AIR;};
        }else if(kind.equals("freight")){
            name=DepotPanel.unitName(row.getString("carrier"))+"  "+row.getString("other");
            status=row.getBoolean("blocked")?"受阻":row.getBoolean("back")?"返航":"在途";
            symbol=FN_CONVOY;
        }else{
            name=row.getString("name");status=row.getBoolean("ready")?"在线":"离线";
            symbol=row.getBoolean("sea")?FN_SHIP:FN_C2;
        }
    }
}
