import os, subprocess, time, re, datetime
from lib import sh, shot, nodes, tap, texts, calm
def adb(c): return subprocess.run("adb "+c, shell=True, capture_output=True, text=True).stdout
P="com.wellsey.wherenext"
sh("settings put global hide_error_dialogs 1"); time.sleep(20); calm()
for apk in ["wn.apk"]: print("install",apk,adb(f"install -r {apk}").strip()[-30:])
sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS")
today=datetime.date.fromisoformat(sh("date +%F").strip()); tm=today+datetime.timedelta(1)
def d(x): return x.isoformat()
import json
trip={"id":"t1","name":"Paris","start":d(today),"end":d(today+datetime.timedelta(3)),"destination":"Paris","lat":48.8566,"lon":2.3522,"mode":"WALK",
 "base":{"name":"Hôtel Lutetia","address":"45 Bd Raspail, Paris","lat":48.8510,"lon":2.3270},
 "ideas":[{"id":"i1","name":"Musée d'Orsay","address":"1 Rue de la Légion d'Honneur, Paris","lat":48.8600,"lon":2.3266,"website":"musee-orsay.fr","notes":"Late opening on Thursdays"},
   {"id":"i2","name":"Sainte-Chapelle","address":"10 Bd du Palais, Paris","lat":48.8554,"lon":2.3450,"website":"","notes":""},
   {"id":"i3","name":"Du Pain et des Idées","address":"34 Rue Yves Toudic, Paris","website":"dupainetdesidees.com","notes":"Pistachio escargot"}],
 "packing":[{"id":"p1","text":"Passport","done":True},{"id":"p2","text":"Plug adaptor","done":False}],
 "stops":[
  {"id":"s1","date":d(tm),"time":"10:00","name":"Louvre","address":"Rue de Rivoli, Paris","lat":48.8606,"lon":2.3376,"notes":"","alert":-2,"done":False,"ref":"LV-88213","tickets":[{"file":"t.png","name":"Louvre e-ticket.png"}]},
  {"id":"s2","date":d(tm),"time":"10:30","name":"Eiffel Tower","address":"Champ de Mars, Paris","lat":48.8584,"lon":2.2945,"notes":"","alert":-2,"done":False},
  {"id":"s3","date":d(tm),"time":"19:30","name":"Septime","address":"80 Rue de Charonne, Paris","lat":48.8535,"lon":2.3810,"notes":"Table for 2","alert":-2,"done":False}]}
x=json.dumps([trip]).replace("&","&amp;").replace('"',"&quot;").replace("<","&lt;")
open("trips.xml","w").write(f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n<string name=\"trips\">{x}</string>\n</map>\n")
open("settings.xml","w").write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n<boolean name=\"askedNotify\" value=\"true\" />\n<boolean name=\"askedLocation\" value=\"true\" />\n<string name=\"lastTrip\">t1</string>\n</map>\n")
from PIL import Image, ImageDraw
im=Image.new("RGB",(600,300),"white"); dr=ImageDraw.Draw(im)
for i in range(60): dr.rectangle([40+i*8,60,40+i*8+(3 if i%3 else 5),200],fill="black")
dr.text((40,220),"LOUVRE  ENTRY 10:00  LV-88213",fill="black"); im.save("t.png")
for f in ["trips.xml","settings.xml","t.png"]: adb(f"push {f} /data/local/tmp/{f}"); sh(f"chmod 644 /data/local/tmp/{f}")
print("seed",sh(f"run-as {P} sh -c 'mkdir -p shared_prefs files/tickets && cp /data/local/tmp/trips.xml /data/local/tmp/settings.xml shared_prefs/ && cp /data/local/tmp/t.png files/tickets/ && ls -R'"))
def crash(tag):
    c=sh("logcat -d -b crash")
    if "FATAL" in c: print("CRASH",tag,c[-1500:]); sh("logcat -c -b crash")
def start(): sh(f"am start -n {P}/.MainActivity"); time.sleep(9); calm()
start(); shot(1); crash("open"); print("HOME",texts()[14:34])
tap("Ideas, 3"); time.sleep(3); shot(2); crash("ideas"); print("IDEAS",texts()[:30])
tap("Musée d'Orsay"); time.sleep(4); shot(3); crash("idea"); print("IDEA",texts()[:20]); sh("input keyevent 4"); time.sleep(2)
tap("Add an idea"); time.sleep(3); sh("input text 'Pompidou'"); time.sleep(6); shot(4); crash("new idea"); print("NEW",texts()[:20]); sh("input keyevent 4"); time.sleep(1); sh("input keyevent 4"); time.sleep(1); tap("Leave"); time.sleep(2)
sh("input keyevent 4"); time.sleep(2)
day=tm.strftime("%A ")+str(tm.day)+tm.strftime(" %B"); tap(day); time.sleep(2)
tap("Add from ideas"); time.sleep(2); shot(5); print("PICK",texts()[:12])
tap("Musée d'Orsay"); tap("Sainte-Chapelle"); tap("Add",last=True); time.sleep(3); shot(6); crash("add from ideas")
sh("input swipe 540 1700 540 800 400"); time.sleep(2); shot(7); print("DAY",texts()[:60])
tap("Ideas, 3"); time.sleep(3); shot(8); print("IDEAS2",texts()[:30]); sh("input keyevent 4"); time.sleep(2)
tap("Add plan"); tap("Add",last=True); time.sleep(3); shot(9); print("NEWPLAN",texts()[:12]); tap("Pick from your ideas (3)"); time.sleep(2); shot(10); tap("Du Pain et des Idées"); time.sleep(3); shot(11); crash("pick in plan"); print("PLAN",texts()[:30])
c=sh("logcat -d -b crash"); print("CRASHLOG", c[:2000].replace("\n"," | "))
import sys; sys.exit(0)
start(); shot(1); crash("open"); print("HOME",texts()[18:30])
tap("Bring in plans"); time.sleep(2); shot(2); tap("From your calendar"); time.sleep(3); shot(3); tap("Allow"); time.sleep(4); shot(4); crash("import"); print("IMPORT",texts()[:12])
print("TOAST", sh("dumpsys notification | grep -i calendar | head -3"))
c=sh("logcat -d -b crash"); print("CRASHLOG", c[:2500].replace("\n"," | "))
