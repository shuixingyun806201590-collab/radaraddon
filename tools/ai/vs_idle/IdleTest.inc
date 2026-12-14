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
}
