package com.yourname.radaraddon.tank;

import java.util.List;
import java.util.function.Predicate;

public final class TankSelection {
    public static <T> T next(List<T> list,T old,Predicate<T> available){
        int start=old==null?-1:list.indexOf(old);
        for(int i=1;i<=list.size();i++){
            T item=list.get((start+i)%list.size());
            if(!item.equals(old) && available.test(item))return item;
        }
        return null;
    }
    public static boolean anySelected(int mask,int count){
        return (mask & ((1 << Math.min(count,16))-1))!=0;
    }
    public static int first(int mask){return mask==0?-1:Integer.numberOfTrailingZeros(mask);}
    public static boolean has(List<TankWeaponEntry> list,int mask,String key){
        for(int i=0;i<list.size() && i<16;i++)if((mask&(1<<i))!=0 && list.get(i).key().equals(key))return true;
        return false;
    }
    private TankSelection(){}
}
