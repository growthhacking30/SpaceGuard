package mx.growth.spaceguard
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Mosaico de ajustes rapidos: un toque bloquea el espacio y expulsa la clave de cifrado. */
class LockTile : TileService() {
  override fun onStartListening() { qsTile?.apply { state = Tile.STATE_INACTIVE; label = "Bloquear espacio"; updateTile() } }
  override fun onClick() { Policies.encryptNow(this) }
}
