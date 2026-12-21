package com.chan.bnote.ui.common

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.chan.bnote.R

/**
 * 목록을 불러오는 동안 보여주는 회색 자리표시(스켈레톤). 날짜 한 줄 + 글 두 줄 모양의 행을 화면 높이만큼
 * 반복해서 그리고, 천천히 깜빡인다. 보일 때만 움직인다.
 *
 * 금방 읽히는 화면에서 번쩍이지 않도록 [SkeletonGate]로 감싸서 쓴다.
 */
class SkeletonListView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null
) : View(context, attrs) {

	private val density = resources.displayMetrics.density
	private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		color = ContextCompat.getColor(context, R.color.skeleton_bar)
	}
	private val rect = RectF()
	private var animator: ValueAnimator? = null
	private var pulse = 1f

	private fun dp(value: Float) = value * density

	override fun onAttachedToWindow() {
		super.onAttachedToWindow()
		updateAnimation()
	}

	override fun onDetachedFromWindow() {
		stopAnimation()
		super.onDetachedFromWindow()
	}

	override fun onVisibilityChanged(changedView: View, visibility: Int) {
		super.onVisibilityChanged(changedView, visibility)
		updateAnimation()
	}

	private fun updateAnimation() {
		if (isAttachedToWindow && visibility == VISIBLE) startAnimation() else stopAnimation()
	}

	private fun startAnimation() {
		if (animator != null) return
		animator = ValueAnimator.ofFloat(0.45f, 1f).apply {
			duration = 800L
			repeatMode = ValueAnimator.REVERSE
			repeatCount = ValueAnimator.INFINITE
			addUpdateListener {
				pulse = it.animatedValue as Float
				invalidate()
			}
			start()
		}
	}

	private fun stopAnimation() {
		animator?.cancel()
		animator = null
	}

	override fun onDraw(canvas: Canvas) {
		super.onDraw(canvas)
		paint.alpha = (255 * pulse).toInt()

		val rowHeight = dp(88f)
		val side = dp(16f)
		val radius = dp(4f)
		val contentWidth = width - side * 2

		var top = 0f
		while (top < height) {
			// 날짜
			drawBar(canvas, side, top + dp(16f), contentWidth * 0.28f, dp(12f), radius)
			// 글 두 줄
			drawBar(canvas, side, top + dp(36f), contentWidth * 0.92f, dp(14f), radius)
			drawBar(canvas, side, top + dp(58f), contentWidth * 0.62f, dp(14f), radius)
			top += rowHeight
		}
	}

	private fun drawBar(canvas: Canvas, left: Float, top: Float, w: Float, h: Float, radius: Float) {
		rect.set(left, top, left + w, top + h)
		canvas.drawRoundRect(rect, radius, radius, paint)
	}
}

/**
 * 스켈레톤을 [delayMs] 뒤에야 보여준다. 그 안에 읽기가 끝나면([stop]) 스켈레톤은 한 번도 보이지 않아서,
 * 금방 읽히는 화면에서 회색 줄이 번쩍이는 일이 없다.
 */
class SkeletonGate(private val skeleton: View, private val delayMs: Long = 120L) {

	private val show = Runnable { skeleton.visibility = View.VISIBLE }

	fun start() {
		skeleton.removeCallbacks(show)
		skeleton.visibility = View.GONE
		skeleton.postDelayed(show, delayMs)
	}

	fun stop() {
		skeleton.removeCallbacks(show)
		skeleton.visibility = View.GONE
	}
}
