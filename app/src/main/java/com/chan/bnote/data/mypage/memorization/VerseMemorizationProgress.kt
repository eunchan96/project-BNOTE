package com.chan.bnote.data.mypage.memorization

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 암송 구절([com.chan.bnote.data.mypage.memorization.MemorizationVerse]) 하나에 대한 연습 진행 상태.
 * [verseRefId]는 이름과 달리 암송 구절의 id다(MemorizationPracticeActivity가 구절 id를 넣는다). 백업 파일의 키 이름이
 * verseRefId라서 호환을 위해 이름은 그대로 둔다. 외래 키가 없으므로 구절 · 그룹을 지울 때 이 기록도 직접 지워야 한다.
 */
@Entity(
	tableName = "verse_memorization_progress",
	indices = [Index(value = ["verseRefId"], unique = true)]
)
data class VerseMemorizationProgress(
	@PrimaryKey(autoGenerate = true)
	val id: Long = 0,
	val verseRefId: Long,
	val reviewCount: Int = 0,
	val lastReviewedAt: Long? = null,
	val isMastered: Boolean = false
)