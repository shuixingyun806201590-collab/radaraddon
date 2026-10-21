"""Export the reduced three-block request, preserving the earlier full-kit draft."""
from pathlib import Path
root=Path(__file__).resolve().parent
# Use only the original exporter definitions; never execute the old kit geometry.
helpers=(root/'build.py').read_text(encoding='utf8').split('\ne=[]\n',1)[0]
scope={'__file__':str(root/'modules/build.py'),'__name__':'__main__'}
exec(compile(helpers,str(root/'build.py'),'exec'),scope)
exec(compile((root/'modules_geometry.py').read_text(encoding='utf8'),str(root/'modules_geometry.py'),'exec'),scope)
