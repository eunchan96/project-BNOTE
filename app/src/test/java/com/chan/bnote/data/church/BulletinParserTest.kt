package com.chan.bnote.data.church

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 웹 앱 bulletin.test.ts · presentation.test.ts를 그대로 옮긴 것. 시험 자료는 실제 응답(2026-12-13 주보)을 줄인 것이다. */
class BulletinParserTest {

	private val sample: JSONObject by lazy {
		JSONObject(javaClass.classLoader!!.getResourceAsStream("bulletin-sample.json")!!.bufferedReader().readText())
	}
	private val bulletin: Bulletin by lazy { BulletinParser.parseBulletin(sample)!! }

	private fun line(label: String) = BulletinPresentation.orderLine(findWorshipRow(bulletin, label)!!)

	@Test
	fun isDreamingChurch_띄어쓰기는_무시하고_이_교회_이름만_인정한다() {
		assertTrue(isDreamingChurch("꿈꾸는좋은교회"))
		assertTrue(isDreamingChurch(" 꿈꾸는 좋은 교회 "))
		assertFalse(isDreamingChurch("좋은교회"))
		assertFalse(isDreamingChurch(""))
		assertFalse(isDreamingChurch(null))
	}

	@Test
	fun parseList_목록과_다음_커서를_읽고_못_읽는_항목은_건너뛴다() {
		val list = BulletinParser.parseList(
			JSONObject(
				"""{"bulletins":[{"id":"a","service_date":"2026-12-13","issue_number":50},{"id":"b"},null],"nextCursor":"2026-11-01"}"""
			)
		)
		assertEquals(listOf(BulletinSummary("a", "2026-12-13", 50)), list.bulletins)
		assertEquals("2026-11-01", list.nextCursor)
		assertNull(BulletinParser.parseList(JSONObject("""{"bulletins":[],"nextCursor":null}""")).nextCursor)
	}

	@Test
	fun parseBulletin_호수_날짜_항목을_읽는다() {
		assertEquals(50, bulletin.issueNumber)
		assertEquals("2026-12-13", bulletin.serviceDate)
		assertTrue(bulletin.items.any { (it as? BulletinItem.Worship)?.title == "예배 순서" })
	}

	@Test
	fun findWorshipRow_줄을_이름_내용_맡은_이로_읽는다() {
		assertEquals(WorshipRow("찬송", "114장", "다 같이", false), findWorshipRow(bulletin, "찬송"))
		assertEquals("에스라 10:1~15 (구약 724쪽)", findWorshipRow(bulletin, "성경봉독")?.text)
		val sermon = findWorshipRow(bulletin, "말씀 선포")!!
		assertEquals("아직도 소망이 있나니", sermon.text)
		assertEquals("최선주 목사", sermon.person)
	}

	@Test
	fun findWorshipRow_줄_이름은_공백과_앞의_화살표를_무시하고_비교한다() {
		assertEquals("최선주 목사", findWorshipRow(bulletin, "말씀선포")?.person)
		assertEquals("말씀 앞에서", findWorshipRow(bulletin, "결단&찬송")?.text)
		assertEquals("결단&찬송", normalizeLabel("↑ 결단 & 찬송"))
		assertNull(findWorshipRow(bulletin, "없는 줄"))
	}

	@Test
	fun 나의_묵상_토라토브의_본문_표기를_읽는다() {
		val references = bulletin.items.filterIsInstance<BulletinItem.Sermon>().map { it.reference }
		assertEquals(listOf("에스라 10:1", "에스라 10:4"), references)
	}

	@Test
	fun parseBulletin_읽을_수_없는_응답은_null() {
		assertNull(BulletinParser.parseBulletin(JSONObject("""{"items":[]}""")))
	}

	@Test
	fun 날짜_표기_일요일은_주일_그_밖은_요일() {
		assertEquals("2026년 12월 13일 주일", formatServiceDate("2026-12-13"))
		assertEquals("2026년 12월 25일 금요일", formatServiceDate("2026-12-25"))
		assertEquals("12월 13일 주일", shortServiceDate("2026-12-13"))
		assertTrue(isSunday("2026-12-13"))
		assertFalse(isSunday("2026-12-16"))
	}

	@Test
	fun 예배_순서_표와_토라토브만_고른다() {
		assertEquals("예배 순서", BulletinPresentation.worshipOrderOf(bulletin)?.title)
		assertEquals(listOf("나의 묵상", "토라&토브"), BulletinPresentation.torahItemsOf(bulletin).map { it.title })
	}

	@Test
	fun 예배_순서_2열_내용이_있는_줄은_이름과_내용() {
		assertEquals(BulletinPresentation.OrderLine("찬송", "114장", ""), line("찬송"))
		assertEquals("사도신경", line("신앙고백").value)
		assertEquals("에스라 10:1~15 (구약 724쪽)", line("성경봉독").value)
		assertEquals("헌금은 헌금함에 하시면 됩니다", line("봉헌&기도").value)
	}

	@Test
	fun 예배_순서_2열_내용이_없는_줄은_이름과_맡은_이() {
		assertEquals("다 같이", line("묵상기도").value)
		assertEquals("인도자", line("좋은 소식").value)
		assertEquals("최선주 목사", line("축도").value)
		assertEquals(BulletinPresentation.OrderLine("기도 인도", "김형신 집사", ""), line("기도 인도"))
	}

	@Test
	fun 예배_순서_2열_말씀_선포는_내용과_맡은_이를_함께() {
		assertEquals(
			BulletinPresentation.OrderLine("말씀 선포", "아직도 소망이 있나니", "최선주 목사"),
			line("말씀 선포")
		)
		assertNotNull(
			BulletinPresentation.orderLine(WorshipRow("↑ 결단 & 찬송", "말씀 앞에서", "다 같이", false))
		)
		assertEquals(
			"결단 & 찬송",
			BulletinPresentation.orderLine(WorshipRow("↑ 결단 & 찬송", "말씀 앞에서", "다 같이", false)).label
		)
	}
}
