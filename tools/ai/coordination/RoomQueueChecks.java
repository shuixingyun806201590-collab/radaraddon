package com.yourname.radaraddon.campaign;

import java.util.*;

public class RoomQueueChecks {
    public static void main(String[] args){
        var q=new RoomQueue();
        var cells=new ArrayList<int[]>();
        UUID[] people=new UUID[11];
        for(int i=0;i<11;i++){
            people[i]=new UUID(0,i);
            if(i<10)cells.add(new int[]{5,64,i});
        }
        for(int i=0;i<10;i++)assert q.reserve(people[i],cells,0)[2]==i;
        assert q.reserve(people[10],cells,0)==null;
        q.release(people[0]);
        Collections.reverse(cells);
        var refreshed=cells.stream().map(int[]::clone).toList();
        q.refresh(refreshed);
        for(int i=9;i>0;i--)assert q.reserve(people[i],refreshed,5)[2]==i;
        assert q.reserve(people[10],refreshed,5)[2]==0;
        q.refresh(refreshed.subList(1,10));
        assert q.cell(people[9])==null && q.cell(people[4])[2]==4;
        assert q.pass(people[1],false,false,5);
        assert !q.pass(people[5],false,false,5);
        assert !q.pass(people[6],true,false,5);
        q.passed(people[1]);
        assert !q.pass(people[5],false,false,10);
        assert q.pass(people[6],true,false,10);
        q.release(people[6]);
        assert q.pass(people[5],false,false,15);
        assert q.pass(people[4],false,true,20);
        assert !q.pass(people[5],false,false,21);
        assert q.pass(people[5],false,false,77);
        assert q.trim(91);
        System.out.println("PASS two squads, 0/4 reassigned, rescan, invalid cell, full, exit priority, crossing, expiry");
    }
}
