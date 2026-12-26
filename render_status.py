# Render every Android 17 style status bar icon except signal, Wi-Fi, battery and network labels (white; SystemUI tints them).
# Output PNG = on-screen pixels at 208 dpi, drawn 1:1 (Hook.java keeps StatusBarIconView's scale at 1).
# Usage: python3 -I render_status.py <outdir> [--height 21]
import argparse, math
from PIL import Image, ImageDraw
p=argparse.ArgumentParser(); p.add_argument('out')
p.add_argument('--height',type=int,default=21,help='PNG height in px; the icons are centered in it')
o=p.parse_args()
SS=16; K=16/490   # shape units: the tallest signal bar is 490 units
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
# Earphones: round headband with a solid cup on each side; with a mic, a boom from the right cup to the middle (px)
for name,top,mic in (('headset',-7,False),('headset_mic',-8,True)):
    e=Icon(24,5,0.5)
    y=top+7.05  # center of the headband's arc
    e.line([((8+7.05*math.cos(math.radians(d)))*u,(y+7.05*math.sin(math.radians(d)))*u) for d in range(-180,1,3)],1.9*u)
    for x in (0,12): e.rect(x*u,(y-0.5)*u,(x+4)*u,(y+(5.5 if mic else 7))*u,1.5*u,(True,)*4)
    for x in (0.95,15.05): e.line([(x*u,y*u),(x*u,(y+2)*u)],1.9*u)
    if mic: e.line([(15.05*u,(y+3.5)*u),(15.05*u,6*u),(14.05*u,7.05*u),(8.5*u,7.05*u)],1.9*u)
    e.save(name)
# --- Less common icons (all in px: x from the left edge, y from the center line) ---
class Px(Icon):
    """Icon with px helpers. v=0 cuts out instead of drawing."""
    def __init__(s,content,dy=0.5): super().__init__(content+8,5,dy)
    def ln(s,pts,w=1.9,v=255):
        for a,b in zip(pts,pts[1:]): s.d.line([s.X(a[0]*u),s.Y(a[1]*u),s.X(b[0]*u),s.Y(b[1]*u)],fill=v,width=round(w*SS))
        for x,y in pts: s.disc(x*u,y*u,w/2*u,v)
    def arc(s,x,y,r,a0,a1,w=1.9,v=255):  # degrees, 0 = right, clockwise
        n=max(2,int(abs(a1-a0)/3)); s.ln([(x+r*math.cos(math.radians(a0+(a1-a0)*i/n)),y+r*math.sin(math.radians(a0+(a1-a0)*i/n))) for i in range(n+1)],w,v)
    def box(s,x0,y0,x1,y1,r,v=255): s.d.rounded_rectangle([s.X(x0*u),s.Y(y0*u),s.X(x1*u)-1,s.Y(y1*u)-1],radius=r*u*K*SS,fill=v)
    def dot(s,x,y,r,v=255): s.disc(x*u,y*u,r*u,v)
    def slash(s): s.ln([(2.6,-7.9),(16.9,6.4)],2,0); s.ln([(0.95,-7.05),(15.05,7.05)])  # with a gap above it
DIGITS={'1':[(-1.3,-2.6),(0.4,-3.7),(0.4,3.7)],'2':[(-2,-2.2),(-1.2,-3.4),(0,-3.8),(1.4,-3.3),(2,-2),(1.5,-0.7),(-2,3.7),(2.1,3.7)],
        '3':[(-1.9,-3.7),(1.8,-3.7),(-0.2,-0.9),(1.3,-0.4),(2,1.3),(1.3,3.1),(-0.2,3.7),(-2,2.9)]}
