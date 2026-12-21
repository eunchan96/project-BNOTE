package com.chan.bnote.ui.application.addapplication

import com.chan.bnote.data.application.ApplicationBibleRef
import org.json.JSONArray
import org.json.JSONObject

/** 적용 작성 화면에서 쓰던 내용(초안)의 JSON 변환. 저장은 [com.chan.bnote.data.draft.DraftStore]가 한다. */
data class ApplicationDraft(
	val title: String,
	/** 묵상 · 기도 · 적용 칸(서식 포함, RichTextUtils.toStorageString 형식). */
	val meditation: String,
	val prayer: String,
	val obedience: String,
	val dateMillis: Long,
	val categoryId: Long?,
	val refs: List<ApplicationBibleRef>,
	val sermonIds: List<Long>
) {
	fun toJson(): JSONObject = JSONObject().apply {
		put("title", title)
		put("meditation", meditation)
		put("prayer", prayer)
		put("obedience", obedience)
		put("dateMillis", dateMillis)
		categoryId?.let { put("categoryId", it) }
		put("refs", JSONArray().also { array ->
			refs.forEach { r ->
				array.put(JSONObject().apply {
					put("sb", r.startBookId); put("sc", r.startChapter); put("sv", r.startVerse)
					put("eb", r.endBookId); put("ec", r.endChapter); put("ev", r.endVerse)
					put("co", r.isChapterOnly)
				})
			}
		})
		put("sermons", JSONArray(sermonIds))
	}

	companion object {
		fun fromJson(json: JSONObject): ApplicationDraft {
			val refs = json.optJSONArray("refs")?.let { array ->
				(0 until array.length()).map { i ->
					val o = array.getJSONObject(i)
					ApplicationBibleRef(
						applicationId = 0,
						startBookId = o.getInt("sb"), startChapter = o.getInt("sc"), startVerse = o.getInt("sv"),
						endBookId = o.getInt("eb"), endChapter = o.getInt("ec"), endVerse = o.getInt("ev"),
						isChapterOnly = o.optBoolean("co", false)
					)
				}
			}.orEmpty()
			val sermonIds = json.optJSONArray("sermons")?.let { array ->
				(0 until array.length()).map { array.getLong(it) }
			}.orEmpty()
			return ApplicationDraft(
				title = json.optString("title"),
				meditation = json.optString("meditation"),
				prayer = json.optString("prayer"),
				obedience = json.optString("obedience"),
				dateMillis = json.optLong("dateMillis"),
				categoryId = if (json.has("categoryId")) json.getLong("categoryId") else null,
				refs = refs,
				sermonIds = sermonIds
			)
		}
	}
}
