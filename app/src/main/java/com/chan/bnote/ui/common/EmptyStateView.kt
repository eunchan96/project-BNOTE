package com.chan.bnote.ui.common

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.chan.bnote.R

/**
 * 항목이 하나도 없는 목록의 안내(웹 앱 EmptyState와 같은 모양): 아이콘, 무엇이 없는지, 어디서 추가하는지,
 * 바로 추가하는 버튼(있을 때만). 목록을 다 불러온 뒤 비었을 때만 visibility를 VISIBLE로 바꿔 쓴다.
 * 글은 레이아웃의 emptyTitle · emptyHint · emptyAction으로 정하고, 버튼은 [setOnActionClick]으로 동작을 건다.
 */
class EmptyStateView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

	private val actionButton: TextView
	private val titleView: TextView

	init {
		orientation = VERTICAL
		gravity = Gravity.CENTER_HORIZONTAL
		setPadding(dp(32), dp(64), dp(32), dp(32))

		val a = context.obtainStyledAttributes(attrs, R.styleable.EmptyStateView)
		val iconRes = a.getResourceId(R.styleable.EmptyStateView_emptyIcon, 0)
		val titleText = a.getString(R.styleable.EmptyStateView_emptyTitle)
		val hintText = a.getString(R.styleable.EmptyStateView_emptyHint)
		val actionText = a.getString(R.styleable.EmptyStateView_emptyAction)
		a.recycle()

		if (iconRes != 0) {
			val circle = LinearLayout(context).apply {
				gravity = Gravity.CENTER
				background = ContextCompat.getDrawable(context, R.drawable.bg_empty_icon_circle)
				layoutParams = LayoutParams(dp(64), dp(64))
			}
			circle.addView(ImageView(context).apply {
				setImageResource(iconRes)
				imageTintList = ContextCompat.getColorStateList(context, R.color.text_hint)
				layoutParams = LayoutParams(dp(28), dp(28))
			})
			addView(circle)
		}

		titleView = TextView(context).apply {
			text = titleText
			textSize = 16f
			gravity = Gravity.CENTER
			setTextColor(ContextCompat.getColor(context, R.color.text_primary))
			layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
				.apply { topMargin = dp(16) }
		}
		addView(titleView)

		if (!hintText.isNullOrEmpty()) {
			addView(TextView(context).apply {
				text = hintText
				textSize = 13f
				gravity = Gravity.CENTER
				setLineSpacing(dp(3).toFloat(), 1f)
				setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
				layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
					.apply { topMargin = dp(6) }
			})
		}

		actionButton = TextView(context).apply {
			text = actionText
			textSize = 14f
			setTypeface(typeface, Typeface.BOLD)
			gravity = Gravity.CENTER
			setTextColor(ContextCompat.getColor(context, R.color.white))
			setPadding(dp(20), dp(10), dp(20), dp(10))
			background = ContextCompat.getDrawable(context, R.drawable.bg_empty_action)
			isClickable = true
			isFocusable = true
			visibility = if (actionText.isNullOrEmpty()) GONE else VISIBLE
			layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
				.apply { topMargin = dp(20) }
		}
		addView(actionButton)
	}

	/** 제목을 상황에 따라 바꿔야 할 때(예: 알림 필터별 문구). */
	fun setTitle(text: CharSequence) {
		titleView.text = text
	}

	/** 아래 버튼을 눌렀을 때의 동작. 버튼 글(emptyAction)이 레이아웃에 있어야 버튼이 보인다. */
	fun setOnActionClick(onClick: () -> Unit) {
		actionButton.setOnClickListener { onClick() }
	}

	private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
