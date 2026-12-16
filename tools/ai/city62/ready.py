"""Exercise production choices against synthetic chunk readiness, cancellation and distance changes."""
from pathlib import Path
import subprocess, tempfile
here = Path(__file__).resolve().parent
src = here.parents[2]/"src/main/java/com/yourname/radaraddon/campaign"
impl = (src/"CampaignCityFarWork.java").read_text("utf8")
methods = impl[impl.index("    private final CityReadyWindow"):impl.index("    // Rotate after bounded batches")]
lease = (src/"CampaignFarLease.java").read_text("utf8")
retain = lease[lease.index("    void retainFirst("):lease.index("    void release()")].replace("copyOf(chunks)", "copyOf(keys)")
with tempfile.TemporaryDirectory(prefix="city-ready-") as tmp:
    check = Path(tmp)/"ReadyChecks.java"
    check.write_text((here/check.name).read_text("utf8").replace("    // PRODUCTION_SELECTION",methods).replace("        // PRODUCTION_RETAIN",retain),encoding="utf8")
    subprocess.run(["javac","-J-Xmx128m","-proc:none","-encoding","UTF-8","-d",tmp,check,src/"CityReadyWindow.java"],check=True)
    subprocess.run(["java","-Xmx80m","-cp",tmp,"com.yourname.radaraddon.campaign.ReadyChecks"],check=True)
