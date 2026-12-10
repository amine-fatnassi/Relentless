import math
G,GD,INK='#3ddc84','#1fa85f','#073042'
def svg(body,bg): return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256"><clipPath id="c"><circle cx="128" cy="128" r="128"/></clipPath><g clip-path="url(#c)"><rect width="256" height="256" fill="{bg}"/>{body}</g></svg>'

# ---------- E: Equalizer R — vertical bars whose spans trace an R
W=30  # R stroke width
def dseg(px,py,ax,ay,bx,by):
    dx,dy=bx-ax,by-ay; t=max(0,min(1,((px-ax)*dx+(py-ay)*dy)/(dx*dx+dy*dy)))
    return math.hypot(px-ax-t*dx,py-ay-t*dy)
def inR(x,y,s=1.0):
    # skeleton scaled around 128,128
    def S(p): return (128+(p[0]-128)*s,128+(p[1]-128)*s)
    segs=[((84,52),(84,204)),((84,52),(132,52)),((132,132),(84,132)),((128,132),(178,204))]
    for a,b in segs:
        a,b=S(a),S(b)
        if dseg(x,y,*a,*b)<=W*s/2: return True
    cx,cy=S((132,92)); r=40*s
    if x>=cx and abs(math.hypot(x-cx,y-cy)-r)<=W*s/2: return True
    return False
def eq_bars():
    cols=[70+i*18 for i in range(7)]  # bar centres
    bars=[]
    for x in cols:
        ys=[y/2 for y in range(40*2,220*2) if inR(x,y/2)]
        if not ys: continue
        segs=[[ys[0],ys[0]]]
        for y in ys[1:]:
            if y-segs[-1][1]>1: segs.append([y,y])
            else: segs[-1][1]=y
        for a,b in segs:
            if b-a<4: continue
            bars.append((x,a,b))
    return bars
bw=12
eq=''.join(f'<line x1="{x}" y1="{a+bw/2}" x2="{x}" y2="{b-bw/2}" stroke="COL" stroke-width="{bw}" stroke-linecap="round"/>' for x,a,b in eq_bars())
open('e-eq-r.svg','w').write(svg(eq.replace('COL',INK),G))
open('e-eq-r-dark.svg','w').write(svg(eq.replace('COL',G),INK))

# ---------- B: Momentum — three rounded play shapes trailing forward
def tri(x,h=120,w=104,r=14):
    # rounded triangle pointing right, left edge at x, centred vertically
    t,b,p=(x,128-h/2),(x,128+h/2),(x+w,128)
    return f'<path d="M{x} {128-h/2+r} L{x} {128+h/2-r} Q{x} {128+h/2} {x+r*0.9} {128+h/2-r*0.5} L{x+w-r*0.9} {128+r*0.5} Q{x+w} 128 {x+w-r*0.9} {128-r*0.5} L{x+r*0.9} {128-h/2+r*0.5} Q{x} {128-h/2} {x} {128-h/2+r} Z" fill="COL" OP/>'
mom=tri(44).replace('OP','opacity="0.28"')+tri(70).replace('OP','opacity="0.55"')+tri(96).replace('OP','')
open('b-momentum.svg','w').write(svg(mom.replace('COL',INK),G))
open('b-momentum-dark.svg','w').write(svg(mom.replace('COL',G),INK))

# ---------- C: Pulse R — one unbroken line: R stem and bowl, the leg runs on as a sound pulse
pulse='<path d="M84 196 V60 H128 A36 36 0 0 1 128 132 H100 L132 132 L148 108 L166 176 L182 146 H214" fill="none" stroke="COL" stroke-width="18" stroke-linecap="round" stroke-linejoin="round"/>'
open('c-pulse.svg','w').write(svg(pulse.replace('COL',INK),G))
open('c-pulse-dark.svg','w').write(svg(pulse.replace('COL',G),INK))
