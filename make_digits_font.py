# Cut Google Sans Flex down to the digits 0-9 at a fixed rounded semibold style, for the battery number.
# Needs fonttools (pip install fonttools) and the full font (see doc/DEVELOPMENT.md).
# Usage: python3 make_digits_font.py [fonts/GoogleSansFlex.ttf] [fonts/GoogleSansFlex-digits.ttf]
import sys
from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer
src=sys.argv[1] if len(sys.argv)>1 else 'fonts/GoogleSansFlex.ttf'
out=sys.argv[2] if len(sys.argv)>2 else 'fonts/GoogleSansFlex-digits.ttf'
f=TTFont(src)
o=subset.Options(); o.layout_features=[]; o.name_IDs=['*']
s=subset.Subsetter(o); s.populate(unicodes=range(0x30,0x3a)); s.subset(f)
f=instancer.instantiateVariableFont(f,dict(wght=600,ROND=100,opsz=18,slnt=0,wdth=100))
f.save(out); print(out)
