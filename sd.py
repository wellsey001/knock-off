import subprocess, time, json, zipfile
from lib import sh, shot, tap, texts, calm
from PIL import Image, ImageDraw, ImageFont
def adb(c): return subprocess.run("adb "+c, shell=True, capture_output=True, text=True).stdout
P="com.wellsey.sundial"
F="/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"; FB="/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
def page(lines, out, w=1240, h=1754, pdf=False):
    im=Image.new("RGB",(w,h),"white"); d=ImageDraw.Draw(im); y=90
    for txt,sz,b in lines:
        d.text((90,y),txt,fill="black",font=ImageFont.truetype(FB if b else F,sz)); y+=int(sz*1.7)
    im.save(out, "PDF" if pdf else "PNG", resolution=150)
page([("ticketmaster",30,False),("E-TICKET",28,True),("Fontaines D.C.",72,True),("Romance World Tour",34,False),("O2 Academy Brixton",34,False),
      ("211 Stockwell Road, London SW9 9SL",28,False),("Saturday 14 March 2027",34,True),("Doors: 7:00pm",34,True),("General Admission Standing",28,False),
      ("Order number: 23-45678",28,False),("Booked on 2 December 2026",24,False)],"gig.pdf",pdf=True)
page([("Booking.com",34,True),("Booking confirmation",40,True),("Premier Inn Manchester City Centre",40,True),("7-11 Lever Street, Manchester M1 1LA",30,False),
      ("Check-in Thursday 8 April 2027 from 15:00",30,False),("Check-out Friday 9 April 2027 until 12:00",30,False),("1 night, 1 room",30,False),
      ("Confirmation number: 4521887102",30,False)],"hotel.png",w=1080,h=1600)
with zipfile.ZipFile("pass.pkpass","w") as z:
    z.writestr("pass.json", json.dumps({"description":"IDLES live","organizationName":"DICE","relevantDate":"2027-04-08T19:30:00+01:00",
      "eventTicket":{"primaryFields":[{"key":"e","label":"Event","value":"IDLES"}],"secondaryFields":[{"key":"v","label":"Venue","value":"Albert Hall, Manchester"}],
      "auxiliaryFields":[{"key":"d","label":"Doors","value":"19:30"}],"backFields":[{"key":"r","label":"Ticket ref","value":"DX9QP2"}]}}))
sh("settings put global hide_error_dialogs 1"); time.sleep(15); calm()
print("install", adb("install -r sd.apk").strip()[-20:])
sh(f"pm grant {P} android.permission.READ_CALENDAR"); sh(f"pm grant {P} android.permission.WRITE_CALENDAR"); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS")
open("opening.xml","w").write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n<boolean name=\"on\" value=\"false\" />\n</map>\n")
for f in ["gig.pdf","hotel.png","pass.pkpass","opening.xml"]: adb(f"push {f} /data/local/tmp/{f}"); sh(f"chmod 644 /data/local/tmp/{f}")
print(sh(f"run-as {P} sh -c 'mkdir -p cache shared_prefs && cp /data/local/tmp/gig.pdf /data/local/tmp/hotel.png /data/local/tmp/pass.pkpass cache/ && cp /data/local/tmp/opening.xml shared_prefs/ && ls cache'"))
def crash(tag):
    c=sh("logcat -d -b crash")
    if "FATAL" in c: print("CRASH",tag,c[:3000].replace("\n"," | ")); sh("logcat -c -b crash")
n=0
def snap(tag):
    global n; n+=1; shot(n); print("SHOT",n,tag,texts()[:45])
sh(f"am start -n {P}/.MainActivity"); time.sleep(10); calm(); snap("main"); crash("main")
def share(name, mime):
    sh(f"am start -a android.intent.action.SEND -t {mime} --eu android.intent.extra.STREAM file:///data/data/{P}/cache/{name} -n {P}/.ImportFileActivity")
share("gig.pdf","application/pdf"); time.sleep(40); snap("gig review"); crash("gig")
sh("input swipe 540 1800 540 700 400"); time.sleep(1); snap("gig review 2")
sh("input swipe 540 700 540 1800 300"); time.sleep(1)
tap("Pick from file"); time.sleep(3); snap("gig pick title"); crash("pick")
tap("Fontaines D.C."); time.sleep(2); snap("after pick")
tap("Show file"); time.sleep(2); sh("input keyevent 4"); time.sleep(2); snap("back from file")
tap("Add to calendar"); time.sleep(3); snap("gig add (should ask end)"); crash("add")
tap("OK"); time.sleep(5); snap("after add"); crash("after add")
share("hotel.png","image/png"); time.sleep(15); snap("hotel review"); crash("hotel")
tap("Add to calendar"); time.sleep(4); snap("hotel added"); crash("hotel add")
share("pass.pkpass","application/vnd.apple.pkpass"); time.sleep(8); snap("pass review"); crash("pass")
tap("Show file"); time.sleep(2); snap("pass file"); sh("input keyevent 4"); time.sleep(2)
tap("Add to calendar"); time.sleep(3); snap("pass add"); tap("OK"); time.sleep(3); crash("pass add")
print("EVENTS", sh("content query --uri content://com.android.calendar/events --projection title:dtstart:dtend:allDay:eventLocation"))
print("FILES", sh(f"run-as {P} ls -R files/attachments").replace("\n"," | "))
c=sh("logcat -d -b crash"); print("CRASHLOG", c[:2500].replace("\n"," | "))
