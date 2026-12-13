package mx.growth.spaceguard
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context

/** Interruptor de hombre muerto: si no abres el espacio en N dias, se destruye. Datos en almacenamiento protegido del dispositivo (legible aunque el espacio este bloqueado). */
object Deadman {
  private fun de(c: Context) = c.createDeviceProtectedStorageContext().getSharedPreferences("sg_dead", Context.MODE_PRIVATE)
  fun touch(c: Context) { de(c).edit().putLong("last", System.currentTimeMillis()).apply() }
  fun days(c: Context) = de(c).getInt("days", 0)
  fun setDays(c: Context, n: Int) { de(c).edit().putInt("days", n.coerceIn(0, 365)).putLong("last", System.currentTimeMillis()).apply(); schedule(c) }
  fun expired(c: Context): Boolean {
    val d = days(c); val last = de(c).getLong("last", 0L)
    return d > 0 && last > 0 && System.currentTimeMillis() - last > d * 86_400_000L
  }
  fun schedule(c: Context) {
    val js = c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
    if (days(c) <= 0) { js.cancel(1001); return }
    js.schedule(JobInfo.Builder(1001, ComponentName(c, DeadmanJob::class.java))
      .setPeriodic(6 * 3600 * 1000L).setPersisted(true).build())
  }
}

class DeadmanJob : JobService() {
  override fun onStartJob(p: JobParameters?): Boolean { if (Deadman.expired(this)) Gate.destroy(this); return false }
  override fun onStopJob(p: JobParameters?) = false
}
