package com.yourname.radaraddon.client;

import java.util.*;
import com.yourname.radaraddon.ai.coordination.RegionTask;

/** Local selection and control groups. Nothing is sent until a destination is chosen. */
public final class RadioSelection {
    private final LinkedHashSet<String> selected=new LinkedHashSet<>();
    private final Map<Integer,List<String>> shortcuts;
    private String solo;
    public RadioSelection(){this(new HashMap<>());}
    public RadioSelection(Map<Integer,List<String>> groups){shortcuts=groups;}
    public List<String> group(int number){return shortcuts.getOrDefault(number,List.of());}
    public boolean matches(int number){
        var keys=group(number);
        return !keys.isEmpty() && keys.size()==size() && selected.containsAll(keys);
    }
    public boolean recall(int number,boolean extend,Set<String> available){
        var keys=group(number);
        return !keys.isEmpty() && available.containsAll(keys) && pick(keys,extend,false);
    }
    public String solo(){return solo;}
    public void cycle(int types,List<String> visible){
        if(Integer.bitCount(types)!=1 || visible.size()<2){cycle(types);return;}
        focus=0;
        int i=solo==null?0:visible.indexOf(solo)+1;
        solo=i>=visible.size()?null:visible.get(i);
    }
    private boolean automatic=true;
    private int focus;
    public boolean includes(String key,int type){return contains(key) && (solo==null || key.equals(solo)) && (focus==0 || focus==type);}
    public int focus(){return focus;}
    public void cycle(int types){
        solo=null;
        int next=focus==0?types:types & ~((focus<<1)-1);
        focus=Integer.bitCount(types)<2?0:Integer.lowestOneBit(next);
    }
    public boolean automatic(){return automatic;}
    public boolean contains(String key){return selected.contains(key);}
    public int size(){return selected.size();}
    public void clear(){solo=null;focus=0;selected.clear();automatic=true;}
    public boolean pick(Collection<String> keys,boolean extend,boolean toggle) {
        LinkedHashSet<String> next=extend?new LinkedHashSet<>(selected):new LinkedHashSet<>();
        for(String key:keys)if(toggle && extend && next.contains(key))next.remove(key);else next.add(key);
        if(next.size()>RegionTask.MAX_GROUPS)return false;
        solo=null;focus=0;selected.clear(); selected.addAll(next);
        automatic=next.isEmpty();
        return true;
    }
    public void restore(Collection<String> keys,boolean manual) {
        solo=null;focus=0;selected.clear();selected.addAll(keys);automatic=!manual;
    }
    public boolean shortcut(int number,boolean save) {
        if(save) {
            if(selected.isEmpty())return false;
            shortcuts.put(number,List.copyOf(selected));return true;
        }
        List<String> members=shortcuts.get(number);
        return members!=null && pick(members,false,false);
    }
    public String encode(Set<String> available) {
        if(automatic)return "*";
        if(selected.isEmpty() || !available.containsAll(selected))return null;
        return String.join(",",selected);
    }
    /** Small zoom levels often project a whole team to one pixel. Fan out just the overlapping badges. */
    public static int[] position(int x,int y,Collection<int[]> placed) {
        for(int ring=0;ring<=4;ring++) {
            int n=ring==0?1:ring*8;
            for(int i=0;i<n;i++) {
                double angle=i*2*Math.PI/n;
                int a=x+(int)Math.round(Math.cos(angle)*ring*24);
                int b=y+(int)Math.round(Math.sin(angle)*ring*24);
                boolean free=true;
                for(int[] p:placed)if(Math.abs(p[0]-a)<19 && Math.abs(p[1]-b)<19){free=false;break;}
                if(free)return new int[]{a,b};
            }
        }
        return new int[]{x,y};
    }
}
