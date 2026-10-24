"""Original, stylized Lancet-inspired game prop. No imported meshes or functional engineering."""
from pathlib import Path
import copy, json, math
import numpy as np


ROOT=Path(__file__).resolve().parent
parts=[]
F=[[0,2,1],[0,3,2],[4,5,6],[4,6,7],[0,1,5],[0,5,4],[3,7,6],[3,6,2],[0,4,7],[0,7,3],[1,2,6],[1,6,5]]
def mesh(g,t,v,f): parts.append(dict(group=g,tile=t,vertices=np.array(v,float),faces=np.array(f,int),original=0))
def box(g,t,c,s):
    mesh(g,t,np.array([[-1,-1,-1],[1,-1,-1],[1,1,-1],[-1,1,-1],[-1,-1,1],[1,-1,1],[1,1,1],[-1,1,1]])*np.array(s)/2+c,F)
def beam(g,t,a,b,w,h=None):
    a=np.array(a,float);b=np.array(b,float);axis=b-a;axis/=np.linalg.norm(axis)
    ref=[1,0,0] if abs(axis[1])>.95 else [0,1,0]
    side=np.cross(axis,ref);side/=np.linalg.norm(side);up=np.cross(side,axis)
    mesh(g,t,[p+side*x*w/2+up*y*(h or w)/2 for p in (a,b) for x,y in [(-1,-1),(1,-1),(1,1),(-1,1)]],F)
def lathe(g,t,profile,c=(0,0,0),n=12):
    v=[[r*math.cos(a)+c[0],r*math.sin(a)+c[1],z+c[2]] for z,r in profile for a in np.arange(n)*math.tau/n]
    f=[]
    for k in range(len(profile)-1):
        for i in range(n):
            a=k*n+i;b=k*n+(i+1)%n;d=(k+1)*n+i;e=(k+1)*n+(i+1)%n
            f.extend([[a,b,e],[a,e,d]])
    v.extend([[c[0],c[1],profile[0][0]+c[2]],[c[0],c[1],profile[-1][0]+c[2]]])
    for i in range(n):f.extend([[len(v)-2,(i+1)%n,i],[len(v)-1,(len(profile)-1)*n+i,(len(profile)-1)*n+(i+1)%n]])
    mesh(g,t,v,f)
def prism(g,t,poly,thickness):
    # Polygon in x/z; thin y extrusion preserves real sloped edges.
    v=[[x,y,z] for y in (-thickness/2,thickness/2) for x,z in poly];n=len(poly);f=[]
    for i in range(1,n-1):f.extend([[0,i+1,i],[n,n+i,n+i+1]])
    for i in range(n):j=(i+1)%n;f.extend([[i,j,n+j],[i,n+j,n+i]])
    mesh(g,t,v,f)
