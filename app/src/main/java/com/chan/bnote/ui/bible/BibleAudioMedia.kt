package com.chan.bnote.ui.bible

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationManagerCompat
import com.chan.bnote.MainActivity
import com.chan.bnote.R

/**
 * 성경 음성 재생을 알림바(잠금화면 포함)에 보여주고, 거기서 재생 · 일시정지를 할 수 있게 한다.
 * 시스템 MediaSession(이어폰 · 블루투스 버튼도 받는다)과 미디어 스타일 알림을 쓴다.
 *
 * 재생 자체는 [BibleAudioController]가 하고, 이 클래스는 그 상태를 알림으로 보여주기만 한다.
 */
class BibleAudioMedia(
	private val context: Context,
	private val onPlayRequested: () -> Unit,
	private val onPauseRequested: () -> Unit,
	private val onSeekRequested: (deltaMs: Int) -> Unit
) {

	companion object {
		const val ACTION_TOGGLE = "com.chan.bnote.action.BIBLE_AUDIO_TOGGLE"
		const val ACTION_REWIND = "com.chan.bnote.action.BIBLE_AUDIO_REWIND"
		const val ACTION_FORWARD = "com.chan.bnote.action.BIBLE_AUDIO_FORWARD"

		/** 알림의 << >> 버튼과 이어폰 앞·뒤 버튼이 건너뛰는 시간. */
		const val SKIP_MS = 5000
		private const val CHANNEL_ID = "bnote_bible_audio"
		private const val NOTI_ID = 1004

		/** 앱이 죽은 뒤에 남은 알림을 지운다(알림의 버튼을 눌렀는데 재생기가 없을 때 등). */
		fun cancelNotification(context: Context) {
			NotificationManagerCompat.from(context).cancel(NOTI_ID)
		}
	}

	private var session: MediaSession? = null

	/** [title]을 듣는 중([playing])이거나 멈춰 있는 상태를 알림에 반영한다. */
	fun show(chapterKey: Pair<Int, Int>, title: String, playing: Boolean, positionMs: Long, speed: Float) {
		val mediaSession = session ?: createSession().also { session = it }

		mediaSession.setMetadata(
			MediaMetadata.Builder()
				.putString(MediaMetadata.METADATA_KEY_TITLE, title)
				.putString(MediaMetadata.METADATA_KEY_ARTIST, "성경 음성")
				.build()
		)
		mediaSession.setPlaybackState(
			PlaybackState.Builder()
				.setActions(
					PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
						PlaybackState.ACTION_REWIND or PlaybackState.ACTION_FAST_FORWARD
				)
				// 안드로이드 13 이상은 알림에 단 버튼이 아니라 이 재생 상태의 버튼으로 미디어 컨트롤을 그린다.
				.addCustomAction(
					PlaybackState.CustomAction.Builder(
						ACTION_REWIND, "${SKIP_MS / 1000}초 뒤로", R.drawable.ic_fast_rewind
					).build()
				)
				.addCustomAction(
					PlaybackState.CustomAction.Builder(
						ACTION_FORWARD, "${SKIP_MS / 1000}초 앞으로", R.drawable.ic_fast_forward
					).build()
				)
				.setState(
					if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
					positionMs,
					if (playing) speed else 0f
				)
				.build()
		)
		mediaSession.isActive = true

		if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
		ensureChannel()

		val openIntent = Intent(context, MainActivity::class.java).apply {
			flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
			putExtra(MainActivity.EXTRA_NAVIGATE_BOOK_ID, chapterKey.first)
			putExtra(MainActivity.EXTRA_NAVIGATE_CHAPTER, chapterKey.second)
		}
		val openPending = PendingIntent.getActivity(
			context, NOTI_ID, openIntent,
			PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
		)
		fun actionPending(action: String, requestCode: Int) = PendingIntent.getBroadcast(
			context, requestCode,
			Intent(context, BibleAudioActionReceiver::class.java).setAction(action),
			PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
		)
		val rewindPending = actionPending(ACTION_REWIND, NOTI_ID + 1)
		val togglePending = actionPending(ACTION_TOGGLE, NOTI_ID)
		val forwardPending = actionPending(ACTION_FORWARD, NOTI_ID + 2)

		val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			Notification.Builder(context, CHANNEL_ID)
		} else {
			@Suppress("DEPRECATION")
			Notification.Builder(context)
		}
		val notification = builder
			.setSmallIcon(R.drawable.ic_book_open)
			.setContentTitle(title)
			.setContentText("성경 음성")
			.setContentIntent(openPending)
			.setOngoing(playing)
			.setOnlyAlertOnce(true)
			.setShowWhen(false)
			.setVisibility(Notification.VISIBILITY_PUBLIC)
			.addAction(
				Notification.Action.Builder(
					Icon.createWithResource(context, R.drawable.ic_fast_rewind),
					"${SKIP_MS / 1000}초 뒤로",
					rewindPending
				).build()
			)
			.addAction(
				Notification.Action.Builder(
					Icon.createWithResource(
						context, if (playing) R.drawable.ic_pause else R.drawable.ic_play
					),
					if (playing) "일시정지" else "재생",
					togglePending
				).build()
			)
			.addAction(
				Notification.Action.Builder(
					Icon.createWithResource(context, R.drawable.ic_fast_forward),
					"${SKIP_MS / 1000}초 앞으로",
					forwardPending
				).build()
			)
			.setStyle(
				Notification.MediaStyle()
					.setMediaSession(mediaSession.sessionToken)
					.setShowActionsInCompactView(0, 1, 2)
			)
			.build()

		context.getSystemService(NotificationManager::class.java).notify(NOTI_ID, notification)
	}

	/** 알림을 지우고 세션을 닫는다(재생이 끝났거나 이 기능을 못 쓰게 됐을 때). */
	fun hide() {
		cancelNotification(context)
		session?.let {
			it.isActive = false
			it.release()
		}
		session = null
	}

	private fun createSession(): MediaSession {
		return MediaSession(context, "BNOTE 성경 음성").apply {
			@Suppress("DEPRECATION")
			setFlags(
				MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS
			)
			setCallback(object : MediaSession.Callback() {
				override fun onPlay() = onPlayRequested()
				override fun onPause() = onPauseRequested()
				override fun onRewind() = onSeekRequested(-SKIP_MS)
				override fun onFastForward() = onSeekRequested(SKIP_MS)
				override fun onCustomAction(action: String, extras: Bundle?) {
					when (action) {
						ACTION_REWIND -> onSeekRequested(-SKIP_MS)
						ACTION_FORWARD -> onSeekRequested(SKIP_MS)
					}
				}
			})
		}
	}

	private fun ensureChannel() {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
		val manager = context.getSystemService(NotificationManager::class.java)
		if (manager.getNotificationChannel(CHANNEL_ID) != null) return
		val channel = NotificationChannel(
			CHANNEL_ID, "성경 음성 재생", NotificationManager.IMPORTANCE_LOW
		).apply {
			description = "성경 음성을 들을 때 알림바에서 재생 · 일시정지를 할 수 있어요"
			setShowBadge(false)
		}
		manager.createNotificationChannel(channel)
	}
}

/** 알림의 재생/일시정지 버튼을 눌렀을 때 받는다. */
class BibleAudioActionReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		val action = intent.action
		if (action != BibleAudioMedia.ACTION_TOGGLE &&
			action != BibleAudioMedia.ACTION_REWIND &&
			action != BibleAudioMedia.ACTION_FORWARD
		) return
		val controller = BibleAudioController.active
		if (controller == null) {
			// 앱이 다시 시작돼서 재생기가 없는데 알림만 남은 경우.
			BibleAudioMedia.cancelNotification(context)
			return
		}
		when (action) {
			BibleAudioMedia.ACTION_REWIND -> controller.seekBy(-BibleAudioMedia.SKIP_MS)
			BibleAudioMedia.ACTION_FORWARD -> controller.seekBy(BibleAudioMedia.SKIP_MS)
			else -> controller.toggle()
		}
	}
}
