package com.chan.bnote.data.church

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 교회 주보 가져오기와 저장(웹 앱 store.ts와 같다). 홈페이지 API(`https://towbchurch.com/api/bulletins`)는 로그인 없이
 * 읽을 수 있고, 안드로이드는 프록시가 필요 없다.
 *
 * - 저장: 최신 목록과, 열어 본 최근 [KEEP_COUNT]편의 내용(오프라인에서도 보이게). 공지(NoticeRepository)처럼 별도
 *   SharedPreferences("church_bulletins")에 두어 데이터 내보내기(백업)에는 들어가지 않는다. 교회 이름을 바꾸거나
 *   지워도 지우지 않는다(다시 연동하면 바로 보인다).
 * - 인터넷이 안 되면 null을 돌려주고 저장해 둔 것을 그대로 둔다.
 */
object BulletinStore {

	private const val API = "https://towbchurch.com/api/bulletins"
	private const val PREFS = "church_bulletins"
	private const val KEY_LIST = "list"
	private const val KEY_BULLETINS = "bulletins"
	private const val TIMEOUT_MS = 8000
	const val KEEP_COUNT = 10

	private fun prefs(context: Context) =
		context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

	private fun getJson(query: String): JSONObject {
		val connection = (URL(API + query).openConnection() as HttpURLConnection).apply {
			connectTimeout = TIMEOUT_MS
			readTimeout = TIMEOUT_MS
			requestMethod = "GET"
			useCaches = false
			setRequestProperty("Accept", "application/json")
		}
		try {
			if (connection.responseCode !in 200..299) error("주보 ${connection.responseCode}")
			return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
		} finally {
			connection.disconnect()
		}
	}

	/** 저장해 둔 목록(오프라인에서도 보이게). */
	fun getSavedList(context: Context): BulletinList {
		val raw = prefs(context).getString(KEY_LIST, null) ?: return BulletinList(emptyList(), null)
		return try {
			BulletinParser.parseList(JSONObject(raw))
		} catch (e: Exception) {
			BulletinList(emptyList(), null)
		}
	}

	/** 최신 목록을 받아 저장한다. 실패하면 null을 돌려주고 저장해 둔 것을 그대로 둔다. */
	suspend fun refreshList(context: Context): BulletinList? = withContext(Dispatchers.IO) {
		try {
			val json = getJson("")
			val list = BulletinParser.parseList(json)
			prefs(context).edit().putString(KEY_LIST, json.toString()).apply()
			list
		} catch (e: Exception) {
			null
		}
	}

	/** 더 보기: [cursor](날짜)보다 앞선 주보. 저장 목록에는 이어 붙이지 않고 화면에서만 쓴다. */
	suspend fun fetchOlder(cursor: String): BulletinList? = withContext(Dispatchers.IO) {
		try {
			BulletinParser.parseList(getJson("?before=" + URLEncoder.encode(cursor, "UTF-8")))
		} catch (e: Exception) {
			null
		}
	}

	private fun savedRaw(context: Context): List<JSONObject> {
		val raw = prefs(context).getString(KEY_BULLETINS, null) ?: return emptyList()
		return try {
			val array = JSONArray(raw)
			(0 until array.length()).mapNotNull { array.optJSONObject(it) }
		} catch (e: Exception) {
			emptyList()
		}
	}

	fun getSavedBulletin(context: Context, id: String): Bulletin? =
		savedRaw(context).firstOrNull { it.optString("id") == id }?.let(BulletinParser::parseBulletin)

	/** 한 편을 받아 최근 [KEEP_COUNT]편만 남기고 저장한다. 실패하면 null. */
	suspend fun fetchBulletin(context: Context, id: String): Bulletin? = withContext(Dispatchers.IO) {
		try {
			val json = getJson("?id=" + URLEncoder.encode(id, "UTF-8"))
			val bulletin = BulletinParser.parseBulletin(json) ?: return@withContext null
			val next = (listOf(json) + savedRaw(context).filter { it.optString("id") != bulletin.id })
				.sortedByDescending { it.optString("service_date") }
				.take(KEEP_COUNT)
			prefs(context).edit().putString(KEY_BULLETINS, JSONArray(next).toString()).apply()
			bulletin
		} catch (e: Exception) {
			null
		}
	}
}
