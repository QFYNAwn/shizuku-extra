package moe.shizuku.manager

import android.os.Parcel
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuApiConstants
import rikka.shizuku.server.ServerConstants

object ServiceMode {

    /**
     * True when the service was started with root and immediately dropped to UID 2000.
     * This is reported by the service itself and is independent of the current UID.
     */
    fun isAutoAdbShell(): Boolean {
        val binder = try {
            if (!Shizuku.pingBinder()) return false
            Shizuku.getBinder()
        } catch (_: Throwable) {
            return false
        } ?: return false

        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(ShizukuApiConstants.BINDER_DESCRIPTOR)
            if (!binder.transact(ServerConstants.BINDER_TRANSACTION_isAutoAdbShell, data, reply, 0)) {
                return false
            }
            reply.readException()
            return reply.readInt() != 0
        } catch (_: Throwable) {
            return false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }
}
