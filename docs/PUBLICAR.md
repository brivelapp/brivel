# Publicar en TestFlight y en Google Play

El CI (`.github/workflows/build.yml`) sube cada versión de `master` a TestFlight y construye el AAB para Google Play,
pero solo cuando existen sus secretos. Sin ellos, todo sigue como antes: la `.ipa` sin firmar para AltStore y el APK
de prueba. Esta guía explica cómo crear esos secretos sin que su valor pase por el chat ni por el historial del shell.

Reglas:
- Los secretos se crean con `gh secret set NOMBRE`. Si se pasa un archivo, va por la entrada (`< archivo` o una
  tubería). Si no, `gh` pide el valor y no lo enseña.
- Las claves se guardan en `~/Documentos/Brivel/claves/`, fuera del repositorio, que es público.
- Hazlo todo desde la raíz del repo (`~/proyectos/brivel`): `gh` crea los secretos en `brivelapp/brivel`.

## 1. iOS: TestFlight

### Clave de la API de App Store Connect

1. En App Store Connect, abre **Users and Access → Integrations → App Store Connect API → Team Keys** y crea la clave
   «Brivel CI» con el rol **Admin**. El CI la usa para subir, y con ella se crearon el certificado y el perfil de
   distribución.
2. Descarga el `AuthKey_<KEY_ID>.p8`. Apple solo deja bajarlo una vez. Muévelo a `~/Documentos/Brivel/claves/`.
3. Apunta el **Key ID**, que sale en la fila de la clave, y el **Issuer ID**, que sale encima de la tabla.

```bash
gh secret set ASC_KEY_ID          # pide el Key ID
gh secret set ASC_ISSUER_ID       # pide el Issuer ID
base64 -w0 ~/Documentos/Brivel/claves/AuthKey_*.p8 | gh secret set ASC_KEY_P8_B64
```

### Antes de la primera subida

- En **Certificates, Identifiers & Profiles → Identifiers → app.brivel**, comprueba que **HealthKit** está marcado. La
  app lo pide (`iosApp/iosApp/iosApp.entitlements`). Xcode suele marcarlo solo al firmar, pero mirarlo cuesta poco.
- Los acuerdos pendientes de **Business** en App Store Connect bloquean la subida: acéptalos.

### Cómo funciona (trabajo `testflight`)

- Corre en cada push a `master`, o a mano (`gh workflow run build --ref <rama>`), después de que pase el trabajo
  `android`, que incluye las reglas y los tests del núcleo.
- Firma **manual** en el runner: el certificado Apple Distribution (.p12) va a un llavero temporal y el perfil App
  Store «Brivel App Store CI» se instala. Después se archiva, se exporta (`iosApp/ExportOptions.plist`), se vuelve a
  firmar la app con `codesign` conservando sus permisos, se comprueba con `codesign --verify --strict` y se sube con
  `xcrun altool` y la clave de la API.
- La compilación es el número de ejecución del CI y la versión es `$(cat VERSION).<compilación>`, igual que en la
  `.ipa` y en Android.
- **Reparto a los testers (trabajo `repartir`, solo en `master`):** `scripts/repartir-testflight.py` espera a que Apple
  procese la compilación, le pone la última entrada de [`NOVEDADES.md`](../NOVEDADES.md) en «Qué probar», la manda a la
  revisión beta y la da al grupo externo «Amigos». Apple avisa a los testers cuando la aprueba. **Para avisar, añade
  una entrada arriba en `NOVEDADES.md`**; si no cambia, la versión sube, pero no se avisa a nadie. Si el trabajo falla
  porque Apple tarda o porque hay otra compilación en revisión, relánzalo: no repite lo ya hecho.
- Cada subida tiene una versión nueva (0.2.N). Para los probadores **externos**, Apple puede pedir una revisión beta
  de cada versión. Los internos (hasta 100 del equipo) la prueban en cuanto Apple termina de procesarla.

### Firma de distribución (creada el 2026-12-10)

