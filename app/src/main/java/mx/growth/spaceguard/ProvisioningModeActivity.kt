package mx.growth.spaceguard
import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.os.Bundle

// Android 10+: el sistema pregunta que modo de aprovisionamiento queremos -> perfil gestionado.
class ProvisioningModeActivity : Activity() {
  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    setResult(RESULT_OK, Intent().putExtra(DevicePolicyManager.EXTRA_PROVISIONING_MODE, DevicePolicyManager.PROVISIONING_MODE_MANAGED_PROFILE))
    finish()
  }
}
