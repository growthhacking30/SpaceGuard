package mx.growth.spaceguard
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

class AdminReceiver : DeviceAdminReceiver() {
  // Se ejecuta DENTRO del perfil recien creado: activa el perfil y aplica la politica base.
  override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
    val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    val admin = ComponentName(context, AdminReceiver::class.java)
    dpm.setProfileName(admin, "SpaceGuard")
    dpm.setProfileEnabled(admin)
    Policies.apply(context)
    // Autodestruccion nativa: 3 fallos del bloqueo del perfil => Android borra el perfil.
    try { dpm.setMaximumFailedPasswordsForWipe(admin, Gate.MAX_FAILS) } catch (_: Exception) {}
    // Abre la app dentro del perfil para que el usuario revise/ajuste la politica
    context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }
}
