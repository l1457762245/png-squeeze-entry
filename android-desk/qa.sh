#!/usr/bin/env bash
set -euo pipefail
# Validate the release build with a disposable test signature on an isolated stock emulator.
apk="$PWD/output/AiDesk-unsigned.apk"
python3 - <<'CHECK'
import urllib.request as u, urllib.error as e, json
host='https://aidesk-pass-9825.leapingeagle4.chatgpt.site'
with u.urlopen(host+'/health',timeout=20) as f:
    data=json.load(f); assert data['ready'] is True and data['version']=='3.3'
for route,want in [('activate',400),('list',401),('archive',401)]:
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
# Build a separate, offline-only renderer test. The release manifest and binaries are unchanged.
mkdir -p "$tmp/card"
cp -r src res build.sh "$tmp/card/"
cp tests/CardCheck.java tests/Offline.java "$tmp/card/src/cn/starboard/deskplus/"
# Replace the transport only inside the offline test tree. No credential or network access.
python3 - "$tmp/card/src/cn/starboard/deskplus/Auth.java" <<'TRANSPORT'
from pathlib import Path
import sys
p=Path(sys.argv[1])
src=p.read_text()
p.write_text(src[:src.index("        HttpsURLConnection c=")]+"        return Offline.call(path,bearer,data);\n    }\n"+src[src.index("    static String error"):])
TRANSPORT
cat >"$tmp/card/AndroidManifest.xml" <<'MANIFEST'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="cn.starboard.deskplus" android:versionCode="35" android:versionName="test">
<uses-sdk android:minSdkVersion="28" android:targetSdkVersion="35"/>
<application android:allowBackup="false" android:theme="@style/Desk" android:label="Offline card tests">
<activity android:name="cn.starboard.deskplus.Main" android:exported="true"/>
<activity android:name="cn.starboard.deskplus.Manager" android:exported="false"/>
<activity android:name="cn.starboard.deskplus.CardCheck" android:exported="true"/>
</application>
</manifest>
MANIFEST
OUT="$tmp/qa-output" bash "$tmp/card/build.sh"
"$bt/apksigner" sign --ks "$tmp/temp.p12" --ks-pass env:TEMP_PASS --out "$tmp/card.apk" "$tmp/qa-output/AiDesk-unsigned.apk"
# Verify upgrading from the previous public 3.3 build signed with the same temporary certificate.
if test -n "${GITHUB_REPOSITORY:-}"; then
    old=32f361669ce73407dafcf3d899cc0b2ae100f53b
    mkdir -p "$tmp/v30"
    git fetch --quiet --depth 1 "$GITHUB_SERVER_URL/$GITHUB_REPOSITORY.git" "$old"
    git -C "$(git rev-parse --show-toplevel)" archive "$old" android-desk | tar -x -C "$tmp/v30"
    OUT="$tmp/old-release" bash "$tmp/v30/android-desk/build.sh"
    grep -q "versionCode='33'" "$tmp/old-release/badging.txt"
    "$bt/apksigner" sign --ks "$tmp/temp.p12" --ks-pass env:TEMP_PASS --out "$tmp/previous.apk" "$tmp/old-release/AiDesk-unsigned.apk"
fi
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
if test -f "$tmp/previous.apk"; then
  adb install "$tmp/previous.apk"
  adb shell am start -W -n cn.starboard.aicards/cn.starboard.deskplus.Main
  sleep 2
  adb shell dumpsys package cn.starboard.aicards > "$tmp/v30info"
  grep -q 'versionName=3.3' "$tmp/v30info"
fi
adb install -r "$tmp/debug.apk"
adb shell dumpsys package cn.starboard.aicards > "$tmp/v31info"
grep -q 'versionName=3.4' "$tmp/v31info"
if test -f "$tmp/previous.apk"; then
  grep -q "name='cn.starboard.aicards' versionCode='34'" output/badging.txt
  grep -q "application-label:'AI 工作台 3.4'" output/badging.txt
  echo 'PASS Android 15 in-place upgrade 3.3 to 3.4 with matching test certificate' | tee output/upgrade.txt
