package com.chan.bnote.ui.common

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.chan.bnote.R

/** "성경 구절 추가" 버튼을 약속의 말씀 · 암송 구절 편집 화면 둘 다에서 똑같이 점선 상자 버튼으로 보여준다. */
object RefBoxStyle {

	fun applyAddButtonStyle(context: Context, addBtn: TextView, hasAnyRef: Boolean) {
		// 웹 앱처럼 구절이 있든 없든 항상 같은 점선 상자 버튼으로 보여준다(hasAnyRef는 그대로 받아 둔다).
		val params = addBtn.layoutParams as LinearLayout.LayoutParams
		params.width = LinearLayout.LayoutParams.MATCH_PARENT
		params.gravity = Gravity.NO_GRAVITY
		addBtn.layoutParams = params
		addBtn.background = ContextCompat.getDrawable(context, R.drawable.bg_dashed_add)
		addBtn.setPadding(dp(context, 12), dp(context, 12), dp(context, 12), dp(context, 12))
		addBtn.textSize = 15f
	}

	private fun dp(context: Context, value: Int): Int =
		(value * context.resources.displayMetrics.density).toInt()
}