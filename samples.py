from PIL import Image,ImageFont,ImageDraw,ImageFilter
from pathlib import Path
import random
rng=random.Random(20261219)
demo=Path("app/src/main/assets")
test=Path("app/src/androidTest/assets")
demo.mkdir(exist_ok=True,parents=True)
test.mkdir(exist_ok=True,parents=True)
def page(file,title,rows,variant=0):
    im=Image.new("RGB",(1680,530),"white")
    g=ImageDraw.Draw(im)
    def line(y,text,size,color="#112c39"):
        g.text((55,y),text,font=ImageFont.truetype("arial.ttf",size),fill=color)
    g.rectangle((0,0,1680,110),fill="#07574e")
    line(25,title,49,"white")
    for i,row in enumerate(rows):line(154+i*80,row,34+variant%3)
    line(456,"FICTIONAL TEST DATA    /    NOT FOR MEDICAL USE",29,"#087f76")
    if variant%6==1:im=im.rotate(2,fillcolor="white")
    if variant%6==2:im=im.filter(ImageFilter.GaussianBlur(2.3))
    if variant%6==3:im=im.transpose(Image.Transpose.ROTATE_90)
    im.save(file)
def row(name,strength,hour):
    return f"{name} {strength}  1 tablet  once daily  {hour:02}:00  14 days  after food"
page(demo/"Previous.png","Previous plan   /   Lakshmi",[row("Veluna","10 mg",8),row("Taviron","10 mg",14),row("Lumiva","10 mg",20)])
page(demo/"Updated.png","Updated plan   /   Lakshmi",[row("Veluna","20 mg",8),row("Taviron","10 mg",14),"Zomira 5 mg  unclear instructions"])
page(demo/"Package.png","Sample carton",["Veluna 10 mg","Manufacturer: Sample Works","Batch: FA120","Expiry: 2025-09"])
truth=[]
for i in range(30):
    name=["Zelvix","Zelvex","Fomira","Paldora","Unixa"][i%5]
    strength=str(rng.randint(1,20))+" "+["mg","mcg","g"][i%3]
    hour=rng.randint(5,21)
    text=row(name,strength,hour)
    if i%6==4:text=text.replace("1 tablet",""); 
    rows=[text]+([row("Ulvena","15 mg",12)] if i%6==5 else [])
    page(test/f"case{i}.png",f"Evaluation {i}",rows,i)
    truth.append("|".join([name,strength,"" if i%6==4 else "1 tablet","1",f"{hour:02}:00","14","after food"]))
(test/"truth.txt").write_text(chr(10).join(truth))
