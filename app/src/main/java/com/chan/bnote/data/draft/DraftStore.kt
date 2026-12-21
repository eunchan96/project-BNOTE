package com.chan.bnote.data.draft

import android.content.Context
import org.json.JSONObject

/**
 * 쓰던 글(초안). 설교 · 적용 · 감사 노트 작성 화면은 화면을 벗어날 때(앱 전환, 홈 버튼, 앱이 꺼질 수 있는 때) 지금 쓴
 * 내용을 여기에 남기고, 원본 기록은 "저장"을 눌러야 바뀐다. 앱 안 SharedPreferences("drafts")에 두며 백업에는 들어가지 않고,
 * 백업을 불러오면 모두 지운다(불러온 기록과 어긋나기 때문).
 *
 * 한 초안의 모양(JSON): 각 화면이 정한 내용 + 공통으로 `base`(쓰기 시작할 때의 원본 표시, 새 글은 "new"),
 * `savedAt`(저장한 시각). 원본이 그사이 바뀌었으면(base가 다르면) 그 초안은 버린다.
 */
object DraftStore {

	private const val PREFS = "drafts"
	private const val KEY_BASE = "base"
	private const val KEY_SAVED_AT = "savedAt"

	/** 새 글 초안의 base 값. */
	const val BASE_NEW = "new"

	class Entry(val key: String, val savedAt: Long, val json: JSONObject)

	private fun prefs(context: Context) =
		context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

	/** 설교 초안의 열쇠. id가 없으면 새 글. */
	fun sermonKey(sermonId: Long?): String = "sermon:${sermonId ?: "new"}"

	fun write(context: Context, key: String, base: String, content: JSONObject) {
		content.put(KEY_BASE, base)
		content.put(KEY_SAVED_AT, System.currentTimeMillis())
		// 앱이 곧 꺼질 수 있는 순간에 부르므로 commit()으로 바로 디스크에 쓴다.
		prefs(context).edit().putString(key, content.toString()).commit()
	}

	/** 원본이 같을 때(base 일치)만 돌려준다. 낡은 초안은 지운다. */
	fun read(context: Context, key: String, base: String): JSONObject? {
		val raw = prefs(context).getString(key, null) ?: return null
		val json = try {
			JSONObject(raw)
		} catch (e: Exception) {
			delete(context, key)
			return null
		}
		if (json.optString(KEY_BASE) != base) {
			delete(context, key)
			return null
		}
		return json
	}

	fun delete(context: Context, key: String) {
		prefs(context).edit().remove(key).apply()
	}

	fun deleteAll(context: Context) {
		prefs(context).edit().clear().apply()
	}

	/** 열쇠가 [prefix]로 시작하는 초안들, 최근 것부터. */
	fun list(context: Context, prefix: String): List<Entry> =
		prefs(context).all.mapNotNull { (key, value) ->
			if (!key.startsWith(prefix) || value !is String) return@mapNotNull null
			try {
				val json = JSONObject(value)
				Entry(key, json.optLong(KEY_SAVED_AT), json)
			} catch (e: Exception) {
				null
			}
		}.sortedByDescending { it.savedAt }
}
