# Render modern Wi-Fi icons in the BB10 bars' style (white lit / 30% unlit, rounded ends).
# The status bar Wi-Fi view is a fixed 15x15dp square that scales the image to fit, so the canvas
# is 96px = --icon dp (the view size, status_bar_wifi_signal_size; stock 15, raised by apply.sh).
# The fan keeps its size in dp; --gap leaves empty space on the right (gap before "4G").
# Fan: 13dp tall (bars are 11.875dp), arcs +-40deg so it still fits the width before the gap.
# Output: <out>/wifi_<level>.png (0..4) and <out>/wifi_noinet_<level>.png (with a small "!").
# Usage: python3 -I render_wifi.py <outdir> [--icon 17] [--gap 1.4] [--height 13] [--span 40] [--stroke 1.55] [--dim 77]
import argparse, math
from PIL import Image, ImageDraw
p=argparse.ArgumentParser(); p.add_argument('out')
p.add_argument('--height',type=float,default=13); p.add_argument('--stroke',type=float,default=1.55)
p.add_argument('--dim',type=int,default=77)
p.add_argument('--span',type=float,default=40,help='half-angle of the arcs in degrees (smaller = narrower/taller look)')
p.add_argument('--icon',type=float,default=17); p.add_argument('--gap',type=float,default=1.4)
p.add_argument('--density',type=float,default=208,help='screen dpi; output PNG = on-screen pixel size (1:1, no runtime downscale = no jaggies)')
p.add_argument('--out-dp',type=float,default=24,help='PNG pixel size in dp. Lists like the Internet dialog draw it 1:1 (24dp = stock size); the status bar scales it into its --icon dp square (1.4x down: no jaggies)')
o=p.parse_args()
OUT=round(o.out_dp*o.density/160)
SS=16; N=96; PXDP=N/o.icon
LEFTW=N-o.gap*PXDP   # drawing area width (px); the fan is centered in it
def fan(lvl, noinet):
    im=Image.new('RGBA',(N*SS,N*SS),(0,0,0,0)); d=ImageDraw.Draw(im)
    H0=o.height*PXDP; H=H0*(0.84 if noinet else 1.0); w=o.stroke*PXDP; dot=w*0.85
    # geometry: dot + 3 arcs, spaced evenly; outer arc top at (cy - r3 - w/2)
    r3=H-dot-w/2; step=(r3-dot)/3.0; radii=[dot+step*0.95+0.2*w, dot+step*1.95+0.1*w, r3]
    top=(N-H0)/2+(H0-H); cy=top+r3+w/2   # same bottom as the full-size fan
    span=o.span if not noinet else o.span-2
    cx=LEFTW/2 if not noinet else LEFTW/2-9*PXDP/6.4
    S=lambda v: v*SS
    def col(lit): return (255,255,255,255 if lit else o.dim)
    # dot
    d.ellipse([S(cx-dot),S(cy-dot),S(cx+dot),S(cy+dot)],fill=col(lvl>=1))
    for i,r in enumerate(radii):
        c=col(lvl>=i+2)
        a0,a1=270-span,270+span
        d.arc([S(cx-r),S(cy-r),S(cx+r),S(cy+r)],a0,a1,fill=c,width=int(S(w)))
        rm=r-w/2  # PIL draws the stroke inward from the bbox edge: centerline radius = r - w/2
        for a in (a0,a1):
            ex=cx+rm*math.cos(math.radians(a)); ey=cy+rm*math.sin(math.radians(a))
            d.ellipse([S(ex-w/2),S(ey-w/2),S(ex+w/2),S(ey+w/2)],fill=c)
    if noinet:  # small "!" on the right
        x=LEFTW-9*PXDP/6.4; t0=(N-H0)/2; d.rounded_rectangle([S(x-w/2),S(t0+H0*0.30),S(x+w/2),S(t0+H0*0.72)],radius=S(w/2),fill=col(True))
        d.ellipse([S(x-w*0.6),S(cy-w*1.2),S(x+w*0.6),S(cy)],fill=col(True))
    return im.resize((OUT,OUT),Image.LANCZOS)
for l in range(5):
    fan(l,False).save(f"{o.out}/wifi_{l}.png"); fan(l,True).save(f"{o.out}/wifi_noinet_{l}.png")
