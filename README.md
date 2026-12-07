# FotoSwipe 📸

Limpia tu galería como en Tinder: **← izquierda = borrar**, **derecha → = conservar**.

## Cómo funciona
- Las fotos aparecen como cartas, de la más reciente a la más antigua.
- Desliza (o usa los botones ✕ / ♥). El botón amarillo deshace el último gesto.
- Las que mandas a la izquierda van a una **papelera** dentro de la app; ahí puedes rescatar cualquiera tocándola.
- Al pulsar **"Borrar N fotos"**, Android muestra su diálogo de confirmación y las borra de una sola vez.
- La app recuerda qué fotos ya conservaste para no volver a enseñártelas, y cuánto espacio has liberado.

Requiere Android 11 o superior.

## Compilar
**Opción A – Android Studio:** File → Open → esta carpeta → botón ▶ Run (con el teléfono conectado por USB y la depuración USB activada).

**Opción B – GitHub (sin instalar nada):** sube esta carpeta a un repositorio de GitHub. La acción *Compilar APK* se ejecuta sola; descarga el APK desde la pestaña **Actions → (última ejecución) → Artifacts** e instálalo en el teléfono.

**Opción C – terminal** (con Android SDK instalado): `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`.
