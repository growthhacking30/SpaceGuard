# SpaceGuard
Gestor de espacios aislados para Android (perfil gestionado / work profile) con politicas de privacidad
y VPN siempre activa por espacio. Sin dependencias externas ni servicios de Google. Minimo Android 8.

- Crea el espacio con el flujo oficial `ACTION_PROVISION_MANAGED_PROFILE`.
- Dentro del espacio: bloqueo de copiar/pegar y compartir entre perfiles, contactos/llamadas/Bluetooth,
  capturas, APK desconocidos, ubicacion, VPN siempre activa con bloqueo y borrado del espacio.
- No es LineageOS dentro de Android. Es aislamiento nativo; para mas separacion usa un usuario secundario.

Compilar: sube el proyecto a GitHub; Actions genera `SpaceGuard-debug` (APK debug). Instala con `adb install` o desde el telefono.

## v0.2
- Clave propia del espacio (PBKDF2-SHA256, 200k iteraciones). 3 fallos seguidos => destruye el espacio (el contador se guarda antes de verificar, matar la app no lo evita).
- Autodestruccion nativa: setMaximumFailedPasswordsForWipe(3) para el bloqueo de trabajo del perfil.
- Se bloquea al salir de la app; FLAG_SECURE (sin capturas ni vista previa en recientes).

## APK ofuscada, firmada y cifrada
- Release con R8 (ofuscacion + recorte). Una APK **no puede** ir cifrada para instalarse: Android debe leerla. Se firma y, para guardarla/enviarla, se cifra el archivo.
- Secretos de GitHub (Settings > Secrets > Actions), todos opcionales:
  `KEYSTORE_B64` (base64 de tu .jks), `KEYSTORE_PASS`, `KEY_ALIAS`, `KEY_PASS`, `APK_PASS` (clave del cifrado).
- Crear keystore: `keytool -genkeypair -v -keystore release.jks -alias sg -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=SpaceGuard"` y `base64 -w0 release.jks`.
- Sin keystore la release sale sin firmar y Android no la instala; con keystore, si.
- Con `APK_PASS` el artefacto es `SpaceGuard.apk.enc`. Para abrirla:
  `openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -in SpaceGuard.apk.enc -out SpaceGuard.apk` y luego `sha256sum -c SpaceGuard.apk.sha256` (el .sha256 es del APK sin cifrar).

## Sandbox cifrada
- Los datos del espacio se cifran con la clave del bloqueo PROPIO del perfil (cifrado por archivo de Android, claves separadas por perfil).
- "Bloquear y cifrar ahora" bloquea el espacio y expulsa la clave de memoria (`FLAG_EVICT_CREDENTIAL_ENCRYPTION_KEY`).
- Si el perfil usa el bloqueo unificado con el telefono, no tiene clave propia: SpaceGuard lo avisa.

## v0.3
- Clave de coaccion (destruye el espacio en silencio), hombre muerto (N dias sin abrir), mosaico "Bloquear espacio".
- Politicas nuevas: camara, accesibilidad, huella/rostro/trust agents, notificaciones en bloqueo, anti-desinstalacion, NFC/Bluetooth.
- Auditoria de seguridad (bloqueo, cifrado, parche, root, depuracion, VPN, accesibilidad, Google).
- Atajos de VPN (Orbot, WireGuard, Mullvad, Proton): instalalos dentro del espacio.

## v0.4 - minimizar metadatos
Que hace la app: sin logs, sin copias de seguridad (nube ni transferencia), sin vista previa en recientes, sin fechas guardadas fuera del espacio salvo que actives el hombre muerto (y se borran al desactivarlo), limpiador de EXIF/GPS/fechas para imagenes con nombre aleatorio.
Que NO puede borrar: tu IP y DNS (usa VPN), la lista de paquetes y fechas de instalacion del sistema, estadisticas de uso de Android, ni el hecho de que el perfil de trabajo existe. En el build usa `-dname` generico en el keystore: el certificado de firma queda dentro de la APK. Evita tu nombre/correo ahi.

## Si falla "no se puede configurar el dispositivo"
Abre SpaceGuard en el perfil principal y pulsa "Diagnostico". Causas habituales: la ROM no declara `managed_users`, ya existe un perfil de trabajo, o no estas en el usuario principal. Alternativa por ADB (sin probar):
`adb shell pm create-user --profileOf 0 --managed Espacio` -> `adb shell am start-user <id>` -> `adb shell pm install-existing --user <id> mx.growth.spaceguard` -> `adb shell dpm set-profile-owner --user <id> mx.growth.spaceguard/.AdminReceiver`
