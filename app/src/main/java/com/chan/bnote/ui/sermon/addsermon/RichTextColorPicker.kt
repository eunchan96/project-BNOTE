package com.chan.bnote.ui.sermon.addsermon

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import com.chan.bnote.R
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * 글자 색을 고르는 작은 창. 설교 노트 메모와 적용 노트(묵상하기 · 기도하기 · 적용하기)에서 같이 쓴다.
 * 색을 누르면 [onPicked]로 그 색을 넘기고 창을 닫는다.
 */
object RichTextColorPicker {

	private const val COLUMNS = 4

	// 앞의 여섯 색 값은 예전 메모·웹 앱과 같아야 하므로 바꾸지 않는다.
	private val COLORS = listOf(
		"#000000" to "검정", "#757575" to "회색", "#795548" to "브라운", "#E53935" to "빨강",
		"#D81B60" to "분홍", "#FB8C00" to "주황", "#B8860B" to "황금", "#43A047" to "초록",
		"#00897B" to "청록", "#1E88E5" to "파랑", "#3949AB" to "남색", "#8E24AA" to "보라"
	)

	fun show(context: Context, onPicked: (Int) -> Unit) {
		val density = context.resources.displayMetrics.density
		fun dp(value: Int) = (value * density).toInt()

		val ripple = TypedValue().also {
			context.theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true)
		}
		val grid = LinearLayout(context).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(dp(16), dp(8), dp(16), 0)
		}
		lateinit var dialog: AlertDialog
		for (rowColors in COLORS.chunked(COLUMNS)) {
			val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
			for ((hex, name) in rowColors) {
				val cell = LinearLayout(context).apply {
					orientation = LinearLayout.VERTICAL
					gravity = Gravity.CENTER_HORIZONTAL
					setPadding(0, dp(8), 0, dp(8))
					setBackgroundResource(ripple.resourceId)
					contentDescription = name
					isClickable = true
					isFocusable = true
					setOnClickListener {
						onPicked(Color.parseColor(hex))
						dialog.dismiss()
					}
				}
				cell.addView(View(context).apply {
					background = GradientDrawable().apply {
						shape = GradientDrawable.OVAL
						setColor(Color.parseColor(hex))
						// 어두운 화면에서 검정 · 남색 동그라미가 바탕에 묻히지 않게 테두리를 둔다.
						setStroke(dp(1), ContextCompat.getColor(context, R.color.divider_light))
					}
				}, LinearLayout.LayoutParams(dp(40), dp(40)))
				cell.addView(TextView(context).apply {
					text = name
					textSize = 13f
					maxLines = 1
					gravity = Gravity.CENTER
					setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
					setPadding(0, dp(6), 0, 0)
				})
				row.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
			}
			grid.addView(row)
		}

		dialog = MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_BNOTE_Dialog)
			.setTitle("글자 색")
			.setView(grid)
			.setNegativeButton("취소", null)
			.show()
	}
}
