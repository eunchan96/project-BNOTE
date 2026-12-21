package com.chan.bnote.data.church

import com.chan.bnote.data.church.BulletinReferences.ScriptureRange
import com.chan.bnote.data.church.BulletinReferences.ScriptureRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 웹 앱 references.test.ts · actions.test.ts의 본문 읽기 시험을 그대로 옮긴 것(두 앱의 읽기 규칙이 어긋나지 않게). */
class BulletinReferencesTest {

	@Test
	fun parseScripture_꼬리표와_절_범위가_있어도_시작_장_절을_읽는다() {
		assertEquals(ScriptureRef(15, 10, 1), BulletinReferences.parseScripture("에스라 10:1~15 (구약 724쪽)"))
		assertEquals(ScriptureRef(15, 10, 1), BulletinReferences.parseScripture("에스라 10:1"))
		assertEquals(ScriptureRef(15, 10, 1), BulletinReferences.parseScripture("에스라 10:1~11:5"))
	}

	@Test
	fun parseScripture_장만_있는_표기와_시편의_편() {
		assertEquals(ScriptureRef(15, 8), BulletinReferences.parseScripture("에스라 8장"))
		assertEquals(ScriptureRef(19, 23), BulletinReferences.parseScripture("시편 23편"))
	}

	@Test
	fun parseScripture_약어와_긴_이름을_구분한다() {
		assertEquals(ScriptureRef(43, 3, 16), BulletinReferences.parseScripture("요 3:16"))
		assertEquals(ScriptureRef(62, 1, 9), BulletinReferences.parseScripture("요한일서 1:9"))
		assertEquals(ScriptureRef(9, 3, 10), BulletinReferences.parseScripture("삼상 3:10"))
	}

	@Test
	fun parseScripture_못_읽는_글과_없는_장은_null() {
		assertNull(BulletinReferences.parseScripture("아직도 소망이 있나니"))
		assertNull(BulletinReferences.parseScripture("에스라 99:1"))
		assertNull(BulletinReferences.parseScripture(""))
	}

	@Test
	fun parseHymnNumbers_찬송_줄의_장을_모두_읽는다() {
		assertEquals(listOf(114), BulletinReferences.parseHymnNumbers("찬송", "114장"))
		assertEquals(listOf(305, 306), BulletinReferences.parseHymnNumbers("↑ 결단 & 찬송", "새찬송가 305장, 306장"))
		assertEquals(listOf(7), BulletinReferences.parseHymnNumbers("찬송", "7 장"))
	}

	@Test
	fun parseHymnNumbers_번호가_없거나_찬송_줄이_아니면_없다() {
		assertEquals(emptyList<Int>(), BulletinReferences.parseHymnNumbers("↑ 찬송", "주님 큰 영광"))
		assertEquals(emptyList<Int>(), BulletinReferences.parseHymnNumbers("성경봉독", "에스라 10장"))
		assertEquals(emptyList<Int>(), BulletinReferences.parseHymnNumbers("찬송", "999장"))
	}

	@Test
	fun parseScriptureRange_절_범위_여러_장_한_절_장_전체() {
		assertEquals(
			ScriptureRange(15, 10, 1, 10, 15),
			BulletinReferences.parseScriptureRange("에스라 10:1~15 (구약 724쪽)")
		)
		val multi = BulletinReferences.parseScriptureRange("에스라 9:1~10:5")!!
		assertEquals(10, multi.endChapter)
		assertEquals(5, multi.endVerse)
		val single = BulletinReferences.parseScriptureRange("에스라 10:4")!!
		assertEquals(4, single.startVerse)
		assertEquals(4, single.endVerse)
		assertEquals(ScriptureRange(15, 8, 1, 8, null), BulletinReferences.parseScriptureRange("에스라 8장"))
	}

	@Test
	fun parseScriptureRange_거꾸로_된_범위는_null() {
		assertNull(BulletinReferences.parseScriptureRange("에스라 10:9~3"))
	}

	@Test
	fun memorizableRange_한_장_안만() {
		assertNotNull(BulletinReferences.memorizableRange("에스라 10:4"))
		assertNull(BulletinReferences.memorizableRange("에스라 9:1~10:5"))
		assertNull(BulletinReferences.memorizableRange("아무 글"))
	}
}
