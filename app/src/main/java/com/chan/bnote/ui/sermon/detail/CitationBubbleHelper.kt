package com.chan.bnote.ui.sermon.detail

import android.content.Context
import android.graphics.Color
import android.text.Editable
import android.text.Spannable
import android.text.SpannableString
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import android.widget.TextView
import androidx.lifecycle.LifecycleCoroutineScope
import com.chan.bnote.data.BibleDatabase
import com.chan.bnote.data.bible.BibleBooks
import com.chan.bnote.data.bible.BibleVerse
import com.chan.bnote.data.sermon.CitationMatch
import com.chan.bnote.data.sermon.CitationParser
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

object CitationBubbleHelper {

	fun applySpans(editable: Editable): List<CitationMatch> {
		val existing = editable.getSpans(0, editable.length, UnderlineSpan::class.java)
		for (span in existing) editable.removeSpan(span)

		val citations = CitationParser.findCitations(editable.toString())
		for (c in citations) {
			editable.setSpan(
				UnderlineSpan(),
				c.range.first,
				c.range.last + 1,
				Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
			)
		}
		return citations
	}

	fun buildSpannedText(text: String): Pair<SpannableString, List<CitationMatch>> {
		val citations = CitationParser.findCitations(text)
		val spannable = SpannableString(text)
		for (c in citations) {
			spannable.setSpan(
				UnderlineSpan(),
				c.range.first,
				c.range.last + 1,
				Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
			)
		}
		return spannable to citations
	}

