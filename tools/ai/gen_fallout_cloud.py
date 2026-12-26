"""Bake a periodic turbulence field for the two slowly shearing fallout decks."""
from pathlib import Path
import random
from PIL import Image

size = 256
rng = random.Random(5313)
grids = [(n, [rng.random() for _ in range(n*n)]) for n in (4, 8, 16, 32, 64, 128)]

def field(grid, x, y):
    n, a = grid
    x, y = x*n % n, y*n % n
    i, j = int(x), int(y)
    u, v = x-i, y-j
    u, v = u*u*(3-2*u), v*v*(3-2*v)
    ii, jj = (i+1)%n, (j+1)%n
    return ((a[j*n+i]*(1-u)+a[j*n+ii]*u)*(1-v)
            + (a[jj*n+i]*(1-u)+a[jj*n+ii]*u)*v)

def cloud(x, y):
    p = x+.15*field(grids[0],x,y)
    q = y+.12*field(grids[1],x,y)
    value = sum(.62**k * (field(g,p,q)-.5) for k,g in enumerate(grids))
    c = max(0,min(1,.49+.95*value))
    return (int(39+142*c),int(33+100*c),int(25+42*c),int(245-60*c))

if __name__ == '__main__':
    dest = Path(__file__).resolve().parents[2]/'src/main/resources/assets/radaraddon/textures/particle/fallout_cloud.png'
    tile = Image.new("RGBA", (size,size))
    tile.putdata([cloud(x/size,y/size) for y in range(size) for x in range(size)])
    tile.save(dest)
