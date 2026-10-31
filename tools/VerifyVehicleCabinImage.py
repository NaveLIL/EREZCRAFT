"""Controlled Eitan driver view: the opaque dashboard must cover the grass pad.
This scene-specific image check supplements, rather than replaces, visual review.
"""
from pathlib import Path
import json,hashlib
from PIL import Image

def check(path):
 path=Path(path);im=Image.open(path).convert('RGB');w,h=im.size
 assert w>=1000 and h>=600,'Unexpected native screenshot size'
 box=(int(w*.30),int(h*.43),int(w*.60),int(h*.59));roi=im.crop(box);pixels=roi.tobytes();n=len(pixels)//3
 green=sum(pixels[i+1]-pixels[i]>8 and pixels[i+1]-pixels[i+2]>8 for i in range(0,len(pixels),3))/n
 return dict(passed=green<.05,path=str(path),sha256=hashlib.sha256(path.read_bytes()).hexdigest(),dashboard_green_fraction=green,roi_pixels=box,scope='Fixed driver pose over the owned grass-pad scene; does not certify arbitrary scenes.')
if __name__=='__main__':
 import argparse
 p=argparse.ArgumentParser();p.add_argument('image',type=Path);a=p.parse_args();d=check(a.image);print(json.dumps(d));assert d['passed'],'Static cabin vanished: grass is visible in the dashboard region'