# Alarm clock; dimmed while Do Not Disturb silences alarms
for name in ('alarm','alarm_dim'):
    q=Px(16); q.arc(8,1.2,5.8,0,360); q.ln([(8,-1.8),(8,1.4),(10,2.9)],1.7)
    q.ln([(1.1,-4.5),(4,-7)]); q.ln([(14.9,-4.5),(12,-7)])
    if name=='alarm_dim': q.im=q.im.point(lambda a:a*45//100)
    q.save(name)
# Data saver: open ring with a plus
q=Px(16); q.arc(8,0,7.05,-20,290); q.ln([(8,-2.9),(8,2.9)]); q.ln([(5.1,0),(10.9,0)]); q.save('data_saver')
# NFC: N in a rounded square
q=Px(16); q.box(0,-8,16,8,4); q.box(1.8,-6.2,14.2,6.2,2.4,0); q.ln([(5.3,3.1),(5.3,-3.1),(10.7,3.1),(10.7,-3.1)],1.8); q.save('nfc')
# Cast: screen with waves from the bottom left corner
q=Px(18); q.ln([(0.95,-3.4),(0.95,-6.05),(17.05,-6.05),(17.05,6.05),(11.6,6.05)])
q.dot(1.4,5.6,1.4); q.arc(0.95,6.05,4.1,-90,0,1.8); q.arc(0.95,6.05,7.4,-90,0,1.8); q.save('cast')
# Screen recording: ring with a dot; 3, 2, 1 countdown: disc with the number cut out
q=Px(16); q.arc(8,0,7.05,0,360); q.dot(8,0,3.7); q.save('screen_record')
for c,pts in DIGITS.items():
    q=Px(16); q.dot(8,0,8); q.ln([(8+x,y) for x,y in pts],1.8,0); q.save('screen_record_'+c)
# Work profile: briefcase
q=Px(16); q.box(0,-4.5,16,7,2.5); q.ln([(5.2,-4),(5.2,-6.05),(10.8,-6.05),(10.8,-4)]); q.box(0,1,16,2.3,0,0); q.box(6.3,0,9.7,3.4,1); q.save('work')
# Rotation lock: phone with a padlock
for name,w,h in (('rotate_portrait',11,16),('rotate_landscape',18,12)):
    q=Px(w); q.box(0,-h/2,w,h/2,2.6); q.box(1.8,1.8-h/2,w-1.8,h/2-1.8,1.1,0)
    q.arc(w/2,-0.9,1.35,180,360,1.2); q.box(w/2-2.4,-0.7,w/2+2.4,2.8,0.8); q.save(name)
# TTY and HD voice: letters cut out of a rounded box
q=Px(20); q.box(0,-7,20,7,3)
for x in (4.6,10): q.ln([(x-1.7,-2.8),(x+1.7,-2.8)],1.5,0); q.ln([(x,-2.8),(x,2.9)],1.5,0)
q.ln([(13.6,-2.8),(15.5,0.3),(17.4,-2.8)],1.5,0); q.ln([(15.5,0.3),(15.5,2.9)],1.5,0); q.save('tty')
q=Px(18); q.box(0,-7,18,7,3)
q.ln([(3.6,-2.9),(3.6,2.9)],1.6,0); q.ln([(7.4,-2.9),(7.4,2.9)],1.6,0); q.ln([(3.6,0),(7.4,0)],1.6,0)
q.ln([(10.7,-2.9),(10.7,2.9),(12,2.9)],1.6,0); q.ln([(10.7,-2.9),(12,-2.9)],1.6,0); q.arc(11.7,0,2.9,-90,90,1.6,0); q.save('hd_voice')
# Camera, microphone, location
q=Px(18); q.box(0,-5,18,7,2.8); q.box(5,-7,13,-2,1.8); q.dot(9,1,3.9,0); q.dot(9,1,2.1); q.save('camera')
q=Px(12); q.box(3.1,-8,8.9,1.8,2.9); q.arc(6,-0.8,5.1,0,180,1.8); q.ln([(6,4.4),(6,7.05)],1.8); q.save('microphone')
q=Px(13); q.dot(6.5,-1.6,6.4); q.d.polygon([(q.X(x*u),q.Y(y*u)) for x,y in ((0.8,1.3),(5.7,7.7),(7.3,7.7),(12.2,1.3))],fill=255); q.dot(6.5,7.1,0.95); q.dot(6.5,-1.6,2.3,0); q.save('location')
# During calls: microphone muted, speakerphone
q=Px(16); q.box(5.1,-8,10.9,1.8,2.9); q.arc(8,-0.8,5.1,0,180,1.8); q.ln([(8,4.4),(8,7.05)],1.8); q.slash(); q.save('call_mute')
q=Px(17); q.box(0,-3,5,3,1.2); q.d.polygon([(q.X(x*u),q.Y(y*u)) for x,y in ((2.5,-3),(8.2,-7.6),(8.2,7.6),(2.5,3))],fill=255)
q.arc(8,0,3.5,-55,55,1.8); q.arc(8,0,7.6,-62,62,1.8); q.save('speakerphone')
# Sensors off and LTE broadcast: a dot with waves on both sides
for name in ('sensors_off','embms'):
    q=Px(16); q.dot(8,0,1.9)
    for r in (4.1,7.05): q.arc(8,0,r,-48,48); q.arc(8,0,r,132,228)
    if name=='sensors_off': q.slash()
    q.save(name)
# Ethernet, and without internet (same mark as Wi-Fi: an exclamation mark)
for name,w in (('ethernet',20),('ethernet_noinet',24)):
    q=Px(w)
    q.ln([(5,-5),(0.95,0),(5,5)]); q.ln([(15,-5),(19.05,0),(15,5)])
    for x in (6.3,10,13.7): q.dot(x,0,1.15)
    if w==24: q.ln([(23,-6),(23,2.2)]); q.dot(23,6,1.1)
    q.save(name)
# No SIM: a cross, or one numbered cross per slot
q=Px(12); q.ln([(0.95,-5),(11.05,5)]); q.ln([(11.05,-5),(0.95,5)]); q.save('no_sim')
q=Px(34)
for x,c in ((0,'1'),(19,'2')):
    q.ln([(x+2.1+0.7*a,-3.2+0.8*b) for a,b in DIGITS[c]],1.4); q.ln([(x+6.5,-2.5),(x+14.05,5.05)]); q.ln([(x+14.05,-2.5),(x+6.5,5.05)])
q.save('no_sims')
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
# "Android System" notification icon (USB debugging, charging via USB): the Android 17 logo, a cinnamon bun with antennae.
# Shapes from AOSP android-17.0.0_r1, core/res/res/drawable-nodpi/stat_sys_adb.xml (Apache License 2.0), in white.
# SystemUI scales notification icons, so this one has double size (60 px for about 24 dp; from 62 px on SystemUI shows it too big).
S=60; g=S*SS/24; im=Image.new('L',(S*SS,S*SS),0); d=ImageDraw.Draw(im)
def stroke(pts,w):
    for a,b in zip(pts,pts[1:]): d.line([a[0]*g,a[1]*g,b[0]*g,b[1]*g],fill=255,width=round(w*g))
    for x,y in pts: d.ellipse([(x-w/2)*g,(y-w/2)*g,(x+w/2)*g,(y+w/2)*g],fill=255)
def curve(p,*segments):  # cubic Beziers, end to end
    out=[p]
    for a,b,c in segments:
        out+=[tuple((1-t)**3*p[i]+3*(1-t)**2*t*a[i]+3*(1-t)*t*t*b[i]+t**3*c[i] for i in (0,1)) for t in (n/40 for n in range(1,41))]; p=c
    return out
stroke([(12+9.25*math.cos(math.radians(t)),12+9.25*math.sin(math.radians(t))) for t in range(0,361,2)],1.5)
stroke([(5.67529,11.2568),(6.97913,11.2568)],1.49696); stroke([(11.1743,5.75659),(11.1743,7.06043)],1.49696)
stroke(curve((17.5444,16.0402),((21.1082,12.4765),(20.6357,8.22556),(19.3471,6.41628))),1.49696)
stroke(curve((17.6117,15.9735),((11.6989,21.8862),(3.79646,14.2714),(8.86758,9.20029)),((13.4664,4.60148),(19.0434,9.95676),(15.6026,13.7955)),
             ((12.3017,17.4782),(8.19862,13.1812),(11.5015,10.5195)),((13.2345,9.12296),(15.2362,11.4892),(13.11,12.6608))),1.49696)
a=im.resize((S,S),Image.BOX); im=Image.new('RGBA',a.size,(255,255,255,0)); im.putalpha(a); im.save(f'{o.out}/android17_2x.png'); print('android17_2x',a.size,a.getbbox())
