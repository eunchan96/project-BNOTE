package com.chan.bnote.ui.common

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator

/**
 * 부드럽게 펼치고 접는 도우미(웹 앱 Collapse와 같은 200ms). 접힌 뒤에는 GONE이 되어 눌리거나
 * 포커스되지 않는다. 기기의 "애니메이션 없음" 설정이면 ValueAnimator가 바로 끝난다.
 */
object ExpandCollapse {

	private const val DURATION_MS = 200L

	fun set(view: View, expand: Boolean, animate: Boolean = true) {
		(view.tag as? Animator)?.cancel()
		view.tag = null

		if (!animate) {
			view.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
			view.visibility = if (expand) View.VISIBLE else View.GONE
			view.requestLayout()
			return
		}

		if (expand) {
			if (view.visibility == View.VISIBLE && view.layoutParams.height == ViewGroup.LayoutParams.WRAP_CONTENT) return
			val parentWidth = (view.parent as? View)?.width?.takeIf { it > 0 }
				?: view.resources.displayMetrics.widthPixels
			view.measure(
				View.MeasureSpec.makeMeasureSpec(parentWidth, View.MeasureSpec.AT_MOST),
				View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
			)
			val target = view.measuredHeight
			view.layoutParams.height = 0
			view.visibility = View.VISIBLE
			run(view, 0, target) { view.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT }
		} else {
			if (view.visibility != View.VISIBLE) return
			val start = view.height
			run(view, start, 0) {
				view.visibility = View.GONE
				view.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
			}
		}
	}

	private fun run(view: View, from: Int, to: Int, onEnd: () -> Unit) {
		val animator = ValueAnimator.ofInt(from, to).apply {
			duration = DURATION_MS
			interpolator = DecelerateInterpolator()
			addUpdateListener {
				view.layoutParams.height = it.animatedValue as Int
				view.requestLayout()
			}
			addListener(object : AnimatorListenerAdapter() {
				private var cancelled = false
				override fun onAnimationCancel(animation: Animator) { cancelled = true }
				override fun onAnimationEnd(animation: Animator) {
					if (cancelled) return
					view.tag = null
					onEnd()
					view.requestLayout()
				}
			})
		}
		view.tag = animator
		animator.start()
	}
}
