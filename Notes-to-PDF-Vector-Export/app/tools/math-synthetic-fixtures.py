import json
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
out=Path("math-fixtures");out.mkdir(exist_ok=True)
font=ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",40)
items=[]
for i,(visible,expected) in enumerate([("x + 1 = 2","x+1=2"),("a + b = c","a+b=c"),("E = m c²","E=mc^{2}"),("k = A exp(-E/RT)","k=A\\exp(-E/RT)")]):
    image=Image.new("L",(448,448),255);draw=ImageDraw.Draw(image)
    bbox=draw.textbbox((0,0),visible,font=font);width=bbox[2]-bbox[0]
    use=font if width<=400 else ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",int(40*400/width))
    bbox=draw.textbbox((0,0),visible,font=use)
    draw.text(((448-bbox[2]+bbox[0])/2-bbox[0],(448-bbox[3]+bbox[1])/2-bbox[1]),visible,font=use,fill=0)
    name=f"formula-{i}.png";image.save(out/name);items.append({"image":name,"expected":expected})
(out/"manifest.json").write_text(json.dumps(items),encoding="utf-8")
