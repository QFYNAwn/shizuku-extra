package moe.shizuku.manager.terminal

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.fragment.app.Fragment
import moe.shizuku.manager.R
import moe.shizuku.manager.ShizukuSettings
import moe.shizuku.manager.databinding.TerminalFragmentBinding
import rikka.shizuku.Shizuku


class TerminalFragment : Fragment() {

    private var _binding: TerminalFragmentBinding? = null
    private val binding get() = _binding!!

    private val handler = Handler(Looper.getMainLooper())

    private lateinit var modeInfo: TerminalModeInfo
    private var currentMode = TerminalMode.USER
    private var session: TerminalSession? = null
    private var sessionMode: TerminalMode? = null
    private var sessionUidDowngraded = false
    private var busy = false
    private var active = false
    private var sessionStarted = false
    private var manualMode = false
    private var pendingModeSync = false
    private var pendingUidDowngradeSync = false
    private var currentDirectory = "/"
    private var updatingChips = false
    private var scrollPending = false
    private var commandId = 0
    private var sessionGeneration = 0
    private var rootParentMode: TerminalMode? = null
    private var rootParentManual = false
    private val exitCommand = Regex("^exit(?:\\s+-?\\d+)?$")
    private val binderReceivedListener = Shizuku.OnBinderReceivedListener { refreshModeInfo() }
    private val binderDeadListener = Shizuku.OnBinderDeadListener { refreshModeInfo() }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = TerminalFragmentBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        scrollPending = false
        busy = false
        commandId = 0
        currentMode = TerminalMode.USER
        currentDirectory = "/"
        manualMode = false
        pendingModeSync = false
        rootParentMode = null
        rootParentManual = false

        setupModeChips()
        setupInput()

