# Render Android 17 style signal bars (pills with round ends) into the signal icon square.
# All sizes are in *screen pixels* at --density; output PNG = on-screen size, drawn 1:1.
# Usage: python3 -I render.py <outdir> [--icon 21] [--right 2] [--bar 3] [--gap 3] [--height 16]
#        [--first 0.4] [--dim 77]
import argparse
from PIL import Image, ImageDraw
p=argparse.ArgumentParser(); p.add_argument('out')
p.add_argument('--icon',type=float,default=21,help='signal icon size in dp (SIGNAL_DP in build.sh)')
p.add_argument('--density',type=float,default=208,help='screen dpi')
p.add_argument('--right',type=float,default=2,help='space right of the last bar')
p.add_argument('--bar',type=float,default=3); p.add_argument('--gap',type=float,default=3)
p.add_argument('--height',type=float,default=16,help='height of the tallest bar')
p.add_argument('--first',type=float,default=0.4,help='shortest bar, as a fraction of the tallest')
p.add_argument('--dim',type=int,default=77,help='alpha of unlit bars')
o=p.parse_args()
OUT=round(o.icon*o.density/160); SS=16
ybot=(OUT+o.height)/2; width=4*o.bar+3*o.gap; left=OUT-o.right-width
for total in (4,5):
    k=width/(total*o.bar+(total-1)*o.gap); w=o.bar*k; gap=o.gap*k  # 5 bars fit the same width
    for lvl in range(total+1):
        im=Image.new('RGBA',(OUT*SS,OUT*SS),(255,255,255,0)); d=ImageDraw.Draw(im)
        for i in range(total):
            h=o.height*(o.first+(1-o.first)*i/(total-1)); x=left+i*(w+gap)
            d.rounded_rectangle([x*SS,(ybot-h)*SS,(x+w)*SS-1,ybot*SS-1],radius=w*SS/2,
                                fill=(255,255,255,255 if i<lvl else o.dim))
        im.resize((OUT,OUT),Image.BOX).save(f"{o.out}/ic_signal_cellular_{lvl}_{total}_bar.png")
print(f"{OUT}px icon: bars {width:g}x{o.height:g}px, {left:g}px left, {o.right:g}px right")