La firma en la nube de Xcode no vale para esta cuenta. Al exportar, Xcode escribe el nombre del certificado
(«Apple Distribution: Gabriel Miralles Álvarez») con la «Á» descompuesta (`41 cc 81`) en el requisito designado.
El certificado la guarda precompuesta, la firma no cumple su propio requisito y Apple la rechaza por «Invalid
Signature» (CI 48444794956; el mismo caso en https://github.com/norberttak/morse-trainer/pull/1). `codesign` toma el
nombre tal cual del certificado: por eso el CI firma a mano y vuelve a firmar tras exportar.

Lo creado con la API de App Store Connect:

- Certificado **Apple Distribution** `KMSSH9378T` (serie 4F37F15E84BBEBC2FB0E21620232FBDD), caduca el 2027-12-10.
- Perfil **IOS_APP_STORE** «Brivel App Store CI» `KQDXJTB7UX` para `app.brivel` (App ID 55CHKSSB58, con
  HealthKit), caduca el 2027-12-10.
- En `~/Documentos/Brivel/claves/` (600): `brivel-distribution.key` y `.csr`, `.cer`, `.p12` y su contraseña
  (`brivel-distribution.p12.contrasena`), y `brivel-appstore.mobileprovision`.
- Secretos: `IOS_DIST_P12_B64`, `IOS_DIST_P12_PASSWORD` e `IOS_APPSTORE_PROFILE_B64`.
- Se revocaron los dos «Apple Development: Created via API» de las pruebas (9M2JZ26T9U, W2YANB3NF6).

**Al caducar** (diciembre de 2027): crea otro certificado con un CSR nuevo y otro perfil, empaqueta el .p12 y
actualiza los tres secretos (`base64 -w0 archivo | gh secret set NOMBRE`). El perfil también hay que regenerarlo si
cambian las capacidades del App ID.

### Cifrado (cumplimiento de exportación)

**Decidido el 2026-12-23: exento.** `iosApp/project.yml` lleva `INFOPLIST_KEY_ITSAppUsesNonExemptEncryption: "NO"`,
así que App Store Connect ya no pregunta en cada compilación y la build se puede probar en cuanto sube.

Los hechos en los que se apoya: Brivel cifra la copia de «Otros dispositivos» con AES-GCM, y en iOS lo hace con el
cifrado que trae el sistema (CryptoKit y CommonCrypto); el binario no lleva criptografía propia ni OpenSSL. El resto
es HTTPS. Es una declaración legal ante el control de exportación de EE. UU., no ante Apple: si algún día Brivel
incluye criptografía propia, hay que volver a mirarla.

Antes de esa decisión, las compilaciones 367 y 368 se quedaron en «Falta información de exportación» y hubo que
contestar el cuestionario a mano en App Store Connect, una por una.

### Manifiesto de privacidad (`iosApp/iosApp/PrivacyInfo.xcprivacy`)

- Sin rastreo y sin dominios de rastreo. Datos recogidos: solo el identificador de usuario, vinculado, sin rastreo y
  para el funcionamiento de la app. La copia de «Otros dispositivos» está cifrada de extremo a extremo.
- APIs con razón obligatoria
  ([lista de Apple](https://developer.apple.com/documentation/bundleresources/describing-use-of-required-reason-api)):
  solo **UserDefaults**, con la razón `CA92.1`: la app lee y escribe sus propios datos y los argumentos de
  lanzamiento.
- Comprobado el 2026-12-09 en el binario de la `.ipa` del CI (master 04464fb, Xcode 26.6), que incluye el núcleo de
  Kotlin, Ktor y kotlinx. Importa `NSUserDefaults` y `clock_gettime`, que no está en la lista. No importa `stat`,
  `fstat`, `lstat`, `fstatat`, `getattrlist*`, `statfs`, `statvfs` ni `mach_absolute_time`, ni usa `systemUptime`,
  `creationDate`, `modificationDate` ni las claves de espacio en disco. El runtime de Kotlin/Native solo usaba
  `mach_absolute_time` con mimalloc, en Kotlin 1.9.10 o anterior
  ([Kotlin](https://kotlinlang.org/docs/multiplatform/multiplatform-privacy-manifest.html)); Brivel usa Kotlin 2.4.
- Si una librería nueva usa otra API de la lista, Apple lo avisa al subir la compilación (ITMS-91053). Añade entonces
  la categoría y su razón.

### SDK mínimo para subir: iOS 27 desde abril de 2027

Apple avisa en cada subida con **ITMS-90725** (compilaciones 334 y 336, 2026-12-16): la app se compila con el SDK de
iOS 26.5 y **desde abril de 2027 App Store Connect exigirá el SDK de iOS 27 o posterior, incluido en Xcode 27**. La
compilación se acepta igual hasta entonces, así que ahora no hay nada que hacer; lo que toca antes de esa fecha es
comprobar qué Xcode trae el runner: el trabajo `ios` de `.github/workflows/build.yml` usa `macos-latest` y hoy sale con
Xcode 26.x, así que el salto llegará solo cuando GitHub cambie la imagen; si para entonces no ha cambiado, hay que
fijar la imagen o elegir el Xcode con `xcode-select`.
Si se deja pasar, deja de poder subirse a TestFlight y a la App Store.

## 2. Android: Google Play

### Clave de subida

Google Play firma la app con su propia clave («firma de apps de Google Play»). Nosotros solo firmamos el AAB con una
**clave de subida**, que le sirve a Google para saber que el AAB viene de nosotros. Si se pierde o se filtra, se pide
un cambio de clave en Play Console (**Configuración → Integridad de la app**) y la app sigue actualizándose.

```bash
mkdir -p ~/Documentos/Brivel/claves
~/.local/opt/jdk-21.0.12.1+1/bin/keytool -genkeypair -v -storetype PKCS12 \
  -keystore ~/Documentos/Brivel/claves/brivel-upload.jks -alias brivel-upload \
  -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Brivel"
```

`keytool` pide la contraseña. Con PKCS12, el almacén y la clave comparten esa contraseña, que es la que lee Gradle. La
validez de 10 000 días son unos 27 años, y Android recomienda al menos 25. Guarda la contraseña en tu gestor de
contraseñas.

```bash
base64 -w0 ~/Documentos/Brivel/claves/brivel-upload.jks | gh secret set BRIVEL_UPLOAD_KEYSTORE_B64
gh secret set BRIVEL_UPLOAD_KEYSTORE_PASSWORD   # pide la contraseña
gh secret set BRIVEL_UPLOAD_KEY_ALIAS           # pide el alias: brivel-upload
```

Con esos tres secretos, el trabajo `android` del CI ejecuta `:androidApp:bundleRelease`: compila con R8 y firma con la
clave de subida (`androidApp/build.gradle.kts`, firma `upload`). Deja el AAB en el artefacto `brivel-release-aab`.
`versionCode` es el número de ejecución del CI y `targetSdk` es 36. Sin los secretos, la versión release se firma con
la clave de pruebas, y Play la rechaza.

### Primera subida, a mano, a la prueba cerrada

1. Descarga el AAB de una ejecución de `master`: `gh run download <id> -n brivel-release-aab`.
2. En Play Console: **Crear app** (nombre Brivel, idioma español de España, app, gratis) y acepta las declaraciones.
3. **Probar y publicar → Pruebas → Prueba cerrada → Crear canal** (o usa «Alpha») → **Crear versión**. En **Firma de
   apps**, deja la opción por defecto: Google genera la clave de firma. La clave con la que firmas esta primera versión
   queda registrada como clave de subida.
4. Sube el `.aab`, escribe las notas de la versión en español y añade la lista de probadores (correos o un grupo de
   Google).
5. Antes de publicar, Play Console te pedirá rellenar **Contenido de la app**: política de privacidad
   (https://brivel.app/privacidad), seguridad de los datos, público objetivo, clasificación, declaración de **Health
   Connect** (permisos de salud) y de **servicio en primer plano de ubicación** (grabar actividades). Después,
   **Revisar y publicar**.
6. Una cuenta **personal** creada después del 13-11-2023 necesita una prueba cerrada con **12 probadores** inscritos
   durante **14 días seguidos** antes de pedir acceso a producción
   ([ayuda de Play](https://support.google.com/googleplay/android-developer/answer/14151465)).

### Subida automática (trabajo `play`)

Con el secreto `PLAY_SERVICE_ACCOUNT_JSON` puesto, cada versión de `master` sube sola al canal de prueba cerrada:
`scripts/subir-a-play.py` abre una edición, sube el AAB, lo pone en el canal con la última entrada de `NOVEDADES.md` y la
cierra. Sin el secreto, el paso no hace nada y el AAB se sigue bajando a mano del artefacto `brivel-release-aab`.

El script no usa ninguna acción de terceros a propósito: el repo es público y esa credencial puede publicar en nombre
de la cuenta. En cada rama, el CI lo ejecuta con `--comprobar`, que valida el AAB y la credencial sin tocar la red,
para que un fallo del script no aparezca por primera vez el día que se sube a master.

**La primera versión de un canal hay que crearla a mano** (los pasos de arriba): la API no crea la app ni rellena
«Contenido de la app», y Play no deja publicar una versión hasta que eso está completo. Hasta entonces el trabajo `play`
sale en verde con un aviso, sin subir nada y sin tocar el borrador.

Para darle acceso al CI, una sola vez:

1. **Play Console → Configuración → Acceso a la API**: vincula un proyecto de Google Cloud (vale uno nuevo).
2. En ese proyecto, **IAM → Cuentas de servicio → Crear**. Sin roles del proyecto: los permisos van en Play. Luego
   **Claves → Añadir clave → JSON** y descárgala; el JSON solo se puede descargar una vez.
3. **Play Console → Usuarios y permisos → Invitar usuario** con el correo de la cuenta de servicio. Permisos de la
   app Brivel: **Ver información de la app** y **Publicar versiones en canales de prueba**. Nada de producción: así,
   si la credencial se filtra, no puede publicar para todo el mundo.
4. `gh secret set PLAY_SERVICE_ACCOUNT_JSON < ~/Documentos/Brivel/claves/play-cuenta-servicio.json`, y guarda el
   archivo en `~/Documentos/Brivel/claves/` con permisos 600.
5. El canal es `alpha` (la prueba cerrada por defecto). Para otro: `gh variable set PLAY_CANAL --body internal`.

A mano, desde cualquier sitio:

```bash
PLAY_SERVICE_ACCOUNT_JSON="$(cat ~/Documentos/Brivel/claves/play-cuenta-servicio.json)" \
  python3 scripts/subir-a-play.py androidApp-release.aab --canal alpha --notas "Qué cambia"
```

### Lo que cuesta tiempo la primera vez (hecho el 2026-12-23)

- **Las declaraciones crecen cuando subes el AAB, no antes.** Con «Contenido de la app» en «Ya estás al día», «Revisa y
  confirma la versión» sacó cuatro errores nuevos: Play había leído los permisos del manifiesto y había añadido un paso
  «Permisos de datos de salud» con **un campo por cada `android.permission.health.*`** (13) y la declaración de servicio
  en primer plano. Los textos están en [`PERMISOS_ANDROID.md`](PERMISOS_ANDROID.md) y la regla
  `permiso-de-salud-sin-justificar` avisa si falta alguno; esas declaraciones solo salen desde la URL de la versión
  (`…/tracks/<id>/releases/<n>/review`), no desde «Contenido de la app».
- **`FOREGROUND_SERVICE_LOCATION` pide un vídeo.** Grabar una ruta no es compartir ubicación, ni navegación, ni
  geoperimetraje: la única opción honesta es «Otro», y «Otro» exige un enlace de vídeo. Sin él no se envía la versión.
- **Las capturas de teléfono no pueden pasar de 2:1.** Las del artefacto `verificacion-android` son 1080×2400 (2,22:1) y
  Play las rechaza. Se acolchan sin deformar: `magick captura.png -background '#F3F0E9' -gravity center -extent
  1200x2400 salida.png`. Los gráficos de la ficha están en `~/Documentos/Brivel/tiendas/graficos/`.
- **Varias URLs de Play Console rebotan al inicio** si las escribes a mano: `/app-content`, `/app-content/ads`,
  `/api-access`, `/main-store-listing`, `/tracks/closed-testing`. Hay que navegar desde el menú. Las que sí funcionan:
  `/app-content/overview`, `/store-settings`, `/store-listings/default/edit`, `/closed-testing`, `/publishing`,
  `/users-and-permissions`.
- **La página «Acceso a la API» no se puede abrir** en esta cuenta: rebota al inicio. La cuenta de servicio se creó por
  la ruta alternativa que da la documentación de Google: proyecto de Google Cloud **Brivel Play** (`brivel-play`) con la
  Google Play Android Developer API habilitada, cuenta `subidas-ci@brivel-play.iam.gserviceaccount.com` **sin roles del
  proyecto**, y después invitarla en **Usuarios y permisos** con permisos **solo sobre Brivel**: ver información de la
  app, ver información de calidad y «Lanzar aplicaciones en canales de pruebas». «Lanzar a producción» queda sin marcar
  a propósito, para que una filtración de la clave no pueda publicar para todo el mundo. La clave está en
  `~/Documentos/Brivel/claves/play-cuenta-servicio.json` (permisos 600) y en el secreto `PLAY_SERVICE_ACCOUNT_JSON`.
