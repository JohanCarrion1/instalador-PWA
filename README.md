# Arion

Navegador Android que convierte webs en apps con nombre, icono y paquete propios. Admite páginas con y sin manifiesto web.

1. Abre una web desde la barra de direcciones de Arion o compártela desde otro navegador.
2. Abre **⋮ → Instalar y crear acceso directo** o toca la flecha de instalación junto a la dirección.
3. Elige **Instalar app** para generar un APK o **Crear acceso directo** para fijar la web. En el instalador puedes cambiar el nombre y elegir **Compartir sesión con Arion**. Si Android lo solicita, permite instalar desde esta fuente y confirma en el instalador del sistema.

Con sesión compartida, el APK conserva su propio icono y abre una tarea separada en el perfil normal de Arion. La app web y las pestañas normales usan las mismas cookies y almacenamiento persistente por sitio. Si cambias de cuenta, vuelve a cargar la otra ventana para que el sitio actualice la sesión. El modo independiente guarda sus propias sesiones. Algunos flujos de Google bloquean los WebViews y las sesiones de otros navegadores quedan en esos navegadores. Para usar una sesión de Chrome, Brave o Firefox, usa **Abrir en otro navegador** desde el menú de Arion y continúa allí.

En el menú **⋮ → Zoom** o con el gesto de dos dedos, Arion guarda el porcentaje por sitio. La app web lo vuelve a leer cada vez que la abres o vuelves a ella. Las apps web generadas antes de este cambio necesitan una actualización desde **Instalar** para activar la sincronización.

**Crear acceso directo** fija un icono en la pantalla de inicio sin generar un APK. Las apps independientes aparecen en el listado de apps del teléfono y se desinstalan desde Android. Cada APK que generas se firma en ese dispositivo. Para reemplazarlo en el mismo teléfono, usa la misma URL y conserva el instalador y su clave.

En **Configuración** puedes escoger Brave Search, Google, DuckDuckGo, Qwant, Bing o Startpage, con una selección separada para incógnito. La barra busca coincidencias en favoritos e historial sin enviar el texto mientras escribes. En incógnito no consulta esos registros. Las pestañas normales y sus grupos se restauran al volver a abrir Arion. **Extensiones integradas** reúne el bloqueo de anuncios, las listas de filtros, el control de ventanas emergentes, el modo oscuro de páginas, lectura y traducción. Android WebView admite estas herramientas integradas y requiere otro motor para usar extensiones de Chrome Web Store.

Desde la barra inferior puedes ir a **Inicio**, favoritos, búsqueda, pestañas y el menú **⋮**. En **Inicio** puedes alternar los accesos rápidos entre favoritos y sitios recientes. El menú reúne las herramientas del navegador, incluidas las pestañas de incógnito con un perfil separado cuando Android System WebView lo admite.

## GeckoView y extensiones

Las instalaciones nuevas abren las webs con GeckoView. En **Configuración → Motor de navegación** puedes cambiar entre GeckoView y WebView de Android. Las instalaciones existentes conservan su motor al actualizar. Cada motor tiene su perfil y sus propias cookies. Las PWA con sesión compartida abren con el motor elegido en Arion. Las PWA en modo aislado siguen usando su propio WebView.

En **⋮ → Extensiones** puedes instalar complementos firmados de Mozilla, activarlos, desactivarlos, quitarlos y elegir si pueden ejecutarse en incógnito. GeckoView usa su protección contra rastreadores y sus extensiones. Las listas de dominios del instalador se aplican al modo WebView y a las PWA aisladas. El escudo junto a la barra de direcciones abre la protección del sitio y permite pausar o activar el bloqueo para ese dominio.

## Bloqueo de anuncios

La app usa un filtro integrado de dominios. En **Listas de bloqueo** puedes importar un archivo hosts, una lista de dominios o reglas sin modificadores como `||anuncios.example.org^`. Las excepciones se escriben como `@@||dominio.example.org^`. Para aplicar cambios en una app ya instalada, vuelve a generarla con la misma URL.

## ChatGPT Web

El APK **ChatGPT Web** abre `https://chatgpt.com/` en el navegador de Android. Usa una pestaña personalizada cuando hay un navegador compatible y una pestaña normal en el resto de los casos. El navegador gestiona el inicio de sesión y conserva sus cookies.

## APK y compilación

Las versiones de prueba etiquetadas como `arion-v*-arm64-pruebas` publican `Arion-arm64.apk` en [GitHub Releases](https://github.com/JohanCarrion1/instalador-PWA/releases) para instalarlo directamente.

[GitHub Actions](https://github.com/JohanCarrion1/instalador-PWA/actions/workflows/build.yml) publica `Arion-arm64` para teléfonos Android con procesador ARM de 64 bits y `Arion-pruebas` para todas las arquitecturas que admite Arion. La clave de esa compilación de pruebas se genera en el runner y puede variar entre ejecuciones.

La misma ejecución publica el artefacto `MiMo-Studio-prueba`, que abre la web oficial de MiMo Studio con un zoom inicial del 90 %. Tanto las apps independientes como los accesos directos aplican el [ajuste de salto de línea de MiMo Studio Web 1.6](https://github.com/JohanCarrion1/xiomi-mimo/blob/eb2b8557a8a46454e3ed296d120ad0294ba664e9/android/res/raw/response_layout.css) a las respuestas del chat. La edición **MiMo Studio Arion** tiene su propio paquete (`pwa.com.xiaomimimo.aistudio.arion`) y se puede instalar junto a las ediciones anteriores. Conserva esta firma para sus siguientes actualizaciones.

Para compilar en local, usa JDK 17, Gradle 9.4.1 y Android SDK 34 y 37.2. Ejecuta `gradle :apkkit:test :core:testDebugUnitTest :app:assembleDebug`.

Las apps usan Android WebView. La compatibilidad con notificaciones push, cámara, micrófono e inicio de sesión depende del sitio y del WebView del dispositivo.

## Firma de las actualizaciones de Arion

Android exige que cada actualización conserve el certificado del APK instalado. El certificado de esta serie de versiones está fijado en [`tools/arion-release.sha256`](tools/arion-release.sha256). Puedes comprobar cualquier APK con `apksigner verify --print-certs Arion.apk`.

En los secretos de **Settings → Secrets and variables → Actions**, añade el almacén `arion-release.jks` codificado en Base64 como `ARION_KEYSTORE_BASE64`, su contraseña como `ARION_KEYSTORE_PASSWORD` y el alias `arion` como `ARION_KEY_ALIAS`. Si la contraseña de la clave es distinta de la del almacén, añade `ARION_KEY_PASSWORD`.

Con estos valores, un push a `instalador-android` genera el artefacto `Arion-actualizacion` con un código de versión creciente. Actions verifica la huella del APK firmado antes de publicarlo. Guarda el almacén y la contraseña en un lugar privado para conservar la compatibilidad de las siguientes versiones.

Los iconos de menú, marcadores, búsqueda y protección proceden de [los recursos Android de Brave Core](https://github.com/brave/brave-core/tree/v1.101.67/android/java/brave-res/drawable), bajo MPL-2.0.
