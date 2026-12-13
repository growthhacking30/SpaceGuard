package mx.growth.spaceguard
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.UserManager

/** Politicas del perfil. Solo surten efecto cuando esta app es "profile owner" (dentro del espacio). */
object Policies {
  data class Item(val key: String, val title: String, val desc: String, val default: Boolean)
  val items = listOf(
    Item("no_copy", "Bloquear copiar/pegar entre perfiles", "Evita que el portapapeles cruce el espacio (DISALLOW_CROSS_PROFILE_COPY_PASTE).", true),
    Item("no_share_in", "Bloquear compartir hacia el espacio", "Impide enviar archivos/intents del perfil principal al espacio.", true),
    Item("no_caller_id", "Ocultar contactos y llamadas del espacio", "Desactiva identificador de llamadas y busqueda de contactos entre perfiles.", true),
    Item("no_bt_contacts", "No compartir contactos por Bluetooth", "Los contactos del espacio no se envian a dispositivos Bluetooth.", true),
    Item("no_screenshot", "Bloquear capturas de pantalla", "Impide capturas y grabacion dentro del espacio.", true),
    Item("no_unknown", "Bloquear instalar APK desconocidos", "Solo tiendas (F-Droid, Accrescent, Aurora...) dentro del espacio.", false),
    Item("no_camera", "Desactivar la camara en el espacio", "Ninguna app del espacio puede usar la camara.", false),
    Item("no_a11y", "Bloquear servicios de accesibilidad", "Impide keyloggers y superposiciones: ningun servicio de accesibilidad en el espacio.", true),
    Item("no_bio", "Solo clave: sin huella, rostro ni trust agents", "Nadie puede desbloquear el espacio con tu dedo o cara por la fuerza.", true),
    Item("no_lock_notif", "Ocultar notificaciones con el espacio bloqueado", "Sin contenido de notificaciones en pantalla bloqueada.", true),
    Item("no_uninstall", "Impedir desinstalar SpaceGuard del espacio", "Evita que otra app o persona quite el guardian.", true),
    Item("no_beam", "Bloquear NFC Beam y compartir por Bluetooth", "Sin envios por NFC ni Bluetooth desde el espacio.", true),
    Item("no_location_share", "Bloquear compartir ubicacion", "DISALLOW_SHARE_LOCATION: el espacio no puede usar ubicacion.", false)
  )
  fun prefs(c: Context) = c.getSharedPreferences("sg", Context.MODE_PRIVATE)
  fun enabled(c: Context, i: Item) = prefs(c).getBoolean(i.key, i.default)

  fun dpm(c: Context) = c.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
  fun admin(c: Context) = ComponentName(c, AdminReceiver::class.java)
  fun isProfileOwner(c: Context) = dpm(c).isProfileOwnerApp(c.packageName)

