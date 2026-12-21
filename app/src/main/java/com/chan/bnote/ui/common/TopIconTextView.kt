package com.chan.bnote.ui.common

import android.content.Context
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView
import com.chan.bnote.R

/**
 * 갈색 상단바 오른쪽의 관리 · 완료 · 추가 버튼(웹 앱 TopIconButton과 같은 모양): 글자 대신 아이콘만 보인다.
 * 기존 코드가 `button.text = "관리"` 처럼 글자를 바꾸던 방식을 그대로 쓸 수 있게 TextView로 만들어 두었다 —
 * "관리"는 목록과 연필, "완료"는 체크, "추가"는 +로 바뀌어 그려지고, 글자는 접근성 설명(contentDescription)으로만 남는다.
 * 그 밖의 글자(예: "연습", "모두 읽음")는 평소처럼 글자로 보인다.
 */
class TopIconTextView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
	defStyleAttr: Int = android.R.attr.textViewStyle
) : AppCompatTextView(context, attrs, defStyleAttr) {

	// setText는 TextView 생성자 안에서도 불리므로(레이아웃의 android:text), 이 클래스는 자체 필드를 두지 않는다.
	override fun setText(text: CharSequence?, type: BufferType?) {
		val label = text?.toString().orEmpty()
		val icon = when (label) {
			"관리" -> R.drawable.ic_top_manage
			"완료" -> R.drawable.ic_top_done
			"추가" -> R.drawable.ic_top_add
			else -> 0
		}
		if (icon != 0) {
			contentDescription = label
			super.setText("", type)
			setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
			// 40dp 칸의 가운데에 22dp 아이콘이 오도록 왼쪽 여백을 맞춘다.
			val side = (9 * resources.displayMetrics.density).toInt()
			setPaddingRelative(side, 0, 0, 0)
			minWidth = (40 * resources.displayMetrics.density).toInt()
			minHeight = (40 * resources.displayMetrics.density).toInt()
			gravity = android.view.Gravity.CENTER_VERTICAL
			setBackgroundResource(R.drawable.bg_top_icon_ripple)
		} else {
			super.setText(text, type)
			setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
		}
	}

	override fun getText(): CharSequence {
		return if (compoundDrawablesRelative.getOrNull(0) != null) contentDescription ?: "" else super.getText()
	}
}
