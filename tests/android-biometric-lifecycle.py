#!/usr/bin/env python3
"""Offline Android emulator fingerprint enrollment and real vault process-restart regression."""
import re, subprocess, time, xml.etree.ElementTree as ET
PKG="uy.viatraslados.conductor.autoprecalcqa"
RUNNER=PKG+".test/uy.viatraslados.conductor.PremiumLayoutInstrumentation"
PIN="2468"
def adb(*args,timeout=20,check=True):
    return subprocess.run(["adb",*args],capture_output=True,text=True,timeout=timeout,check=check).stdout
def hierarchy():
    try:
        adb("shell","uiautomator","dump","/sdcard/via-bio-ui.xml",timeout=8)
        return list(ET.fromstring(adb("shell","cat","/sdcard/via-bio-ui.xml")).iter("node"))
    except (subprocess.SubprocessError,ET.ParseError):return []
def tap(n):
    x1,y1,x2,y2=map(int,re.findall(r"\d+",n.get("bounds","")))
    adb("shell","input","tap",str((x1+x2)//2),str((y1+y2)//2))
def finger():
    adb("emu","finger","touch","1",check=False)
    time.sleep(.35)
    adb("emu","finger","remove",check=False)
def enroll_android():
    adb("shell","settings","put","system","screen_off_timeout","2147483647")
    out=adb("shell","locksettings","set-pin",PIN)
    assert "success" in out.lower() or "pin set to" in out.lower(), "Android rejected test PIN"
    adb("shell","am","start","-a","android.settings.BIOMETRIC_ENROLL","--ei","android.provider.extra.BIOMETRIC_AUTHENTICATORS_ALLOWED","15")
    until=time.monotonic()+150
    pin_attempts=0
    for _ in range(80):
        if time.monotonic()>until:break
        nodes=hierarchy()
        labels=[n.get("text","").strip().lower() for n in nodes]
        joined=" ".join(labels)
        if any(s in joined for s in ("fingerprint added","fingerprint enrolled","fingerprint set up","fingerprint setup complete","fingerprint registered")):
            for n in nodes:
                if n.get("text","").lower() in ("done","finish"):tap(n);break
            return
        if any("password_entry" in n.get("resource-id","") or n.get("password")=="true" for n in nodes) and pin_attempts<3:
            adb("shell","input","text",PIN);adb("shell","input","keyevent","66")
            pin_attempts+=1;time.sleep(1);continue
        chosen=False
        for label in ("i agree","agree","more","get started","start","next","continue","set up fingerprint","add fingerprint","done"):
            for n in nodes:
                if n.get("text","").strip().lower()==label:
                    tap(n);chosen=True
                    if label=="done":return
                    break
            if chosen:break
        if not chosen:
            # Only use the emulator's sensor, never a debug authentication bypass.
            for _ in range(6):finger()
        time.sleep(.4)
    raise RuntimeError("Could not complete Android Settings fingerprint enrollment: "+joined[:400])
def phase(name,action=None):
    adb("shell","am","force-stop",PKG)
    adb("logcat","-c")
    p=subprocess.Popen(["adb","shell","am","instrument","-w","-e","bio_phase",name,RUNNER],stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
    try:
        if action:
            deadline=time.monotonic()+45
            while p.poll() is None and time.monotonic()<deadline:
                if "BIO_PROMPT_REQUESTED "+name in adb("logcat","-d","-s","ViaBioQA:I"):
                    break
                time.sleep(.5)
            if action=="cancel":
                time.sleep(1)
                adb("shell","input","keyevent","4")
            else:
                for _ in range(35):
                    if p.poll() is not None:break
                    finger();time.sleep(.45)
        out,_=p.communicate(timeout=90)
        print(out)
        assert p.returncode==0 and "BIO_"+name.upper()+"_OK" in out, "Native biometric phase "+name+" failed"
    finally:
        if p.poll() is None:p.kill();p.wait()
enroll_android()
phase("probe")
phase("enroll","finger")
phase("logout","cancel")
phase("unlock","finger")
phase("cancel","cancel")
phase("unlock","finger")
phase("forget")
print("NATIVE_BIOMETRIC_PERSISTENCE_OK")
