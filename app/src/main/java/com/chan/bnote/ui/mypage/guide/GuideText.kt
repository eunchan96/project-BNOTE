package com.chan.bnote.ui.mypage.guide

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ReplacementSpan
import androidx.core.content.ContextCompat
import com.chan.bnote.R
import kotlin.math.roundToInt

/**
 * 사용 가이드 본문 글(웹 앱 GuideItemView와 같은 모양)을 만든다.
 * - 큰따옴표로 적은 버튼 · 화면 이름은 칩(옅은 갈색 둥근 사각형)으로 보인다. 12자 이하는 한 덩어리라 줄이 바뀌어도
 *   쪼개지지 않고, 더 긴 것은 배경색만 칠한다.
 * - 낱말 중간에서 줄이 바뀌지 않게 한다(웹의 break-keep). 안드로이드에는 이 설정이 없어서, 띄어쓰기로 나뉜 낱말 안의
 *   글자 사이에 "붙이는 보이지 않는 글자"(WORD JOINER)를 넣는다.
 */
object GuideText {

	private val QUOTED = Regex("\"([^\"]+)\"")

	/** 줄 바꿈 위치를 낱말 사이(띄어쓰기)로만 제한한다. */
	fun keepAll(text: String): String {
		val sb = StringBuilder(text.length * 2)
		for (i in text.indices) {
			val c = text[i]
			sb.append(c)
			if (i + 1 < text.length) {
				val next = text[i + 1]
				if (isWordChar(c) && isWordChar(next) && !isHighSurrogate(c)) sb.append('\u2060')
			}
		}
		return sb.toString()
	}

	private fun isWordChar(c: Char): Boolean = !c.isWhitespace() && c != '\n'

	private fun isHighSurrogate(c: Char): Boolean = Character.isHighSurrogate(c)

	/** 따옴표 안을 칩으로 바꾼 글. 따옴표 글자는 빠진다. */
	fun rich(context: Context, text: String): CharSequence {
		val out = SpannableStringBuilder()
		var last = 0
		for (m in QUOTED.findAll(text)) {
			if (m.range.first > last) out.append(keepAll(text.substring(last, m.range.first)))
			val name = m.groupValues[1]
			val start = out.length
			out.append(keepAll(name))
			val end = out.length
			val chipColor = chipColor(context)
			if (name.length <= 12) {
				out.setSpan(ChipSpan(chipColor, 4f * context.resources.displayMetrics.density), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
			} else {
				out.setSpan(BackgroundColorSpan(chipColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
			}
			last = m.range.last + 1
		}
		if (last < text.length) out.append(keepAll(text.substring(last)))
		return out
	}

	private fun chipColor(context: Context): Int {
		val base = ContextCompat.getColor(context, R.color.ripple_brown)
		// 웹 앱: ripple-brown 50%.
		return (base and 0x00FFFFFF) or (0x80 shl 24)
	}

	/** 한 덩어리로 그려지는 칩. 글자 양옆에 [padPx]만큼 여백을 둔 둥근 사각형 배경을 칠한다. */
	private class ChipSpan(private val color: Int, private val padPx: Float) : ReplacementSpan() {
		override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
			return (paint.measureText(text, start, end) + padPx * 2).roundToInt()
		}

		override fun draw(
			canvas: Canvas, text: CharSequence, start: Int, end: Int,
			x: Float, top: Int, y: Int, bottom: Int, paint: Paint
		) {
			val width = paint.measureText(text, start, end)
			val metrics = paint.fontMetrics
			val rect = RectF(x, y + metrics.ascent + padPx * 0.25f, x + width + padPx * 2, y + metrics.descent - padPx * 0.1f)
			val saved = paint.color
			paint.color = color
			canvas.drawRoundRect(rect, padPx, padPx, paint)
			paint.color = saved
			canvas.drawText(text, start, end, x + padPx, y.toFloat(), paint)
		}
	}
}
