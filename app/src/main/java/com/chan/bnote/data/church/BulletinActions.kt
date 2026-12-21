package com.chan.bnote.data.church

import android.content.Context
import com.chan.bnote.data.AppSettings
import com.chan.bnote.data.BibleDatabase
import com.chan.bnote.data.DateUtils
import com.chan.bnote.data.mypage.memorization.MemorizationVerse
import com.chan.bnote.data.sermon.SermonBibleRef
import com.chan.bnote.data.sermon.preacher.Preacher
import java.util.Calendar

/** 주보에서 설교를 추가하거나 암송에 넣는 동작(웹 앱 actions.ts와 같다). */
object BulletinActions {

	private const val SUNDAY_CATEGORY = "주일 낮예배"
	private fun squash(s: String) = s.replace(Regex("\\s+"), "")

	/** "말씀 선포" 줄에 설교 추가를 보일 수 있나(제목이 있어야 한다). */
	fun sermonTitleOf(bulletin: Bulletin): String = findWorshipRow(bulletin, "말씀 선포")?.text?.trim().orEmpty()

	/** 설교 작성 화면을 미리 채울 값들. */
	data class SermonPrefill(
		val dateMillis: Long,
		val title: String,
		val preacherId: Long?,
		val categoryId: Long?,
		val ref: SermonBibleRef?
	)

	/** 끝 절이 비어 있으면(장만 적힌 표기) 그 장의 마지막 절로 채운다. */
	private suspend fun resolveEnd(
		context: Context,
		range: BulletinReferences.ScriptureRange,
		translation: String
	): Int {
		range.endVerse?.let { return it }
		val db = BibleDatabase.getInstance(context.applicationContext)
		return db.bibleDao().getVerses(translation, range.bookId, range.endChapter).maxOfOrNull { it.verse } ?: 1
	}

	/**
	 * 설교 작성 화면을 미리 채울 값을 만든다. 설교자는 같은 이름(공백 무시)이 있으면 고르고 없으면 새로 만든다.
	 * 주일이면 "주일 낮예배" 카테고리를 고르고, 다른 요일은 비워 둔다.
	 */
	suspend fun buildSermonPrefill(context: Context, bulletin: Bulletin): SermonPrefill {
		val db = BibleDatabase.getInstance(context.applicationContext)

		val person = findWorshipRow(bulletin, "말씀 선포")?.person?.trim().orEmpty()
		var preacherId: Long? = null
		if (person.isNotEmpty()) {
			val preachers = db.preacherDao().getAll()
			preacherId = preachers.firstOrNull { squash(it.name) == squash(person) }?.id
				?: db.preacherDao().insert(Preacher(name = person, sortOrder = preachers.size))
		}

		val categoryId = if (isSunday(bulletin.serviceDate)) {
			db.sermonCategoryDao().getAll().firstOrNull { it.name == SUNDAY_CATEGORY }?.id
		} else null

		val range = BulletinReferences.parseScriptureRange(findWorshipRow(bulletin, "성경봉독")?.text.orEmpty())
		val ref = range?.let {
			val endVerse = try {
				resolveEnd(context, it, AppSettings.getPrimaryTranslation(context))
			} catch (e: Exception) {
				1
			}
			SermonBibleRef(
				sermonId = 0,
				startBookId = it.bookId, startChapter = it.startChapter, startVerse = it.startVerse,
				endBookId = it.bookId, endChapter = it.endChapter, endVerse = endVerse
			)
		}

		val (y, m, d) = bulletin.serviceDate.split("-").map { it.toInt() }
		val millis = DateUtils.normalizeToDayStart(
			Calendar.getInstance().apply { clear(); set(y, m - 1, d) }.timeInMillis
		)
		return SermonPrefill(millis, sermonTitleOf(bulletin), preacherId, categoryId, ref)
	}

	/** 암송 그룹에 넣는다. 이미 있으면 null, 넣었으면 새 구절 id. */
	suspend fun addScriptureToMemorization(
		context: Context,
		groupId: Long,
		range: BulletinReferences.ScriptureRange
	): Long? {
		val db = BibleDatabase.getInstance(context.applicationContext)
		val translation = AppSettings.getPrimaryTranslation(context)
		val endVerse = resolveEnd(context, range, translation)

		val exists = db.memorizationVerseDao().existsCount(
			range.bookId, range.startChapter, range.startVerse, range.bookId, range.startChapter, endVerse
		) > 0
		if (exists) return null

		val verseText = db.bibleDao().getVerses(translation, range.bookId, range.startChapter)
			.filter { it.verse in range.startVerse..endVerse }
			.sortedBy { it.verse }
			.joinToString("\n") { if (!it.text2.isNullOrBlank()) "${it.text} ${it.text2}" else it.text }
		return db.memorizationVerseDao().insert(
			MemorizationVerse(
				groupId = groupId,
				startBookId = range.bookId, startChapter = range.startChapter, startVerse = range.startVerse,
				endBookId = range.bookId, endChapter = range.startChapter, endVerse = endVerse,
				verseText = verseText
			)
		)
	}
}
