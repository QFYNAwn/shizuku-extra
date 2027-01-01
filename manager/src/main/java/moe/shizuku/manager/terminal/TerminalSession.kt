package moe.shizuku.manager.terminal

import android.os.Parcel
import android.system.Os
import moe.shizuku.manager.starter.Starter
import moe.shizuku.manager.utils.EnvironmentUtils
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuApiConstants
import java.io.BufferedReader
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

internal class TerminalSession private constructor(
    private val input: OutputStream,
    private val output: InputStream,
    private val process: Process?,
    private val listener: Listener,
    initialInput: String? = null
) {
    interface Listener {
        fun onOutputLine(line: String)
        fun onDirectoryChanged(directory: String)
        fun onCommandFinished(commandId: Int, exitCode: Int)
        fun onClosed()
    }

    private val markerToken = UUID.randomUUID().toString().replace("-", "").substring(0, 12)
    private val closed = AtomicBoolean(false)

    @Volatile
    private var currentCommandId: Int? = null

    private val readerThread = Thread({ readLoop() }, "ShizukuExtraTerminalReader").apply {
        isDaemon = true
    }

    private val ansiRegex = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")

    init {
        readerThread.start()
        if (initialInput != null) {
            try {
                input.write(initialInput.toByteArray(Charsets.UTF_8))
                input.flush()
            } catch (_: IOException) {
            }
        }
    }

    fun writeCommand(commandId: Int, command: String) {
        if (closed.get()) {
            throw IOException("Terminal is closed")
        }

        currentCommandId = commandId
        val endToken = "__SHIZUKU_EXTRA_END_${markerToken}_${commandId}_"
        val dirToken = "__SHIZUKU_EXTRA_DIR_${markerToken}_${commandId}_"
        val wrapper = "{\n" +
            command + "\n" +
            "}; __shizuku_extra_ec=\$?; printf '" + dirToken + "%s__\\n' \"\$(pwd)\"\n" +
            "printf '" + endToken + "%s__\\n' \"\$__shizuku_extra_ec\"\n"

        try {
            input.write(wrapper.toByteArray(Charsets.UTF_8))
            input.flush()
        } catch (e: IOException) {
            currentCommandId = null
            throw e
        }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) {
            return
        }

        try {
            input.close()
        } catch (_: Throwable) {
        }
        try {
            output.close()
        } catch (_: Throwable) {
        }
        try {
            process?.destroy()
        } catch (_: Throwable) {
        }
    }

    private fun readLoop() {
        try {
            BufferedReader(InputStreamReader(output, Charsets.UTF_8)).use { reader ->
                while (!closed.get()) {
                    val line = reader.readLine() ?: break
                    handleLine(line)
                }
            }
        } catch (_: Throwable) {
        } finally {
            if (closed.compareAndSet(false, true)) {
                listener.onClosed()
            }
        }
    }

    private fun handleLine(line: String) {
        val commandId = currentCommandId
        if (commandId != null) {
            val dirPrefix = "__SHIZUKU_EXTRA_DIR_${markerToken}_${commandId}_"
            val dirIndex = line.indexOf(dirPrefix)
            if (dirIndex >= 0) {
                if (dirIndex > 0) {
                    listener.onOutputLine(stripAnsi(line.substring(0, dirIndex)))
                }
                var directory = line.substring(dirIndex + dirPrefix.length)
                if (directory.endsWith("__")) {
                    directory = directory.substring(0, directory.length - 2)
                }
                listener.onDirectoryChanged(directory)
                return
            }

            val prefix = "__SHIZUKU_EXTRA_END_${markerToken}_${commandId}_"
            val index = line.indexOf(prefix)
            if (index >= 0) {
                if (index > 0) {
                    listener.onOutputLine(stripAnsi(line.substring(0, index)))
                }
                val rest = line.substring(index + prefix.length)
                val exitCode = rest.substringBefore("__").toIntOrNull() ?: -1
                currentCommandId = null
                listener.onCommandFinished(commandId, exitCode)
                return
            }
        }

        listener.onOutputLine(stripAnsi(line))
    }

    private fun stripAnsi(value: String): String {
        if (value.indexOf('\u001B') < 0) {
            return value
        }
        return ansiRegex.replace(value, "")
    }

    companion object {
        private const val RISH_TRANSACTION_CREATE_HOST = 30000

        fun open(
            mode: TerminalMode,
            info: TerminalModeInfo,
            listener: Listener,
            adbShellUid2000: Boolean = false
        ): TerminalSession {
            return when (mode) {
                TerminalMode.USER -> openLocal("/system/bin/sh", listener)
                TerminalMode.ADB -> openRemote(listener)
                TerminalMode.ADB_ROOT -> if (info.serviceAutoAdbShell) {
                    openLocal(
                        "su",
                        listener,
                        if (adbShellUid2000) {
                            "exec ${shellQuote(Starter.userCommand)} --shell-uid-2000\n"
                        } else {
                            null
                        }
                    )
                } else {
                    openRemote(
                        listener,
                        if (adbShellUid2000) {
                            arrayOf(
                                "-c",
                                "exec ${shellQuote(Starter.userCommand)} --shell-uid-2000"
                            )
                        } else {
                            emptyArray()
                        }
                    )
                }
                TerminalMode.ROOT -> {
                    var lastError: Throwable? = null
                    if (EnvironmentUtils.isRooted()) {
                        try {
                            return openLocal("su", listener)
                        } catch (t: Throwable) {
                            lastError = t
                        }
                    }

                    if (info.remoteRootAvailable) {
                        try {
                            return openRemote(listener)
                        } catch (t: Throwable) {
                            if (lastError == null) {
                                lastError = t
                            }
                        }
                    }

                    throw lastError ?: IOException("su not found")
                }
            }
        }

        private fun openLocal(
            command: String,
            listener: Listener,
            initialInput: String? = null
        ): TerminalSession {
            val builder = ProcessBuilder(command)
            builder.redirectErrorStream(true)
            builder.directory(File("/"))
            val process = builder.start()
            return TerminalSession(
                process.outputStream,
                process.inputStream,
                process,
                listener,
                initialInput
            )
        }

        private fun shellQuote(value: String): String {
            return "'" + value.replace("'", "'\\''") + "'"
        }

        private fun openRemote(
            listener: Listener,
            args: Array<String> = emptyArray()
        ): TerminalSession {
            if (!Shizuku.pingBinder()) {
                throw IOException("Shizuku Extra service is not running")
            }
            val binder = Shizuku.getBinder() ?: throw IOException("Shizuku Extra service is not running")

            val stdin = Os.pipe()
            val stdout = Os.pipe()
            var sent = false

            try {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                try {
                    data.writeInterfaceToken(ShizukuApiConstants.BINDER_DESCRIPTOR)
                    data.writeByte(0.toByte())
                    data.writeFileDescriptor(stdin[0])
                    data.writeFileDescriptor(stdout[1])
                    data.writeFileDescriptor(stdout[1])
                    data.writeStringArray(args)
                    data.writeStringArray(arrayOf("RISH_PRESERVE_ENV=0"))
                    data.writeString("/")

                    if (!binder.transact(RISH_TRANSACTION_CREATE_HOST, data, reply, 0)) {
                        throw IOException("Rish transaction was not handled")
                    }
                    reply.readException()
                    sent = true
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            } finally {
                closeQuietly(stdin[0])
                closeQuietly(stdout[1])
                if (!sent) {
                    closeQuietly(stdin[1])
                    closeQuietly(stdout[0])
                }
            }

            val input = FileOutputStream(stdin[1])
            val output = FileInputStream(stdout[0])
            return TerminalSession(input, output, null, listener)
        }

        private fun closeQuietly(fd: FileDescriptor) {
            try {
                Os.close(fd)
            } catch (_: Throwable) {
            }
        }
    }
}