        modeInfo = TerminalModeInfo.detect()
        currentMode = modeInfo.defaultMode
        updateChips()

        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)

        if (active) {
            startInitialSession()
        }
    }

    fun setActive(active: Boolean) {
        this.active = active
        if (active && _binding != null) {
            if (sessionStarted) {
                syncUidDowngradeSetting()
            } else {
                startInitialSession()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        syncUidDowngradeSetting()
    }

    private fun startInitialSession() {
        if (sessionStarted) {
            return
        }
        modeInfo = TerminalModeInfo.detect()
        if (!manualMode) {
            currentMode = modeInfo.defaultMode
        }
        sessionStarted = true
        updateChips()

        if (!startSession(currentMode, modeInfo) && currentMode != TerminalMode.USER) {
            currentMode = TerminalMode.USER
            updateChips()
            startSession(currentMode, modeInfo)
        }
    }

    override fun onDestroyView() {
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        sessionStarted = false
        sessionGeneration++
        session?.close()
        session = null
        handler.removeCallbacksAndMessages(null)
        _binding = null
        super.onDestroyView()
    }

    private fun refreshModeInfo() {
        if (_binding == null) {
            return
        }
        modeInfo = TerminalModeInfo.detect()
        if (!sessionStarted) {
            if (!manualMode) {
                currentMode = modeInfo.defaultMode
            }
            updateChips()
            return
        }
        updateChips()
        if (busy) {
            pendingModeSync = true
            return
        }

        var target = currentMode
        if (!manualMode) {
            target = modeInfo.defaultMode
        } else if (!modeInfo.isAvailable(currentMode)) {
            target = modeInfo.defaultMode
            manualMode = false
        }
        if (target != currentMode) {
            switchMode(target)
        }
    }

    private fun setupModeChips() {
        binding.modeGroup.setOnCheckedChangeListener { _, checkedId ->
            if (!updatingChips) {
                val mode = modeForChip(checkedId)
                if (mode != null && mode != currentMode) {
                    switchMode(mode, manual = true)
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
        updateUidLabel()
    }

    private fun updateUidLabel() {
        val uid = when (currentMode) {
            TerminalMode.USER -> Process.myUid()
            TerminalMode.ADB -> if (modeInfo.serviceRunning) modeInfo.serviceUid else null
            TerminalMode.ADB_ROOT -> if (modeInfo.serviceRunning) {
                when {
                    isAdbShellDowngraded() -> 2000
                    modeInfo.serviceAutoAdbShell -> 0
                    else -> modeInfo.serviceUid
                }
            } else {
                null
            }
            TerminalMode.ROOT -> 0
        }
        binding.terminalUid.text = if (uid != null) {
            getString(R.string.terminal_uid_value, uid)
        } else {
            getString(R.string.terminal_uid_unknown)
        }
    }

    private fun isAdbShellDowngraded(): Boolean {
        if (currentMode != TerminalMode.ADB_ROOT) {
            return false
        }
        return if (session != null && sessionMode == TerminalMode.ADB_ROOT) {
            sessionUidDowngraded
        } else {
            ShizukuSettings.isTerminalAdbShellUid2000Enabled()
        }
    }

    private fun syncUidDowngradeSetting() {
        if (!active || !sessionStarted || _binding == null) {
            return
        }
        if (currentMode != TerminalMode.ADB_ROOT ||
            session == null ||
            sessionMode != TerminalMode.ADB_ROOT
        ) {
            return
        }
        val enabled = ShizukuSettings.isTerminalAdbShellUid2000Enabled()
        if (enabled == sessionUidDowngraded) {
            return
        }
        if (busy) {
            pendingUidDowngradeSync = true
        } else {
            restartCurrentMode()
        }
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
        sessionMode = null
        sessionUidDowngraded = false
        pendingUidDowngradeSync = false
        sessionGeneration++
        busy = false
        commandId = 0
        currentDirectory = "/"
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

                override fun onDirectoryChanged(directory: String) {
                    handler.post {
                        if (generation == sessionGeneration && directory.isNotEmpty()) {
                            currentDirectory = directory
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

            val adbShellUid2000 = mode == TerminalMode.ADB_ROOT &&
                ShizukuSettings.isTerminalAdbShellUid2000Enabled()
            session = TerminalSession.open(mode, info, listener, adbShellUid2000)
            sessionMode = mode
            sessionUidDowngraded = mode == TerminalMode.ADB_ROOT && adbShellUid2000
            updateUidLabel()
            appendOutputLine(getString(R.string.terminal_ready, getString(mode.labelRes)))
            appendOutputLine(getString(R.string.terminal_tty_hint))
            if (mode != TerminalMode.ROOT && info.rootAvailable) {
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

    private fun switchMode(mode: TerminalMode, manual: Boolean = false) {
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
        val previousManualMode = manualMode
        val previousRootParent = rootParentMode
        val previousRootParentManual = rootParentManual

        if (mode == TerminalMode.ROOT && previous != TerminalMode.ROOT) {
            rootParentMode = previous
            rootParentManual = previousManualMode
        }

        currentMode = mode
        manualMode = manual
        updateChips()

        if (!startSession(mode, info)) {
            rootParentMode = previousRootParent
            rootParentManual = previousRootParentManual
            manualMode = previousManualMode
            if (previous != mode && info.isAvailable(previous)) {
                currentMode = previous
                updateChips()
                startSession(previous, info)
            }
        } else if (mode != TerminalMode.ROOT) {
            rootParentMode = null
            rootParentManual = false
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

        if (currentMode != TerminalMode.USER && exitCommand.matches(command)) {
            submitExit()
            return
        }

        binding.input.text.clear()
        echoCommand(command)
        runCommand(command)
    }

    private fun submitExit() {
        binding.input.text.clear()
        echoCommand("exit")
        val info = TerminalModeInfo.detect()
        modeInfo = info
        resolveExitDestination(currentMode, info)?.let { (mode, manual) ->
            switchMode(mode, manual)
        }
    }

    private fun resolveExitDestination(
        mode: TerminalMode,
        info: TerminalModeInfo
    ): Pair<TerminalMode, Boolean>? {
        return when (mode) {
            TerminalMode.ROOT -> {
                val parent = rootParentMode
                if (parent != null && parent != mode && info.isAvailable(parent)) {
                    parent to rootParentManual
                } else {
                    TerminalMode.USER to true
                }
            }
            TerminalMode.ADB, TerminalMode.ADB_ROOT -> TerminalMode.USER to true
            TerminalMode.USER -> null
        }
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

        switchMode(TerminalMode.ROOT, manual = true)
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
        if (pendingModeSync) {
            pendingModeSync = false
            val previousMode = currentMode
            refreshModeInfo()
            if (currentMode == previousMode) {
                appendPrompt()
            }
        } else {
            appendPrompt()
        }
        if (pendingUidDowngradeSync) {
            pendingUidDowngradeSync = false
            syncUidDowngradeSetting()
        }
    }

    private fun onSessionClosedInternal() {
        session = null
        sessionMode = null
        sessionUidDowngraded = false
        pendingUidDowngradeSync = false
        busy = false
        updateBusyUi()
        appendOutputLine(getString(R.string.terminal_shell_exited))
        if (pendingModeSync) {
            pendingModeSync = false
            refreshModeInfo()
        }
    }

    private fun echoCommand(command: String) {
        binding.output.append(command)
        binding.output.append("\n")
        scrollToBottom()
    }

    private fun appendPrompt() {
        val isRoot = currentMode.isRoot && !isAdbShellDowngraded()
        binding.output.append(currentMode.prompt(currentDirectory, isRoot))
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
