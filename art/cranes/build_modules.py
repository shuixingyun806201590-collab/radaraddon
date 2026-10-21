"""Export the reduced three-block request, preserving the earlier full-kit draft."""
from pathlib import Path
root=Path(__file__).resolve().parent
# Use only the original exporter definitions; never execute the old kit geometry.
helpers=(root/'build.py').read_text(encoding='utf8').split('\ne=[]\n',1)[0]
# This reduced set has its own brown/neutral-grey palette; the old kit stays yellow.
for old,new in {
    'crane_yellow':'crane_brown',
    '#d6a52d':'#79553e','#edbd40':'#967057','#b78122':'#5b3f30',
    '#687278':'#747779','#7b8588':'#919496','#59666b':'#595d60',
    '#303c43':'#36393c','#4b5860':'#55595c','#212d32':'#25282b',
    '#29363c':'#a0a2a1','#a47d22':'#5b3f30',
}.items():
    helpers=helpers.replace(old,new)
scope={'__file__':str(root/'modules/build.py'),'__name__':'__main__'}
exec(compile(helpers,str(root/'build.py'),'exec'),scope)
exec(compile((root/'modules_geometry.py').read_text(encoding='utf8'),str(root/'modules_geometry.py'),'exec'),scope)
from smooth_bogie import export_smooth
export_smooth(root/'modules')
