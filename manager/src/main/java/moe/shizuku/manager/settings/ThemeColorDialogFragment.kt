package moe.shizuku.manager.settings

import android.app.Dialog
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.SeekBar
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import moe.shizuku.manager.R
import moe.shizuku.manager.databinding.DialogThemeColorBinding
import java.util.Locale
import kotlin.math.roundToInt

class ThemeColorDialogFragment : DialogFragment() {

    private var selectedColor = 0

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val binding = DialogThemeColorBinding.inflate(layoutInflater)
        val initialColor = savedInstanceState?.getInt(KEY_SELECTED_COLOR)
            ?: requireArguments().getInt(ARG_INITIAL_COLOR)
        selectedColor = initialColor or 0xFF000000.toInt()

        val hsv = FloatArray(3)
        Color.colorToHSV(selectedColor, hsv)
        binding.hueSeekBar.progress = hsv[0].roundToInt().coerceIn(0, 360)
        binding.saturationSeekBar.progress = (hsv[1] * 100).roundToInt().coerceIn(0, 100)
        binding.brightnessSeekBar.progress = (hsv[2] * 100).roundToInt().coerceIn(0, 100)

        fun render(color: Int) {
            binding.colorPreview.setCardBackgroundColor(color)
            binding.colorHex.text = String.format(Locale.US, "#%06X", color and 0xFFFFFF)
        }

        fun updateLabels() {
            binding.hueValue.text = getString(
                R.string.custom_theme_hue_value,
                binding.hueSeekBar.progress
            )
            binding.saturationValue.text = getString(
                R.string.custom_theme_percent_value,
                binding.saturationSeekBar.progress
            )
            binding.brightnessValue.text = getString(
                R.string.custom_theme_percent_value,
                binding.brightnessSeekBar.progress
            )
        }

        fun updateColorFromSeekBars() {
            val updatedHsv = floatArrayOf(
                binding.hueSeekBar.progress.toFloat(),
                binding.saturationSeekBar.progress / 100f,
                binding.brightnessSeekBar.progress / 100f
            )
            selectedColor = Color.HSVToColor(updatedHsv)
            render(selectedColor)
            updateLabels()
        }

        render(selectedColor)
        updateLabels()

        val listener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                updateColorFromSeekBars()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        }
        binding.hueSeekBar.setOnSeekBarChangeListener(listener)
        binding.saturationSeekBar.setOnSeekBarChangeListener(listener)
        binding.brightnessSeekBar.setOnSeekBarChangeListener(listener)

        return MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.custom_theme_color_dialog_title)
            .setView(binding.root)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.custom_theme_apply) { _, _ ->
                // Dismiss first: applying the color recreates the activity, and an
                // undismissed dialog would otherwise be restored afterwards.
                val resultManager = parentFragmentManager
                val result = bundleOf(EXTRA_COLOR to selectedColor)
                dismissAllowingStateLoss()
                Handler(Looper.getMainLooper()).post {
                    resultManager.setFragmentResult(RESULT_KEY, result)
                }
            }
            .create()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_SELECTED_COLOR, selectedColor)
    }

    companion object {
        const val RESULT_KEY = "theme_color_result"
        const val EXTRA_COLOR = "color"
        private const val ARG_INITIAL_COLOR = "initial_color"
        private const val KEY_SELECTED_COLOR = "selected_color"

        fun newInstance(initialColor: Int): ThemeColorDialogFragment {
            return ThemeColorDialogFragment().apply {
                arguments = bundleOf(ARG_INITIAL_COLOR to initialColor)
            }
        }
    }
}
