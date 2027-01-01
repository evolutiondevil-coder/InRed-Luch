#!/usr/bin/env python3
"""Подготвя нова версия за обновяването: apk/Lach-<версия>.apk и apk/posledna.json.

1. Вдигни versionCode и versionName в app/build.gradle.kts и опиши промените в README.md, под „**<версия>**“.
2. ./gradlew :app:assembleRelease   (с папката signing/ на мястото й)
3. ANDROID_HOME=... python3 tools/izdanie.py
4. Качи промените в main. Телефоните виждат новата версия до един ден.
"""
import glob, hashlib, json, os, re, shutil, subprocess, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT, APK = ROOT + "/app/build/outputs/apk/release/", ROOT + "/apk/"
CERT = "1a927d13f13e77928dd0ae4252517c4aa43ac8d7c48a52d7b5c740640fb5de38"  # с друг подпис обновяването не може да се инсталира

meta = json.load(open(OUT + "output-metadata.json"))["elements"][0]
code, version, src = meta["versionCode"], meta["versionName"], OUT + meta["outputFile"]

signers = sorted(glob.glob(os.environ["ANDROID_HOME"] + "/build-tools/*/apksigner"))
cert = subprocess.run([signers[-1], "verify", "--print-certs", src], capture_output=True, text=True, check=True).stdout
if CERT not in cert: sys.exit("Файлът не е подписан с ключа на „Лъч“. Липсва ли папката signing/?")

old = json.load(open(APK + "posledna.json")) if os.path.exists(APK + "posledna.json") else {"code": 0}
if code < old["code"] or (code == old["code"] and version != old["version"]): sys.exit(f"versionCode {code} трябва да е над {old['code']}.")

part = re.search(r"^\*\*" + re.escape(version) + r"\*\*\n((?:- .*\n)+)", open(ROOT + "/README.md", encoding="utf-8").read(), re.M)
if not part: sys.exit(f"В README.md липсва „**{version}**“ със списък на промените.")
news = [x[2:].strip() for x in part[1].splitlines()]

os.makedirs(APK, exist_ok=True)
name = f"Lach-{version}.apk"; shutil.copyfile(src, APK + name); data = open(src, "rb").read()
r = {"code": code, "version": version, "file": name, "size": len(data), "sha256": hashlib.sha256(data).hexdigest(), "minSdk": 26, "news": news}
open(APK + "posledna.json", "w", encoding="utf-8").write(json.dumps(r, ensure_ascii=False, indent=2) + "\n")
print(json.dumps(r, ensure_ascii=False, indent=2))
