#!/bin/sh
# Compila y firma el APK. Requiere: apt install aapt apksigner zipalign dalvik-exchange libandroid-23-java openjdk-21-jdk
set -e
cd "$(dirname "$0")"
J=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf out; mkdir -p out/gen out/cls
python3 gen/gen.py
aapt package -f -m -J out/gen -M app/AndroidManifest.xml -S app/res -I $J
javac -nowarn -encoding UTF-8 -source 8 -target 8 -bootclasspath $J -d out/cls $(find app/src out/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output=out/classes.dex out/cls
aapt package -f -0 arsc -M app/AndroidManifest.xml -S app/res -I $J -F out/base.apk
(cd out && aapt add base.apk classes.dex)
zipalign -f -p 4 out/base.apk out/alineado.apk
[ -f firma.jks ] || keytool -genkeypair -keystore firma.jks -storepass gatogato -keypass gatogato -alias gato -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Gato de codigo"
apksigner sign --ks firma.jks --ks-pass pass:gatogato --out gato-de-codigo.apk out/alineado.apk
