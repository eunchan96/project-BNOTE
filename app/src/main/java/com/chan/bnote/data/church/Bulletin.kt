package com.chan.bnote.data.church

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * 교회 주보(꿈꾸는좋은교회 홈페이지 towbchurch.com의 공개 주보). 주소 · 형식은 노션 Phase 7 페이지의 "확인한 사실"이
 * 계약이다. 홈페이지 쪽 형식이 바뀌면 여기도 함께 본다. 웹 앱(src/lib/church/bulletin.ts)과 같은 규칙이다.
 */
const val CHURCH_NAME = "꿈꾸는좋은교회"

/** 프로필의 교회가 이 교회인가. 띄어쓰기는 무시하고, 변형 이름("좋은교회" 등)은 인정하지 않는다. */
fun isDreamingChurch(church: String?): Boolean =
	(church ?: "").replace(Regex("\\s+"), "") == CHURCH_NAME

data class BulletinSummary(val id: String, val serviceDate: String, val issueNumber: Int)

/** full: 줄 이름 칸 하나만 쓰는 안내 문구 줄(예: 예배 부름 말씀). */
data class WorshipRow(val label: String, val text: String, val person: String, val full: Boolean)

sealed class BulletinItem {
	data class Worship(val title: String, val rows: List<WorshipRow>, val footer: String) : BulletinItem()
	data class Sermon(val title: String, val body: String, val reference: String) : BulletinItem()

	/** 폰 화면에 가져오지 않는 항목(좋은 소식, 봉사위원 등). */
	data class Other(val kind: String, val title: String) : BulletinItem()
}

data class Bulletin(
	val id: String,
	val serviceDate: String,
	val issueNumber: Int,
	val theme: String,
	val items: List<BulletinItem>
) {
	val summary: BulletinSummary get() = BulletinSummary(id, serviceDate, issueNumber)
}

data class BulletinList(val bulletins: List<BulletinSummary>, val nextCursor: String?)

object BulletinParser {

	private val DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")

	private fun JSONObject.str(key: String): String = (opt(key) as? String) ?: ""
	private fun JSONObject.obj(key: String): JSONObject = optJSONObject(key) ?: JSONObject()

	private fun summaryOf(raw: JSONObject): BulletinSummary? {
		val id = raw.str("id")
		val date = raw.str("service_date")
		val issue = raw.opt("issue_number")
		val issueNumber = (issue as? Number)?.toInt() ?: (issue as? String)?.toIntOrNull()
		if (id.isEmpty() || !DATE.matches(date) || issueNumber == null) return null
		return BulletinSummary(id, date, issueNumber)
	}

	/** 목록 응답: `{ bulletins: [...], nextCursor }`. 못 읽는 항목은 건너뛴다. */
	fun parseList(raw: JSONObject): BulletinList {
		val array = raw.optJSONArray("bulletins") ?: JSONArray()
		val list = (0 until array.length()).mapNotNull { array.optJSONObject(it)?.let(::summaryOf) }
		return BulletinList(list, raw.str("nextCursor").ifEmpty { null })
	}

	private fun numbers(array: JSONArray?): Set<Int> {
		if (array == null) return emptySet()
		return (0 until array.length()).mapNotNull { (array.opt(it) as? Number)?.toInt() }.toSet()
	}

	private fun itemOf(raw: JSONObject): BulletinItem? {
		val content = raw.obj("content")
		// 홈페이지에서 "사용 안 함"으로 꺼 둔 항목은 보이지 않는다.
		if (content.opt("disabled") == true) return null
		val kind = raw.str("kind")
		val title = raw.str("title")
		return when (kind) {
			"worship" -> {
				val hidden = numbers(content.optJSONArray("disabledRows"))
				val full = numbers(content.optJSONArray("fullRows"))
				val rowsArray = content.optJSONArray("rows") ?: JSONArray()
				val rows = (0 until rowsArray.length()).mapNotNull { i ->
					if (i in hidden) return@mapNotNull null
					val cells = rowsArray.optJSONArray(i) ?: JSONArray()
					fun cell(n: Int) = (cells.opt(n) as? String) ?: ""
					WorshipRow(cell(0), cell(1), cell(2), i in full)
				}.filter { it.label.isNotEmpty() || it.text.isNotEmpty() || it.person.isNotEmpty() }
				BulletinItem.Worship(title, rows, content.str("footer"))
			}

			"sermon" -> BulletinItem.Sermon(title, raw.str("body"), content.str("reference").trim())
			"text", "offering", "image" -> BulletinItem.Other(kind, title)
			else -> null
		}
	}

	/** 한 편 응답. 항목은 서버가 준 순서(position)를 따른다. 읽을 수 없으면 null. */
	fun parseBulletin(raw: JSONObject): Bulletin? {
		val summary = summaryOf(raw) ?: return null
		val array = raw.optJSONArray("items") ?: JSONArray()
		val items = (0 until array.length())
			.mapNotNull { array.optJSONObject(it) }
			.sortedBy { (it.opt("position") as? Number)?.toDouble() ?: 0.0 }
			.mapNotNull(::itemOf)
		return Bulletin(summary.id, summary.serviceDate, summary.issueNumber, raw.str("theme"), items)
	}
}

/** 줄 이름은 공백을 무시하고 비교한다(홈페이지 편집기와 같은 규칙). 앞의 "↑" 표시도 뗀다. */
fun normalizeLabel(label: String): String = label.replace(Regex("^↑"), "").replace(Regex("\\s+"), "")

/**
 * 예배 순서에서 줄 이름이 맞는 줄. "↑ 찬송"(일어서서 하는 도입 찬양)과 "찬송"(그날의 찬송 "114장")이 같이 있어서,
 * ↑가 없는 줄을 먼저 고르고 없을 때만 ↑ 줄을 쓴다.
 */
fun findWorshipRow(bulletin: Bulletin, label: String): WorshipRow? {
	val want = normalizeLabel(label)
	val rows = bulletin.items
		.flatMap { if (it is BulletinItem.Worship) it.rows else emptyList() }
		.filter { normalizeLabel(it.label) == want }
	return rows.firstOrNull { !it.label.trim().startsWith("↑") } ?: rows.firstOrNull()
}

private val WEEKDAYS = listOf("일", "월", "화", "수", "목", "금", "토")

private fun dayOfWeek(serviceDate: String): Int {
	val (y, m, d) = serviceDate.split("-").map { it.toInt() }
	return Calendar.getInstance().apply { clear(); set(y, m - 1, d) }.get(Calendar.DAY_OF_WEEK) - 1
}

/** 그 날짜가 일요일인가. */
fun isSunday(serviceDate: String): Boolean = dayOfWeek(serviceDate) == 0

/** "2026-12-13" → "2026년 12월 13일 주일". */
fun formatServiceDate(serviceDate: String): String {
	val (y, m, d) = serviceDate.split("-").map { it.toInt() }
	val day = dayOfWeek(serviceDate)
	return "${y}년 ${m}월 ${d}일 ${if (day == 0) "주일" else WEEKDAYS[day] + "요일"}"
}

/** 목록 줄의 짧은 날짜: "12월 13일 주일". */
fun shortServiceDate(serviceDate: String): String =
	formatServiceDate(serviceDate).replace(Regex("^\\d+년 "), "")
