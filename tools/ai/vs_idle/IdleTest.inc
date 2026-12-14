   workerTest();
   IdleProof state=null;
   for(int t=0;t<=1200;t+=20) {
      state=IdleProof.sample(state,t,0,0,0);
      assert state.ready(t,1200)==(t>=1200);
      assert state.ready(t,0)==(t>=200);
   }
   assert !IdleProof.stationary(0,0.001) && !IdleProof.stationary(0.01,0);
   assert !IdleProof.stationary(Double.NaN,0) && IdleProof.stationary(0,0);
   assert !IdleProof.sample(state,1220,0.26,0,0).ready(1220,0);
   assert !IdleProof.sample(state,1240,0,0,0).ready(1240,0);
   assert IdleProof.sample(state,1220,Double.NaN,0,0)==null;

   PhysicsIslandTelemetry.configure(true,true);
   var first=world;
   var a=body(true,0,0,0);
   var b=body(true,4,0,0);
   assert a.getPhysicsBodyId()==0;
   flush(a,101); flush(b,102); step();
   world=KrunchBootstrap.INSTANCE.createKrunchPhysicsWorld();
   KrunchBootstrap.INSTANCE.setKrunchSettings(world,settings);
   var c=body(true,0,0,0);
   assert c.getPhysicsBodyId()==0;
   flush(c,103); step();
   PhysicsIslandTelemetry.publish();
   var snap=PhysicsIslandTelemetry.peek();
   var rows=PhysicsIslandTelemetry.details();
   System.out.println(snap+" "+rows);
   assert snap.forceFlushHits()==3 && snap.islandCount()==2 && snap.worldPreNs()>0;
   assert rows.size()==2 && rows.get(0).world()!=rows.get(1).world();
   assert rows.stream().allMatch(r->r.nanos()>0 && r.nanos()==r.frameWork());
   assert rows.stream().anyMatch(r->new HashSet<>(r.ships()).equals(Set.of(101L,102L)));
   assert rows.stream().anyMatch(r->r.ships().equals(List.of(103L)));
   assert PhysicsIslandTelemetry.hottestIslandShipIds().equals(new HashSet<>(rows.get(0).ships()));
   step(); PhysicsIslandTelemetry.publish();
   assert PhysicsIslandTelemetry.hottestIslandShipIds().isEmpty();
   c.setStatic(true); step(); PhysicsIslandTelemetry.publish();
   assert PhysicsIslandTelemetry.details().isEmpty() && PhysicsIslandTelemetry.frames()==1;
   assert PhysicsIslandTelemetry.peek().islandStepNsMax()==0;

   var fleet = new ArrayList<PhysicsBodyReference<?>>();
   for(int i=0;i<48;i++) fleet.add(body(true,40+32*i,0,0));
   PhysicsIslandTelemetry.configure(false,false);
   for(int j=0;j<150;j++) step();
   long[] active=new long[9], parked=new long[9];
   for(int i=0;i<9;i++) {
      if(i%2==0) { active[i]=bench(fleet,48); parked[i]=bench(fleet,8); }
      else { parked[i]=bench(fleet,8); active[i]=bench(fleet,48); }
   }
   bench(fleet,48);
   Arrays.sort(active); Arrays.sort(parked);
   System.out.printf(Locale.ROOT,"PASS median ns/step dynamic48=%d dynamic8=%d restored=48 change=%.1f%%%n",
           active[4],parked[4],100.0*(parked[4]/(double)active[4]-1));
 }

 static long bench(List<PhysicsBodyReference<?>> fleet,int active) throws Exception {
   for(int i=0;i<fleet.size();i++) fleet.get(i).setStatic(i>=active);
   for(int i=0;i<20;i++) step();
   PhysicsIslandTelemetry.configure(true,true);
   for(int i=0;i<active;i++) PhysicsIslandTelemetry.observe(fleet.get(i),200L+i);
   step();
   PhysicsIslandTelemetry.publish();
   assert PhysicsIslandTelemetry.details().stream().mapToInt(r->r.ships().size()).sum()==active;
   assert PhysicsIslandTelemetry.details().stream().mapToInt(IslandCost::bodies).sum()==active;
   assert PhysicsIslandTelemetry.details().stream().mapToLong(IslandCost::nanos).sum()==PhysicsIslandTelemetry.details().get(0).frameWork();
   PhysicsIslandTelemetry.configure(false,false);
   long start=System.nanoTime();
   for(int i=0;i<120;i++) step();
   return (System.nanoTime()-start)/120;
 }

 static void flush(PhysicsBodyReference<?> b,long id) throws Exception {
   var api=org.valkyrienskies.core.impl.shadow.Aw.class;
   var pipeline=(org.valkyrienskies.core.impl.shadow.Aw)java.lang.reflect.Proxy.newProxyInstance(
           api.getClassLoader(),new Class<?>[]{api},(proxy,method,params)->null);
   var ship=new org.valkyrienskies.core.impl.game.ships.PhysShipImpl(id,b,List.of(),
           new org.valkyrienskies.core.impl.game.ships.PhysInertia(10,new Matrix3d()),b.getPoseVel(),0,pipeline,
           new org.valkyrienskies.core.impl.game.ships.WingManagerImpl());
   ship.applyQueuedForces();
 }
 static void workerTest() throws Exception {
   ShipCostMeter.configure(true);
   PhysicsIslandTelemetry.configure(true,true);
   var api=org.valkyrienskies.core.impl.shadow.Aw.class;
   var pipeline=(org.valkyrienskies.core.impl.shadow.Aw)java.lang.reflect.Proxy.newProxyInstance(
           api.getClassLoader(),new Class<?>[]{api},(proxy,method,params)->null);
   var aq=new org.valkyrienskies.core.impl.shadow.Aq(pipeline);
   var cfg=aq.getClass().getDeclaredField("l");cfg.setAccessible(true);
   ((KrunchPhysicsWorldSettings)cfg.get(aq)).setSubSteps(16);
   var candidate=body(true,0,1,0);
   var reference=body(true,80,1,0);
   var klass=Class.forName("org.valkyrienskies.core.impl.shadow.Aq$d$a$1$a");
   var ctor=klass.getDeclaredConstructors()[0];ctor.setAccessible(true);
   var method=klass.getDeclaredMethod("invokeSuspend",Object.class);method.setAccessible(true);
   var cont=new kotlin.coroutines.Continuation<kotlin.Unit>(){
     public kotlin.coroutines.CoroutineContext getContext(){return kotlin.coroutines.EmptyCoroutineContext.INSTANCE;}
     public void resumeWith(Object result){throw new AssertionError();}
   };
   for(int n:new int[]{16,12,8,4,16}){
      for(int t=0;t<20;t++){
         IslandScheduler.publish(n==16?Map.of():Map.of(123L,n));
         PhysicsIslandTelemetry.observe(candidate,123);
         PhysicsIslandTelemetry.observe(reference,124);
         for(var i:world.preStep(ZERO,DT)){
            Object job=ctor.newInstance(i,ZERO,DT,true,aq,DT/16,cont);
            Object result=method.invoke(job,kotlin.Unit.INSTANCE);
            assert result==kotlin.Unit.INSTANCE;
         }
         world.postStep();
      }
      PhysicsIslandTelemetry.publish();
      var meter=ShipCostMeter.last().get(123L);
      System.out.println("actual worker N="+meter.steps+" samples="+meter.samples+" x="+candidate.getPoseVel().getPos().x());
      assert meter.steps==n && meter.samples==20 && ShipCostMeter.last().get(124L).steps==16;
      assert java.lang.Math.abs(reference.getPoseVel().getPos().x()-candidate.getPoseVel().getPos().x()-80)<0.0001;
   }
   assert IslandScheduler.reduced()==60 && IslandScheduler.saved()==480;
   assert java.lang.Math.abs(candidate.getPoseVel().getPos().x()-2.5)<0.0001;
   System.out.println("PASS actual VS worker mixed steps");
   IslandScheduler.reset();
   assert IslandScheduler.update(3)==0 && IslandScheduler.update(3)==0;
   for(int k=0;k<7;k++) IslandScheduler.update(3);
   assert IslandScheduler.pressure()==3;
   assert IslandScheduler.tier(71,0,0,3)==0;
   assert IslandScheduler.tier(400,0,0,3)==4;
   assert IslandScheduler.tier(200,1,0,3)==8;
   assert IslandScheduler.tier(80,1,0,3)==12;
   assert IslandScheduler.tier(400,1,1,3)==0;
   for(int k=0;k<24;k++) IslandScheduler.update(0);
   assert IslandScheduler.pressure()==0;
   IslandScheduler.publish(Map.of(123L,4));
   IslandScheduler.cancel(123);
   assert IslandScheduler.choose(123,16,DT)==16;
   IslandScheduler.publish(Map.of(123L,4));
   var third=body(true,4,0,0);
   PhysicsIslandTelemetry.observe(candidate,123);PhysicsIslandTelemetry.observe(third,125);
   boolean grouped=false;
   for(var i:world.preStep(ZERO,DT)){
       if(i.getBodies().size()>1) {
           grouped=true;
           assert PhysicsIslandTelemetry.steps(i,16,DT)==16;
       }
       i.preStep(ZERO,DT);
       for(int j=0;j<16;j++)i.subStep(ZERO,DT/16,j/16.0);
       i.postStep();
   }
   world.postStep();PhysicsIslandTelemetry.publish();
   assert grouped;
   assert ShipCostMeter.last().get(123L).changes==1;
   assert ShipCostMeter.last().get(123L).members.contains(125L);
   var cost=ShipCostMeter.last().get(123L);
   assert cost.chunks>0;
   System.out.println("PASS governor, control wake and island merge "+cost.change);
   // Invoke the actual timing wrappers, including lookup callbacks and physical force counters.
   var ship=new org.valkyrienskies.core.impl.game.ships.PhysShipImpl(123L,candidate,List.of(),
           new org.valkyrienskies.core.impl.game.ships.PhysInertia(10,new Matrix3d()),candidate.getPoseVel(),0,pipeline,
           new org.valkyrienskies.core.impl.game.ships.WingManagerImpl());
   var source=new org.valkyrienskies.core.api.ships.ShipForcesInducer() {
      public void applyForces(org.valkyrienskies.core.api.ships.PhysShip p) { p.applyInvariantForce(new Vector3d(1,0,0)); }
      public void applyForcesAndLookupPhysShips(org.valkyrienskies.core.api.ships.PhysShip p,
          kotlin.jvm.functions.Function1<? super Long,? extends org.valkyrienskies.core.api.ships.PhysShip> lookup) {
          p.applyInvariantTorque(new Vector3d(0,1,0));
      }
   };
   com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> plain = a -> {
       assert a.length==2 && a[0]==source && a[1]==ship;
       source.applyForces(ship); return null;
   };
   com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> lookupOp = a -> {
       assert a.length==3 && a[0]==source && a[1]==ship && a[2]==null;
       source.applyForcesAndLookupPhysShips(ship,null); return null;
   };
   for(var m:aq.getClass().getDeclaredMethods()) {
       if(m.getName().contains("radar$plain")) {m.setAccessible(true);m.invoke(aq,source,ship,plain);}
       if(m.getName().contains("radar$lookup")) {m.setAccessible(true);m.invoke(aq,source,ship,null,lookupOp);}
   }
   ship.applyQueuedForces();step();PhysicsIslandTelemetry.publish();
   cost=ShipCostMeter.last().get(123L);
   assert cost.calls==2 && cost.forces==1 && cost.torques==1 && cost.javaNs>0;
   System.out.println("PASS real controller callbacks "+cost.calls+" force="+cost.forces+" torque="+cost.torques);
   IslandScheduler.reset();ShipCostMeter.configure(false);PhysicsIslandTelemetry.configure(false,false);
   for(int n:new int[]{16,12,8,4}){
      world=KrunchBootstrap.INSTANCE.createKrunchPhysicsWorld();
      KrunchBootstrap.INSTANCE.setKrunchSettings(world,settings);
      var a=body(true,0,1,0);var b=body(true,200,1,0);
      var c=body(true,400,1,0);var d=body(true,420,-1,0);
      var e=body(true,600,0,0);var f=body(true,620,0,0);
      var constraint=new org.valkyrienskies.physics_api.constraints.AttachmentConstraintData(e.getPhysicsBodyId(),f.getPhysicsBodyId(),0,ZERO,ZERO,1e8,false,20);
      assert world.addConstraint(new org.valkyrienskies.physics_api.constraints.ConstraintAndId(1,constraint));
      var grav=new Vector3d(0,-9.81,0);
      double min=100,drift=0;
      for(int k=0;k<300;k++){
        var force=new Vector3d(512,0,0);
        a.addInvariantForceToNextPhysTick(force);b.addInvariantForceToNextPhysTick(force);e.addInvariantForceToNextPhysTick(force);
        for(var island:world.preStep(grav,DT)){
           island.preStep(grav,DT);
           int m=island.getBodies().contains(a.getPhysicsBodyId())?16:n;
           for(int j=0;j<m;j++)island.subStep(grav,DT/m,(double)j/m);
           island.postStep();
        }
        world.postStep();
        min=java.lang.Math.min(min,d.getPoseVel().getPos().x()-c.getPoseVel().getPos().x());
        drift=java.lang.Math.max(drift,java.lang.Math.abs(f.getPoseVel().getPos().x()-e.getPoseVel().getPos().x()-20));
      }
      var pa=a.getPoseVel().getPos();var pb=b.getPoseVel().getPos();
      double error=java.lang.Math.hypot(pa.x()+200-pb.x(),pa.y()-pb.y());
      assert error<0.18 && a.getPoseVel().getVel().distance(b.getPoseVel().getVel())<0.001;
      assert min>7.9 && min<16 && drift<0.01;
      System.out.printf(Locale.ROOT,"steps=%d position error=%.5f separation=%.4f constraint drift=%.6f%n",n,error,min,drift);
   }

   world=KrunchBootstrap.INSTANCE.createKrunchPhysicsWorld();
   KrunchBootstrap.INSTANCE.setKrunchSettings(world,settings);
   var mixed=new ArrayList<PhysicsBodyReference<?>>();
   var plan=new HashMap<Long,Integer>();
   for(int k=0;k<48;k++) {
      mixed.add(body(true,32*k,0,0));
      if(k>=8)plan.put(1000L+k,8);
   }
   long[][] med=new long[2][9];
   PhysicsIslandTelemetry.configure(true,false);
   for(int pair=-1;pair<9;pair++) for(int alt=0;alt<2;alt++) {
      int reduced=(pair+alt)&1;
      IslandScheduler.publish(reduced==1?plan:Map.of());
      long saved=IslandScheduler.saved();
      long start=0;
      for(int k=-20;k<100;k++){
         if(k==0) start=System.nanoTime();
         if(k%40==0)IslandScheduler.publish(reduced==1?plan:Map.of());
         for(int j=0;j<48;j++)PhysicsIslandTelemetry.observe(mixed.get(j),1000L+j);
         for(var i:world.preStep(ZERO,DT)){
            Object job=ctor.newInstance(i,ZERO,DT,true,aq,DT/16,cont);
            assert method.invoke(job,kotlin.Unit.INSTANCE)==kotlin.Unit.INSTANCE;
         }
         world.postStep();
         if(k%10==0)PhysicsIslandTelemetry.publish();
      }
      if(pair>=0) med[reduced][pair]=(System.nanoTime()-start)/100;
      assert IslandScheduler.saved()-saved==reduced*40*8*120;
   }
   Arrays.sort(med[0]);Arrays.sort(med[1]);
   System.out.printf(Locale.ROOT,"MIXED median ns/step all16=%d eight16+forty8=%d change=%.1f%%%n",
     med[0][4],med[1][4],100.0*(med[1][4]/(double)med[0][4]-1));
   IslandScheduler.reset();PhysicsIslandTelemetry.configure(false,false);
   world=KrunchBootstrap.INSTANCE.createKrunchPhysicsWorld();
   KrunchBootstrap.INSTANCE.setKrunchSettings(world,settings);


 }
}
