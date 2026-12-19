# Brave para Android con instalador PWA

La base de esta rama es [Brave Core 1.101.67](https://github.com/brave/brave-core/tree/v1.101.67), con Chromium 159.0.8154.113. El instalador proviene de [Arion 1.2](https://github.com/JohanCarrion1/instalador-PWA/commit/444fce9484b261d283c90127e3112d940130fe92). La compilación conserva la interfaz de Brave y usa el identificador de paquete propio `com.johancarrion.arion.browser`.

En una pestaña normal con una web abierta, abre **⋮ → Instalar y crear acceso directo**. **Instalar app** lleva al editor de nombre, icono y filtros y genera un APK local firmado con Android Keystore. **Crear acceso directo** usa el acceso directo original de Brave. Los APK con sesión compartida abren una pestaña personalizada del navegador que los generó. Los APK aislados usan su propio WebView y pueden aplicar las listas de filtros del instalador. Las ventanas con sesión compartida usan la protección del navegador. Cada modalidad conserva sus propias sesiones persistentes.

Android separa las sesiones y claves de firma de aplicaciones con paquetes distintos. Los APK generados por el instalador anterior pueden seguir en el teléfono junto a los nuevos, que usan otro prefijo de paquete. Las funciones en línea de Brave dependen de los servicios, claves y condiciones de Brave.

## Compilación

En un entorno de [desarrollo Android de Brave](https://github.com/brave/brave-browser/wiki/Android-Development-Environment) con el repositorio en `src/brave`, JDK 17, Gradle 8.9 y Android SDK 34 para el instalador, ejecuta `src/brave/arion-installer/build-android.sh` desde el directorio raíz del checkout. El script prueba el generador de APK, prepara sus dependencias para GN y ejecuta la compilación oficial de Chromium para Android arm64.

El workflow **Verificar instalador Android** comprueba el parche del menú y las entradas del instalador para la compilación de Chromium. Su artefacto contiene las bibliotecas y la plantilla usada para generar apps web. El APK completo del navegador se produce en la compilación de Chromium.

Para producir el APK completo en Actions, usa un runner Linux x86-64 preparado para Android de Brave, con al menos 100 GB libres, y define su etiqueta en `ARION_BRAVE_ANDROID_RUNNER` en las variables del repositorio. Ejecuta **Verificar instalador Android** con `build_browser` activado cuando el workflow esté disponible para ejecución manual, o crea una etiqueta `arion-brave-android-v*` desde esta rama. La compilación completa verifica el paquete `com.johancarrion.arion.browser`, la firma y la presencia de la plantilla PWA y sube `Arion-Brave-arm64.apk` directamente.
