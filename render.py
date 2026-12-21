# Render BB10-style signal bars into a 96px canvas that SystemUI scales to dimen/signal_icon_size.
# All sizes are given in dp *as seen on screen*, converted using --icon (the signal_icon_size in dp).
# Usage: python3 -I render.py <outdir> [--icon 21] [--left 3.44] [--right 1.16] [--height 11.875]
#        [--gap 2.17] [--radius 0.39]
import argparse
from PIL import Image, ImageDraw
p=argparse.ArgumentParser(); p.add_argument('out')
p.add_argument('--icon',type=float,default=21); p.add_argument('--left',type=float,default=3.44)
p.add_argument('--right',type=float,default=1.16); p.add_argument('--height',type=float,default=11.875)
p.add_argument('--gap',type=float,default=2.17); p.add_argument('--radius',type=float,default=0.39)
p.add_argument('--density',type=float,default=208,help='screen dpi; output PNG = on-screen pixel size (1:1, no runtime downscale = no jaggies)')
o=p.parse_args()
OUT=round(o.icon*o.density/160)
SS=16; N=96; px=lambda dp: dp/o.icon*N
LEFT=px(o.left); RIGHT=N-px(o.right); H=px(o.height); ytop=(N-H)/2; ybot=ytop+H; RAD=px(o.radius)
for total in (4,5):
    gap=px(o.gap)*(1 if total==4 else 0.7)
    w=(RIGHT-LEFT-gap*(total-1))/total
    for lvl in range(total+1):
        im=Image.new('RGBA',(N*SS,N*SS),(0,0,0,0)); d=ImageDraw.Draw(im)
        for i in range(total):
            h=H*(i+1)/total; bx=LEFT+i*(w+gap); al=255 if i<lvl else 77
            d.rounded_rectangle([bx*SS,(ybot-h)*SS,(bx+w)*SS-1,ybot*SS-1],radius=RAD*SS,fill=(255,255,255,al))
        im.resize((OUT,OUT),Image.LANCZOS).save(f"{o.out}/ic_signal_cellular_{lvl}_{total}_bar.png")
print(f"icon {o.icon}dp: bars {o.icon-o.left-o.right:.2f}dp wide, {o.height}dp tall")
