"""MTL cannot export Blender MixRGB: explicitly restore original atlas and darkening."""
from pathlib import Path
P=Path(__file__).resolve().parent
for stem in ['patriot_launcher_pac2','patriot_launcher_pac3_mse','patriot_radar','p800_oniks_twin']:
 p=P/(stem+'_destroyed.mtl');s=p.read_text();chunks=s.split('newmtl ');result=chunks[0].splitlines();result[0]="# Blender 4.3.2 MTL File: '"+stem+"_destroyed.blend'";out='\n'.join(result)+'\n'
 for chunk in chunks[1:]:
  if chunk.startswith(stem+'_scorched'):
   lines=[l for l in chunk.splitlines() if not l.startswith(('Kd ','map_Kd '))];chunk='\n'.join(lines)+f'\nKd 0.680000 0.690000 0.670000\nmap_Kd source/{stem}.png\n\n'
  out+='newmtl '+chunk
 p.write_text(out)
 assert f'map_Kd source/{stem}.png' in out
