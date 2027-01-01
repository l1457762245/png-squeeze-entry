#!/usr/bin/env bash
set -euo pipefail
# Validate the release build with a disposable test signature on an isolated stock emulator.
apk="$PWD/output/AiDesk-unsigned.apk"
python3 - <<'CHECK'
import urllib.request as u, urllib.error as e, json
host='https://aidesk-pass-9825.leapingeagle4.chatgpt.site'
with u.urlopen(host+'/health',timeout=20) as f:
    assert json.load(f)['ready'] is True
for route,want in [('activate',400),('list',401)]:
    try: u.urlopen(u.Request(host+'/api/'+route,b'{}',{'Content-Type':'application/json'}),timeout=20)
    except e.HTTPError as failure:
        assert failure.code==want,(route,failure.code)
        assert 'error' in json.load(failure)
    else: raise RuntimeError('Unexpected successful request')
print('PASS public status, empty activation and private admin API contract')
CHECK
bt="$ANDROID_HOME/build-tools/35.0.0"
tmp=$(mktemp -d)
export TEMP_PASS="$(openssl rand -hex 24)"
keytool -genkeypair -keystore "$tmp/temp.p12" -alias ci -keyalg RSA -keysize 2048 -storepass:env TEMP_PASS -validity 3 -dname "CN=CI test only" >/dev/null
"$bt/apksigner" sign --ks "$tmp/temp.p12" --ks-pass env:TEMP_PASS --out "$tmp/debug.apk" "$apk"
"$bt/apksigner" verify --verbose "$tmp/debug.apk"
unset TEMP_PASS
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
img='system-images;android-35;google_apis;x86_64'
if ! test -r /dev/kvm || ! test -w /dev/kvm; then
  if test -c /dev/kvm; then sudo setfacl -m u:"$(whoami)":rw /dev/kvm; fi
fi
echo "Installing emulator"
sdkmanager "emulator" "$img" >/dev/null
echo "Creating Android 15 device"
export ANDROID_USER_HOME="$tmp/user"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
mkdir -p "$ANDROID_AVD_HOME"
echo no | avdmanager create avd --force -n DeskQA --package "$img" --device pixel_5 -p "$ANDROID_AVD_HOME/DeskQA.avd"
test -s "$ANDROID_AVD_HOME/DeskQA.avd/config.ini"
printf '%s\n' "avd.ini.encoding=UTF-8" "path=$ANDROID_AVD_HOME/DeskQA.avd" "target=android-35" >"$ANDROID_AVD_HOME/DeskQA.ini"
emulator -list-avds
adb start-server
emulator -avd DeskQA -cores 2 -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader -camera-back none -camera-front none -no-metrics >"$tmp/emu.log" 2>&1 &
emupid=$!
trap 'kill "$emupid" 2>/dev/null || true; rm -rf "$tmp"' EXIT
for i in $(seq 1 40); do
    kill -0 "$emupid" 2>/dev/null || { tail -30 "$tmp/emu.log"; exit 1; }
    if timeout 3 adb wait-for-device; then break; fi
done
for z in $(seq 1 80);do kill -0 "$emupid" 2>/dev/null || { tail -30 "$tmp/emu.log"; exit 1; }; if [ "$(adb shell getprop sys.boot_completed 2>/dev/null|tr -d '\r')" = 1 ];then break;fi;sleep 2;done
if [ "$(adb shell getprop sys.boot_completed |tr -d '\r')" != 1 ];then tail -25 "$tmp/emu.log";exit 1;fi
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb install -r "$tmp/debug.apk"
adb shell am start -W -n cn.starboard.deskplus/.Main
sleep 3
snap(){
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null
  adb exec-out cat /sdcard/ui.xml >"$tmp/ui.xml"
  echo "Received $1 UI tree"
  python3 - "$tmp/ui.xml" <<'LABELS'
import sys,xml.etree.ElementTree as E
print([e.get('text') for e in E.parse(sys.argv[1]).iter() if e.get('text') and e.get('package')=='cn.starboard.deskplus'])
LABELS
}
tap(){
  coords=$(python3 - "$tmp/ui.xml" "$1" <<'PY'
import re, sys, xml.etree.ElementTree as E
for e in E.parse(sys.argv[1]).iter():
    if sys.argv[2] in (e.get('text'), e.get('content-desc')):
        a,b,c,d=map(int,re.findall('[0-9]+',e.get('bounds')))
        print((a+c)//2,(b+d)//2)
        break
else: raise AssertionError(sys.argv[2])
PY
)
  adb shell input tap $coords
  sleep 1
}
snap activation
grep -q '激活工作台' "$tmp/ui.xml"
grep -q '输入 20 位密钥' "$tmp/ui.xml"
grep -q '输入对应密码' "$tmp/ui.xml"
tap '版本 3.0'
snap login
grep -q '管理员登录' "$tmp/ui.xml"
grep -q 'admin' "$tmp/ui.xml"
echo 'PASS Android 15 install, launch, fields and version tap into admin' | tee output/ui-checks.txt
