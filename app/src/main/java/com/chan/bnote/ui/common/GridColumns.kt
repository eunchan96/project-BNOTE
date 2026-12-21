package com.chan.bnote.ui.common

import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * 칸 수를 3칸으로 못 박지 않고 목록이 놓인 폭에 맞춘다. 칸의 최소 폭([minCellDp])을 정해 두고,
 * 폭 ÷ 최소 폭으로 칸 수를 계산한다(최소 [minColumns]칸). 폰(360dp)에서는 예전처럼 3칸이고,
 * 태블릿이나 분할 화면처럼 폭이 달라지면 레이아웃이 다시 잡힐 때 칸 수도 따라 바뀐다.
 */
object GridColumns {

	fun autoFit(recyclerView: RecyclerView, minCellDp: Float = 120f, minColumns: Int = 3) {
		val layoutManager = GridLayoutManager(recyclerView.context, minColumns)
		recyclerView.layoutManager = layoutManager
		val density = recyclerView.resources.displayMetrics.density

		recyclerView.addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
			val widthDp = (right - left) / density
			val columns = maxOf(minColumns, (widthDp / minCellDp).toInt())
			if (layoutManager.spanCount != columns) layoutManager.spanCount = columns
		}
	}
}
