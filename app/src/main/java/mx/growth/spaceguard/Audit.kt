package mx.growth.spaceguard
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Revision de seguridad del entorno. nivel: 0 = bien, 1 = aviso, 2 = riesgo. Heuristicas: no prueban nada por si solas. */
object Audit {
  data class Row(val level: Int, val text: String)
  fun run(c: Context): List<Row> {
    val r = mutableListOf<Row>()
    fun add(l: Int, t: String) { r += Row(l, t) }
    fun safe(name: String, f: () -> Unit) { try { f() } catch (e: Exception) { add(1, "$name: no se pudo comprobar (${e.javaClass.simpleName})") } }

    safe("Bloqueo") {
      val kg = c.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
      if (kg.isDeviceSecure) add(0, "Hay bloqueo de pantalla seguro") else add(2, "SIN bloqueo de pantalla seguro")
    }
    safe("Cifrado") {
      val d = Policies.dpm(c)
      if (d.storageEncryptionStatus == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE) add(0, "Almacenamiento cifrado (activo)") else add(2, "Almacenamiento NO cifrado")
    }
    safe("Clave propia") { val s = Policies.lockState(c); add(if (s.startsWith("SIN")) 2 else if (s.startsWith("Clave")) 0 else 1, s) }
    safe("Parche") {
      val d = LocalDate.parse(Build.VERSION.SECURITY_PATCH); val age = ChronoUnit.DAYS.between(d, LocalDate.now())
      add(if (age > 120) 2 else if (age > 60) 1 else 0, "Parche de seguridad ${Build.VERSION.SECURITY_PATCH} (hace $age dias)")
    }
    safe("Desarrollador") {
      val dev = Settings.Global.getInt(c.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
      val adb = Settings.Global.getInt(c.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
      add(if (adb) 2 else if (dev) 1 else 0, if (adb) "Depuracion USB ACTIVA" else if (dev) "Opciones de desarrollador activas" else "Sin depuracion ni opciones de desarrollador")
    }
    safe("Root") {
      val su = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/system/sbin/su", "/data/local/xbin/su", "/data/local/bin/su").any { File(it).exists() }
      val tk = Build.TAGS?.contains("test-keys") == true
      add(if (su) 2 else if (tk) 1 else 0, if (su) "Se detecto binario su: el equipo parece con root" else if (tk) "Build firmada con test-keys (ROM no oficial)" else "Sin indicios de root (heuristica simple)")
    }
    safe("Accesibilidad") {
      val en = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
      add(if (en.isNullOrBlank()) 0 else 1, if (en.isNullOrBlank()) "Sin servicios de accesibilidad activos" else "Servicios de accesibilidad activos: pueden leer la pantalla")
    }
    safe("Google") {
      val has = try { c.packageManager.getPackageInfo("com.google.android.gms", 0); true } catch (_: Exception) { false }
      add(if (has) 1 else 0, if (has) "Google Play Services presente en este perfil" else "Sin Google Play Services en este perfil")
    }
    safe("VPN") {
      val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
      val vpn = cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
      add(if (vpn) 0 else 1, if (vpn) "VPN activa en la red actual" else "Sin VPN activa: tu IP real queda expuesta")
    }
    safe("Perfil") { add(if (Policies.isProfileOwner(c)) 0 else 1, if (Policies.isProfileOwner(c)) "SpaceGuard administra este perfil" else "Esta copia no administra un espacio") }
    return r
  }
  fun render(rows: List<Row>): String {
    val score = rows.sumOf { when (it.level) { 0 -> 1; 1 -> 0; else -> -1 } as Int }
    return rows.joinToString("\n") { (if (it.level == 0) "[OK] " else if (it.level == 1) "[!]  " else "[X]  ") + it.text } +
      "\n\nPuntaje: $score / ${rows.size}  (heuristico, no es una auditoria)"
  }
}
