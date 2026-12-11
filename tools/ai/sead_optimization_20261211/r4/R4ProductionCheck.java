package com.yourname.radaraddon.destruction;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;

public final class R4ProductionCheck {
    private static int checks;
    private static void check(boolean ok,String what){checks++;if(!ok)throw new AssertionError(what);}
    record Frame(String dim,long ship){}
    static final class Cell {
        final String dim; final long ship; final int id; final boolean kinetic,stale;
        boolean committed;
        Cell(String d,long s,int i,boolean c,boolean k,boolean st){dim=d;ship=s;id=i;committed=c;kinetic=k;stale=st;}
        Cell copy(){return new Cell(dim,ship,id,committed,kinetic,stale);}
    }
    private static String simulate(List<Cell> original,List<Frame> frames,boolean indexed){
        List<Cell> cells=new ArrayList<>();for(Cell c:original)cells.add(c.copy());
        DestructionFrameIndex<Cell> index=new DestructionFrameIndex<>();
        if(indexed)for(Cell c:cells)if(!c.committed)index.add(c.dim,c.ship,c);
        StringBuilder events=new StringBuilder();int filtered=0;
        for(Frame f:frames){
            List<Cell> matches;
            if(indexed)matches=index.at(f.dim,f.ship);
            else {matches=new ArrayList<>();for(Cell c:cells)if(c.dim.equals(f.dim)&&c.ship==f.ship)matches.add(c);}
            List<Integer> blow=new ArrayList<>();
            for(Cell c:matches)if(!c.committed)blow.add(c.id);
            events.append('F').append(f.dim).append('/').append(f.ship).append(':').append(blow).append(';');
            Set<Integer> retained=new HashSet<>();
            for(int n:blow)if((n*23+f.dim.length())%9!=0)retained.add(n);
            retained.add(-17); // A plugin may add unrelated affected positions.
            for(Cell c:matches)if(!retained.contains(c.id)){if(!c.committed)filtered++;c.committed=true;}
            for(Cell c:matches)if(!c.kinetic&&!c.committed&&!c.stale)events.append('D').append(c.id).append(';');
        }
        events.append("FILTER=").append(filtered).append(";FINAL=");
        for(Cell c:cells)if(c.committed)events.append(c.id).append(',');
        return events.toString();
    }
    private static void testGrouping(){
        Random rnd=new Random(0xDE5A7A4L);
        for(int trial=0;trial<6000;trial++){
            int n=rnd.nextInt(160);
            List<Cell> cells=new ArrayList<>();
            for(int i=0;i<n;i++)cells.add(new Cell("d"+rnd.nextInt(4),rnd.nextInt(7),i,
                    rnd.nextInt(9)==0,rnd.nextBoolean(),rnd.nextInt(11)==0));
            List<Frame> frames=new ArrayList<>();
            for(int f=0;f<1+rnd.nextInt(19);f++)frames.add(new Frame("d"+rnd.nextInt(5),rnd.nextInt(8)));
            check(simulate(cells,frames,false).equals(simulate(cells,frames,true)),"grouped Forge event differs trial="+trial);
        }
        DestructionFrameIndex<Object> index=new DestructionFrameIndex<>();
        Object x=new Object(), y=new Object();index.add("overworld",3,x);index.add("overworld",3,y);
        check(index.at("overworld",3).get(0)==x&&index.at("overworld",3).get(1)==y,"identity/order");
        check(index.at("nether",3).isEmpty()&&index.at("overworld",5).isEmpty(),"missing dimension/ship");
    }
    private static void testParticles(){
        MinecraftServer server=new MinecraftServer();ServerLevel world=new ServerLevel(server);
        for(int tick=1000;tick<1080;tick++){
            server.tick=tick;
            DestructionParticleBudget.enter();DestructionParticleBudget.enter();
            int eligible=0, skipped=0, kept=0;
            for(int i=0;i<1700;i++){
                boolean nonBreak=(i%31)==0;
                if(nonBreak){check(!DestructionParticleBudget.suppress(world,7),"other events unchanged");continue;}
                boolean early=DestructionParticleBudget.exhausted(world);
                boolean suppressed=early||DestructionParticleBudget.suppress(world,2001);
                check(suppressed==(eligible>=32),"early break event effect tick="+tick+" index="+i);
                eligible++; if(early)skipped++; else kept++;
            }
            check(kept==32&&skipped==eligible-32,"budget exactly 32");
            DestructionParticleBudget.leave();DestructionParticleBudget.leave();
            check(!DestructionParticleBudget.exhausted(world),"scope released");
            check(!DestructionParticleBudget.suppress(world,2001),"out-of-scope break unchanged");
        }
        System.out.println("PASS "+checks+" R4 grouped Forge event and early cancelled-particle parity; isolated Java test");
    }
    public static void main(String[] args){testGrouping();testParticles();}
}
