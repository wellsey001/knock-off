import subprocess, time, json, os
from lib import sh, shot, tap, texts, calm
def adb(c): return subprocess.run("adb "+c, shell=True, capture_output=True, text=True).stdout
P="com.wellsey.rudder"
sh("settings put global hide_error_dialogs 1"); time.sleep(15); calm()
sv=[{"id":"son","type":"SONARR","name":"Sonarr","local":"http://10.0.2.2:8989","remote":"","key":"k","user":"","pass":"","headers":{}},
    {"id":"rad","type":"RADARR","name":"Radarr","local":"http://10.0.2.2:7878","remote":"","key":"k","user":"","pass":"","headers":{}}]
x=json.dumps(sv).replace("&","&amp;").replace('"',"&quot;")
open("services.xml","w").write(f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n<string name=\"list\">{x}</string>\n</map>\n")
open("opening.xml","w").write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n<boolean name=\"on\" value=\"false\" />\n</map>\n")
for f in ["services.xml","opening.xml"]: adb(f"push {f} /data/local/tmp/{f}"); sh(f"chmod 644 /data/local/tmp/{f}")
def crash(tag):
    c=sh("logcat -d -b crash")
    if "FATAL" in c: print("CRASH",tag,c[:2500].replace("\n"," | ")); sh("logcat -c -b crash")
n=0
def snap(tag):
    global n; n+=1; shot(n); print("SHOT",n,tag,texts()[:25])
print("install", adb("install -r rud_new.apk").strip()[-20:])
sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS")
sh(f"run-as {P} sh -c 'mkdir -p shared_prefs && cp /data/local/tmp/services.xml /data/local/tmp/opening.xml shared_prefs/'")
sh(f"am start -n {P}/.MainActivity"); time.sleep(12); calm()
tap("Activity"); time.sleep(6)
import re
def where(name):
    x=subprocess.run("adb exec-out uiautomator dump /dev/tty",shell=True,capture_output=True,text=True).stdout
    m=re.search(r'text="'+re.escape(name)+r'"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x)
    return (int(m.group(2))+int(m.group(4)))//2 if m else None
y=where("Signal Hill")+150; print("card y",y)
sh(f"input swipe 850 {y} 450 {y} 60"); time.sleep(2); print("after flick, still there:", where("Signal Hill") is not None); snap("after flick")
sh(f"input swipe 900 {y} 500 {y} 700"); time.sleep(2); print("after short slow drag, still there:", where("Signal Hill") is not None)
sh(f"input swipe 1040 {y} 60 {y} 1200"); time.sleep(2); snap("after long drag"); print("after long drag:", [t for t in texts() if "removed" in t or "Undo" in t or t=="Signal Hill"])
y=where("Copper Street"); print("card2 y",y)
sh(f"input swipe 540 {y} 540 {y} 900"); time.sleep(2); snap("sheet open"); print("SHEET", texts()[:8])
sh("input swipe 540 1700 540 1950 80"); time.sleep(2); snap("after small flick"); print("SHEET after flick", texts()[:8])
sh("input swipe 540 1450 540 2350 700"); time.sleep(2); snap("after big drag"); print("SHEET after big drag", texts()[:8])
c=sh("logcat -d -b crash"); print("CRASHLOG", c[:1500].replace("\n"," | "))
import sys; sys.exit(0)
sh("cmd uimode night yes"); time.sleep(3)
build="dark"
print("install", adb("install -r rud_new.apk").strip()[-20:])
sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS")
sh(f"run-as {P} sh -c 'mkdir -p shared_prefs && cp /data/local/tmp/services.xml /data/local/tmp/opening.xml shared_prefs/'")
def start():
    sh(f"am start -n {P}/.MainActivity"); time.sleep(10); calm()
start(); time.sleep(4); snap("home"); crash("home")
sh("input swipe 540 1900 540 700 400"); time.sleep(2); snap("home2")
for t in ["Library","Activity","Server"]:
    start(); tap(t); time.sleep(5); snap(t); crash(t)
    sh("input swipe 540 1900 540 800 400"); time.sleep(2); snap(t+"2")
start(); tap("Library"); time.sleep(4); tap("Films"); time.sleep(3); snap("films")
start(); tap("Activity"); time.sleep(4); tap("Calendar"); time.sleep(4); snap("calendar"); crash("calendar")
start(); tap("Library"); time.sleep(4); tap("Harbour Lights"); time.sleep(5); snap("detail"); crash("detail")
for page in ["Services","Look & lock","About","Alerts"]:
    start(); tap("Settings"); time.sleep(3); tap(page); time.sleep(3); snap("settings "+page); crash(page)
    sh("input swipe 540 1900 540 700 400"); time.sleep(2); snap("settings "+page+" 2")
