package com.chan.bnote.ui.common

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.doOnPreDraw
import com.chan.bnote.R
import com.google.android.flexbox.FlexboxLayout

/** 설교 · 적용 에디터의 "본문" 줄: 구절 박스들 뒤에 정사각형 "+" 버튼을 붙이고, 줄마다 끝까지 채운다. */
object RefBoxRow {

	/** [labels]대로 다시 그린다. 구절이 없으면 "본문 선택" 박스 하나만 두고 [onAddClick]을 부른다. */
	fun render(
		flexboxRefs: FlexboxLayout,
		labels: List<String>,
		onRefClick: (Int) -> Unit,
		onAddClick: () -> Unit
	) {
		// 박스를 전부 다시 만들면 키보드로 포커스를 두고 있던 박스가 사라져서, 그다음 Tab · 화살표가 엉뚱한
		// 곳(맨 위)부터 시작한다. 포커스가 있던 순번을 기억했다가 다시 만든 뒤 같은 순번에 돌려준다.
		val focusedBefore = flexboxRefs.findFocus()
		val focusedIndex =
			if (focusedBefore != null) focusables(flexboxRefs).indexOf(focusedBefore) else -1
		build(flexboxRefs, labels, onRefClick, onAddClick)
		if (focusedIndex != -1) {
			val boxes = focusables(flexboxRefs)
			boxes.getOrNull(minOf(focusedIndex, boxes.size - 1))?.requestFocus()
		}
	}

	/** 본문 박스들 중 눌러서 쓸 수 있는 것(박스 · "+" 버튼)을 화면 순서대로 모은다. */
	private fun focusables(flexboxRefs: FlexboxLayout): List<View> {
		val result = mutableListOf<View>()
		fun collect(group: ViewGroup) {
			for (i in 0 until group.childCount) {
				val child = group.getChildAt(i)
				if (child is ViewGroup) collect(child) else if (child.isFocusable) result.add(child)
			}
		}
		collect(flexboxRefs)
		return result
	}

	private fun build(
		flexboxRefs: FlexboxLayout,
		labels: List<String>,
		onRefClick: (Int) -> Unit,
		onAddClick: () -> Unit
	) {
		val context = flexboxRefs.context
		flexboxRefs.removeAllViews()

		if (labels.isEmpty()) {
			flexboxRefs.addView(buildRefBox(context, "본문 선택", fullWidth = true) { onAddClick() })
			return
		}

		for (i in 0 until labels.size - 1) {
			flexboxRefs.addView(buildRefBox(context, labels[i], fullWidth = false) { onRefClick(i) })
		}

		// 마지막 본문 박스는 "+" 버튼과 하나의 묶음(LinearLayout)으로 만들어서 flexbox에 통째로
		// 하나의 항목으로 넣는다 — flexbox는 항목 하나하나를 따로 줄바꿈 여부를 판단하므로, 그냥
		// 나열만 하면 줄이 애매하게 남았을 때 "+" 버튼만 혼자 다음 줄로 떨어질 수 있다. 묶어두면
		// 그 둘이 항상 같이 다니고(줄이 부족하면 묶음 전체가 다음 줄로 넘어감), 앞줄에 남는
		// 박스들도 "+" 버튼 몫까지 정확히 계산해서 그 줄을 끝까지 채울 수 있다.
		val lastBox = buildRefBox(context, labels.last(), fullWidth = false) { onRefClick(labels.lastIndex) }
		val addButton = buildAddSquareButton(context) { onAddClick() }

		// buildRefBox/buildAddSquareButton이 만들어준 FlexboxLayout.LayoutParams는 이 묶음
		// 안(일반 LinearLayout)에서는 그대로 안 통하므로, 여기서 실제로 쓰일
		// LinearLayout.LayoutParams로 새로 지정한다. lastBox는 폭을 0dp로 두지 않고
		// wrap_content + weight=1로 둬서 "일단 제 글자 크기만큼은 꼭 차지하고, 묶음이 늘어나면
		// 그 늘어난 만큼만 추가로 흡수"하게 한다(0dp+weight로 두면 또 처음부터 거의 0폭으로
		// 측정돼서 "박스 안에서 줄바꿈"되는 예전 버그가 재발한다). addButton은 고정 정사각형.
		lastBox.layoutParams = LinearLayout.LayoutParams(
			ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
		).apply { marginEnd = dp(context, 8) }
		addButton.layoutParams =
			LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.WRAP_CONTENT,
				ViewGroup.LayoutParams.WRAP_CONTENT
			)

		val lastGroup = LinearLayout(context).apply {
			orientation = LinearLayout.HORIZONTAL
			addView(lastBox)
			addView(addButton)
			layoutParams = com.google.android.flexbox.FlexboxLayout.LayoutParams(
				ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
			).apply {
				flexGrow = 1f
				flexShrink = 0f
				bottomMargin = dp(context, 8)
			}
		}
		flexboxRefs.addView(lastGroup)

