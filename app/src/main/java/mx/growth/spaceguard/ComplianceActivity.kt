package mx.growth.spaceguard
import android.app.Activity
import android.os.Bundle

class ComplianceActivity : Activity() {
  override fun onCreate(b: Bundle?) { super.onCreate(b); setResult(RESULT_OK); finish() }
}
