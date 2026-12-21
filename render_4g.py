# Render the "4G" network type label to match the status bar clock.
# Clock: Roboto (system variable font) medium, 14sp x font_scale 1.1 = 15.4dp -> digits 14px tall at 208dpi.
# Measured on the Q25 (208dpi): SystemUI draws this PNG 1:1 at its native pixel size (frro images
# ignore the xxxhdpi config). Bigger than ~29px gets squeezed by the view. Size it in *screen pixels*.
# Usage: python3 -I render_4g.py <out.png> [--cap-px 14] [--weight 500] [--text 4G] [--scale 1.0]
import argparse
from PIL import Image, ImageDraw, ImageFont
p=argparse.ArgumentParser(); p.add_argument('out'); p.add_argument('--cap-px',type=float,default=14); p.add_argument('--scale',type=float,default=1.0)
p.add_argument('--weight',type=float,default=500); p.add_argument('--text',default='4G')
p.add_argument('--shift-down',type=int,default=1)  # screen px; the view centers the PNG, so pad 2x on top
p.add_argument('--font',default=__file__.rsplit('/',1)[0]+'/fonts/Roboto-Regular.ttf')
o=p.parse_args()
SS=4; cap_px=o.cap_px/o.scale     # cap height in PNG px that ends up as --cap-px on screen
size=100*SS
f=ImageFont.truetype(o.font,size)
try: f.set_variation_by_axes([o.weight,100,0])   # wght, wdth
except Exception as e: print("variation not set:",e)
# measure cap height of "H" at this size, then rescale font so caps = cap_px
l,t,r,b=f.getbbox('H'); scale=(cap_px*SS)/(b-t)
f=ImageFont.truetype(o.font,int(size*scale))
try: f.set_variation_by_axes([o.weight,100,0])
except Exception: pass
l,t,r,b=f.getbbox(o.text)
im=Image.new('RGBA',(r-l+2*SS,b-t),(0,0,0,0)); ImageDraw.Draw(im).text((-l+SS,-t),o.text,font=f,fill=(255,255,255,255))
W=round(im.width/SS); H=round(im.height/SS)
out=Image.new('RGBA',(W,H+2*o.shift_down),(0,0,0,0)); out.alpha_composite(im.resize((W,H),Image.LANCZOS),(0,2*o.shift_down)); out.save(o.out)
print(f"{o.out}: {W}x{H}px PNG -> ~{W*o.scale:.0f}x{H*o.scale:.0f}px on screen")
