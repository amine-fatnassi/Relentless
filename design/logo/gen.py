import math
H='<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256">'
# A: R whose leg is a play triangle
a = H + '''<path d="M76 70V190 M76 70H128A40 40 0 0 1 128 150H76" fill="none" stroke="#000" stroke-width="36" stroke-linecap="round" stroke-linejoin="round"/>
<path d="M120 168 L120 206 Q120 220 132 213 L188 182 Q200 175 188 168 L162 153 Z" fill="#000"/></svg>'''
open('a-r-play-v1.svg','w').write(a)
# B: three bars whose tops/bottoms trace a play triangle
x0,apex,h0=60,212,168
bars=''
for cx in (82,132,182):
    w=36; h=h0*(apex-cx)/(apex-x0)
    h=max(h,w)
    bars+=f'<rect x="{cx-w/2}" y="{128-h/2:.1f}" width="{w}" height="{h:.1f}" rx="{w/2}"/>'
open('b-pulse-v1.svg','w').write(H+bars+'</svg>')
# C: spiral groove (never-ending track)
s=26; x=128; d=f'M{x} 128'; r=s/2; up=True; pts=[]
for k in range(5):
    nx = x + (2*r if up else -2*r)
    d+=f' A{r} {r} 0 0 1 {nx} 128'
    x=nx; r+=s/2; up=not up
# recentre: compute bbox roughly by shifting
open('c-groove-v1.svg','w').write(H+f'<g transform="translate(-6 0)"><path d="{d}" fill="none" stroke="#000" stroke-width="18" stroke-linecap="round"/></g></svg>')
