package com.chan.bnote.data.mypage.memorization

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface VerseMemorizationProgressDao {

	@Query("SELECT * FROM verse_memorization_progress WHERE verseRefId = :verseRefId LIMIT 1")
	suspend fun getByRefId(verseRefId: Long): VerseMemorizationProgress?

	@Query("SELECT * FROM verse_memorization_progress")
	suspend fun getAll(): List<VerseMemorizationProgress>

	@Query("DELETE FROM verse_memorization_progress")
	suspend fun deleteAll()

	/** 암송 구절 하나를 지울 때 그 구절의 연습 기록도 같이 지운다(외래 키가 없어서 직접 지워야 한다). */
	@Query("DELETE FROM verse_memorization_progress WHERE verseRefId = :verseId")
	suspend fun deleteByVerseId(verseId: Long)

	/** 그룹을 지울 때 그 그룹 구절들의 연습 기록을 지운다. 구절을 먼저 지우면 id를 못 찾으니 구절보다 먼저 부른다. */
	@Query(
		"DELETE FROM verse_memorization_progress WHERE verseRefId IN " +
			"(SELECT id FROM memorization_verses WHERE groupId = :groupId)"
	)
	suspend fun deleteByGroupId(groupId: Long)

	@Insert(onConflict = OnConflictStrategy.REPLACE)
	suspend fun upsert(progress: VerseMemorizationProgress)
}