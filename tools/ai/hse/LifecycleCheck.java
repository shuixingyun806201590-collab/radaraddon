package com.yourname.radaraddon.world;
import java.util.*;
public final class LifecycleCheck {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        long events=0, joins=0, leaves=0, overlap=0, stale=0, skipped=0;
        for(int cap:new int[]{1,8,64,512,8192}){
            for(int seed=0;seed<20;seed++){
                Random random=new Random(seed);
                int ids=Math.min(cap*2+2,10000);
                UUID[] keys=new UUID[ids]; Object[][] objects=new Object[ids][3];
                int[] observed=new int[ids];Arrays.fill(observed,-1);
                for(int i=0;i<ids;i++){keys[i]=new UUID(seed,i);for(int j=0;j<3;j++)objects[i][j]=new Object();}
                EntityLifecycleAudit<Object> a=new EntityLifecycleAudit<>(cap);
                long[] expected=new long[10];
                for(int i=0;i<10000;i++){
                    int id=random.nextInt(ids), instance=random.nextInt(3);
                    boolean finite=random.nextInt(100)!=0;
                    if(random.nextInt(10)<6){
                        a.join(keys[id],objects[id][instance],finite);expected[0]++;
                        if(!finite)expected[7]++;
                        if(observed[id]==instance)expected[2]++;
                        else if(observed[id]>=0){expected[3]++;observed[id]=instance;}
                        else if(expected[8]==cap)expected[6]++;
                        else {observed[id]=instance;expected[8]++;expected[9]=Math.max(expected[9],expected[8]);}
                    }else{
                        a.leave(keys[id],objects[id][instance]);expected[1]++;
                        if(observed[id]<0)expected[5]++;
                        else if(observed[id]!=instance)expected[4]++;
                        else{observed[id]=-1;expected[8]--;}
                    }
                    check(Arrays.equals(a.snapshot(),expected));
                    check(a.pruneCollected()==0);
                    events++;
                }
                joins+=expected[0];leaves+=expected[1];overlap+=expected[3];stale+=expected[4];skipped+=expected[6];
            }
        }
        System.out.printf("PASS events=%d joins=%d leaves=%d overlap=%d stale=%d capacity_skips=%d%n",events,joins,leaves,overlap,stale,skipped);
    }
}
