package com.chan.bnote.ui.sermon.addsermon

import android.graphics.Typeface
import android.text.Editable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.CharacterStyle
import android.text.style.ForegroundColorSpan
import android.text.style.ParagraphStyle
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import androidx.core.text.HtmlCompat

/**
 * 설교 메모의 굵게/밑줄 서식을 저장 문자열(HTML)과 화면에 보여줄 Spanned 사이를 오간다.
 *
 * 서식이 없는 평범한 메모는 그냥 일반 텍스트로 저장한다 (기존에 저장된 메모들과 100% 호환).
 * 서식(굵게/밑줄)이 하나라도 있을 때만 HTML로 저장한다.
 */
object RichTextUtils {

	private val htmlLikeRegex = Regex("<(b|u|p|font)[ >]", RegexOption.IGNORE_CASE)

	// Html.toHtml()로 저장했다가 Html.fromHtml()로 다시 불러오는 왕복 과정에서, 안드로이드 자체의
	// 알려진 문제로 문단이 끝나는 "맨 끝 경계"에 원치 않는 흔적(개행뿐 아니라 밑줄 같은 서식까지)이
	// 남는 경우가 있다. 진짜 내용이 그 경계에 아예 안 닿도록, 저장할 때 화면에 안 보이는 더미 글자
	// (zero-width space)를 맨 끝에 하나 붙여두고, 불러올 때 그 글자를 찾아서 그 지점부터
	// (거기 남은 흔적까지 전부) 잘라낸다.
	private const val SENTINEL = '\u200B'

	/** 저장된 문자열을 화면/편집에 쓸 CharSequence로 되돌린다. */
	fun toEditable(raw: String): CharSequence {
		if (raw.isEmpty() || !looksLikeHtml(raw)) return raw
		val restored = HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_LEGACY) as CharSequence

		val sentinelIndex = restored.indexOf(SENTINEL)
		if (sentinelIndex >= 0) {
			// 더미 글자를 찾았으면, 그 지점부터(더미 글자 자신과 거기 남을 수 있는 흔적까지)
			// 전부 잘라내면 된다 — subSequence를 쓰므로 굵게·밑줄 같은 실제 서식은 그대로 유지된다.
			return restored.subSequence(0, sentinelIndex)
		}

		// 더미 글자가 없는 경우(이 수정 전에 저장된 옛날 데이터) 대비 — 예전처럼 끝에 남은
		// 개행만이라도 정리한다.
		var trimmedLength = restored.length
		while (trimmedLength > 0 && restored[trimmedLength - 1] == '\n') {
			trimmedLength--
		}
		return if (trimmedLength != restored.length) restored.subSequence(
			0,
			trimmedLength
		) else restored
	}

	/** 편집기의 텍스트를 저장용 문자열로 바꾼다. 서식이 없으면 순수 텍스트 그대로. */
	fun toStorageString(input: CharSequence): String {
		if (input !is Spanned) return input.toString()
		val cleaned = withoutComposingSpans(input)
		if (!hasRichSpans(cleaned)) return cleaned.toString()
		val padded = cleaned.append(SENTINEL)
		return HtmlCompat.toHtml(padded, HtmlCompat.TO_HTML_PARAGRAPH_LINES_CONSECUTIVE)
	}

	/**
	 * 저장용 사본: 글자와 서식(굵게 · 밑줄 · 색 같은 글자 모양 · 문단 모양)만 옮기고, 키보드가 "지금 입력 중인
	 * 단어"에 임시로 긋는 밑줄(조합 중 표시, SPAN_COMPOSING)은 뺀다 — 단어를 치는 도중에 저장하면 그 임시
	 * 밑줄이 진짜 밑줄처럼 저장되던 문제 때문.
	 *
	 * 주의: SpannableStringBuilder(editText.text)처럼 입력 칸의 글을 통째로 복사하면, 입력 칸이 몰래 붙여
	 * 두는 "변화 감시자"(TextView · 화면 배치 · 키보드 연결용)까지 같이 복사된다. 그 사본에서 조합 중 표시를
	 * 지우거나 글자를 붙이면 그 감시자가 원래 입력 칸에 "글이 바뀌었다 · 조합이 끝났다"고 잘못 알려서,
	 * 키보드가 기억하던 단어와 실제 글이 어긋났다(자동 저장 뒤 글자를 고치면 "30"이 "33절"로 바뀌는 식).
	 * 그래서 글자만 새로 만들고 필요한 서식만 골라 옮긴다.
	 */
	private fun withoutComposingSpans(input: Spanned): SpannableStringBuilder {
		val copy = SpannableStringBuilder(input.toString())
		for (span in input.getSpans(0, input.length, Any::class.java)) {
			if (span !is CharacterStyle && span !is ParagraphStyle) continue
			val flags = input.getSpanFlags(span)
			if (flags and Spanned.SPAN_COMPOSING != 0) continue
			val start = input.getSpanStart(span)
			val end = input.getSpanEnd(span)
			if (start < 0 || end < start) continue
			copy.setSpan(span, start, end, flags)
		}
		return copy
	}

	private fun looksLikeHtml(text: String): Boolean = htmlLikeRegex.containsMatchIn(text)

	private fun hasRichSpans(spanned: Spanned): Boolean {
		return spanned.getSpans(0, spanned.length, StyleSpan::class.java).isNotEmpty() ||
				spanned.getSpans(0, spanned.length, UnderlineSpan::class.java).isNotEmpty() ||
				spanned.getSpans(0, spanned.length, ForegroundColorSpan::class.java).isNotEmpty()
	}

	/** 선택 구간의 글자 색을 바꾼다. 이미 색이 지정돼 있으면 먼저 지우고 새로 씌운다. */
	fun applyColor(editable: Editable, start: Int, end: Int, color: Int) {
		if (start >= end) return
		val existing = editable.getSpans(start, end, ForegroundColorSpan::class.java)
		for (span in existing) {
			if (editable.getSpanStart(span) <= start && editable.getSpanEnd(span) >= end) {
				editable.removeSpan(span)
			}
		}
		editable.setSpan(ForegroundColorSpan(color), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
	}

	/** 선택 구간에 굵게/밑줄이 이미 완전히 덮여있는지 보고, 없으면 씌우고 있으면 벗긴다. */
	fun toggleStyle(editable: Editable, start: Int, end: Int, bold: Boolean) {
		if (start >= end) return
		val spanClass = if (bold) StyleSpan::class.java else UnderlineSpan::class.java
		val existing = editable.getSpans(start, end, spanClass)
		val alreadyStyled = existing.any { span ->
			editable.getSpanStart(span) <= start && editable.getSpanEnd(span) >= end &&
					(!bold || (span as? StyleSpan)?.style == Typeface.BOLD)
		}
		if (alreadyStyled) {
			for (span in existing) {
				if (editable.getSpanStart(span) <= start && editable.getSpanEnd(span) >= end) {
					editable.removeSpan(span)
				}
			}
		} else {
			val newSpan = if (bold) StyleSpan(Typeface.BOLD) else UnderlineSpan()
			editable.setSpan(newSpan, start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
		}
	}
}