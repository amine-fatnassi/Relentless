G,INK='#3ddc84','#073042'
def svg(body,bg=G,fg=INK): return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256"><circle cx="128" cy="128" r="128" fill="{bg}"/>{body.replace("FG",fg)}</svg>'
# P1: the bowl IS a play button (solid rounded triangle off the stem), leg below
p1='''<path d="M84 60 Q84 52 92 52 L100 52 L100 204 L92 204 Q84 204 84 196 Z" fill="FG"/>
<path d="M100 52 L108 52 Q116 52 124 57 L176 92 Q186 99 176 106 L124 141 Q116 146 108 146 L100 146 Z" fill="FG"/>
<path d="M118 146 L170 196" stroke="FG" stroke-width="22" stroke-linecap="round"/>'''
# P2: monoline-heavy R, play triangle in the counter
p2='''<path d="M90 204 V60 H134 A40 40 0 0 1 134 140 H90 M128 140 L174 204" fill="none" stroke="FG" stroke-width="24" stroke-linecap="round" stroke-linejoin="round"/>
<path d="M118 86 L118 114 Q118 120 123 117 L143 104 Q147 100 143 96 L123 83 Q118 80 118 86 Z" fill="FG"/>'''
for n,b in [('p1',p1),('p2',p2)]:
    open(n+'.svg','w').write(svg(b)); open(n+'-dark.svg','w').write(svg(b,INK,G))
