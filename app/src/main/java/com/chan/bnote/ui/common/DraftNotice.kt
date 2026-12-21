package com.chan.bnote.ui.common

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.chan.bnote.R
import com.chan.bnote.data.draft.DraftStore
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * 저장하지 않고 나간 글(초안)이 있으면 "저장하지 않은 ○○가 있어요 · 이어 쓰기 / 지우기" 줄로 알려 준다
 * (웹 앱의 DraftNotice와 같다). 설교 · 적용 · 감사 노트 목록 화면이 함께 쓴다.
 */
object DraftNotice {

	/**
	 * [container]에 [prefix](예: "sermon:")로 시작하는 초안마다 한 줄씩 그린다. 초안이 없으면 컨테이너를 숨긴다.
	 * [label]은 "설교 노트"처럼 글 이름, [intentFor]는 초안의 열쇠로 이어 쓸 작성 화면을 여는 Intent를 만든다.
	 * 지우면 [onChanged]를 부른다(보통 이 함수를 다시 부른다).
	 */
	fun render(
		context: Context,
		container: LinearLayout,
		prefix: String,
		label: String,
		intentFor: (key: String) -> Intent?,
		onChanged: () -> Unit
	) {
		container.removeAllViews()
		val drafts = DraftStore.list(context, prefix)
		container.visibility = if (drafts.isEmpty()) View.GONE else View.VISIBLE
		val density = context.resources.displayMetrics.density
		fun px(dp: Int) = (dp * density).toInt()

		for (draft in drafts) {
			val resume = intentFor(draft.key)
			val isEdit = !draft.key.contains(":new")
			val row = LinearLayout(context).apply {
				orientation = LinearLayout.HORIZONTAL
				gravity = Gravity.CENTER_VERTICAL
				setBackgroundResource(R.drawable.bg_guide_tips)
				layoutParams = LinearLayout.LayoutParams(
					LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
				).apply { setMargins(px(12), px(8), px(12), 0) }
			}
			val text = TextView(context).apply {
				this.text = SpannableStringBuilder(
					"저장하지 않은 $label${if (isEdit) " 수정" else ""}이 있어요 · "
				).apply {
					val start = length
					append("이어 쓰기")
					setSpan(StyleSpan(Typeface.BOLD), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
				}
				textSize = 13f
				setTextColor(ContextCompat.getColor(context, R.color.chip_soft_text))
				setPadding(px(14), px(10), px(8), px(10))
				isClickable = resume != null
				isFocusable = resume != null
				setOnClickListener { resume?.let { context.startActivity(it) } }
				layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
			}
			val clear = TextView(context).apply {
				this.text = "지우기"
				textSize = 13f
				setTextColor(ContextCompat.getColor(context, R.color.text_hint))
				setPadding(px(14), px(10), px(14), px(10))
				isClickable = true
				isFocusable = true
				setOnClickListener {
					MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_BNOTE_Dialog)
						.setTitle("쓰던 내용 지우기")
						.setMessage("저장하지 않은 내용을 지울까요?")
						.setPositiveButton("지우기") { _, _ ->
							DraftStore.delete(context, draft.key)
							onChanged()
						}
						.setNegativeButton("취소", null)
						.show()
				}
			}
			row.addView(text)
			row.addView(clear)
			container.addView(row)
		}
	}
}
