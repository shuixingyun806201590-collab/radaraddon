import com.yourname.radaraddon.campaign.front.*;

/** Real formation planner and roster, no game bootstrap. */
public final class FormationCheck {
    private static int checks;
    private static void expect(boolean ok,String issue){
        checks++;
        if(!ok)throw new AssertionError(issue);
    }
    private static void sample(FrontRally group,int rearA,int rearB,boolean disabled,boolean lost){
        group.begin();
        group.vehicle(0,lost?0:1,-112,rearA,true,disabled);
        group.vehicle(1,2,-96,rearB,false,false);
        group.vehicle(2,0,0,0,false,false);
        group.vehicle(3,0,0,0,false,false);
        group.finish();
    }
    public static void main(String[] args){
        var edge=new FrontEdge(1,2,-384,20,0,40,-1,456);
        var area=new FrontSector(edge,-192,0);
        var group=new FrontRally(area);
        expect(group.release(7,20,20,true,10)==7,"no armor must not delay the sortie");
        sample(group,100,120,false,false);
        expect(group.release(7,20,20,true,20)==0,"wait for real armor");
        expect(group.release(0,20,20,true,219)==0,"do not reset deadline");
        expect(group.release(0,20,20,true,220)==7,"missed phase window releases exactly once");
        expect(group.release(0,20,20,true,230)==0,"double dispatch");
        expect(group.release(7,20,20,true,250)==0,"second wave");
        sample(group,18,20,false,false);
        expect(group.release(0,10,10,true,260)==5,"leave five after losses");
        expect(group.center()==-112,"leader anchors objective");
        expect(group.lane(2,-96,0)-group.lane(1,-112,0)>=32,"heavy tank clearance");
        expect(group.lane(2,-96,2)==-96,"blocked lane fallback");
        expect(group.lane(3,99,0)==99,"other party");
        expect(group.hold(2,false,90000),"wing waits for leader on world clock");
        expect(!group.hold(1,false,90001),"lead exits");
        expect(!group.hold(2,false,90016),"second exits on stagger");
        expect(!group.hold(2,false,90100),"no second staging on retry");
        expect(group.destination(-92,3,group.center())==-112,"same objective");
        expect(group.destination(-190,0,-192)>=-192,"keep in sector");
        expect(Math.abs(group.destination(-10,6,-190)+10)<=27,"bounded lateral movement");
        expect(group.status(false,true,true,10).contains("入壕"),"actual entry");
        expect(group.status(true,false,true,10).contains("占领"),"secured overrides marching");
        sample(group,18,55,true,false);
        expect(group.center()==-96 && group.status(false,false,false,10).contains("检修1"),"disabled lead replaced");
        expect(group.release(5,10,10,true,300)==0,"repair cannot signal ready");
        sample(group,0,18,false,true);
        expect(group.release(0,10,10,true,310)==5,"backup ready");
        var fresh=new FrontRally(area);
        sample(fresh,18,240,false,false);
        expect(fresh.hold(1,false,1000),"short wait for separated follower");
        expect(!fresh.hold(1,true,1001),"do not stop an active crossing");
        expect(!fresh.hold(1,false,1080),"stalled follower timeout");
        sample(fresh,100,240,false,false);
        expect(fresh.release(7,20,20,true,100)==0,"hold before loss");
        expect(fresh.waitStatus(100).contains("10秒") && fresh.waitStatus(299).contains("1秒"),"timer");
        fresh.begin();
        for(int i=0;i<FrontArmor.CAP;i++)fresh.vehicle(i,0,0,0,false,false);
        fresh.finish();
        expect(fresh.release(0,20,20,true,110)==7,"last armor lost");
        expect(fresh.waitStatus(111).isEmpty(),"clear timer");
        sample(fresh,100,240,false,false);
        expect(fresh.release(7,20,20,true,120)==0,"hold before losing contact");
        expect(fresh.release(0,20,0,false,130)==0,"do not attack empty target");
        expect(fresh.release(0,20,20,true,340)==0,"no stale sortie");
        for(int size=2;size<=70;size++)expect(fresh.post(size)>=0 && fresh.post(size)<size,"post bounds");
        var roster=new FrontRoster();
        roster.searched=3;
        for(int i=0;i<6;i++)expect(!roster.consolidate(3,false,false),"armor alone cannot claim");
        for(int i=0;i<6;i++)expect(!roster.consolidate(3,true,true),"occupied by both");
        for(int i=0;i<4;i++)expect(roster.consolidate(3,true,false)==(i==3),"four stable sweeps");
        System.out.println("FormationCheck passed "+checks+" checks");
    }
}
