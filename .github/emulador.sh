#!/bin/bash
# Instala la app en el emulador, la abre, activa la escucha y guarda capturas e info de la pantalla.
set -x
PKG=es.encuentramovil
mkdir -p capturas
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant $PKG android.permission.RECORD_AUDIO
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb shell getprop ro.build.version.release
adb shell wm size; adb shell wm density
adb shell am start -W -n $PKG/.MainActivity
sleep 4
adb exec-out screencap -p > capturas/1-abierta.png
adb shell uiautomator dump /sdcard/ui.xml >/dev/null
adb shell cat /sdcard/ui.xml > capturas/1-abierta.xml
# Pulsar "Activar escucha"
B=$(grep -o -i 'text="Activar escucha"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' capturas/1-abierta.xml | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]')
echo "Botón: $B"
if [ -n "$B" ]; then
  read X1 Y1 X2 Y2 < <(echo "$B" | tr -c '0-9' ' ')
  adb shell input tap $(( (X1+X2)/2 )) $(( (Y1+Y2)/2 ))
fi
sleep 4
adb exec-out screencap -p > capturas/2-escuchando.png
adb shell uiautomator dump /sdcard/ui.xml >/dev/null
adb shell cat /sdcard/ui.xml > capturas/2-escuchando.xml
adb shell dumpsys activity services $PKG | head -40 > capturas/servicio.txt
adb logcat -d -v brief AndroidRuntime:E EncuentraMovil:V ActivityManager:W '*:S' | tail -80 > capturas/logcat.txt
cat capturas/*.xml capturas/servicio.txt capturas/logcat.txt
exit 0
