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

# Independent engineering-oriented challenge set. Kept separate from the
# original acceptance fixtures, report all failures without relabeling them.
challenge=[]
def typeset(name,visible,expected):
    image=Image.new("L",(448,448),255);draw=ImageDraw.Draw(image)
    use=font
    bbox=draw.textbbox((0,0),visible,font=use)
    if bbox[2]-bbox[0]>400:
        use=ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",max(16,int(40*400/(bbox[2]-bbox[0]))))
        bbox=draw.textbbox((0,0),visible,font=use)
    draw.text(((448-bbox[2]+bbox[0])/2-bbox[0],(448-bbox[3]+bbox[1])/2-bbox[1]),visible,font=use,fill=0)
    image.save(out/name);challenge.append({"image":name,"expected":expected})
typeset("challenge-negative.png","y = -2x + 3","y=-2x+3")
typeset("challenge-greek.png","ΔT = T₂ - T₁",r"\Delta T=T_{2}-T_{1}")
typeset("challenge-derivative.png","dC/dt = -kC","dC/dt=-kC")
typeset("challenge-sqrt.png","√x + 1",r"\sqrt{x}+1")
typeset("challenge-exponent.png","x³ + 2x² = 0","x^{3}+2x^{2}=0")
# Digitally drawn nested fraction and handwritten-style superscript, not
# examples from a human handwriting dataset.
image=Image.new("L",(448,448),255);draw=ImageDraw.Draw(image)
for pts in [[(219,109),(231,98),(231,140)],[(185,158),(265,158)],[(211,185),(222,174),(237,178),(240,187),(214,214),(241,214)],[(145,239),(302,239)],[(213,263),(239,263),(226,282),(241,293),(231,312),(212,308)]]:
    draw.line(pts,fill=0,width=5,joint="curve")
image.save(out/"challenge-nested.png");challenge.append({"image":"challenge-nested.png","expected":r"\frac{\frac{1}{2}}{3}"})
(out/"challenge.json").write_text(json.dumps(challenge),encoding="utf-8")
