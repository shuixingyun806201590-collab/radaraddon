"""Assembly calculator through actual (optionally sealed jar) facade, plus existing controller/predictor suite."""
import test_munition_g2_core as base
EXTRA=r''' static void assembly(){
 var list=new ArrayList<FlightAssemblyModule>();
 list.add(new FlightAssemblyModule(-1,2,1,2,0));list.add(new FlightAssemblyModule(1,2,1,2,2));
 var input=new FlightAssemblyInput(list,new FlightAssemblyEngine(2,8,10,3,.25));list.clear();
 var p=FlightKernel.assemble(MunitionProfile.prototypeRocket(),input);
 near(p.dryMassKg,4,0,"dry mass sum");near(p.initialFuelMassKg,2,0,"actual fuel sum");
 near(p.massCenters.dryZ(),0,0,"dry center");near(p.massCenters.fuelZ(),1,0,"fuel center");
 near(p.dryInertiaX,19.0/3,1e-12,"parallel axis dry");near(p.dryInertiaZ,2,1e-12,"axial dry");
 near(p.fuelInertiaX,7.0/6,1e-12,"own center fuel");near(p.fuelInertiaZ,1,1e-12,"axial fuel");
 near(p.stageThrustNewtons(0),60,0,"boost force");near(p.stageThrustNewtons(1),18,0,"sustain force");
 near(p.stageMassFlowKgPerSecond(0),.25,0,"boost consumption");near(p.stageMassFlowKgPerSecond(1),.1875,0,"sustain consumption");
 check(input.modules().size()==2,"defensive input copy");
 var out=new FlightStepResult();var scratch=new FlightScratch();var s=p.initialState();var env=new EnvironmentSnapshot();env.gravityY=0;env.densityKgPerBlock3=0;
 var c=new FlightCommand();c.ignitionRequested=false;FlightKernel.step(p,s,c,env,out,scratch);
 near(out.nextState.fuelMassKg,2,0,"cold fuel retained");near(out.nextState.velocityZ,0,0,"cold no hidden boost");
 c.ignitionRequested=true;for(int i=0;i<201;i++){FlightKernel.step(p,s,c,env,out,scratch);check(out.valid,"assembly finite burn");s.copyFrom(out.nextState);}
 near(s.fuelMassKg,0,1e-10,"finite total fuel");check(s.enginePhase==MunitionState.ENGINE_COAST,"burn ends");
 var dry=FlightKernel.assemble(MunitionProfile.prototypeBomb(),new FlightAssemblyInput(input.modules(),null));check(dry.stageCount()==0,"explicit unpowered assembly");
 boolean bad=false;try{new FlightAssemblyInput(java.util.List.of(),null);}catch(IllegalArgumentException ex){bad=true;}check(bad,"empty rejected");
 bad=false;try{new FlightAssemblyModule(0,1,1,Double.NaN,0);}catch(IllegalArgumentException ex){bad=true;}check(bad,"invalid mass rejected");
 bad=false;try{FlightKernel.assemble(p,new FlightAssemblyInput(java.util.List.of(new FlightAssemblyModule(0,1,1,1,0)),input.engine()));}catch(IllegalArgumentException ex){bad=true;}check(bad,"powered empty tank rejected");
 }'''
base.HARNESS=base.HARNESS.replace(' public static void main(',EXTRA+' public static void main(').replace('{controller();','{assembly();controller();').replace(' G2 assertions',' G4+G2 assertions')
if __name__=='__main__':base.main()
