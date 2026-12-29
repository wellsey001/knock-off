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
for build in ["new"]:
    print("install", build, adb(f"install -r rud_{build}.apk").strip()[-20:])
    sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS")
    print(sh(f"run-as {P} sh -c 'mkdir -p shared_prefs && cp /data/local/tmp/services.xml /data/local/tmp/opening.xml shared_prefs/'"))
    sh(f"am start -n {P}/.MainActivity"); time.sleep(14); calm()
    snap(build+" home"); crash("home")
    sh("input swipe 540 1900 540 700 400"); time.sleep(3); snap(build+" home2")
    sh("input swipe 540 1900 540 700 400"); time.sleep(3); snap(build+" home3"); crash("home3")
    tap("Activity"); time.sleep(5); sh("input swipe 540 1900 540 900 400"); time.sleep(2); snap(build+" downloads"); crash("downloads")
    sh(f"am force-stop {P}"); sh(f"am start -n {P}/.MainActivity"); time.sleep(10); calm()
    tap("Settings"); time.sleep(4); snap(build+" settings"); crash("settings")
    tap("Alerts"); time.sleep(3); snap(build+" alerts"); crash("alerts")
    sh("input swipe 540 1900 540 700 400"); time.sleep(2); snap(build+" alerts2")
    sh("input keyevent 4"); time.sleep(2); tap("Automation"); time.sleep(3); snap(build+" automation"); crash("automation")
    sh("cmd uimode night yes"); time.sleep(3); sh("input keyevent 4"); time.sleep(1); sh("input keyevent 4"); time.sleep(3); calm(); snap(build+" home dark")
    sh(f"pm clear {P}"); time.sleep(2)
