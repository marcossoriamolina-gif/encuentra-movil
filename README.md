# Encuentra mi móvil 👏📱

App de Android: das palmadas y el móvil suena a todo volumen para que lo encuentres.

## Cómo funciona
- Pulsa **Activar escucha**. Aparece una notificación fija ("Escuchando palmadas") y el
  móvil escucha el micrófono en segundo plano, también con la pantalla apagada.
- Da **2 palmadas** seguidas (o 3, según el ajuste) y suena la alarma:
  tono de alarma a volumen máximo y vibración. Suena aunque el móvil esté en silencio.
- La alarma se para al **desbloquear el móvil**, al tocar la notificación o
  sola a los 60 segundos.
- **Sensibilidad**: súbela si no te oye desde otra habitación y bájala si salta sola.
  Con la app abierta ves "👏 Palmada detectada (1/2)" para ajustarla.

El detector busca sonidos cortos, fuertes y agudos que bajan rápido, así que la voz,
la tele, las puertas o las pisadas no deberían dispararlo.

## Instalarlo
**Opción A: Android Studio.** Abre esta carpeta, conecta el móvil con la
depuración USB activada y pulsa ▶ Run.

**Opción B: sin instalar nada.** Sube la carpeta a un repositorio de GitHub. La
acción *Compilar APK* (`.github/workflows/build.yml`) compila la app sola. Descarga
el APK desde la pestaña *Actions*, en "Artifacts", y ábrelo en el móvil (tendrás que
permitir "instalar apps desconocidas").

## Consejos
- Algunos fabricantes (Xiaomi, Huawei, Samsung…) cierran las apps en segundo plano.
  En los ajustes de batería del móvil, pon esta app como **Sin restricciones**.
- Si reinicias el móvil, abre la app y vuelve a activarla: Android no deja que una
  app empiece a usar el micrófono por su cuenta al arrancar.
- Escuchar todo el rato gasta algo de batería. Lo ideal es activarla cuando estés en casa.
