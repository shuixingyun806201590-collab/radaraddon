package com.yourname.radaraddon.vs2;
import java.util.*;

public final class RankingTest {
    private static IslandProfileRow row(long id, int count,float mean,float peak,float force) {
        return new IslandProfileRow(id,"","","","","","",new long[0],new float[0],
                mean,peak,force,1,0,0,count,count);
    }
    public static void main(String[] args) {
        var rows=List.of(row(254,15,2.564f,2.856f,0.181f),row(250,15,1,1.556f,2),
                row(253,15,2.7f,2.8f,0),row(1,0,0,0,10));
        assert IslandRanking.sorted(rows,0).get(0).id()==254;
        assert IslandRanking.sorted(rows,1).get(0).id()==253;
        assert IslandRanking.sorted(rows,2).get(0).id()==1;
        assert IslandRanking.value(rows.get(3),0)<0;
        assert IslandRanking.sorted(List.of(rows.get(0),row(2,2,1,2.856f,0)),0).get(0).id()==2;
        var latest=new HashMap<Long,IslandHistoryPoint>();
        for(long i=1;i<=2048;i++) {
            long peak=i==20?100000:10000+i;
            long sum=i==12?1000000:peak;
            latest.put(i,new IslandHistoryPoint(5,1,1,1,List.of(i),100,100,sum,peak,i==11?50000:i,
                    1,1,1,Map.of(),0,"",0,0,16,16));
        }
        var top=IslandRanking.shortlist(latest,1,48);
        assert top.size()==48 && top.containsAll(List.of(1L,11L,12L,20L)) && top.get(0)==20;
        assert IslandRanking.shortlist(latest,0,2048).size()==2048;
        assert IslandRanking.shortlist(Map.of(),0,48).isEmpty();
        System.out.println("PASS all modes, ties, missing samples, 2048 ships, focus, export");
    }
}
