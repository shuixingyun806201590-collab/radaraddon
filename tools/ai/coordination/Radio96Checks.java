import com.yourname.radaraddon.ai.coordination.*;
import com.yourname.radaraddon.campaign.SurveyStrip;
import com.yourname.radaraddon.campaign.soldier.RemoteBattle;
import java.util.*;

public class Radio96Checks {
    static int passed;
    static void check(boolean ok){if(!ok)throw new AssertionError("case "+passed);passed++;}
    public static void main(String[] args){
        check(SurveyStrip.cells(0,0,1536,0).size()==291);
        check(SurveyStrip.cells(-1,-1,-1,-1).contains(-1L));
        for(int a=0;a<360;a+=5){
            int x=(int)(1499*Math.cos(Math.toRadians(a))),z=(int)(1499*Math.sin(Math.toRadians(a)));
            var out=SurveyStrip.cells(-17,16,x,z);
            check(out.equals(SurveyStrip.cells(x,z,-17,16)));
            check(out.size()<=410);
            for(int i=0;i<=100;i++){
                int cx=(int)Math.floor((-17+(x+17)*i/100.)/16),cz=(int)Math.floor((16+(z-16)*i/100.)/16);
                check(out.contains((cx&0xffffffffL)|((long)cz<<32)));
            }
        }
        try{SurveyStrip.cells(Integer.MIN_VALUE,0,Integer.MAX_VALUE,0);check(false);}catch(IllegalArgumentException ok){check(true);}
        UUID me=UUID.randomUUID();
        RegionTask task=new RegionTask(UUID.randomUUID(),me,"test",new RegionGoal(500,20,-1,-1),0);
        Participant foot=new Participant("F1",me,-1,1,50,20,5,true,true);
        TeamPlanner.form(task,List.of(foot),Set.of(),1);
        var units=Map.of("F1",foot);
        check(!TeamPlanner.update(task,units,1,false,true));
        check(task.active.get("F1").waiting());
        check(!TeamPlanner.update(task,units,2,false,true,Set.of("F1")));
        check(!task.active.get("F1").waiting());
        check(task.active.get("F1").goal().x()==500);
        check(TeamPlanner.update(task,Map.of("F1",new Participant("F1",me,-1,1,500,20,5,true,true)),3,false,true,Set.of("F1")));
        RemoteBattle us=new RemoteBattle("T1",me,1,false,0,0,0,true,0,new int[0],new int[0]);
        RemoteBattle near=new RemoteBattle("V1",null,1,false,10,0,0,false,0,new int[0],new int[0]);
        RemoteBattle far=new RemoteBattle("V2",null,1,false,60,0,0,false,0,new int[0],new int[0]);
        us.focus=far.contact();
        RemoteBattle.resolve(List.of(us,near,far));
        check(far.loss>0 && near.loss==0);
        double prior=far.loss;
        RemoteBattle.resolve(List.of(us,near,far),(observer,target)->{},(observer,target)->target==far);
        check(far.loss==prior && near.loss>0);
        System.out.println("PASS "+passed);
    }
}
