#!/bin/sh
# Compila y firma el APK. En Ubuntu: apt install aapt apksigner zipalign dalvik-exchange openjdk-21-jdk curl
# GATO_LLAVE y GATO_CLAVE: llave de firma y su contraseña, si no se usa firma.jks.
set -e
cd "$(dirname "$0")"
MARCO=14-robolectric-10818077
J=${GATO_MARCO:-out/marco.jar}
LLAVE=${GATO_LLAVE:-firma.jks}
CLAVE=${GATO_CLAVE:-gatogato}
rm -rf out/gen out/cls out/pruebas; mkdir -p out/gen out/cls out/pruebas
if [ ! -f "$J" ]; then
  curl -fL -o "$J.parte" "https://repo1.maven.org/maven2/org/robolectric/android-all/$MARCO/android-all-$MARCO.jar"
  echo "94b1490a891e9be559aa35c87cd8a0c163f32d83  $J.parte" | sha1sum -c
  mv "$J.parte" "$J"
fi
aapt package -f -m -J out/gen -M app/AndroidManifest.xml -S app/res -I "$J"
javac -nowarn -encoding UTF-8 -d out/pruebas app/src/mx/ataraxia/gato/Codigo.java pruebas/CodigoPrueba.java
java -cp out/pruebas mx.ataraxia.gato.CodigoPrueba > /dev/null
javac -nowarn -encoding UTF-8 --release 8 -classpath "$J" -d out/cls $(find app/src out/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output=out/classes.dex out/cls
aapt package -f -0 arsc -M app/AndroidManifest.xml -S app/res -I "$J" -F out/base.apk
(cd out && aapt add base.apk classes.dex)
zipalign -f -p 4 out/base.apk out/alineado.apk
[ -f "$LLAVE" ] || keytool -genkeypair -keystore "$LLAVE" -storepass "$CLAVE" -keypass "$CLAVE" -alias gato -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Gato de codigo"
apksigner sign --ks "$LLAVE" --ks-pass "pass:$CLAVE" --out gato-de-codigo.apk out/alineado.apk
