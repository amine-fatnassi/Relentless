H='<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256">'
# A v2: centred vertically, small gap so the play shape reads on its own
a = H + '''<g transform="translate(-2 -10)"><path d="M76 70V190 M76 70H128A40 40 0 0 1 128 150H76" fill="none" stroke="#000" stroke-width="36" stroke-linecap="round" stroke-linejoin="round"/>
<path d="M124 172 L124 210 Q124 224 136 217 L192 186 Q204 179 192 172 L166 157 Z" fill="#000"/></g></svg>'''
open('a-r-play-v2.svg','w').write(a)
x0,apex,h0=46,236,180
bars=''
for cx in (80,130,180):
    w=36; h=max(h0*(apex-cx)/(apex-x0),w)
    bars+=f'<rect x="{cx-w/2}" y="{128-h/2:.1f}" width="{w}" height="{h:.1f}" rx="{w/2}"/>'
open('b-pulse-v2.svg','w').write(H+bars+'</svg>')
s=26; x=0; d=f'M0 0'; r=s/2; up=True; xs=[0]; ys=[0]
for k in range(5):
    nx = x + (2*r if up else -2*r)
    d+=f' A{r} {r} 0 0 1 {nx} 0'
    ys.append(-r if up else r); xs+= [x, nx]
    x=nx; r+=s/2; up=not up
cx=(min(xs)+max(xs))/2; cy=(min(ys)+max(ys))/2
open('c-groove-v2.svg','w').write(H+f'<path transform="translate({128-cx} {128-cy})" d="{d}" fill="none" stroke="#000" stroke-width="18" stroke-linecap="round"/></svg>')
