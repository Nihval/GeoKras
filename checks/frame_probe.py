"""Measure diagnostic Android frame samples on a fresh English emulator.
Use 1080 x 2160 at 420 dpi, dismiss setup, open the GeoKras map first.
Run with: python checks/frame_probe.py emulator-5574 1.9.1
This test edits the search field and route draft on the test emulator.
"""
import os
import subprocess as sp
import sys
import time
import statistics

serial,version=sys.argv[1:]
if not serial.startswith("emulator-") or version not in ("1.9.0","1.9.1"):
    raise SystemExit("Pass an emulator serial and the GeoKras version")

def sh(*args):
    return sp.check_output(["adb","-s",serial,"shell",*map(str,args)],timeout=30).decode("utf8","replace")

def tap(x,y):
    sh("input","tap",x,y)

def back():
    sh("input","keyevent",4)

if "ru.geokras.lines/.Main" not in sh("dumpsys","activity","top"):
    raise SystemExit("Open GeoKras on the emulator first")
if version=="1.9.0":
    catalog,search=(595,145),(387,331)
else:
    catalog,search=(401,2060),(387,362)

def measure(name,action):
 sh('dumpsys','gfxinfo','ru.geokras.lines','reset')
 action()
 time.sleep(1.3)
 f=sh('dumpsys','gfxinfo','ru.geokras.lines','framestats')
 ts=[]
 for line in f.splitlines():
  if line.startswith("Flags,"):header=line.split(',')
  if line.startswith('0,'):
   row=dict(zip(header,line.split(',')))
   if 'FrameCompleted' in row:
    dt=(int(row['FrameCompleted'])-int(row['IntendedVsync']))/1e6
    if 0<dt<5000:ts.append(dt)
 print(name,len(ts),round(statistics.median(ts),1) if ts else '-',round(max(ts),1) if ts else '-',flush=True)
def swipe():sh('input','swipe',620,1360,620,740,380)
measure('catalog',lambda:tap(*catalog))
measure('scroll',swipe)
tap(*search)
time.sleep(1.2)
measure('search',lambda:sh('input','text','para'))
back();time.sleep(.6);back();time.sleep(1)
measure('pan',swipe)
tap(305,790);time.sleep(.8)
measure('route',lambda:tap(748,902))
