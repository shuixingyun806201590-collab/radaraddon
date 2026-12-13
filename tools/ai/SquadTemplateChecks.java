package com.yourname.radaraddon.campaign.soldier;

import java.util.*;
import static com.yourname.radaraddon.campaign.soldier.SoldierKind.*;

public final class SquadTemplateChecks {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void verify(SquadTemplate t, int... expected) {
        int[] roster = t.roster(0);
        check(Arrays.equals(roster,expected));
        check(t.label(0,roster[0]).equals("队长"));
        for (int i=1;i<roster.length;i++) check(!t.label(i,roster[i]).equals("队长"));
        roster[0]=-1;
        for (int n=-1;n<=25;n++) {
            boolean room=n>=0 && n+expected.length<=24;
            check(Arrays.equals(t.roster(n),room?expected:new int[0]));
        }
        SoldierGround map=new SoldierGround() {
            public boolean solid(int x,int y,int z){ return y==0; }
            public boolean standable(int x,int y,int z){ return x>=0 && x<expected.length && z==0 && y==1; }
        };
        var cells=MotorSquad.cells(map,0,1,0,expected.length);
        check(cells!=null && Arrays.stream(cells).map(Arrays::toString).distinct().count()==expected.length);
        check(MotorSquad.cells(map,0,1,0,expected.length+1)==null);
    }

    public static void main(String[] args) {
        verify(SquadTemplate.INFANTRY,RIFLE,RIFLE,RIFLE,RIFLE,LMG);
        verify(SquadTemplate.ANTI_AIR,RIFLE,VERBA,RIFLE,RIFLE);
        verify(SquadTemplate.ANTI_TANK,RIFLE,RPG,RPG,RIFLE);
        var ids=new HashSet<Integer>();
        var commands=new HashSet<String>();
        for (var t:SquadTemplate.values()) {
            check(SquadTemplate.forOrder(t.order)==t);
            check(ids.add(t.testOffset) && SquadTemplate.testOffset(t.testOffset));
            check(commands.add(t.command));
        }
        check(SquadTemplate.forOrder(0)==null && !SquadTemplate.testOffset(0) && !SquadTemplate.testOffset(6));
        check(Arrays.equals(SquadTemplate.MOTORIZED.roster(0),MotorSquad.roster(0)));
        check(Arrays.equals(SquadTemplate.MECHANIZED.roster(0),MechanizedSquad.roster(0)));
        System.out.println("PASS lineups, capacity, placement, five independent commands and legacy rosters");
    }
}
