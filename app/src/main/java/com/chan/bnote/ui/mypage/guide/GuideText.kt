package com.chan.bnote.ui.mypage.guide

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ReplacementSpan
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.ContextCompat
import com.chan.bnote.R
import kotlin.math.roundToInt

/**
 * 사용 가이드 본문 글(웹 앱 GuideItemView와 같은 모양)을 만든다.
 * - 큰따옴표로 적은 버튼 · 화면 이름은 칩(옅은 갈색 둥근 사각형)으로 보인다. 12자 이하는 한 덩어리라 줄이 바뀌어도
 *   쪼개지지 않고, 더 긴 것은 줄이 바뀔 수 있게 [GuideTextView]가 줄마다 같은 모양의 칩을 그린다.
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
				out.setSpan(WrapChipSpan(chipColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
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

	// 칩의 위 · 아래 끝: 한글 글자의 가운데를 기준으로 위아래 여백이 같게 잡는다.
	private fun chipTop(baseline: Int, paint: Paint): Float = baseline - paint.textSize * 1.02f
	private fun chipBottom(baseline: Int, paint: Paint): Float = baseline + paint.textSize * 0.30f

	/** 줄이 바뀔 수 있는 긴 칩의 표시. 배경은 [GuideTextView]가 그린다. */
	private class WrapChipSpan(val color: Int)

	/** [rich]로 만든 글을 보여줄 때 쓴다. 긴 칩을 줄마다 둥근 사각형으로 칠한다. */
	class GuideTextView(context: Context) : AppCompatTextView(context) {
		private val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG)
		private val rect = RectF()

		override fun onDraw(canvas: Canvas) {
			val content = text
			val layout = layout
			if (content is Spanned && layout != null) {
				val radius = 4f * resources.displayMetrics.density
				val edge = radius / 2
				for (span in content.getSpans(0, content.length, WrapChipSpan::class.java)) {
					val start = content.getSpanStart(span)
					val end = content.getSpanEnd(span)
					val first = layout.getLineForOffset(start)
					// 마지막 글자가 있는 줄까지만. end로 찾으면 줄 끝에서 끝난 칩이 다음 줄에도 조각으로 남는다.
					val last = layout.getLineForOffset(end - 1)
					chipPaint.color = span.color
					for (line in first..last) {
						val left = if (line == first) layout.getPrimaryHorizontal(start) else layout.getLineLeft(line)
						val right = if (line == last && end < layout.getLineEnd(line)) layout.getPrimaryHorizontal(end) else layout.getLineMax(line)
						val baseline = layout.getLineBaseline(line)
						rect.set(left - edge, chipTop(baseline, paint), right + edge, chipBottom(baseline, paint))
						rect.offset(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat())
						canvas.drawRoundRect(rect, radius, radius, chipPaint)
					}
				}
			}
			super.onDraw(canvas)
		}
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
			val rect = RectF(x, chipTop(y, paint), x + width + padPx * 2, chipBottom(y, paint))
			val saved = paint.color
			paint.color = color
			canvas.drawRoundRect(rect, padPx, padPx, paint)
			paint.color = saved
			canvas.drawText(text, start, end, x + padPx, y.toFloat(), paint)
		}
	}
}
