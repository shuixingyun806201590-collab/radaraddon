from pathlib import Path
import os,subprocess
root=Path(__file__).resolve().parents[3]
out=root/'build/convoy-checks';out.mkdir(exist_ok=True)
cp=str(root/'build/classes/java/main')+os.pathsep+(root/'build/weather-classpath.txt').read_text(encoding='utf-8').strip()
r=root/'src/main/java/com/yourname/radaraddon/campaign'
files=[r/(n+'.java') for n in ['CampaignKind','CampaignUnit','CampaignConvoy','CampaignConvoyVehicle','CampaignConvoyRules','CampaignConvoyHull']]
files.append(r/'road/RoadVerifier.java')
files.append(Path(__file__).with_name('ConvoyChecks.java'))
args=out/'javac.args';args.write_text('\n'.join('"'+str(x).replace('\\','/')+'"' for x in ['-proc:none','-encoding','UTF-8','--release','17','-cp',cp,'-d',out,*files]),encoding='utf-8')
subprocess.run(['javac','@'+str(args)],check=True)
run=out/'java.args';run.write_text('"-cp"\n"'+str(out).replace('\\','/')+os.pathsep+cp.replace('\\','/')+'"\ncom.yourname.radaraddon.campaign.ConvoyChecks',encoding='utf-8')
subprocess.run(['java','@'+str(run)],check=True)
