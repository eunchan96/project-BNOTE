package com.chan.bnote.data.church

/**
 * 폰 화면에 가져올 부분: 예배 순서와 토라&토브(나의 묵상 포함). 나머지(좋은 소식, 봉사위원 등)는 홈페이지 주보에서 본다.
 * 항목이 어느 구역인지는 홈페이지 lib/bulletin-presentation.ts의 규칙을 줄여 옮겼다(웹 앱 presentation.ts와 같다).
 */
object BulletinPresentation {

	private val EXCLUDED_WORSHIP = Regex("봉사위원|섬기는 이들|좋은 소식|기도\\s*인도.*안내|예배 안내")

	/** 예배 순서 표: 제목이 "예배 순서"인 것, 없으면 예배 순서 구역의 첫 표. */
	fun worshipOrderOf(bulletin: Bulletin): BulletinItem.Worship? {
		val worships = bulletin.items
			.filterIsInstance<BulletinItem.Worship>()
			.filter { !EXCLUDED_WORSHIP.containsMatchIn(it.title) }
		return worships.firstOrNull { it.title.trim() == "예배 순서" }
			?: worships.firstOrNull { Regex("예배 순서|하늘보좌").containsMatchIn(it.title) }
	}

	/** 나의 묵상, 토라&토브. */
	fun torahItemsOf(bulletin: Bulletin): List<BulletinItem.Sermon> =
		bulletin.items.filterIsInstance<BulletinItem.Sermon>()
			.filter { Regex("토라|토브|나의 묵상").containsMatchIn(it.title) }

	fun displayTitle(title: String): String = when {
		Regex("나의 묵상").containsMatchIn(title) -> "나의 묵상"
		Regex("^토라\\s*&\\s*토브$").matches(title) -> "토라&토브"
		else -> title
	}

	data class OrderLine(val label: String, val value: String, val sub: String)

	/**
	 * 폰에서는 3열(이름 · 내용 · 맡은 이)을 2열(이름 | 값)로 줄인다.
	 * 기본은 내용이 있으면 이름+내용, 없으면 이름+맡은 이(묵상기도, 좋은 소식, 축도).
	 * 기도 인도는 맡은 이, 말씀 선포는 내용(제목) 아래에 맡은 이를 함께 보여 준다. ↑ 표시는 뺀다.
	 * 넓은 화면은 3열을 그대로 쓰므로 이 함수는 좁은 화면 전용이다.
	 */
	fun orderLine(row: WorshipRow): OrderLine {
		val id = normalizeLabel(row.label)
		val text = row.text.trim()
		val person = row.person.trim()
		val label = row.label.replace(Regex("^\\s*↑\\s*"), "").trim()
		return when (id) {
			"말씀선포" -> OrderLine(label, text, person)
			"기도인도" -> OrderLine(label, person, "")
			else -> OrderLine(label, text.ifEmpty { person }, "")
		}
	}
}
