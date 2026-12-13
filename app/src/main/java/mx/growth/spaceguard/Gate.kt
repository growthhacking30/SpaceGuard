package mx.growth.spaceguard
import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Clave propia del espacio. 3 fallos seguidos => el espacio se borra (wipeData del perfil gestionado). */
object Gate {
  const val MAX_FAILS = 3
  private const val ITER = 200_000
  sealed class R { object Ok : R(); data class Fail(val left: Int) : R(); object Wiped : R(); object Duress : R() }

  private fun p(c: Context) = c.getSharedPreferences("sg_gate", Context.MODE_PRIVATE)
  fun hasPassword(c: Context) = p(c).contains("h")
  fun failsLeft(c: Context) = (MAX_FAILS - p(c).getInt("fails", 0)).coerceAtLeast(0)

  private fun hash(pw: CharArray, salt: ByteArray): ByteArray =
    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pw, salt, ITER, 256)).encoded

  fun strong(pw: String) = pw.length >= 12 && (pw.contains(' ') || listOf(
    pw.any { it.isLowerCase() }, pw.any { it.isUpperCase() }, pw.any { it.isDigit() }, pw.any { !it.isLetterOrDigit() }).count { it } >= 3)

  fun set(c: Context, pw: String) {
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    p(c).edit().putString("s", Base64.encodeToString(salt, Base64.NO_WRAP))
      .putString("h", Base64.encodeToString(hash(pw.toCharArray(), salt), Base64.NO_WRAP)).putInt("fails", 0).commit()
  }

  fun hasDuress(c: Context) = p(c).contains("dh")

  /** Clave de coaccion: al escribirla, el espacio se destruye en silencio. Debe ser distinta de la clave real. */
  fun setDuress(c: Context, pw: String): Boolean {
    if (!strong(pw)) return false
    val salt0 = Base64.decode(p(c).getString("s", "")!!, Base64.NO_WRAP)
    val want0 = Base64.decode(p(c).getString("h", "")!!, Base64.NO_WRAP)
    if (MessageDigest.isEqual(want0, hash(pw.toCharArray(), salt0))) return false
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    p(c).edit().putString("ds", Base64.encodeToString(salt, Base64.NO_WRAP))
      .putString("dh", Base64.encodeToString(hash(pw.toCharArray(), salt), Base64.NO_WRAP)).commit()
    return true
  }
  fun clearDuress(c: Context) { p(c).edit().remove("ds").remove("dh").commit() }

  fun check(c: Context, pw: String): R {
    if (hasDuress(c)) {
      val ds = Base64.decode(p(c).getString("ds", "")!!, Base64.NO_WRAP)
      val dh = Base64.decode(p(c).getString("dh", "")!!, Base64.NO_WRAP)
      if (MessageDigest.isEqual(dh, hash(pw.toCharArray(), ds))) { destroy(c); return R.Duress }
    }
    // El intento se cuenta ANTES de verificar y con commit(): matar la app no evita el contador.
    val n = p(c).getInt("fails", 0) + 1
    p(c).edit().putInt("fails", n).commit()
    val salt = Base64.decode(p(c).getString("s", "")!!, Base64.NO_WRAP)
    val want = Base64.decode(p(c).getString("h", "")!!, Base64.NO_WRAP)
    if (MessageDigest.isEqual(want, hash(pw.toCharArray(), salt))) { p(c).edit().putInt("fails", 0).commit(); return R.Ok }
    if (n >= MAX_FAILS) { destroy(c); return R.Wiped }
    return R.Fail(MAX_FAILS - n)
  }

  /** Autodestruccion: borra el perfil gestionado (apps, cuentas, archivos, claves). */
  fun destroy(c: Context) {
    try { p(c).edit().clear().commit(); Policies.prefs(c).edit().clear().commit() } catch (_: Exception) {}
    try { if (Policies.isProfileOwner(c)) Policies.dpm(c).wipeData(0) } catch (_: Exception) {}
  }
}
