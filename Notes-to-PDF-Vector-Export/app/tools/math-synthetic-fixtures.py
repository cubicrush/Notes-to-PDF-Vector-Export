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

# Separate harder fixtures: digital ink simulation, not human handwriting.
holdout=[]
def save_ink(name,expected,strokes):
    image=Image.new("L",(448,448),255);draw=ImageDraw.Draw(image)
    for points in strokes: draw.line(points,fill=0,width=5,joint="curve")
    image.save(out/name);holdout.append({"image":name,"expected":expected})
save_ink("ink-fraction.png",r"\frac{1}{2}",[[(220,150),(233,139),(233,182)],[(183,202),(267,202)],[(212,223),(221,214),(235,215),(242,224),(239,234),(212,258),(244,258)]])
save_ink("ink-subscript.png","x_{1}=2",[[(145,195),(176,233)],[(175,195),(145,233)],[(184,239),(193,231),(193,258)],[(216,205),(249,205)],[(216,220),(249,220)],[(268,199),(281,190),(294,193),(300,201),(295,212),(268,233),(301,233)]])
(out/"holdout.json").write_text(json.dumps(holdout),encoding="utf-8")
