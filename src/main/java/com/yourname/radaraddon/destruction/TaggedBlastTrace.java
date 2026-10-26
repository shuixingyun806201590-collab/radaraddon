package com.yourname.radaraddon.destruction;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Blasts a weapon asked to be measured (naval warheads, NG-N2): one line when the job finishes, with the crater
 * volume as broken cells. Bounded; a tag whose job never finishes (refused, protected) just ages out.
 * Top-level, no anonymous/inner types (read from the destruction tick).
 */
public final class TaggedBlastTrace {
    static final int MAX = 256;
    private static final LinkedHashMap<UUID,String> TAGS=new LinkedHashMap<>();
    private TaggedBlastTrace(){}
    public static synchronized void tag(UUID id,String label){
        if(id==null||label==null)return;
        TAGS.put(id,label);
        Iterator<Map.Entry<UUID,String>> it=TAGS.entrySet().iterator();
        while(TAGS.size()>MAX&&it.hasNext()){it.next();it.remove();}
    }
    public static synchronized String take(UUID id){return id==null?null:TAGS.remove(id);}
    public static String line(String label,String id,double x,double y,double z,double power,int broken,int shipBroken,int absolute,int dosed,long ticks){
        return String.format(Locale.ROOT,"[weapon-destruction] %s %s at %.1f %.1f %.1f power=%.1f crater=%d shipCrater=%d abs=%d dosed=%d ticks=%d",
            label,id,x,y,z,power,broken,shipBroken,absolute,dosed,ticks);
    }
}
