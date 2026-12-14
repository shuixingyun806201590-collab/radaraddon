package com.yourname.radaraddon.campaign;
import java.util.HashMap;
import java.lang.management.ManagementFactory;


public final class PaletteChurnCheck {
    public static void main(String[] args) {
        var expected=new HashMap<Integer,Integer>();
        var palette=new CampaignStateNames.Out();
        for(int j=0;j<65540;j++) {
            int id=j%71==0 ? -1 : 1000+j;
            if(id>=0) expected.putIfAbsent(id,expected.size());
            if(palette.index(id)!=expected.getOrDefault(id,-1))throw new AssertionError();
        }
        var mx=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        long id=Thread.currentThread().getId(), start=mx.getThreadAllocatedBytes(id), sum=0;
        for(int k=0;k<2000000;k++)sum+=palette.index(1000+(k&65535));
        long allocated=mx.getThreadAllocatedBytes(id)-start;
        System.out.println("sum="+sum+" allocated="+allocated);
        if(allocated>100000)throw new AssertionError();
    }
}
