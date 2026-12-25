package com.chan.bnote.ui.common

import android.view.ContextThemeWrapper
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.chan.bnote.R
import kotlin.math.roundToInt

/**
 * 코드로 만드는 "둥근 카드 안의 줄" 목록(성경 배경지식). 설정 화면 · PWA와 같은 모양이다:
 * 구역 제목 → 카드 → 이름(아래에 작은 설명) + 오른쪽 ">" 줄.
 */
object CardRows {

	/** 구역 제목(설정 화면의 구역 제목과 같은 값). */
	fun addSectionTitle(container: LinearLayout, title: String) {
		val context = container.context
		container.addView(TextView(ContextThemeWrapper(context, R.style.SettingsSectionHeader)).apply {
			text = title
			textSize = 13f
			setTypeface(typeface, android.graphics.Typeface.BOLD)
			setTextColor(ContextCompat.getColor(context, R.color.chip_soft_text))
			setPadding(dp(this, 20), dp(this, 24), dp(this, 20), dp(this, 8))
		})
	}

	/** 카드를 만들어 [container]에 붙인다. 구역 제목 없이 바로 카드가 오면 [topDp]만큼 위를 띄운다. */
	fun addCard(container: LinearLayout, topDp: Int = 0): LinearLayout {
		val context = container.context
		val card = LinearLayout(context).apply {
			orientation = LinearLayout.VERTICAL
			background = ContextCompat.getDrawable(context, R.drawable.bg_settings_card)
			clipToOutline = true
			setPadding(0, dp(this, 4), 0, dp(this, 4))
		}
		val params = LinearLayout.LayoutParams(
			LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
		).apply {
			marginStart = dp(card, 16)
			marginEnd = dp(card, 16)
			topMargin = dp(card, topDp)
		}
		container.addView(card, params)
		return card
	}

	fun addRow(card: LinearLayout, label: String, description: CharSequence? = null, onClick: () -> Unit) {
		val context = card.context
		val row = LinearLayout(context).apply {
			orientation = LinearLayout.HORIZONTAL
			gravity = Gravity.CENTER_VERTICAL
			minimumHeight = dp(this, 54)
			setPadding(dp(this, 16), 0, dp(this, 12), 0)
			background = ListRows.rippleBackground(context)
			isClickable = true
			isFocusable = true
			setOnClickListener { onClick() }
		}
		val texts = LinearLayout(context).apply {
			orientation = LinearLayout.VERTICAL
			val vertical = dp(this, if (description == null) 8 else 10)
			setPadding(0, vertical, 0, vertical)
		}
		texts.addView(TextView(context).apply {
			text = label
			textSize = 16f
			setTextColor(ContextCompat.getColor(context, R.color.text_primary))
		})
		if (description != null) {
			texts.addView(TextView(context).apply {
				text = description
				textSize = 13f
				setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
				setPadding(0, dp(this, 2), 0, 0)
			})
		}
		row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
		row.addView(ImageView(context).apply {
			setImageResource(R.drawable.ic_chevron_right)
			setColorFilter(ContextCompat.getColor(context, R.color.text_hint))
		}, LinearLayout.LayoutParams(dp(row, 20), dp(row, 20)))
		card.addView(row)
	}

	private fun dp(view: android.view.View, value: Int): Int =
		(value * view.resources.displayMetrics.density).roundToInt()
}
