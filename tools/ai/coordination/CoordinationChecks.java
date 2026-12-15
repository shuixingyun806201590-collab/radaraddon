import com.yourname.radaraddon.ai.coordination.*;
import java.util.*;

public class CoordinationChecks {
    static int checks;
    static final UUID A=new UUID(1,2),B=new UUID(3,4);
    static final RegionGoal WILD=new RegionGoal(0,0,-1,-1),CITY=new RegionGoal(20,40,1,0);
    static void check(boolean success,String message) {
        checks++;
        if(!success)throw new AssertionError(message);
    }
    static RegionTask task(int seed) {
        return new RegionTask(new UUID(1234,seed),A,"test",WILD,RegionTask.ADVANCE);
    }
    static Participant group(String name,int role,double gap) {
        return new Participant(name,A,-1,role,.5+gap,.5,1,true,true);
    }
    static Map<String,Participant> units(Participant... values) {
        Map<String,Participant> map=new LinkedHashMap<>();
        for(Participant u:values)map.put(u.key(),u);
        return map;
    }
    static void seeds() {
        Set<Set<String>> mixes=new HashSet<>();
        Map<String,Participant> pool=new LinkedHashMap<>();
        for(int i=0;i<16;i++)pool.put("u"+i,group("u"+i,1<<(i%5),100+i));
        for(int seed=0;seed<100;seed++) {
            RegionTask a=task(seed),b=task(seed);
            TeamPlanner.form(a,pool.values(),Set.of(),0);
            TeamPlanner.form(b,pool.values(),Set.of(),0);
            check(a.active.equals(b.active),"seed replay");
            check(a.active.size()<=8,"group limit");
            check(a.active.keySet().stream().mapToInt(k->pool.get(k).type()).reduce(0,(x,y)->x|y)==31,"all types");
            mixes.add(Set.copyOf(a.active.keySet()));
        }
        check(mixes.size()>=3,"mix diversity");
        System.out.println("100 seeds, unique member sets = "+mixes.size());
        for(int i=0;i<120;i++)pool.put("far"+i,group("far"+i,1,1));
        pool.put("rare",group("rare",8,100000));
        pool.entrySet().removeIf(e->e.getValue().type()==8 && !e.getKey().equals("rare"));
        RegionTask t=task(43);
        TeamPlanner.form(t,pool.values(),Set.of(),0);
        check(t.active.containsKey("rare"),"rare type beyond search limit");
        for(int i=0;i<10;i++){
            t.active.clear(); TeamPlanner.form(t,pool.values(),Set.of(),i);
            check(t.recent.size()<=3,"history bound");
        }
    }
    static void permissions() {
        Participant other=new Participant("other",B,-1,1,1,1,1,true,true);
        Participant world=new Participant("world",null,1,1,1,1,1,true,true);
        Participant mine=group("mine",2,48);
        var pool=units(mine,other,world);
        RegionTask t=task(1);
        TeamPlanner.form(t,pool.values(),Set.of(),1);
        check(t.active.keySet().equals(Set.of("mine")),"private by default");
        t.joined.add(B);
        TeamPlanner.form(t,pool.values(),Set.of(),2);
        check(t.active.keySet().equals(Set.of("mine","other")),"opt in");
        t.joined.remove(B);
        TeamPlanner.update(t,pool,3,true);
        check(!t.active.containsKey("other"),"opt out releases");
        t.mask=1;
        TeamPlanner.form(t,pool.values(),Set.of(),4);
        check(t.active.isEmpty(),"category disabled");
        t.mask=31; t.selected.add("mine");
        TeamPlanner.form(t,pool.values(),Set.of("mine"),5);
        check(t.active.isEmpty(),"reserved");
        TeamPlanner.form(t,pool.values(),Set.of(),6);
        pool.put("mine",new Participant("mine",A,-1,2,1,1,1,false,true));
        TeamPlanner.update(t,pool,7,true);
        check(t.active.isEmpty(),"manual override");
        t.reselect=true;
        check(!t.permits(mine),"restore selection safely");
        RegionTask nativeTask=new RegionTask(A,null,"",CITY,0);
        TeamPlanner.form(nativeTask,pool.values(),Set.of(),0);
        check(nativeTask.active.keySet().equals(Set.of("world")),"campaign isolated");
        nativeTask.move(WILD,0);
        TeamPlanner.update(nativeTask,pool,1,true);
        check(nativeTask.active.isEmpty(),"town isolated");
    }
    static void barriers() {
        RegionTask t=task(2);
        var pool=units(group("fast",2,70),group("slow",1,120),group("air",4,0));
        TeamPlanner.form(t,pool.values(),Set.of(),0);
        check(!TeamPlanner.update(t,pool,0,true),"air must not finish mixed group");
        check(!t.active.get("fast").goal().equals(t.active.get("slow").goal()),"distinct ground destinations");
        check(t.active.get("air").goal().equals(WILD),"air centre");
        check(t.active.get("fast").waiting() && !t.active.get("air").waiting(),"wait only fast ground member");
        TeamPlanner.update(t,pool,50,true);
        check(!t.active.get("fast").waiting(),"timeout");
        TeamPlanner.update(t,pool,301,true);
        check(!t.active.containsKey("slow"),"stuck release");
        pool.put("spare",group("spare",1,60));
        TeamPlanner.form(t,pool.values(),Set.of(),302);
        check(t.active.containsKey("spare") && !t.active.containsKey("slow"),"replace without retry loop");
        check(t.needsUpdate(502),"cooldown expires");
        t.move(WILD,RegionTask.GATHER);
        check(t.dirty && t.stage==1,"retask");
        pool.remove("fast"); pool.remove("air");
        pool.put("spare",group("spare",1,13));
        check(!TeamPlanner.update(t,pool,510,true),"gather radius");
        check(t.active.size()==1,"loss release");
        pool.put("spare",group("spare",1,12));
        check(!TeamPlanner.update(t,pool,520,false),"unloaded");
        check(TeamPlanner.update(t,pool,530,true),"gather reached");
        t.move(WILD,0);
        pool.put("spare",new Participant("spare",A,-1,1,1,1,1,true,false));
        check(!TeamPlanner.update(t,pool,540,true),"virtual group cannot take a point");
        pool.put("spare",group("spare",1,48));
        check(TeamPlanner.update(t,pool,541,true),"wild radius");
        pool.clear();pool.put("air",group("air",8,100));
        TeamPlanner.form(t,pool.values(),Set.of(),550);
        check(TeamPlanner.update(t,pool,551,true),"air-only task");
    }
    static void stages() {
        RegionTask t=task(12);
        check(!t.append(WILD),"duplicate");
        for(int i=0;i<12;i++)check(t.append(new RegionGoal(i+1,0,-1,-1)),"enqueue");
        check(!t.append(CITY),"queue limit");
        check(!t.complete(false,true,()->CITY) && t.queue.size()==12,"no early progress");
        for(int i=1;i<=12;i++)check(t.complete(true,false,()->CITY) && t.goal.x()==i,"queue first");
        check(t.complete(true,false,()->CITY) && t.order==RegionTask.HOLD,"wild hold");
        t.move(CITY,0);
        check(!t.complete(true,false,()->WILD) && t.goal.equals(CITY),"capture required");
        RegionGoal adjacent=new RegionGoal(1,1,1,1);
        check(t.complete(true,true,()->adjacent) && t.goal.equals(adjacent),"adjacent city");
        check(t.complete(true,true,()->null) && t.order==RegionTask.HOLD,"end of city");
        t.move(CITY,RegionTask.RETURN);
        check(!t.complete(true,true,()->WILD),"no auto advance on return");
    }
    public static void main(String[] args) {
        seeds(); permissions(); barriers(); stages();
        RegionTask parent=task(80);
        UUID batch=UUID.randomUUID();
        parent.direct("F1",WILD,0,false,batch);
        parent.direct("T2",WILD,0,false,batch);
        parent.direct("T2",CITY,2,true,batch);
        check(parent.route("F1").queue.isEmpty(),"separate queue");
        check(!parent.permits(group("T2",2,2)),"no fallback overlap");
        var truck=parent.route("T2");
        parent.direct("F1",CITY,3,false,UUID.randomUUID());
        check(parent.route("T2")==truck && truck.queue.size()==1,"no overwrite");
        check(truck.complete(true,false,()->null) && truck.order==2 && truck.goal.equals(CITY),"mixed modes");
        check(!truck.complete(true,true,()->null) && truck.phase.equals("集结完成"),"no automatic city advance");
        check(parent.route("F1").order==3,"independent return");
        List<Participant> pool=new ArrayList<>();
        for(int i=0;i<48;i++)pool.add(group("k"+i,1<<(i%5),i*9));
        long[] times=new long[2000];
        for(int i=-250;i<times.length;i++) {
            RegionTask t=task(i);
            long start=System.nanoTime();
            TeamPlanner.form(t,pool,Set.of(),1);
            if(i>=0)times[i]=System.nanoTime()-start;
        }
        Arrays.sort(times);
        System.out.printf(Locale.ROOT,"%d checks, form only (48 candidates) mean %.3f ms, p95 %.3f ms, p99 %.3f ms%n",
            checks,Arrays.stream(times).average().orElseThrow()/1e6,times[1899]/1e6,times[1979]/1e6);
    }
}
