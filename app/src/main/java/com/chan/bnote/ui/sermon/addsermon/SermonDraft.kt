package com.chan.bnote.ui.sermon.addsermon

import com.chan.bnote.data.sermon.SermonBibleRef
import org.json.JSONArray
import org.json.JSONObject

/** 설교 작성 화면에서 쓰던 내용(초안)의 JSON 변환. 저장은 [com.chan.bnote.data.draft.DraftStore]가 한다. */
data class SermonDraft(
	val title: String,
	/** 서식이 들어간 메모(RichTextUtils.toStorageString 형식). */
	val memo: String,
	val link: String,
	val dateMillis: Long,
	val categoryId: Long?,
	val preacherId: Long?,
	val refs: List<SermonBibleRef>,
	val photoPaths: List<String>
) {
	fun toJson(): JSONObject = JSONObject().apply {
		put("title", title)
		put("memo", memo)
		put("link", link)
		put("dateMillis", dateMillis)
		categoryId?.let { put("categoryId", it) }
		preacherId?.let { put("preacherId", it) }
		put("refs", JSONArray().also { array ->
			refs.forEach { r ->
				array.put(JSONObject().apply {
					put("sb", r.startBookId); put("sc", r.startChapter); put("sv", r.startVerse)
					put("eb", r.endBookId); put("ec", r.endChapter); put("ev", r.endVerse)
				})
			}
		})
		put("photos", JSONArray(photoPaths))
	}

	companion object {
		fun fromJson(json: JSONObject): SermonDraft {
			val refs = json.optJSONArray("refs")?.let { array ->
				(0 until array.length()).map { i ->
					val o = array.getJSONObject(i)
					SermonBibleRef(
						sermonId = 0,
						startBookId = o.getInt("sb"), startChapter = o.getInt("sc"), startVerse = o.getInt("sv"),
						endBookId = o.getInt("eb"), endChapter = o.getInt("ec"), endVerse = o.getInt("ev")
					)
				}
			}.orEmpty()
			val photos = json.optJSONArray("photos")?.let { array ->
				(0 until array.length()).map { array.getString(it) }
			}.orEmpty()
			return SermonDraft(
				title = json.optString("title"),
				memo = json.optString("memo"),
				link = json.optString("link"),
				dateMillis = json.optLong("dateMillis"),
				categoryId = if (json.has("categoryId")) json.getLong("categoryId") else null,
				preacherId = if (json.has("preacherId")) json.getLong("preacherId") else null,
				refs = refs,
				photoPaths = photos
			)
		}
	}
}