		// 본문 박스들이 실제로 배치된 뒤, 그 높이에 맞춰 "+" 버튼을 정확히 정사각형으로 맞춘다.
		// flexboxRefs.getChildAt(0)을 쓰면 본문이 1개뿐일 때 그게 lastGroup 자신이 돼서(그 안에
		// 아직 정사각형으로 안 맞춰진 addButton이 포함된 채로 측정되는) 순환 참조가 생겨 버튼이
		// 점점 커지는 문제가 있었다 — 항상 실제 박스인 lastBox에서 직접 높이를 가져온다.
		//
		// post{}를 중첩해서 쓰면 "그 다음 프레임"이 실제로 레이아웃이 다 끝난 뒤라는 보장이 없다
		// (Choreographer의 레이아웃 트래버설과 Handler post()의 실행 순서가 항상 정해진 게 아님).
		// doOnPreDraw는 정확히 "이번 레이아웃이 다 끝나고 화면에 그려지기 직전"에 불려서 훨씬
		// 확실하다.
		flexboxRefs.doOnPreDraw {
			val height = lastBox.height
			if (height > 0) {
				val lp = addButton.layoutParams as LinearLayout.LayoutParams
				if (lp.height != height || lp.width != height) {
					lp.height = height
					lp.width = height
					addButton.layoutParams = lp
				}
			}
			// "+" 버튼 크기가 바뀌면 레이아웃이 다시 잡히므로, 그 레이아웃이 끝난 뒤(doOnPreDraw를
			// 한 번 더 걸어서) 각 줄이 실제로 얼마나 채워졌는지 보고 남는 공간을 직접 나눠준다.
			flexboxRefs.doOnPreDraw { fillLines(flexboxRefs) }
		}
	}

	/** flexboxRefs 안의 항목들을 실제 배치된 y좌표(top) 기준으로 줄별로 묶은 뒤, 각 줄에 남는
	 * 폭이 있으면 그 줄 안의 flexGrow 항목들(본문 박스들·마지막 묶음)에게 균등하게 나눠 더해서
	 * 줄 전체가 끝까지 채워지도록 만든다. */
	private fun fillLines(flexboxRefs: FlexboxLayout) {
		val containerWidth = flexboxRefs.width
		if (containerWidth <= 0 || flexboxRefs.childCount == 0) return

		val children = (0 until flexboxRefs.childCount).map { flexboxRefs.getChildAt(it) }
		// top이 완전히 똑같은 값끼리만 묶으면, 같은 줄인데도 높이가 미세하게(1~2px) 다른 항목이
		// 있을 때(예: "+" 버튼이 포함된 마지막 묶음은 alignItems=center로 인해 top이 살짝 다를 수
		// 있음) 서로 다른 줄로 잘못 나뉠 수 있다. 8px 오차까지는 같은 줄로 본다.
		val sorted = children.sortedBy { it.top }
		val lines = mutableListOf<MutableList<View>>()
		val lineTolerancePx = dp(flexboxRefs.context, 4)
		for (child in sorted) {
			val currentLine = lines.lastOrNull()
			if (currentLine != null && kotlin.math.abs(child.top - currentLine.first().top) <= lineTolerancePx) {
				currentLine.add(child)
			} else {
				lines.add(mutableListOf(child))
			}
		}

		for (line in lines) {
			// 이 줄에서 실제로 가장 오른쪽에 있는(=마지막) 박스를 찾는다. 설교자/카테고리 행에서
			// 마지막인 "카테고리" 박스는 애초에 marginEnd가 없어서 행 끝까지 닿는데, 본문 박스는
			// 줄바꿈이 동적이라 어떤 박스가 마지막이 될지 만들 때는 알 수 없어서 전부 똑같이
			// marginEnd(8dp)를 갖고 있다 — 그래서 그 박스를 늘려도 뒤에 marginEnd만큼의 여백은
			// (배경색 밖의 공간이라) 그대로 남아있었다. 여기서 실제 마지막 박스를 찾아 그
			// marginEnd를 0으로 만들어 없애준다.
			val lastInLine = line.maxByOrNull { it.right }

			val growable = line.filter {
				val lp = it.layoutParams as? com.google.android.flexbox.FlexboxLayout.LayoutParams
				(lp?.flexGrow ?: 0f) > 0f
			}
			if (growable.isEmpty()) continue

			val usedWidth = line.sumOf { child ->
				val lp = child.layoutParams as com.google.android.flexbox.FlexboxLayout.LayoutParams
				val effectiveMarginEnd = if (child === lastInLine) 0 else lp.marginEnd
				child.width + lp.marginStart + effectiveMarginEnd
			}
			val extra = containerWidth - usedWidth
			if (extra <= 0) {
				// 늘릴 공간은 없어도, 마지막 박스의 marginEnd는 그대로 없애줘야 한다(원래도
				// 정확히 꽉 차 있었을 뿐 여백이 필요 없는 경우).
				if (lastInLine != null) removeMarginEnd(lastInLine)
				continue
			}

			val perItem = extra / growable.size
			growable.forEachIndexed { index, child ->
				val lp = child.layoutParams as com.google.android.flexbox.FlexboxLayout.LayoutParams
				// 나머지(나눗셈 오차)는 마지막 항목이 떠안아서, 합계가 정확히 남는 폭과 같아지게 한다.
				val addAmount =
					if (index == growable.lastIndex) extra - perItem * (growable.size - 1) else perItem
				lp.width = child.width + addAmount
				if (child === lastInLine) lp.marginEnd = 0
				child.layoutParams = lp
			}
		}
	}

	private fun removeMarginEnd(view: View) {
		val lp =
			view.layoutParams as? com.google.android.flexbox.FlexboxLayout.LayoutParams ?: return
		if (lp.marginEnd != 0) {
			lp.marginEnd = 0
			view.layoutParams = lp
		}
	}

	/** 본문 구절 하나를 나타내는 박스. [fullWidth]면 (아직 구절이 없을 때) 혼자 줄 전체를 채우고,
	 * 아니면 다른 박스들과 flexGrow로 너비를 나눠 갖는다. 탭하면 그 구절을 지운다(첫 박스 예외: 추가).
	 * 설교자/카테고리 박스와 똑같은 패딩·정렬을 써서 높이와 텍스트 위치를 맞춘다. */
	private fun buildRefBox(
		context: Context, text: String, fullWidth: Boolean, onClick: () -> Unit
	): View {
		return TextView(context).apply {
			this.text = text
			textSize = 15f
			gravity = Gravity.START or Gravity.CENTER_VERTICAL
			setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8))
			setTextColor(ContextCompat.getColor(context, R.color.text_primary))
			background =
				ContextCompat.getDrawable(context, R.drawable.bg_book_button)
			isClickable = true
			isFocusable = true
			layoutParams = com.google.android.flexbox.FlexboxLayout.LayoutParams(
				if (fullWidth) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
				ViewGroup.LayoutParams.WRAP_CONTENT
			).apply {
				// width가 wrap_content라서(= flexBasis가 "이 박스의 원래 텍스트 크기") flexGrow를
				// 다시 켜도 안전하다 — 전에 "박스 안에서 텍스트가 줄바꿈"되던 버그는 width를
				// 0dp로 뒀을 때(flexbox가 박스를 먼저 거의 0폭으로 측정한 뒤 늘리는 방식)만
				// 생기던 문제였다. flexGrow=1로 두면, 한 줄에 들어간 박스들이 그 줄의 남는
				// 공간을("+" 버튼은 flexGrow가 없어 고정 크기라 자연히 제외되고) 서로 나눠
				// 가지면서 줄 전체를 꽉 채운다. flexShrink=0은 그대로 둬서, 그래도 안 맞으면
				// 줄어드는 대신 다음 줄로 넘어간다.
				flexGrow = 1f
				flexShrink = 0f
				// 설교자/카테고리 박스는 각각 marginEnd 4dp + marginStart 4dp를 따로 갖고 있어서
				// (안드로이드는 마진을 자동으로 안 합쳐주므로) 실제 간격이 8dp다. 본문 박스는
				// marginEnd만 있었어서 그 절반(4dp)밖에 안 됐던 것 — 8dp로 맞춘다. 마지막 본문
				// 박스의 marginEnd가 곧 "+" 버튼과의 간격이므로 그쪽도 같이 맞춰진다. 단,
				// fullWidth(본문을 아직 하나도 안 골랐을 때의 "본문 선택" 박스 하나뿐인 경우)는
				// 뒤에 다른 박스가 없으니 marginEnd를 주면 오른쪽에 불필요한 공백만 생긴다.
				if (!fullWidth) marginEnd = dp(context, 8)
				bottomMargin = dp(context, 8)
			}
			setOnClickListener { onClick() }
		}
	}

	/** 본문이 하나 이상 있을 때, 맨 끝에 붙는 정사각형 "+" 추가 버튼. 실제 크기는 build()에서
	 * 본문 박스 높이에 맞춰 다시 정해준다. */
	private fun buildAddSquareButton(context: Context, onClick: () -> Unit): View {
		return TextView(context).apply {
			text = "+"
			textSize = 18f
			gravity = Gravity.CENTER
			setTextColor(ContextCompat.getColor(context, R.color.brown_text))
			background =
				ContextCompat.getDrawable(context, R.drawable.bg_book_button)
			isClickable = true
			isFocusable = true
			layoutParams = com.google.android.flexbox.FlexboxLayout.LayoutParams(
				ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
			).apply {
				bottomMargin = dp(context, 4)
			}
			setOnClickListener { onClick() }
		}
	}

	private fun dp(context: Context, value: Int): Int =
		(value * context.resources.displayMetrics.density).toInt()
}
