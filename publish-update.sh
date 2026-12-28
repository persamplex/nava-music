#!/bin/bash
# Publish a new Nava version to the update server.
# Usage: ./publish-update.sh "notes in Persian"
set -e
NOTES="${1:-نسخه جدید نوا}"
PROJ=$HOME/workspace/projects/nava-android
APK=$HOME/workspace/your_files/nava-music/nava-music.apk
cd "$PROJ"
./build-apk.sh >/tmp/nava-build.log 2>&1 || { tail -20 /tmp/nava-build.log; exit 1; }
VC=$(grep -o 'versionCode="[0-9]*"' app/src/main/AndroidManifest.xml | grep -o '[0-9]*')
VN=$(grep -o 'versionName="[^"]*"' app/src/main/AndroidManifest.xml | cut -d'"' -f2)
SHA=$(sha256sum "$APK" | cut -d' ' -f1)
cat > /tmp/nava-version.json <<EOF
{"versionCode":$VC,"versionName":"$VN","apkUrl":"https://hello.saow.dpdns.org/nava/nava-music.apk","sha256":"$SHA","notesFa":"$NOTES","mandatory":false}
EOF
# chunked upload (tailscale proxy drops large sends)
base64 -w0 "$APK" > /tmp/nava-apk.b64
rm -f /tmp/nava-chunk_*; split -b 60000 /tmp/nava-apk.b64 /tmp/nava-chunk_
ssh -F $HOME/.ssh/config -o BatchMode=yes serveriran ': > /tmp/apk.b64'
for f in /tmp/nava-chunk_*; do
  ssh -F $HOME/.ssh/config -o BatchMode=yes serveriran 'cat >> /tmp/apk.b64' < "$f"
done
ssh -F $HOME/.ssh/config -o BatchMode=yes serveriran \
  'base64 -d /tmp/apk.b64 > /opt/nava-update/www/nava-music.apk && chmod 644 /opt/nava-update/www/nava-music.apk && sha256sum /opt/nava-update/www/nava-music.apk'
ssh -F $HOME/.ssh/config -o BatchMode=yes serveriran \
  'cat > /opt/nava-update/www/version.json && chmod 644 /opt/nava-update/www/version.json' < /tmp/nava-version.json
echo "Published v$VN (code $VC) sha256=$SHA"
curl -s https://hello.saow.dpdns.org/nava/version.json; echo
