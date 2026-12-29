"""Run the actual flight scheduler, survey geometry and film clock against synchronous test doubles."""
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess

root = Path(__file__).resolve().parents[3]
src = root / 'src/main/java/com/yourname/radaraddon'
campaign = src / 'campaign'
worldmap = src / 'client/worldmap'
job = (campaign / 'RadioSurvey.java').read_text(encoding='utf8')
job = job[job.index('public final class RadioSurvey'):].replace('@SubscribeEvent ', '')
job = job.replace('com.yourname.radaraddon.RadarAddonMod.', 'RadarAddonMod.')
for old, new in [('BlockPos.MutableBlockPos', 'MutableBlockPos'), ('TickEvent.', ''), ('Heightmap.Types', 'Types')]:
    job = job.replace(old, new)
film = (worldmap / 'RadioReconFilm.java').read_text(encoding='utf8')
with TemporaryDirectory(prefix='radio-survey-') as work:
    folder = Path(work)
    (folder / 'RadioSurvey.java').write_text(
        'import java.util.*; import com.yourname.radaraddon.campaign.SurveyStrip;\n' + job, encoding='utf8')
    (folder / 'RadioReconFilm.java').write_text(film[film.index('import '):], encoding='utf8')
    (folder / 'RadioSurveyChecks.java').write_text(
        Path(__file__).with_name('RadioSurveyChecks.java.txt').read_text(encoding='utf8'), encoding='utf8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', work, str(campaign / 'SurveyStrip.java'),
                    str(folder / 'RadioSurvey.java'), str(folder / 'RadioReconFilm.java'),
                    str(folder / 'RadioSurveyChecks.java')], check=True)
    subprocess.run(['java', '-cp', work, 'RadioSurveyChecks'], check=True)
