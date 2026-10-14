"""Run from repository root with JAVA_HOME set. Adds observation only to Grok's harness.
Compiles the same production kernel. Exit 1 when any alleged evasion fixture hit
before the evasion began. Does not change the production files or target trajectory.
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path('tools/ai').resolve()))
import probe_flight_kernel as probe

needle = 'if (t<tJink) continue;'
if probe.SOURCE.count(needle) != 1:
    raise SystemExit('Harness changed: inspect insertion point before replay')
probe.SOURCE = probe.SOURCE.replace('static int fails;', 'static int fails; static int earlyContacts;')
probe.SOURCE = probe.SOURCE.replace(needle, '''if(t<tJink && dist<4) {
 earlyContacts++;
 System.out.printf(java.util.Locale.ROOT,"EARLY_CONTACT role=%s case=%d tick=%d evadeAt=%d distance=%.4f%n",agm?"AGM":"AAM",n,t,tJink,dist);
}
if (t<tJink) continue;''')
probe.SOURCE = probe.SOURCE.replace('  gates();', '  gates();\n  check("no contacts before evasion", earlyContacts==0);')
probe.main()
