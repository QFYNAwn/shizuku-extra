package moe.shizuku.manager.terminal

import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.max
import moe.shizuku.manager.R
import moe.shizuku.manager.app.AppBarActivity
import moe.shizuku.manager.databinding.TerminalActivityBinding
import rikka.shizuku.Shizuku

class TerminalActivity : AppBarActivity() {

    private lateinit var binding: TerminalActivityBinding
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var modeInfo: TerminalModeInfo
    private var currentMode = TerminalMode.USER
    private var session: TerminalSession? = null
    private var busy = false
    private var updatingChips = false
    private var scrollPending = false
    private var commandId = 0
    private var sessionGeneration = 0
    private val binderReceivedListener = Shizuku.OnBinderReceivedListener { refreshModeInfo() }
    private val binderDeadListener = Shizuku.OnBinderDeadListener { refreshModeInfo() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.let { WindowCompat.setDecorFitsSystemWindows(it, false) }

        binding = TerminalActivityBinding.inflate(layoutInflater)
        setContentView(binding.root)

        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.terminal_title)

        setupInsets()
        setupModeChips()
        setupInput()

        modeInfo = TerminalModeInfo.detect()
        currentMode = modeInfo.defaultMode
        updateChips()

        if (!startSession(currentMode, modeInfo) && currentMode != TerminalMode.USER) {
            currentMode = TerminalMode.USER
            updateChips()
            startSession(currentMode, modeInfo)
        }

        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        sessionGeneration++
        session?.close()
        session = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun refreshModeInfo() {
        if (isFinishing || isDestroyed) {
            return
        }
        modeInfo = TerminalModeInfo.detect()
        updateChips()
    }

    private fun setupInsets() {
        val root = binding.root
        val initialLeft = root.paddingLeft
        val initialTop = root.paddingTop
        val initialRight = root.paddingRight
        val initialBottom = root.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val bottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                max(bars.bottom, insets.getInsets(WindowInsetsCompat.Type.ime()).bottom)
            } else {
                bars.bottom
            }
            view.setPadding(initialLeft, initialTop + bars.top, initialRight, initialBottom + bottom)
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    private fun setupModeChips() {
        binding.modeGroup.setOnCheckedChangeListener { _, checkedId ->
            if (!updatingChips) {
                val mode = modeForChip(checkedId)
                if (mode != null && mode != currentMode) {
                    switchMode(mode)
                }
            }
        }
    }

