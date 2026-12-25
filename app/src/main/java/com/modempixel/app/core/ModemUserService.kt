package com.modempixel.app.core

import com.modempixel.app.IModemService
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged shell process (UID 2000 / shell) or root.
 * Executes one-shot shell commands on demand — zero background threads or loops.
 */
class ModemUserService : IModemService.Stub() {

    override fun exec(command: String): Int {
        return try {
            val process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val exitCode = process.waitFor()
            process.destroy()
            exitCode
        } catch (_: Throwable) {
            -1
        }
    }

    override fun destroy() {
        exitProcess(0)
    }
}
