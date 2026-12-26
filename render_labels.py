# Render the network type labels (3G, 4G, 5G, ...) in the font of the battery number: Google Sans Flex,
# rounded, semibold. White; SystemUI tints them. Output PNG = on-screen pixels, drawn 1:1.
# Needs the full variable font as fonts/GoogleSansFlex.ttf (OFL, github.com/google/fonts, ofl/googlesansflex).
# Usage: python3 -I render_labels.py <outdir> [--cap-px 14] [--weight 600] [--right 3] [--only 4G]
import argparse, os
from PIL import Image, ImageDraw, ImageFont
p=argparse.ArgumentParser(); p.add_argument('out')
p.add_argument('--cap-px',type=float,default=14,help='letter height on screen (14 = the clock)')
p.add_argument('--weight',type=float,default=600); p.add_argument('--round',type=float,default=100)
p.add_argument('--right',type=int,default=3,help='space right of the label in px')
p.add_argument('--shift-down',type=int,default=1,help='px; the view centers the PNG, so this pads 2x on top')
p.add_argument('--only',help='render just this label')
p.add_argument('--font',default=os.path.join(os.path.dirname(os.path.abspath(__file__)),'fonts','GoogleSansFlex.ttf'))
o=p.parse_args()
# file name -> text; Res.java maps SystemUI's drawables to these files
LABELS={'g':'G','e':'E','1x':'1X','3g':'3G','h':'H','h_plus':'H+','4g':'4G','4g_plus':'4G+','lte':'LTE',
        'lte_plus':'LTE+','5g':'5G','5g_plus':'5G+','5g_e':'5GE'}
SS=8
def font(size):
    f=ImageFont.truetype(o.font,size)
    want={b'Optical Size':18,b'Width':100,b'Weight':o.weight,b'Roundness':o.round,b'Slant':0}
    axes=f.get_variation_axes(); assert all(a['name'] in want for a in axes),axes
    f.set_variation_by_axes([want[a['name']] for a in axes]); return f
# Roaming "R", a superscript right of the label. Its view fits the image into 16 px, so the PNG is 16 px tall.
def roaming():
    l,t,r,b=font(1000).getbbox('H'); f=font(round(1000*9*SS/(b-t))); l,_,r,_=f.getbbox('R')
    im=Image.new('L',(-(-(r-l)//SS)*SS,16*SS),0)
    ImageDraw.Draw(im).text((-l,15*SS-f.getbbox('H')[3]),'R',font=f,fill=255)
    a=im.resize((im.width//SS,16),Image.BOX)
    png=Image.new('RGBA',a.size,(255,255,255,0)); png.putalpha(a); png.save(f'{o.out}/roaming.png'); print('R',a.size,a.getbbox())
if o.only in (None,'R'): roaming()
l,t,r,b=font(1000).getbbox('H'); f=font(round(1000*o.cap_px*SS/(b-t)))
base=f.getbbox('H')[3]; H=round(o.cap_px)
for name,text in LABELS.items():
    if o.only and text!=o.only: continue
    l,_,r,_=f.getbbox(text); w=-(-(r-l)//SS)
    # 1 px above and below for round letters that overshoot
    im=Image.new('L',((w+o.right)*SS,(H+2+2*o.shift_down)*SS),0)
    ImageDraw.Draw(im).text((-l,(H+1+2*o.shift_down)*SS-base),text,font=f,fill=255)
    a=im.resize((im.width//SS,im.height//SS),Image.BOX)
    png=Image.new('RGBA',a.size,(255,255,255,0)); png.putalpha(a); png.save(f'{o.out}/net_{name}.png'); print(text,a.size,a.getbbox())
