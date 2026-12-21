package com.chan.bnote.ui.common

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.ContextCompat
import com.chan.bnote.R

/**
 * 갈색 상단바 오른쪽의 관리 · 완료 · 추가 버튼(웹 앱 TopIconButton과 같은 모양): 글자 대신 아이콘만 보인다.
 * 기존 코드가 `button.text = "관리"` 처럼 글자를 바꾸던 방식을 그대로 쓸 수 있게 TextView로 만들어 두었다 —
 * "관리"는 목록과 연필, "완료"는 체크, "추가"는 +로 바뀌어 그려지고, 글자는 접근성 설명(contentDescription)으로만 남는다.
 * 그 밖의 글자(예: "연습", "모두 읽음")는 평소처럼 글자로 보인다.
 *
 * 아이콘은 TextView의 글자 옆 그림(compound drawable)이 아니라 직접 가운데에 그린다. setText는 TextView 생성자 안에서도
 * 불리는데, 이때 자체 필드나 그림 설정은 생성자가 끝나면서 덮어써질 수 있어서 — 어느 글자인지는 접근성 설명에서
 * 그때그때 읽어 온다.
 */
class TopIconTextView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
	defStyleAttr: Int = android.R.attr.textViewStyle
) : AppCompatTextView(context, attrs, defStyleAttr) {

	override fun setText(text: CharSequence?, type: BufferType?) {
		val label = text?.toString().orEmpty()
		if (label == LABEL_MANAGE || label == LABEL_DONE || label == LABEL_ADD) {
			contentDescription = label
			super.setText("", type)
			setBackgroundResource(R.drawable.bg_top_icon_ripple)
		} else {
			super.setText(text, type)
		}
		requestLayout()
		invalidate()
	}

	/** 지금 그려야 할 아이콘(없으면 0 — 평소 글자 버튼). */
	private fun iconRes(): Int {
		if (!super.getText().isNullOrEmpty()) return 0
		return when (contentDescription?.toString()) {
			LABEL_MANAGE -> R.drawable.ic_top_manage
			LABEL_DONE -> R.drawable.ic_top_done
			LABEL_ADD -> R.drawable.ic_top_add
			else -> 0
		}
	}

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		if (iconRes() != 0) {
			val size = (40 * resources.displayMetrics.density).toInt()
			setMeasuredDimension(size, size)
		} else {
			super.onMeasure(widthMeasureSpec, heightMeasureSpec)
		}
	}

	override fun onDraw(canvas: Canvas) {
		val res = iconRes()
		if (res == 0) {
			super.onDraw(canvas)
			return
		}
		val icon = ContextCompat.getDrawable(context, res) ?: return
		val w = icon.intrinsicWidth
		val h = icon.intrinsicHeight
		val left = (width - w) / 2
		val top = (height - h) / 2
		icon.setBounds(left, top, left + w, top + h)
		icon.draw(canvas)
	}

	private companion object {
		const val LABEL_MANAGE = "관리"
		const val LABEL_DONE = "완료"
		const val LABEL_ADD = "추가"
	}
}
