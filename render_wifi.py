# Render Android 17 style Wi-Fi icons: a dot and two thick arcs with round ends (white lit / 30% unlit).
# Output PNG = the Wi-Fi view's on-screen size (--icon dp), so the status bar draws it 1:1.
# Levels: 0 nothing lit, 1 dot, 2 dot + inner arc, 3 and 4 everything.
# Output: <out>/wifi_<level>.png (0..4) and <out>/wifi_noinet_<level>.png (with a small "!").
# Usage: python3 -I render_wifi.py <outdir> [--icon 21] [--height 16] [--right 4.5] [--dim 77]
import argparse, math
from PIL import Image, ImageDraw
p=argparse.ArgumentParser(); p.add_argument('out')
p.add_argument('--icon',type=float,default=21,help='Wi-Fi view size in dp (WIFI_DP in build.sh)')
p.add_argument('--density',type=float,default=208,help='screen dpi')
p.add_argument('--height',type=float,default=16,help='icon height in screen px (same as the bars)')
p.add_argument('--right',type=float,default=4.5,help='space right of the icon in screen px')
p.add_argument('--dim',type=int,default=77,help='alpha of unlit parts')
o=p.parse_args()
OUT=round(o.icon*o.density/160); SS=16
# Shape, in units where the icon is 47 wide and 35 tall; arcs share the centre (23.5, 37).
W,H,CX,CY=47,35,23.5,37
ARCS=[(20.4,32,7.0),(33.4,35.7,7.2)]  # centreline radius, half angle, stroke
DOT_Y,DOT_R=30.6,4.4
def icon(lvl,noinet):
    im=Image.new('RGBA',(OUT*SS,OUT*SS),(255,255,255,0)); d=ImageDraw.Draw(im)
    full=o.height/H; k=full*(0.84 if noinet else 1)
    x0=OUT-o.right-W*full; y0=(OUT+o.height)/2-H*k
    X=lambda x:(x0+x*k)*SS; Y=lambda y:(y0+y*k)*SS
    col=lambda lit:(255,255,255,255 if lit else o.dim)
    def disc(x,y,r,c): d.ellipse([X(x-r),Y(y-r),X(x+r),Y(y+r)],fill=c)
    disc(CX,DOT_Y,DOT_R,col(lvl>=1))
    for i,(r,a,w) in enumerate(ARCS):
        c=col(lvl>=i+2); R=r+w/2
        d.arc([X(CX-R),Y(CY-R),X(CX+R),Y(CY+R)],270-a,270+a,fill=c,width=round(w*k*SS))
        for t in (270-a,270+a): disc(CX+r*math.cos(math.radians(t)),CY+r*math.sin(math.radians(t)),w/2,c)
    if noinet:  # small "!" in the space the smaller fan leaves at the right
        x=(OUT-o.right-1.1)*SS; b=(OUT+o.height)/2*SS; w=1.1*SS
        d.rounded_rectangle([x-w,b-9*SS,x+w,b-3.4*SS],radius=w,fill=col(True))
        d.ellipse([x-w,b-2.2*SS,x+w,b],fill=col(True))
    return im.resize((OUT,OUT),Image.BOX)
for l in range(5):
    icon(l,False).save(f"{o.out}/wifi_{l}.png"); icon(l,True).save(f"{o.out}/wifi_noinet_{l}.png")
print(f"{OUT}px icon: {W*o.height/H:.1f}x{o.height:g}px, {OUT-o.right-W*o.height/H:.1f}px left, {o.right:g}px right")
