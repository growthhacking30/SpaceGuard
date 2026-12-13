package mx.growth.spaceguard
import android.app.Activity
import android.content.Context
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.WindowManager
import android.widget.*
import android.os.Build
import android.os.UserManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.security.SecureRandom

class MainActivity : Activity() {
  private lateinit var root: LinearLayout
  private var unlocked = false

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE) // sin capturas ni vista previa en recientes
    build()
  }
  override fun onStop() {
    super.onStop(); unlocked = false                                  // al salir, se vuelve a bloquear
    if (Policies.isProfileOwner(this) && Policies.prefs(this).getBoolean("enc_exit", false)) Policies.encryptNow(this)
  }
  override fun onStart() { super.onStart(); build() }
  private var lastProv = "sin intentos"
  private var pending: Bitmap? = null
  private var pendingPng = false

  override fun onActivityResult(r: Int, res: Int, d: Intent?) {
    if (r == 1) lastProv = if (res == RESULT_OK) "RESULT_OK (el sistema acepto)" else "CANCELADO/FALLIDO (codigo $res)"
    try {
      if (r == 11 && res == RESULT_OK && d?.data != null) {
        val u: Uri = d.data!!
        val mime = contentResolver.getType(u) ?: ""
        var bmp = contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it) } ?: throw IllegalStateException("no es imagen")
        val o = contentResolver.openInputStream(u)!!.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
        val deg = when (o) { 6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f }
        if (deg != 0f) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(deg) }, true)
        pending = bmp; pendingPng = mime == "image/png"
        val n = ByteArray(5).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }   // nombre aleatorio: no hereda el original
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
          .setType(if (pendingPng) "image/png" else "image/jpeg").putExtra(Intent.EXTRA_TITLE, "img_$n" + if (pendingPng) ".png" else ".jpg"), 12)
        return
      }
      if (r == 12 && res == RESULT_OK && d?.data != null && pending != null) {
        contentResolver.openOutputStream(d.data!!)!!.use { pending!!.compress(if (pendingPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, it) }
        Toast.makeText(this, "Imagen limpia guardada (sin EXIF, GPS ni fechas)", Toast.LENGTH_LONG).show()
      }
    } catch (e: Throwable) { Toast.makeText(this, "No se pudo: ${e.javaClass.simpleName}", Toast.LENGTH_LONG).show() }
    finally { if (r == 12 || res != RESULT_OK) { pending?.recycle(); pending = null } }
    build()
  }

  private fun tv(t: String, size: Float = 15f, bold: Boolean = false) = TextView(this).apply {
    text = t; textSize = size; setPadding(0, 10, 0, 10); if (bold) setTypeface(null, Typeface.BOLD) }
  private fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; setOnClickListener { f() } }
  private fun pw(h: String) = EditText(this).apply { hint = h; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }

  private fun build() {
    val sv = ScrollView(this); root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 60, 40, 40) }
    sv.addView(root); setContentView(sv)
    root.addView(tv("SpaceGuard", 26f, true))
    when {
      !Policies.isProfileOwner(this) -> outside()
      !Gate.hasPassword(this) -> setup()
      !unlocked -> lock()
      else -> inside()
    }
  }

  // ---- Perfil principal --------------------------------------------------------------------
  private fun outside() {
    root.addView(tv("Crea un espacio aislado (perfil gestionado de Android): apps, cuentas, archivos y claves separados del perfil principal. El espacio se protege con tu clave y se AUTODESTRUYE tras ${Gate.MAX_FAILS} intentos fallidos.\n\nLimite honesto: es el aislamiento mas debil de los nativos (despues de usuarios secundarios y Private Space). Para maxima separacion usalo junto a un usuario secundario."))
    val can = Policies.dpm(this).isProvisioningAllowed(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE)
    root.addView(tv(if (can) "Este equipo permite crear el espacio." else "Este equipo NO permite crear el perfil ahora (ya existe uno, o el sistema lo bloquea).", 14f))
    root.addView(btn("Crear espacio aislado") {
      val i = Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE)
        .putExtra(DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME, Policies.admin(this))
      try { startActivityForResult(i, 1) } catch (e: Exception) { Toast.makeText(this, "No disponible: ${e.javaClass.simpleName}", Toast.LENGTH_LONG).show() }
    })
    val dg = tv("", 12f)
    root.addView(btn("Diagnostico: por que no se puede crear") { dg.text = diag() })
    root.addView(dg)
    root.addView(tv("Al terminar, abre la copia de SpaceGuard con icono de maletin: te pedira crear la clave del espacio.", 13f))
    checklist()
  }

  // ---- Dentro: crear clave (primer uso) ---------------------------------------------------
  private fun setup() {
    root.addView(tv("Crea la clave del espacio.\nMinimo 12 caracteres: una frase con espacios o 3 tipos (mayusculas, minusculas, numeros, simbolos). No hay recuperacion: si la pierdes y fallas 3 veces, el espacio se borra.", 14f))
    val a = pw("Clave"); val b = pw("Repite la clave"); root.addView(a); root.addView(b)
    root.addView(btn("Guardar y proteger") {
      val x = a.text.toString()
      when {
        !Gate.strong(x) -> Toast.makeText(this, "Clave debil", Toast.LENGTH_LONG).show()
        x != b.text.toString() -> Toast.makeText(this, "No coinciden", Toast.LENGTH_LONG).show()
        else -> { Gate.set(this, x); Policies.apply(this); unlocked = true; build() }
      }
    })
  }

  // ---- Dentro: bloqueo ---------------------------------------------------------------------
  private fun lock() {
    root.addView(tv("Espacio bloqueado", 18f, true))
    root.addView(tv("Intentos restantes: ${Gate.failsLeft(this)}. Al llegar a 0 el espacio se borra de forma irreversible.", 13f))
    val a = pw("Clave"); root.addView(a)
    root.addView(btn("Desbloquear") {
      when (val r = Gate.check(this, a.text.toString())) {
        is Gate.R.Ok -> { unlocked = true; Deadman.touch(this); build() }
        is Gate.R.Fail -> { Toast.makeText(this, "Clave incorrecta. Quedan ${r.left}", Toast.LENGTH_LONG).show(); build() }
        is Gate.R.Wiped -> { Toast.makeText(this, "Espacio destruido", Toast.LENGTH_LONG).show(); finishAndRemoveTask() }
        is Gate.R.Duress -> { Toast.makeText(this, "Clave incorrecta", Toast.LENGTH_LONG).show(); finishAndRemoveTask() }
      }
    })
  }

  // ---- Dentro: panel -----------------------------------------------------------------------
  private fun inside() {
    Deadman.touch(this); Deadman.schedule(this)
    root.addView(tv("Espacio activo. Autodestruccion: ${Gate.MAX_FAILS} fallos de clave.", 14f))
    val aud = tv("", 12f)
    root.addView(btn("Auditoria de seguridad") { aud.text = Audit.render(Audit.run(this)) })
    root.addView(aud)
    root.addView(tv("Cifrado del espacio", 16f, true))
    root.addView(tv(Policies.lockState(this), 13f))
    root.addView(tv("Las apps, cuentas y archivos del espacio se cifran con la clave del bloqueo propio del perfil. Con el espacio bloqueado y la clave expulsada, los datos son ilegibles sin esa clave.", 12f))
    root.addView(btn("Exigir clave fuerte (12+ alfanumerica)") { Toast.makeText(this, Policies.requireStrongLock(this), Toast.LENGTH_LONG).show() })
    root.addView(btn("Bloquear y cifrar ahora") { Toast.makeText(this, Policies.encryptNow(this), Toast.LENGTH_LONG).show() })
    root.addView(Switch(this).apply { text = "Cifrar (expulsar clave) al salir del panel"; isChecked = Policies.prefs(this@MainActivity).getBoolean("enc_exit", false)
      setOnCheckedChangeListener { _, v -> Policies.prefs(this@MainActivity).edit().putBoolean("enc_exit", v).apply() } })
    root.addView(tv("Aviso: al expulsar la clave, las apps del espacio dejan de recibir notificaciones hasta desbloquear.", 12f))
    root.addView(tv("Bloqueo del sistema para este perfil", 16f, true))
    root.addView(tv("Android tambien borra el perfil tras ${Gate.MAX_FAILS} fallos de SU bloqueo de trabajo. Defines ese bloqueo aqui:", 13f))
    root.addView(btn("Definir bloqueo del perfil (PIN/clave)") { try { startActivity(Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD)) } catch (_: Exception) {} })
    root.addView(tv("Politicas", 16f, true))
    for (it in Policies.items) {
      root.addView(Switch(this).apply { text = it.title; isChecked = Policies.enabled(this@MainActivity, it)
        setOnCheckedChangeListener { _, v -> Policies.prefs(this@MainActivity).edit().putBoolean(it.key, v).apply() } })
      root.addView(tv(it.desc, 12f))
    }
    val out = tv("", 12f)
    root.addView(btn("Aplicar politica") { out.text = Policies.apply(this).joinToString("\n") })
    root.addView(tv("VPN siempre activa del espacio", 16f, true))
    val pkg = EditText(this).apply { hint = "paquete de la VPN instalada aqui (ej. org.torproject.android)" }
    val lk = CheckBox(this).apply { text = "Bloquear red si la VPN cae"; isChecked = true }
    root.addView(pkg); root.addView(lk)
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    for ((n, id) in listOf("Orbot" to "org.torproject.android", "WireGuard" to "com.wireguard.android", "Mullvad" to "net.mullvad.mullvadvpn", "Proton" to "ch.protonvpn.android"))
      row.addView(Button(this).apply { text = n; textSize = 11f; setOnClickListener { pkg.setText(id) } })
    root.addView(row)
    root.addView(btn("Activar VPN siempre activa") { out.text = Policies.setVpn(this, pkg.text.toString(), lk.isChecked) })
    root.addView(btn("Quitar VPN siempre activa") { out.text = Policies.setVpn(this, null, false) })
    root.addView(out)
    root.addView(tv("Metadatos", 16f, true))
    root.addView(tv("Vuelve a codificar una imagen: se pierden EXIF, GPS, modelo de camara, fechas y miniaturas, y se guarda con nombre aleatorio. No quita marcas en los pixeles ni el ruido del sensor.", 12f))
    root.addView(btn("Limpiar metadatos de una imagen") {
      startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 11) })
    root.addView(tv("Clave de coaccion", 16f, true))
    root.addView(tv("Si te obligan a abrir el espacio, escribe esta clave: destruye el espacio en silencio y muestra 'Clave incorrecta'. Debe ser distinta de la clave real.", 12f))
    val dp = pw("Clave de coaccion (12+)"); root.addView(dp)
    root.addView(btn(if (Gate.hasDuress(this)) "Cambiar clave de coaccion" else "Activar clave de coaccion") {
      if (Gate.setDuress(this, dp.text.toString())) { Toast.makeText(this, "Clave de coaccion guardada", Toast.LENGTH_LONG).show(); build() }
      else Toast.makeText(this, "Debil o igual a la clave real", Toast.LENGTH_LONG).show() })
    if (Gate.hasDuress(this)) root.addView(btn("Quitar clave de coaccion") { Gate.clearDuress(this); build() })
    root.addView(tv("Hombre muerto", 16f, true))
    root.addView(tv("Si no abres el espacio en N dias, se destruye solo. Hoy: ${if (Deadman.days(this) == 0) "desactivado" else Deadman.days(this).toString() + " dias"}. Mejor esfuerzo: depende de que Android ejecute la tarea.", 12f))
    val dd = EditText(this).apply { hint = "dias (0 = desactivado)"; inputType = InputType.TYPE_CLASS_NUMBER }
    root.addView(dd)
    root.addView(btn("Guardar hombre muerto") { Deadman.setDays(this, dd.text.toString().toIntOrNull() ?: 0); build() })
    root.addView(tv("Tip: agrega el mosaico 'Bloquear espacio' a tus ajustes rapidos para bloquear y cifrar con un toque.", 12f))
    root.addView(tv("Zona de peligro", 16f, true))
    root.addView(btn("Cambiar clave del espacio") { Policies.prefs(this).edit().commit(); getSharedPreferences("sg_gate", MODE_PRIVATE).edit().clear().commit(); build() })
    root.addView(btn("DESTRUIR espacio ahora") {
      android.app.AlertDialog.Builder(this).setTitle("Destruir espacio").setMessage("Se borran apps, cuentas y datos del espacio. Irreversible.")
        .setPositiveButton("Destruir") { _, _ -> Gate.destroy(this) }.setNegativeButton("Cancelar", null).show()
    })
    checklist()
  }

  private fun diag(): String {
    val um = getSystemService(Context.USER_SERVICE) as UserManager
    val d = Policies.dpm(this)
    val managed = packageManager.hasSystemFeature("android.software.managed_users")
    val adm = packageManager.hasSystemFeature("android.software.device_admin")
    val allowed = try { d.isProvisioningAllowed(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE) } catch (e: Exception) { false }
    val profiles = try { um.userProfiles.size } catch (e: Exception) { -1 }
    return buildString {
      appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}")
      appendLine((if (managed) "[OK] " else "[X]  ") + "El sistema declara soporte de perfiles gestionados (managed_users)" + if (managed) "" else ": ESTA ROM NO LOS SOPORTA")
      appendLine((if (adm) "[OK] " else "[X]  ") + "Soporte de administrador de dispositivo")
      appendLine((if (allowed) "[OK] " else "[X]  ") + "El sistema permite crear un perfil gestionado ahora")
      appendLine((if (profiles <= 1) "[OK] " else "[!]  ") + "Perfiles ya existentes: $profiles" + if (profiles > 1) " (ya hay un perfil de trabajo u otro)" else "")
      appendLine((if (um.isSystemUser) "[OK] " else "[X]  ") + "Estas en el usuario principal" + if (um.isSystemUser) "" else ": crea el espacio desde el usuario principal")
      appendLine("Ultimo intento: $lastProv")
      appendLine()
      appendLine("Si el sistema dice 'no se puede configurar el dispositivo' y arriba todo esta [OK], prueba la via ADB (desde un PC o Termux con adb):")
      appendLine("  adb shell pm create-user --profileOf 0 --managed Espacio")
      appendLine("  (anota el id, por ejemplo 10)")
      appendLine("  adb shell am start-user 10")
      appendLine("  adb shell pm install-existing --user 10 mx.growth.spaceguard")
      appendLine("  adb shell dpm set-profile-owner --user 10 mx.growth.spaceguard/.AdminReceiver")
      appendLine("Luego abre SpaceGuard (icono con maletin). Esta via no la he probado.")
    }
  }

  private fun checklist() {
    root.addView(tv("Lista de endurecimiento", 16f, true))
    root.addView(tv(
      "1. Bootloader bloqueado y parches al dia (GrapheneOS o LineageOS).\n" +
      "2. Pantalla de bloqueo fuerte en el perfil principal.\n" +
      "3. Una identidad = un espacio. No mezcles cuentas.\n" +
      "4. Una VPN distinta por espacio; sin VPN, sin red.\n" +
      "5. Apps solo de F-Droid / Accrescent en el espacio de anonimato.\n" +
      "6. Sin Google Play Services en ese espacio.\n" +
      "7. Para separacion maxima: usuario secundario (Ajustes > Sistema > Multiples usuarios).", 13f))
  }
}
