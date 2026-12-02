# Empaquetar Estudio Pro como APK con Capacitor

Este proyecto ya incluye tu app web (`www/index.html`) integrada con **@capacitor/local-notifications** para programar las notificaciones cada **5 horas** (respetando la franja silenciosa de **11:00 p. m. a 7:00 a. m.**) directamente en el sistema operativo Android, **incluso cuando la app está cerrada**.

## Opción A: Compilar el APK en tu PC (con Node.js + Android Studio)
1. Instala **Node.js** (v18 o superior) y **Android Studio**.
2. Abre una terminal en esta carpeta y ejecuta:
   ```bash
   npm install
   npx cap add android
   npx cap sync android
   npx cap open android
   ```
3. En Android Studio, espera a que termine Gradle y ve a **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
4. Copia el archivo `app-debug.apk` generado a tu celular e instálalo.

## Opción B: Compilar el APK gratis en la nube (sin instalar Android Studio)
1. Crea un repositorio en **GitHub** y sube toda esta carpeta (incluyendo la carpeta oculta `.github`).
2. Ve a la pestaña **Actions** de tu repositorio en GitHub.
3. Cuando termine el flujo **Compilar APK Android (Capacitor)**, descarga el artefacto **Estudio-Pro-APK** que contiene tu `app-debug.apk` listo para instalar en Android.

## Nota sobre permisos en Android
Al abrir la app por primera vez, toca **"Activar avisos"** en la barra superior para conceder el permiso de notificaciones de Android.
