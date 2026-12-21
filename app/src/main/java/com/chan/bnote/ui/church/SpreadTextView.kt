package com.chan.bnote.ui.church

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.TextPaint
import android.view.View
import kotlin.math.ceil

/**
 * 칸 너비에 글자를 고르게 펼쳐 그린다(웹 앱의 text-align: justify · text-justify: inter-character). 첫 글자는 왼쪽 끝,
 * 마지막 글자는 오른쪽 끝에 닿고 그 사이가 같은 간격이다. 글자가 한 글자뿐이면 가운데에 둔다.
 * 예배 순서의 줄 이름("성경봉독", "찬송")과 맡은 이("다 같이")를 홈페이지 주보처럼 맞출 때 쓴다.
 */
class SpreadTextView(context: Context) : View(context) {

	private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
	private var chars: List<String> = emptyList()

	fun setSpreadText(text: String, textSizePx: Float, color: Int) {
		chars = text.filter { !it.isWhitespace() }.map { it.toString() }
		paint.textSize = textSizePx
		paint.color = color
		requestLayout()
		invalidate()
	}

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		val metrics = paint.fontMetrics
		val height = ceil(metrics.descent - metrics.ascent).toInt()
		val width = MeasureSpec.getSize(widthMeasureSpec)
		setMeasuredDimension(width, resolveSize(height, heightMeasureSpec))
	}

	override fun onDraw(canvas: Canvas) {
		if (chars.isEmpty()) return
		val baseline = (height - (paint.fontMetrics.descent - paint.fontMetrics.ascent)) / 2f - paint.fontMetrics.ascent
		val widths = chars.map { paint.measureText(it) }
		if (chars.size == 1) {
			canvas.drawText(chars[0], (width - widths[0]) / 2f, baseline, paint)
			return
		}
		val gap = ((width - widths.sum()) / (chars.size - 1)).coerceAtLeast(0f)
		var x = 0f
		chars.forEachIndexed { i, c ->
			canvas.drawText(c, x, baseline, paint)
			x += widths[i] + gap
		}
	}
}