fi
adb shell am start -W -n cn.starboard.aicards/cn.starboard.deskplus.Main
sleep 3
snap(){
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null
  adb exec-out cat /sdcard/ui.xml >"$tmp/ui.xml"
  echo "Received $1 UI tree"
  if [ "${quiet:-}" = 1 ]; then return; fi
  python3 - "$tmp/ui.xml" <<'LABELS'
import sys,xml.etree.ElementTree as E
print([e.get('text') for e in E.parse(sys.argv[1]).iter() if e.get('text') and e.get('package')=='cn.starboard.aicards'])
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
tap '版本 3.4'
snap login
grep -q '管理员登录' "$tmp/ui.xml"
grep -q 'admin' "$tmp/ui.xml"
echo 'PASS Android 15 install, launch, fields and version tap into admin' | tee output/ui-checks.txt
adb shell am force-stop cn.starboard.aicards
adb install -r "$tmp/card.apk"
adb shell am start -W -n cn.starboard.aicards/cn.starboard.deskplus.CardCheck
sleep 11
snap account-cards
adb logcat -d -s CardCheck:I AndroidRuntime:E | tail -50
grep -q 'PASS 7 slots' "$tmp/ui.xml"
grep -q '松果' "$tmp/ui.xml"
grep -q 'Muse 01' "$tmp/ui.xml"
grep -q 'Muse 02' "$tmp/ui.xml"
grep -q '在线' "$tmp/ui.xml"
grep -q '需登录' "$tmp/ui.xml"
grep -q '视频 余 0 次' "$tmp/ui.xml"
adb logcat -d -s CardCheck:I | grep 'PASS ' | tee -a output/ui-checks.txt
grep -q 'PASS sign-in without reload' output/ui-checks.txt
grep -q 'PASS opted-in image' output/ui-checks.txt
grep -q 'PASS partial view' output/ui-checks.txt
grep -q 'PASS 7 slots' output/ui-checks.txt
grep -q 'PASS compact admin' output/ui-checks.txt

# Run production activities against the memory-only transport. Never log text from the private panel.
quiet=1
adb shell am force-stop cn.starboard.aicards
adb shell am start -W -n cn.starboard.aicards/cn.starboard.deskplus.Main
sleep 2
snap simulated-activation
tap '版本 3.4'
snap simulated-manager
tap '请输入密码'
adb shell input text "$(openssl rand -hex 14)"
adb shell input keyevent KEYCODE_ENTER
sleep 2
snap simulated-dashboard
grep -q '生成密钥' "$tmp/ui.xml"
tap '生成密钥'
snap simulated-created
checkpair(){
   python3 - "$tmp/ui.xml" "$1" "$tmp/hash" <<'PAIR'
import hashlib,sys,re,xml.etree.ElementTree as E
from pathlib import Path
f,mode,path=sys.argv[1:]
labels=[e.get('text','') for e in E.parse(f).iter()]
keys=[s for s in labels if re.fullmatch('密钥 [A-Z0-9]{20}',s)]
pws=[s for s in labels if re.fullmatch('密码 [A-Z0-9]{10}',s)]
assert len(keys)==1
if mode=='hide':
 assert not pws and any('••••' in s for s in labels)
else:
 assert len(pws)==1 and mode in labels
 fingerprint=hashlib.sha256((keys[0]+pws[0]).encode()).hexdigest()
 if not Path(path).exists():Path(path).write_text(fingerprint)
 else:assert Path(path).read_text()==fingerprint
PAIR
}
checkpair 未激活
tap '隐藏密码'
snap simulated-masked
checkpair hide
tap '显示密码'
snap simulated-revealed
checkpair 未激活
tap '详情  ›'
snap simulated-details
tap '撤销授权'
snap simulated-confirm
tap '确认撤销'
snap simulated-revoked
checkpair 已撤销
echo 'PASS Android admin offline flow, generate, hide, reveal, confirm revoke and retain identical full pair' | tee -a output/ui-checks.txt
tap '进入工作台'
sleep 1
snap simulated-accounts
grep -q '消息' "$tmp/ui.xml"
grep -q '联系人' "$tmp/ui.xml"
tap '联系人'
snap simulated-contacts
grep -q '创建群聊' "$tmp/ui.xml"
tap '我'
snap simulated-settings
grep -q '密钥管理' "$tmp/ui.xml"
tap '密钥管理'
snap simulated-reauth
grep -q '管理员登录' "$tmp/ui.xml"
echo 'PASS Android offline owner enter, messages, contacts, settings, admin re-entry requires login' | tee -a output/ui-checks.txt
grep -q 'PASS app host and distinct' output/ui-checks.txt
