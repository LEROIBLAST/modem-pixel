package com.modempixel.app.core

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.modempixel.app.BuildConfig
import com.modempixel.app.IModemService
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

/**
 * Executes privileged modem/network commands via Root (`su`) first, or Shizuku UserService.
 * Uses a single lazily-created daemon thread so callers never block the main thread.
 */
object ShellBridge {

    enum class Mode {
        ROOT,
        SHIZUKU,
        NONE
    }

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "modem-exec").apply { isDaemon = true }
    }

    @Volatile
    private var cachedRoot: Boolean? = null

    @Volatile
    private var shizukuService: IModemService? = null

    @Volatile
    private var bindingInProgress = false

    private val userServiceArgs = Shizuku.UserServiceArgs(
        ComponentName(BuildConfig.APPLICATION_ID, ModemUserService::class.java.name)
    )
        .daemon(false)
        .processNameSuffix("modem_svc")
        .debuggable(BuildConfig.DEBUG)
        .version(BuildConfig.VERSION_CODE)

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            shizukuService = IModemService.Stub.asInterface(service)
            bindingInProgress = false
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            shizukuService = null
            bindingInProgress = false
        }
    }

    fun currentMode(): Mode {
        if (hasRoot()) return Mode.ROOT
        if (isShizukuReady()) return Mode.SHIZUKU
        return Mode.NONE
    }

    fun hasRoot(): Boolean {
        cachedRoot?.let { return it }
        val result = try {
            val p = ProcessBuilder("su", "-c", "id").start()
            val ok = p.waitFor() == 0
            p.destroy()
            ok
        } catch (_: Throwable) {
            false
        }
        cachedRoot = result
        return result
    }

    fun isShizukuAvailable(): Boolean {
        return try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
    }

    fun isShizukuReady(): Boolean {
        return try {
            Shizuku.pingBinder() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
    }

    fun bindShizukuIfReady() {
        if (!isShizukuReady() || shizukuService != null || bindingInProgress) return
        bindingInProgress = true
        try {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        } catch (_: Throwable) {
            bindingInProgress = false
        }
    }

    fun unbindShizuku() {
        try {
            if (shizukuService != null) {
                Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
            }
        } catch (_: Throwable) {
            // Ignore teardown errors
        } finally {
            shizukuService = null
            bindingInProgress = false
        }
    }

    fun runAsync(command: String, onDone: ((Boolean) -> Unit)? = null) {
        executor.execute {
            val ok = runBlocking(command)
            onDone?.invoke(ok)
        }
    }

    fun runBlocking(command: String): Boolean {
        // 1) Prefer Root (no extra IPC process)
        if (hasRoot()) {
            return execRoot(command) == 0
        }
        // 2) Fallback to Shizuku UserService (works on stock locked Pixel 6/7/8)
        if (isShizukuReady()) {
            bindShizukuIfReady()
            val svc = shizukuService ?: waitForShizukuService() ?: return false
            return try {
                svc.exec(command) == 0
            } catch (_: Throwable) {
                shizukuService = null
                false
            }
        }
        return false
    }

    private fun waitForShizukuService(): IModemService? {
        repeat(15) {
            shizukuService?.let { return it }
            try {
                Thread.sleep(100)
            } catch (_: InterruptedException) {
                return null
            }
        }
        return shizukuService
    }

    private fun execRoot(command: String): Int {
        return try {
            val p = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            val code = p.waitFor()
            p.destroy()
            code
        } catch (_: Throwable) {
            -1
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun openRadioInfo(context: Context) {
        // Handled in MainActivity with Intent(Intent.ACTION_DIAL / Testing Settings)
    }
}
