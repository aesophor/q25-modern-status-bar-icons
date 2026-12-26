# Render the Android 17 style VPN key, silent bell, vibrate, Do Not Disturb, hotspot, Bluetooth and airplane icon (white; SystemUI tints them).
# Output PNG = on-screen pixels at 208 dpi, drawn 1:1 (Hook.java keeps StatusBarIconView's scale at 1).
# Usage: python3 -I render_status.py <outdir> [--scale 1] [--height 21]
import argparse, math
from PIL import Image, ImageDraw
p=argparse.ArgumentParser(); p.add_argument('out')
p.add_argument('--scale',type=float,default=1,help='1 = sized to go with 16 px tall signal bars')
p.add_argument('--height',type=int,default=21,help='PNG height in px; the icons are centered in it')
o=p.parse_args()
SS=16; K=16/490*o.scale   # shape units: the tallest signal bar is 490 units
class Icon:
    """Canvas whose (0, 0) unit is at pixel (left, height/2)."""
    def __init__(s,width,left,dy=0):
        s.im=Image.new('L',(width*SS,o.height*SS),0); s.d=ImageDraw.Draw(s.im); s.l=left; s.dy=dy
    def X(s,x): return (s.l+x*K)*SS
    def Y(s,y): return (o.height/2+s.dy+y*K)*SS
    def disc(s,x,y,r,v=255): s.d.ellipse([s.X(x-r),s.Y(y-r),s.X(x+r),s.Y(y+r)],fill=v)
    def rect(s,x0,y0,x1,y1,r,corners): s.d.rounded_rectangle([s.X(x0),s.Y(y0),s.X(x1),s.Y(y1)],radius=r*K*SS,fill=255,corners=corners)
    def line(s,pts,w):  # round caps and joins
        for a,b in zip(pts,pts[1:]):
            s.d.line([s.X(a[0]),s.Y(a[1]),s.X(b[0]),s.Y(b[1])],fill=255,width=round(w*K*SS))
        for x,y in pts: s.disc(x,y,w/2)
    def save(s,name):
        a=s.im.resize((s.im.width//SS,o.height),Image.BOX)
        im=Image.new('RGBA',a.size,(255,255,255,0)); im.putalpha(a); im.save(f'{o.out}/{name}.png'); print(name,im.size,a.getbbox())
# Every icon: 5 px blank on the left, 3 px on the right, so any two neighbors (and the bars) are 8 px apart.
# Key: round head with a hole, solid shaft, one wide tooth
k=Icon(27,5)
k.disc(164,0,164)
k.rect(270,-79,578,81,48,(False,True,True,False))
k.rect(350,60,518,164,42,(False,False,True,True))
k.disc(164,0,59,0)
k.save('vpn')
# Bell outline, crossed out from top left to bottom right
b=Icon(24,5)
W=64
arc=[(258+122*math.cos(math.radians(t)),-67+122*math.sin(math.radians(t))) for t in range(-116,1,4)]
b.line(arc+[(380,-7)],W)                       # right half of the dome
b.disc(256,-230,43); b.rect(213,-230,299,-170,0,(False,)*4)  # knob
b.line([(128,-95),(128,131)],W)                # left side
b.line([(83,131),(400,131)],W)                 # rim
b.d.pieslice([b.X(204),b.Y(140),b.X(308),b.Y(240)],0,180,fill=255)  # clapper
b.line([(30,-207),(448,215)],60)               # slash
b.save('mute')
# Vibrate: solid phone with a short line on each side (sizes in px, on the pixel grid)
v=Icon(24,5,0.5)
u=1/K
v.rect(3.5*u,-7*u,12.5*u,7*u,1.2*u,(True,)*4)
for x in (1,15): v.line([(x*u,-2.6*u),(x*u,2.6*u)],2*u)
v.save('vibrate')
# Do Not Disturb: solid disc with a rounded minus cut out (px, on the pixel grid; as tall as the bars)
n=Icon(24,5,0.5)
n.d.ellipse([n.X(0),n.Y(-8*u),n.X(16*u)-1,n.Y(8*u)-1],fill=255)  # -1: PIL includes the end pixel
n.d.rounded_rectangle([n.X(4*u),n.Y(-u),n.X(12*u)-1,n.Y(u)-1],radius=u*K*SS,fill=0)
n.save('dnd')
# Hotspot: dot and two round-ended arcs, open at the bottom (px)
h=Icon(27,5,2)
for r,e in ((8.5,130),(4.75,127)):  # radius, arc end in degrees from straight up
    h.line([((9.5+r*math.sin(math.radians(t)))*u,-r*math.cos(math.radians(t))*u) for t in range(-e,e+1)],1.9*u)
h.disc(9.5*u,0,1.9*u)
h.save('hotspot')
# Bluetooth connected: rounded rune with a dot on each side (px; the spine is on the pixel grid)
t=Icon(22,5,0.5)
t.line([(x*u,y*u) for x,y in ((2.4,-3),(10.4,3.7),(6,7.05),(6,-7.05),(10.4,-3.7),(2.4,3))],1.9*u)
for x in (1.2,12.6): t.disc(x*u,0,1.2*u)
t.save('bluetooth')
# Airplane mode, pointing up (px from the center line; mirrored left/right)
a=Icon(26,5,0.5)  # 4 px on the right: 9 px to the battery, like Wi-Fi
def both(pts):  # filled polygon on both sides of the center line
    for m in (1,-1): a.d.polygon([(a.X((8.5+m*x)*u),a.Y(y*u)) for x,y in pts],fill=255)
def tip(x,y,r):
    for m in (1,-1): a.disc((8.5+m*x)*u,y*u,r*u)
a.line([(8.5*u,-6.5*u),(8.5*u,6*u)],3*u)                               # body
both([(0,-3.6),(1.5,-2.6),(8,1.75),(7.7,3.65),(1.5,1.35),(0,1.35)]); tip(7.4,2.65,1.1)   # wings
both([(0,3.6),(1.5,4.8),(3.9,6.4),(3.4,8),(0,7.2)]); tip(3.4,7.15,0.9)                  # tail
a.save('airplane')
