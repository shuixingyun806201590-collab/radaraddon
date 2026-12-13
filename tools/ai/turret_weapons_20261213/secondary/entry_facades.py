"""Only dependencies surrounding the unchanged full GroundTacUnit entry point are replaced."""
FACADES={}
def java(package,name,body):
    FACADES[package.replace('.','/')+'/'+name+'.java']='package '+package+'; public '+body
G='com.yourname.radaraddon.ai.ground';N=G+'.nav';T=G+'.tac';U=G+'.gun';S=G+'.secondary'
java('net.minecraft.server.level','ServerLevel','class ServerLevel {}')
for pkg,n in [(N,'GroundContact'),(N,'GroundNavBudget'),(T,'GroundObs'),(T,'GroundPlatoonNet'),(T,'GroundRoadGraph'),(T,'GroundSightBudget'),(T,'GroundTacRules')]: java(pkg,n,'class '+n+' {}')
java(N,'GroundNavPilot','class GroundNavPilot { public Object map,rules; public String mode="drive"; }')
java(N,'GroundNavState','class GroundNavState { public double x,y,z,heading,speed; }')
java(N,'GroundPlatoon','class GroundPlatoon { public boolean[] detached=new boolean[4]; }')
java(U,'GroundGunEntry','class GroundGunEntry { public Object gunnery(){return new Object();} }')
java(U,'GroundGunRegistry','class GroundGunRegistry { public static void external(long id,boolean b){} }')
java(T,'GroundMode','enum GroundMode { ENGAGE,SCOOT,FLANK,CLOSE,HOLD,SEARCH,REPAIR,BREAK; public String label="mode"; }')
java(T,'GroundPicture','class GroundPicture { public long t; public double x,y,z,heading,speed,homeX,homeZ,marchX,marchZ,leaderX,leaderZ; public boolean immobile; public int rank,mates,matesEngaged; public double[] mateX=new double[4],mateZ=new double[4]; }')
java(T,'GroundMemory','class GroundMemory { public GroundMode mode=GroundMode.ENGAGE; public long targetId; }')
java(T,'GroundOrder','class GroundOrder { public String why="test"; }')
java(T,'GroundTactician','class GroundTactician { public GroundMemory memory=new GroundMemory();public GroundOrder order=new GroundOrder();public GroundTacRules rules;public int calls;public long missiles;public GroundTactician(int id,GroundTacRules r){rules=r;}public void tick(Object... args){calls++;}public double msPerTick(){return 0;} }')
java(G,'GroundNavLink','class GroundNavLink { public static boolean ready=true;public static boolean feed(long id,Object state){return ready;} }')
java(G,'GroundTacSight','interface GroundTacSight {}')
java(G,'GroundTacNav','class GroundTacNav { public int calls;public GroundTacNav(long id,Object p){}public void drive(Object...args){calls++;} }')
java(G,'GroundTacGun','class GroundTacGun { public Object gunnery;public net.minecraft.server.level.ServerLevel level;public GroundTacGun(Object g,long id){gunnery=g;}public int ammo(){return 0;}public String blockReason(){return "none";} }')
java(G,'GroundRcwsGun','class GroundRcwsGun { public double hullHeading;public int ammo(){return 0;}public int missiles(){return 0;}public String blockReason(){return "none";} }')
java(G,'GroundTacDrivable','class GroundTacDrivable { public GroundTacDrivable(Object...args){} }')
java(G,'GroundTacCrew','class GroundTacCrew { public GroundTacCrew(long id){}public void update(Object...args){}public String status(){return "crew";} }')
java(G,'GroundOpticalSight','class GroundOpticalSight { public GroundTacSight base;public GroundOpticalSight(Object level,GroundTacSight b){base=b;} }')
java(G,'GroundTacNoGun','class GroundTacNoGun { public static final Object INSTANCE=new Object(); }')
java(G,'GroundTacTelemetry','class GroundTacTelemetry { public static void sample(Object u,long t){} }')
java(S,'GroundSecondaryWeapons','class GroundSecondaryWeapons { public static int calls;public GroundSecondaryWeapons(long id){}public void tick(Object...args){calls++;}public String status(){return "副武器";} }')
