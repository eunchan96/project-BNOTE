package com.chan.bnote.ui.common

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.chan.bnote.R

/** 태블릿에서도 폭을 제한하지 않고 화면 전체를 쓰는 화면(사진 뷰어 등)에 붙이는 표시. */
interface FullWidthScreen

/**
 * 태블릿 같은 넓은 화면에서 본문 · 목록이 화면 끝까지 늘어나지 않도록, 화면의 내용 폭을
 * [MAX_DP]로 제한하고 가운데에 둔다(PWA도 42rem = 672px로 제한한다). 폭이 그보다 좁은 폰에서는 아무것도 하지 않는다.
 *
 * 화면마다 레이아웃을 고치지 않고, 액티비티가 시작될 때 내용 영역(android.R.id.content)의 자식 뷰 폭만 조절한다.
 * 화면 폭이 바뀌면(회전 · 분할 화면) 레이아웃이 다시 잡힐 때 같이 다시 계산한다.
 * 다이얼로그 · 바텀시트는 별도 창이라 대상이 아니다.
 */
object MaxContentWidth {

	const val MAX_DP = 672

	fun install(application: Application) {
		application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
			override fun onActivityStarted(activity: Activity) {
				attach(activity)
			}

			override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
			override fun onActivityResumed(activity: Activity) {}
			override fun onActivityPaused(activity: Activity) {}
			override fun onActivityStopped(activity: Activity) {}
			override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
			override fun onActivityDestroyed(activity: Activity) {}
		})
	}

	private fun attach(activity: Activity) {
		if (activity is FullWidthScreen) return
		val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
		// 이미 붙인 액티비티는 다시 붙이지 않는다(started는 앱에 돌아올 때마다 불린다).
		if (content.getTag(R.id.tag_max_content_width_installed) != null) return
		content.setTag(R.id.tag_max_content_width_installed, true)

		val maxPx = (MAX_DP * activity.resources.displayMetrics.density).toInt()
		content.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
			applyMaxWidth(v as ViewGroup, maxPx)
		}
		applyMaxWidth(content, maxPx)
	}

	private fun applyMaxWidth(content: ViewGroup, maxPx: Int) {
		val available = content.width
		if (available <= 0) return
		val target = if (available > maxPx) maxPx else ViewGroup.LayoutParams.MATCH_PARENT

		for (i in 0 until content.childCount) {
			val child: View = content.getChildAt(i)
			val lp = child.layoutParams as? FrameLayout.LayoutParams ?: continue
			// 폭을 직접 정해 둔 자식이나 위치를 따로 준 자식은 건드리지 않는다(화면의 루트는 보통 match_parent).
			if (lp.width != ViewGroup.LayoutParams.MATCH_PARENT && lp.width != maxPx) continue
			if (lp.gravity != -1 && lp.gravity != Gravity.CENTER_HORIZONTAL) continue
			if (lp.width == target) continue
			lp.width = target
			// 제한할 때만 가운데로. 다시 넓어지면 기본 위치(왼쪽 위)로 돌린다.
			lp.gravity = if (target == maxPx) Gravity.CENTER_HORIZONTAL else -1
			child.layoutParams = lp
		}
	}
}
