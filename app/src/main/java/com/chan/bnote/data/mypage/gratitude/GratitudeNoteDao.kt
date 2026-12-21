package com.chan.bnote.data.mypage.gratitude

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update

@Dao
interface GratitudeNoteDao {

	@Insert
	suspend fun insert(note: GratitudeNote): Long

	@Update
	suspend fun update(note: GratitudeNote)

	@Delete
	suspend fun delete(note: GratitudeNote)

	@Query("SELECT * FROM gratitude_notes WHERE id = :id LIMIT 1")
	suspend fun getById(id: Long): GratitudeNote?

	@Query("SELECT * FROM gratitude_notes WHERE date = :dateMillis ORDER BY createdAt DESC")
	suspend fun getByDate(dateMillis: Long): List<GratitudeNote>

	@Query("SELECT * FROM gratitude_notes")
	suspend fun getAll(): List<GratitudeNote>

	/** 감사 항목("✓ ____") 중 하나라도 [keyword]가 들어 있는 노트를 최신 날짜순으로 돌려준다. */
	@Query(
		"""
        SELECT * FROM gratitude_notes
        WHERE id IN (
            SELECT noteId FROM gratitude_entries WHERE text LIKE '%' || :keyword || '%'
        )
        ORDER BY date DESC, createdAt DESC
        """
	)
	suspend fun search(keyword: String): List<GratitudeNote>

	@Query("SELECT DISTINCT date FROM gratitude_notes WHERE date >= :startMillis AND date < :endMillis")
	suspend fun getDatesInRange(startMillis: Long, endMillis: Long): List<Long>

	@Query("DELETE FROM gratitude_notes")
	suspend fun deleteAll()
}