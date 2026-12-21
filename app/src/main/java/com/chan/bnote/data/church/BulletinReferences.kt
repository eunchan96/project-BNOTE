package com.chan.bnote.data.church

import com.chan.bnote.data.bible.BibleBooks

/** 주보 글에서 이동할 곳(성경 본문, 찬송)을 읽는다. 못 읽으면 null/빈 목록이라 그 버튼만 숨긴다(웹 앱 references.ts와 같다). */
object BulletinReferences {

	data class ScriptureRef(val bookId: Int, val chapter: Int, val verse: Int? = null)

	/** endVerse가 null이면 그 장의 끝까지(장만 적힌 표기). */
	data class ScriptureRange(
		val bookId: Int,
		val startChapter: Int,
		val startVerse: Int,
		val endChapter: Int,
		val endVerse: Int?
	)

	private const val HYMN_MAX = 645

	/** 책마다의 장(시편은 편) 수. 66권 순서(id 1~66). */
	private val CHAPTER_COUNTS = intArrayOf(
		50, 40, 27, 36, 34, 24, 21, 4, 31, 24,
		22, 25, 29, 36, 10, 13, 10, 42, 150, 31,
		12, 8, 66, 52, 5, 48, 12, 14, 3, 9,
		1, 4, 7, 3, 3, 3, 2, 14, 4, 28,
		16, 24, 21, 28, 16, 16, 13, 6, 6, 4,
		4, 5, 3, 6, 4, 3, 1, 13, 5, 5,
		3, 5, 1, 1, 1, 22
	)

	private fun chapterCountOf(bookId: Int): Int = CHAPTER_COUNTS.getOrElse(bookId - 1) { 0 }

	// 긴 이름부터 맞춰야 "삼상"이 "삼"으로, "요한일서"가 "요한"으로 잘리지 않는다.
	private val BOOK_NAMES: List<Pair<String, Int>> by lazy {
		(1..66).flatMap { id ->
			listOf(BibleBooks.nameOf(id) to id, BibleBooks.shortNameOf(id) to id)
		}.sortedByDescending { it.first.length }
	}

	private val AFTER_BOOK = Regex("^\\s*(\\d{1,3})\\s*(?:(?::|\\uFF1A)\\s*(\\d{1,3})|[장편])?")
	private val PAREN = Regex("\\([^)]*\\)")

	/**
	 * "에스라 10:1~15 (구약 724쪽)", "에스라 10:1", "에스라 8장", "시편 23편", "에스라 10:1~11:5", "요 3:16"에서 시작하는
	 * 장 · 절. 뒤의 "(구약 724쪽)" 같은 꼬리표와 범위의 끝은 이동에 필요 없어 읽지 않는다.
	 */
	fun parseScripture(text: String): ScriptureRef? {
		val t = text.replace(PAREN, " ").trim()
		for ((name, id) in BOOK_NAMES) {
			if (!t.startsWith(name)) continue
			val m = AFTER_BOOK.find(t.substring(name.length)) ?: continue
			val chapter = m.groupValues[1].toInt()
			if (chapter < 1 || chapter > chapterCountOf(id)) continue
			val verse = m.groupValues[2].toIntOrNull()
			return if (verse != null && verse > 0) ScriptureRef(id, chapter, verse) else ScriptureRef(id, chapter)
		}
		return null
	}

	/** 찬송 줄("찬송", "결단 & 찬송" 등)의 "114장" 모양 번호들. 찬송 줄이 아니면 빈 목록. */
	fun parseHymnNumbers(label: String, text: String): List<Int> {
		if (!normalizeLabel(label).contains("찬송")) return emptyList()
		return Regex("(\\d{1,3})\\s*장").findAll(text)
			.map { it.groupValues[1].toInt() }
			.filter { it in 1..HYMN_MAX }
			.distinct()
			.toList()
	}

	private val RANGE_BODY = Regex(
		"^\\s*\\d{1,3}\\s*(?:[:\\uFF1A]\\s*\\d{1,3}\\s*(?:[~\\-\\u2013]\\s*(?:(\\d{1,3})\\s*[:\\uFF1A]\\s*)?(\\d{1,3}))?)?"
	)

	/**
	 * 시작과 끝을 모두 읽는다(설교 본문 · 암송용). "10:1~15", "10:1~11:5", "10:1", "8장"("8장"은 그 장 전체).
	 * 쉼표로 이어진 여러 구간은 첫 구간만 쓴다.
	 */
	fun parseScriptureRange(text: String): ScriptureRange? {
		val start = parseScripture(text) ?: return null
		val t = text.replace(PAREN, " ").trim()
		val name = BOOK_NAMES.first { it.second == start.bookId && t.startsWith(it.first) }.first
		val body = t.substring(name.length)
		val startVerse = start.verse
		if (startVerse == null) {
			return ScriptureRange(start.bookId, start.chapter, 1, start.chapter, null)
		}
		val m = RANGE_BODY.find(body)
		val endChapter = m?.groupValues?.get(1)?.toIntOrNull() ?: start.chapter
		val endVerse = m?.groupValues?.get(2)?.toIntOrNull() ?: startVerse
		if (endChapter > chapterCountOf(start.bookId) || endChapter < start.chapter) return null
		if (endChapter == start.chapter && endVerse < startVerse) return null
		return ScriptureRange(start.bookId, start.chapter, startVerse, endChapter, endVerse)
	}

	/** 암송으로 넣을 수 있는 본문인가(한 장 안의 범위만). */
	fun memorizableRange(text: String): ScriptureRange? =
		parseScriptureRange(text)?.takeIf { it.startChapter == it.endChapter }
}