    private fun setupInput() {
        binding.sendButton.setOnClickListener { submit() }
        binding.stopButton.setOnClickListener { restartCurrentMode() }
        binding.input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                submit()
                true
            } else {
                false
            }
        }
    }

    private fun modeForChip(chipId: Int): TerminalMode? {
        return when (chipId) {
            R.id.chip_user -> TerminalMode.USER
            R.id.chip_adb -> TerminalMode.ADB
            R.id.chip_adb_root -> TerminalMode.ADB_ROOT
            R.id.chip_root -> TerminalMode.ROOT
            else -> null
        }
    }

    private fun chipForMode(mode: TerminalMode): Int {
        return when (mode) {
            TerminalMode.USER -> R.id.chip_user
            TerminalMode.ADB -> R.id.chip_adb
            TerminalMode.ADB_ROOT -> R.id.chip_adb_root
            TerminalMode.ROOT -> R.id.chip_root
        }
    }

    private fun updateChips() {
        updatingChips = true
        binding.chipUser.isEnabled = true
        binding.chipAdb.isEnabled = modeInfo.adbAvailable
        binding.chipAdbRoot.isEnabled = modeInfo.adbRootAvailable
        binding.chipRoot.isEnabled = modeInfo.rootAvailable
        binding.modeGroup.check(chipForMode(currentMode))
        updatingChips = false
    }

    private fun updateBusyUi() {
        binding.sendButton.isEnabled = !busy
        binding.stopButton.isEnabled = busy
        binding.sendButton.alpha = if (busy) 0.35f else 1f
        binding.stopButton.alpha = if (busy) 1f else 0.35f
    }

    private fun startSession(mode: TerminalMode, info: TerminalModeInfo): Boolean {
        val old = session
        session = null
        sessionGeneration++
        busy = false
        commandId = 0
        updateBusyUi()
        old?.close()

        return try {
            val generation = sessionGeneration
            val listener = object : TerminalSession.Listener {
                override fun onOutputLine(line: String) {
                    handler.post {
                        if (generation == sessionGeneration) {
                            appendOutputLine(line)
                        }
                    }
                }

                override fun onCommandFinished(commandId: Int, exitCode: Int) {
                    handler.post {
                        if (generation == sessionGeneration) {
                            onCommandFinishedInternal()
                        }
                    }
                }

                override fun onClosed() {
                    handler.post {
                        if (generation == sessionGeneration) {
                            onSessionClosedInternal()
                        }
                    }
                }
            }

            session = TerminalSession.open(mode, info, listener)
            appendOutputLine(getString(R.string.terminal_ready, getString(mode.labelRes)))
            appendOutputLine(getString(R.string.terminal_tty_hint))
            if (!mode.isRoot && info.rootAvailable) {
                appendOutputLine(getString(R.string.terminal_su_hint))
            }
            appendPrompt()
            updateBusyUi()
            true
        } catch (t: Throwable) {
            session = null
            appendOutputLine(getString(R.string.terminal_cannot_start, t.message ?: t.javaClass.simpleName))
            updateBusyUi()
            false
        }
    }

    private fun switchMode(mode: TerminalMode) {
        val info = TerminalModeInfo.detect()
        modeInfo = info

        if (!info.isAvailable(mode)) {
            appendOutputLine(getString(R.string.terminal_mode_unavailable, getString(mode.labelRes)))
            if (session != null && !busy) {
                appendPrompt()
            }
            updateChips()
            return
        }

        val previous = currentMode
        currentMode = mode
        updateChips()

        if (!startSession(mode, info)) {
            if (previous != mode && info.isAvailable(previous)) {
                currentMode = previous
                updateChips()
                startSession(previous, info)
            }
        }
    }

    private fun restartCurrentMode() {
        val info = TerminalModeInfo.detect()
        modeInfo = info
        if (!info.isAvailable(currentMode)) {
            appendOutputLine(getString(R.string.terminal_mode_unavailable, getString(currentMode.labelRes)))
            updateChips()
            return
        }
        updateChips()
        startSession(currentMode, info)
    }

    private fun submit() {
        if (busy) {
            return
        }

        val command = binding.input.text.toString().trim()
        if (command.isEmpty()) {
            return
        }

        if (session == null) {
            val info = TerminalModeInfo.detect()
            modeInfo = info
            if (!info.isAvailable(currentMode)) {
                appendOutputLine(getString(R.string.terminal_mode_unavailable, getString(currentMode.labelRes)))
                updateChips()
                return
            }
            updateChips()
            if (!startSession(currentMode, info)) {
                return
            }
        }

        if (command == "su") {
            submitSu()
            return
        }

        binding.input.text.clear()
        echoCommand(command)
        runCommand(command)
    }

    private fun submitSu() {
        if (currentMode == TerminalMode.ROOT) {
            binding.input.text.clear()
            echoCommand("su")
            appendOutputLine(getString(R.string.terminal_already_root))
            appendPrompt()
            return
        }

        val info = TerminalModeInfo.detect()
        modeInfo = info
        binding.input.text.clear()
        echoCommand("su")

        if (!info.isAvailable(TerminalMode.ROOT)) {
            appendOutputLine(getString(R.string.terminal_root_unavailable))
            if (session != null) {
                appendPrompt()
            }
            updateChips()
            return
        }

        switchMode(TerminalMode.ROOT)
    }

    private fun runCommand(command: String) {
        val active = session
        if (active == null) {
            appendOutputLine(getString(R.string.terminal_session_not_ready))
            return
        }

        val id = ++commandId
        busy = true
        updateBusyUi()
        try {
            active.writeCommand(id, command)
        } catch (t: Throwable) {
            busy = false
            updateBusyUi()
            appendOutputLine(getString(R.string.terminal_cannot_start, t.message ?: t.javaClass.simpleName))
            appendPrompt()
        }
    }

    private fun onCommandFinishedInternal() {
        busy = false
        updateBusyUi()
        appendPrompt()
    }

    private fun onSessionClosedInternal() {
        session = null
        busy = false
        updateBusyUi()
        appendOutputLine(getString(R.string.terminal_shell_exited))
    }

    private fun echoCommand(command: String) {
        binding.output.append(command)
        binding.output.append("\n")
        scrollToBottom()
    }

    private fun appendPrompt() {
        binding.output.append(currentMode.prompt)
        scrollToBottom()
    }

    private fun appendOutputLine(line: String) {
        ensureNewline()
        binding.output.append(line)
        binding.output.append("\n")
        scrollToBottom()
    }

    private fun ensureNewline() {
        val text = binding.output.text
        if (text.isNotEmpty() && text[text.length - 1] != '\n') {
            binding.output.append("\n")
        }
    }

    private fun scrollToBottom() {
        if (scrollPending) {
            return
        }
        scrollPending = true
        binding.outputScroll.post {
            scrollPending = false
            binding.outputScroll.fullScroll(View.FOCUS_DOWN)
        }
    }
}