	fun attachTouchHandling(
		textView: TextView,
		getCitations: () -> List<CitationMatch>,
		scope: LifecycleCoroutineScope
	) {
		var popupWindow: PopupWindow? = null
		var loadJob: Job? = null

		textView.setOnTouchListener { view, event ->
			val tv = view as TextView
			val layout = tv.layout ?: return@setOnTouchListener false
			val citations = getCitations()
			if (citations.isEmpty()) return@setOnTouchListener false

			when (event.action) {
				MotionEvent.ACTION_DOWN -> {
					val touchX = event.x - tv.totalPaddingLeft + tv.scrollX
					val touchY = event.y - tv.totalPaddingTop + tv.scrollY
					val line = layout.getLineForVertical(touchY.toInt())
					val charOffset = layout.getOffsetForHorizontal(line, touchX)

					val hitCitation = citations.firstOrNull { c ->
						charOffset >= c.range.first && charOffset <= c.range.last + 1 &&
								layout.getLineForOffset(c.range.first) == line
					}

					if (hitCitation != null) {
						val lineTop = layout.getLineTop(line) + tv.totalPaddingTop - tv.scrollY
						val startX =
							layout.getPrimaryHorizontal(hitCitation.range.first) + tv.totalPaddingLeft - tv.scrollX
						val safeEnd = (hitCitation.range.last + 1).coerceAtMost(layout.text.length)
						val endX =
							layout.getPrimaryHorizontal(safeEnd) + tv.totalPaddingLeft - tv.scrollX
						val centerX = (startX + endX) / 2f

						loadJob?.cancel()
						loadJob = scope.launch {
							val content = buildQuoteText(tv.context, hitCitation)
							popupWindow?.dismiss()
							popupWindow = showBubble(tv, content, centerX, lineTop)
						}
						true
					} else {
						false
					}
				}

				MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
					loadJob?.cancel()
					popupWindow?.dismiss()
					popupWindow = null
					false
				}

				else -> false
			}
		}
	}

	private suspend fun buildQuoteText(context: Context, citation: CitationMatch): String {
		val db = BibleDatabase.getInstance(context.applicationContext)
		val bookName = BibleBooks.nameOf(citation.bookId)

		val blocks = citation.groups.map { group ->
			val versesLabel = group.segments.joinToString(", ") { seg ->
				if (seg.start == seg.end) "${seg.start}" else "${seg.start}~${seg.end}"
			}
			val matchedVerses = group.segments.flatMap { it.start..it.end }.toSet()
			val allVerses = db.bibleDao().getVerses("NKRV", citation.bookId, group.chapter)
			val sortedVerses = allVerses.filter { it.verse in matchedVerses }.sortedBy { it.verse }
			// 절이 하나뿐이면 굳이 번호를 안 붙이고, 여러 절이면 줄바꿈만으로는 구분이 잘 안 되니
			// 각 줄 앞에 [절번호]를 붙여서 어느 절인지 바로 알 수 있게 한다.
			// 절 중간에 소제목이 끼는 절(창 35:22 등)은 소제목 뒤 본문(text2)까지 이어서 보여준다.
			fun BibleVerse.fullText(): String =
				if (!text2.isNullOrBlank()) "$text $text2" else text
			val bodyText = if (sortedVerses.size > 1) {
				sortedVerses.joinToString("\n") { "[${it.verse}] ${it.fullText()}" }
			} else {
				sortedVerses.joinToString("\n") { it.fullText() }
			}

			"$bookName ${group.chapter}${BibleBooks.chapterUnit(citation.bookId)} ${versesLabel}절\n$bodyText"
		}
		return blocks.joinToString("\n")
	}

	private fun showBubble(
		anchor: TextView,
		text: String,
		localCenterX: Float,
		localTopY: Int
	): PopupWindow {
		val context = anchor.context
		val density = context.resources.displayMetrics.density
		val screenWidth = context.resources.displayMetrics.widthPixels

		val popupWidth = (screenWidth * 0.9f).toInt()

		val loc = IntArray(2)
		anchor.getLocationOnScreen(loc)

		// 꼬리가 가리켜야 할 실제 지점(인용구 중앙)의 화면 x 좌표.
		val citationScreenX = loc[0] + localCenterX

		// 평소에는 화면 가운데에 두고, 가리키는 글자가 화면 끝에 가까워 꼬리가 닿지 않으면 말풍선을 그쪽으로 옮긴다.
		// 꼬리는 말풍선 둥근 모서리(12dp)에 걸치지 않게 양끝에서 19dp(모서리 12 + 꼬리 절반 7) 안쪽까지만 갈 수 있고, 말풍선은 화면 가장자리에서
		// 4dp 이상 띄운다(웹 앱 placeBubble과 같은 계산).
		val tailInset = 19 * density
		val edge = 4 * density
		val centered = (screenWidth - popupWidth) / 2f
		val reachable = minOf(
			citationScreenX - tailInset,
			maxOf(citationScreenX + tailInset - popupWidth, centered)
		)
		val actualX = minOf(screenWidth - popupWidth - edge, maxOf(edge, reachable))
		val tailPx = minOf(popupWidth - tailInset, maxOf(tailInset, citationScreenX - actualX))
		val tailRatio = tailPx / popupWidth

		val bubbleText = TextView(context).apply {
			setText(text)
			setTextColor(Color.WHITE)
			textSize = 13f
			val horizontalPad = (16 * density).toInt()
			val verticalPad = (12 * density).toInt()
			// TriangleBubbleDrawable은 뷰 맨 아래 tailHeight(8dp)만큼을 꼬리 삼각형으로 잘라서
			// 그린다. background는 padding 영역까지 포함해서 뷰 전체를 채우므로, 텍스트가 실제로
			// 놓이는 "박스" 부분(꼬리 제외)을 기준으로 위/아래 여백을 시각적으로 맞추려면 아래쪽
			// 패딩에 꼬리 높이만큼을 더 얹어야 한다. 안 그러면 텍스트가 꼬리 쪽으로 치우쳐 보인다.
			val tailHeightPx = (8 * density).toInt()
			setPadding(horizontalPad, verticalPad, horizontalPad, verticalPad + tailHeightPx)
			background = TriangleBubbleDrawable(tailRatio, density)
		}

		bubbleText.measure(
			View.MeasureSpec.makeMeasureSpec(popupWidth, View.MeasureSpec.EXACTLY),
			View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
		)
		val popupHeight = bubbleText.measuredHeight

		val popup = PopupWindow(bubbleText, popupWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
		popup.isFocusable = false
		popup.isTouchable = false
		popup.elevation = 8f

		val y = (loc[1] + localTopY - popupHeight - (6 * density)).toInt()

		popup.showAtLocation(anchor, Gravity.NO_GRAVITY, actualX.toInt(), y.coerceAtLeast(0))
		return popup
	}
}