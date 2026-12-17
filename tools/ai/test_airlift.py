"""Run CityAirlift's real bookkeeping with a simulated server and transport."""
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess

root = Path(__file__).resolve().parents[2]
campaign = "com.yourname.radaraddon.campaign"
src = root / "src/main/java" / campaign.replace(".", "/")
with TemporaryDirectory() as temp:
    def stub(pkg, name, body):
        Path(temp, name + ".java").write_text(
            "package " + pkg + ";\nimport java.util.*; import net.minecraft.server.level.ServerLevel; "
            "import com.yourname.radaraddon.para.ParatrooperEntity; import net.minecraft.world.phys.Vec3; "
            "import com.yourname.radaraddon.radionet.*; import com.yourname.radaraddon.campaign.*; "
            "import com.yourname.radaraddon.campaign.soldier.*; import com.yourname.radaraddon.campaign.siege.*;\n"
            "public class " + name + " {" + body + "}\n", encoding="utf8")

    addon = "com.yourname.radaraddon"
    stub(addon, "RadarAddonMod", """
        public static RadarAddonMod LOGGER=new RadarAddonMod();
        public void info(String s,Object... a){}
        public void warn(String s,Object... a){}
    """)
    stub("net.minecraft.world.phys", "Vec3", """
        public double x,z;
        public Vec3(double x,double y,double z){this.x=x;this.z=z;}
    """)
    stub("net.minecraft.server.level", "ServerLevel", """
        public long now;
        public Random random=new Random(1);
        public Map<UUID,ParatrooperEntity> actors=new HashMap<>();
        public long getGameTime(){return now;}
        public Object getEntity(UUID id){return actors.get(id);}
        public Object getServer(){return this;}
        public Object dimension(){return this;}
    """)
    stub(addon+".para", "ParatrooperEntity", """
        public boolean landed,removed,aboard;
        public void cityDrop(){}
        public boolean cityLanded(){return landed;}
        public boolean isAlive(){return !removed;}
        public boolean isPassenger(){return aboard;}
        public boolean onGround(){return landed;}
        public void discard(){removed=true;}
        public boolean isRemoved(){return removed;}
    """)
    stub(campaign, "CampaignSavedData", """
        public long clock;
        public Map<String,Double> config=Map.of("airdrop_enabled",1d);
    """)
    stub(campaign, "CityCorps", "public static final CityCorps AIR_ASSAULT=new CityCorps();")
    stub(campaign, "CampaignCitySiege", """
        public static boolean active=true;
        public static int room=15;
        public static int room(ServerLevel l,int town,CityCorps corps){return room-SiegeInfantry.seats.size();}
        public static boolean airborne(ServerLevel l,int t){return active && t==8;}
        public static boolean besieged(int town){return active;}
    """)
    stub(campaign+".siege", "SiegeZone", "public int x=1,z=2,level=64;")
    stub(campaign+".soldier", "SquadTemplate", """
        public static SquadTemplate INFANTRY=new SquadTemplate();
        public int order=15;
        public int[] roster(int n){return new int[]{0,0,0,0,1};}
    """)
    stub(campaign+".soldier", "SiegeInfantry", """
        public static List<Integer> seats=new ArrayList<>();
        public static boolean pendingGarrison(int town,int order){return false;}
        public static int alive(int town){return seats.size();}
        public static int landCityMember(ServerLevel l,CampaignSiegeInfantryOrder o,int squad,int i,ParatrooperEntity p){
            assert o.town==8 && o.kind==15 && o.count==5 && o.sector==1;
            assert squad==(seats.isEmpty()?-1:77);
            assert p.landed && p.isAlive() && !p.aboard;
            seats.add(i);p.discard();return 77;
        }
    """)
    stub(addon+".radionet", "AirdropSortie", """
        public long startTick,id;
        public int campaignSite,phase;
        public static final int DONE=2;
        public Object dim;
        public List<UUID> troops=new ArrayList<>();
    """)
    stub(addon+".radionet", "AirdropOps", """
        public static AirdropSortie f;
        public static int launches;
        public static String launchCampaign(ServerLevel l,int site,String team,Vec3 point,int n,double heading){
            assert n==5 && site>0;
            f=new AirdropSortie();f.dim=l;f.campaignSite=site;f.id=++launches;f.startTick=l.now;
            for(int i=0;i<n;i++){
                UUID id=new UUID(launches,i);f.troops.add(id);l.actors.put(id,new ParatrooperEntity());
            }
            return null;
        }
        public static Iterable<AirdropSortie> sorties(){return List.of(f);}
        public static List<ParatrooperEntity> living(ServerLevel l,AirdropSortie s){
            return s.troops.stream().map(l.actors::get).filter(p->p!=null && p.isAlive()).toList();
        }
        public static void close(Object server,AirdropSortie s,String reason){s.phase=s.DONE;}
    """)
    stub(campaign, "Check", """
        public static void main(String[] args){
            ServerLevel l=new ServerLevel();CampaignSavedData d=new CampaignSavedData();SiegeZone zone=new SiegeZone();
            CityAirlift.request(l,d,8,1,zone,4,900);assert AirdropOps.f==null;
            CityAirlift.request(l,d,8,1,zone,5,900);
            var flight=AirdropOps.f;
            var actors=AirdropOps.living(l,flight);
            actors.get(1).discard();
            actors.get(2).landed=true;actors.get(2).aboard=true;
            CityAirlift.tick(l,true);assert SiegeInfantry.seats.isEmpty();
            d.clock=1200;CityAirlift.request(l,d,8,1,zone,5,900);assert AirdropOps.launches==1;
            actors.get(4).landed=true;
            CityAirlift.tick(l,true);
            CityAirlift.tick(l,true);assert SiegeInfantry.seats.equals(List.of(4));
            flight.phase=AirdropSortie.DONE;
            for(var p:actors){p.landed=true;p.aboard=false;}
            CityAirlift.tick(l,true);assert SiegeInfantry.seats.equals(List.of(4,0,2,3));
            CityAirlift.request(l,d,8,1,zone,5,900);assert AirdropOps.launches==2;
            CampaignCitySiege.active=false;
            CityAirlift.tick(l,true);assert AirdropOps.living(l,AirdropOps.f).isEmpty();
            CampaignCitySiege.active=true;d.clock=2400;
            CityAirlift.request(l,d,8,1,zone,5,900);
            l.now=7300;CityAirlift.tick(l,true);assert AirdropOps.living(l,AirdropOps.f).isEmpty();
            assert SiegeInfantry.seats.size()==4;
            System.out.println("PASS drop capacity, single flight, death, passenger, partial landings, departure, cancellation, timeout");
        }
    """)
    sources = list(Path(temp).glob("*.java")) + [src / (n+".java") for n in ("CityAirlift","AirCorps","CampaignSiegeInfantryOrder")]
    subprocess.run(["javac","-J-Xmx128m","-encoding","UTF-8","-proc:none","-d",temp,*map(str,sources)],check=True)
    subprocess.run(["java","-ea","-Xmx64m","-cp",temp,campaign+".Check"],check=True)
