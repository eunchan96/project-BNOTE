package com.chan.bnote.ui.common

import android.content.Context
import android.util.TypedValue
import android.widget.TextView
import androidx.core.widget.TextViewCompat

/**
 * 책 이름을 그리드로 보여주는 화면들(성경 이동, 성경읽기표, 설교/적용 본문 선택 등)이 공통으로 쓰는
 * 한 줄 칸 수 결정 규칙.
 *
 * 한 줄에 4권이면 "데살로니가전서" 같은 긴 이름이 좁은 칸에서 세 줄 넘게 쪼개져서 뒷부분("전서")이
 * 잘린다. 기본 글꼴 크기의 넓은 화면에서는 그대로 4권이지만, 핸드폰 설정에서 글꼴을 키웠거나(1.3배 이상)
 * 화면이 좁으면(화면 확대로 dp 폭이 줄어든 경우 포함) 3권씩 보여서 칸을 넓힌다.
 */
object BookGrid {

	private const val DEFAULT_COLUMNS = 4
	private const val LARGE_TEXT_COLUMNS = 3
	private const val LARGE_TEXT_SCALE = 1.3f
	private const val NARROW_SCREEN_DP = 340
	private const val NAME_MIN_SP = 9
	private const val NAME_MAX_SP = 13

	/**
	 * 책 이름 칸의 글자를 한 줄로 두고, 칸 폭에 안 들어가는 긴 이름("예레미야애가" 등)은 글자 크기를 줄여 맞춘다
	 * (웹 앱과 같은 방식). 짧은 이름은 기본 13sp 그대로다. textSize로 정한 크기가 최대 크기가 된다.
	 */
	fun fitName(view: TextView) {
		view.maxLines = 1
		TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
			view, NAME_MIN_SP, NAME_MAX_SP, 1, TypedValue.COMPLEX_UNIT_SP
		)
	}

	fun columns(context: Context): Int {
		val resources = context.resources
		val fontScale = resources.configuration.fontScale
		val widthDp = resources.configuration.screenWidthDp
		return if (fontScale >= LARGE_TEXT_SCALE || widthDp < NARROW_SCREEN_DP) {
			LARGE_TEXT_COLUMNS
		} else {
			DEFAULT_COLUMNS
		}
	}
}