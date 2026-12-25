package com.chan.bnote.ui.bible

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.chan.bnote.R
import com.chan.bnote.data.AppSettings
import com.chan.bnote.data.BibleDatabase
import com.chan.bnote.data.bible.BibleVerse
import com.chan.bnote.data.mypage.CopyFormatDefaults
import com.chan.bnote.data.mypage.CopyFormatConfig
import com.chan.bnote.data.mypage.CopyFormatter
import com.chan.bnote.ui.FixedBottomSheetDialogFragment
import kotlinx.coroutines.launch

/** 저장된 복사 형식 고르기(웹 앱과 같은 모양). 위에는 지금 쓰는 형식의 예시, 아래에는 형식 목록이 있다.
 * 형식을 누르면 예시만 바뀌고, "완료"를 눌러야 적용된다(그냥 닫으면 쓰던 형식 그대로). 연필 아이콘과 "+ 새 형식"은
 * CopyFormatEditorActivity로 넘어간다. */
class CopyFormatPickerBottomSheet : FixedBottomSheetDialogFragment() {

	private lateinit var presetsContainer: LinearLayout
	private lateinit var activeExampleText: TextView

	/** 눌러만 두고 아직 적용하지 않은 형식. "완료"를 눌러야 저장한다. */
	private var pendingConfigJson: String? = null

	// 예시 미리보기용 샘플 데이터: 창세기 1:1~2 (편집 화면과 동일)
	private val sampleVerses = listOf(
		BibleVerse(
			translation = "NKRV",
			bookId = 1,
			chapter = 1,
			verse = 1,
			text = "태초에 하나님이 천지를 창조하시니라"
		),
		BibleVerse(
			translation = "NKRV",
			bookId = 1,
			chapter = 1,
			verse = 2,
			text = "땅이 혼돈하고 공허하며 흑암이 깊음 위에 있고 하나님의 영은 수면 위에 운행하시니라"
		)
	)

	private val editorLauncher = registerForActivityResult(
		ActivityResultContracts.StartActivityForResult()
	) { result ->
		if (result.resultCode == android.app.Activity.RESULT_OK) {
			// 편집 화면에서 저장·삭제하면 그 결과가 우선이므로, 눌러만 둔 선택은 버린다.
			pendingConfigJson = null
			loadPresets()
		}
	}

	override fun onCreateView(
		inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
	): View {
		return inflater.inflate(R.layout.bottom_sheet_copy_format_picker, container, false)
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)

		presetsContainer = view.findViewById(R.id.container_copy_format_presets)
		activeExampleText = view.findViewById(R.id.text_active_example)
		pendingConfigJson = savedInstanceState?.getString(STATE_PENDING)
		view.findViewById<TextView>(R.id.btn_copy_format_done).setOnClickListener {
			pendingConfigJson?.let {
				AppSettings.setActiveCopyFormat(requireContext(), CopyFormatConfig.fromJson(it))
			}
			dismiss()
		}

		view.findViewById<TextView>(R.id.btn_add_copy_format).setOnClickListener {
			openEditor(existingPresetId = null)
		}

		loadPresets()
	}

	override fun onSaveInstanceState(outState: Bundle) {
		super.onSaveInstanceState(outState)
		outState.putString(STATE_PENDING, pendingConfigJson)
	}

	private fun loadPresets() {
		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(requireContext().applicationContext)
			CopyFormatDefaults.seedIfNeeded(requireContext(), db)
			val presets = db.copyFormatPresetDao().getAll()
			val selected = pendingConfigJson?.let { CopyFormatConfig.fromJson(it) }
				?: AppSettings.getActiveCopyFormat(requireContext())
			val selectedJson = selected.toJson()

			presetsContainer.removeAllViews()
			requireView().findViewById<TextView>(R.id.text_no_copy_format_presets).visibility =
				if (presets.isEmpty()) View.VISIBLE else View.GONE

			// 고른 형식의 예시. 목록에 없는 형식(고치거나 지운 뒤)을 쓰고 있어도 그 예시를 보여준다.
			activeExampleText.text = buildExample(selected)

			for (preset in presets) {
				val row = LayoutInflater.from(requireContext())
					.inflate(R.layout.item_copy_format_preset_row, presetsContainer, false)

				val isActive = preset.configJson == selectedJson
				val name = row.findViewById<TextView>(R.id.text_preset_name)
				name.text = preset.name
				name.setTextColor(
					androidx.core.content.ContextCompat.getColor(
						requireContext(), if (isActive) R.color.brown_text else R.color.text_primary
					)
				)
				name.setTypeface(null, if (isActive) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
				row.findViewById<View>(R.id.radio_preset).setBackgroundResource(
					if (isActive) R.drawable.bg_radio_on else R.drawable.bg_radio_off
				)

				row.findViewById<View>(R.id.row_preset_select).setOnClickListener {
					pendingConfigJson = preset.configJson
					loadPresets()
				}
				row.findViewById<View>(R.id.btn_preset_edit).setOnClickListener {
					openEditor(existingPresetId = preset.id)
				}

				presetsContainer.addView(row)
			}
		}
	}

	private fun buildExample(config: CopyFormatConfig): String {
		return CopyFormatter.format(
			bookId = 1,
			chapter = 1,
			verses = sampleVerses,
			selectedVerseNumbers = setOf(1, 2),
			secondaryMap = null,
			includeSecondary = false,
			config = config
		)
	}

	private companion object {
		const val STATE_PENDING = "pending_copy_format"
	}

	private fun openEditor(existingPresetId: Long?) {
		editorLauncher.launch(
			CopyFormatEditorActivity.createIntent(requireContext(), existingPresetId)
		)
	}
}