  fun apply(c: Context): List<String> {
    val log = mutableListOf<String>()
    if (!isProfileOwner(c)) return listOf("Esta app no es administradora de este perfil: nada que aplicar.")
    val d = dpm(c); val a = admin(c)
    fun restr(on: Boolean, r: String) { if (on) d.addUserRestriction(a, r) else d.clearUserRestriction(a, r) }
    fun run(name: String, f: () -> Unit) { try { f(); log += "OK  $name" } catch (e: Exception) { log += "ERR $name: ${e.javaClass.simpleName}" } }
    val e = { k: String -> enabled(c, items.first { it.key == k }) }
    run("copiar/pegar") { restr(e("no_copy"), UserManager.DISALLOW_CROSS_PROFILE_COPY_PASTE) }
    run("compartir hacia el espacio") { restr(e("no_share_in"), UserManager.DISALLOW_SHARE_INTO_MANAGED_PROFILE) }
    run("caller id") { d.setCrossProfileCallerIdDisabled(a, e("no_caller_id")) }
    run("busqueda de contactos") { d.setCrossProfileContactsSearchDisabled(a, e("no_caller_id")) }
    run("contactos bluetooth") { d.setBluetoothContactSharingDisabled(a, e("no_bt_contacts")) }
    run("capturas") { d.setScreenCaptureDisabled(a, e("no_screenshot")) }
    run("apk desconocidos") { restr(e("no_unknown"), UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES) }
    run("compartir ubicacion") { restr(e("no_location_share"), UserManager.DISALLOW_SHARE_LOCATION) }
    run("camara") { d.setCameraDisabled(a, e("no_camera")) }
    run("accesibilidad") { d.setPermittedAccessibilityServices(a, if (e("no_a11y")) emptyList<String>() else null) }
    run("teclado de pantalla bloqueada") {
      var f = 0
      if (e("no_bio")) f = f or DevicePolicyManager.KEYGUARD_DISABLE_FINGERPRINT or DevicePolicyManager.KEYGUARD_DISABLE_FACE or
        DevicePolicyManager.KEYGUARD_DISABLE_IRIS or DevicePolicyManager.KEYGUARD_DISABLE_TRUST_AGENTS
      if (e("no_lock_notif")) f = f or DevicePolicyManager.KEYGUARD_DISABLE_SECURE_NOTIFICATIONS or DevicePolicyManager.KEYGUARD_DISABLE_UNREDACTED_NOTIFICATIONS
      d.setKeyguardDisabledFeatures(a, f)
    }
    run("anti-desinstalacion") { d.setUninstallBlocked(a, c.packageName, e("no_uninstall")) }
    run("beam/bluetooth") { restr(e("no_beam"), UserManager.DISALLOW_OUTGOING_BEAM); restr(e("no_beam"), UserManager.DISALLOW_BLUETOOTH_SHARING) }
    return log
  }

  /** VPN siempre activa con bloqueo (sin VPN no hay red) para el espacio. pkg = app de VPN instalada DENTRO del espacio. */
  fun setVpn(c: Context, pkg: String?, lockdown: Boolean): String {
    if (!isProfileOwner(c)) return "Solo dentro del espacio."
    return try { dpm(c).setAlwaysOnVpnPackage(admin(c), pkg?.ifBlank { null }, lockdown); if (pkg.isNullOrBlank()) "VPN siempre activa: desactivada" else "VPN siempre activa: $pkg (bloqueo=$lockdown)" }
    catch (e: Exception) { "No se pudo: ${e.javaClass.simpleName} (la app debe estar instalada en el espacio y declarar un VpnService)" }
  }

  /** Estado del cifrado del espacio: depende de que el perfil tenga SU PROPIO bloqueo (no el unificado con el telefono). */
  fun lockState(c: Context): String {
    if (!isProfileOwner(c)) return "n/a"
    return try {
      if (android.os.Build.VERSION.SDK_INT >= 28 && dpm(c).isUsingUnifiedPassword(admin(c)))
        "SIN CLAVE PROPIA: el espacio usa el bloqueo del telefono. Define un bloqueo del perfil para que tenga su propia clave de cifrado."
      else "Clave propia del perfil: activa. Datos cifrados con esa clave mientras el espacio esta bloqueado."
    } catch (e: Exception) { "No se pudo leer el estado (${e.javaClass.simpleName})" }
  }

  /** Exige clave larga en el bloqueo del perfil (la clave que protege el cifrado de sus datos). */
  fun requireStrongLock(c: Context): String = try {
    dpm(c).setPasswordQuality(admin(c), DevicePolicyManager.PASSWORD_QUALITY_ALPHANUMERIC)
    dpm(c).setPasswordMinimumLength(admin(c), 12)
    "Bloqueo del perfil: alfanumerico, minimo 12 caracteres"
  } catch (e: Exception) { "No se pudo exigir clave fuerte: ${e.javaClass.simpleName}" }

  /** Bloquea el espacio y EXPULSA la clave de cifrado de memoria: sus datos quedan ilegibles hasta desbloquear con su clave. */
  fun encryptNow(c: Context): String = try {
    dpm(c).lockNow(DevicePolicyManager.FLAG_EVICT_CREDENTIAL_ENCRYPTION_KEY)
    "Espacio bloqueado y cifrado (clave expulsada de memoria)."
  } catch (e: Exception) { "No se pudo: ${e.javaClass.simpleName}. Requiere bloqueo propio del perfil (no unificado)." }
}
