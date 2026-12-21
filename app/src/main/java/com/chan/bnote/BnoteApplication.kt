package com.chan.bnote

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.appcompat.app.AppCompatDelegate
import com.chan.bnote.data.AppSettings
import com.chan.bnote.data.CrashLogger
import com.chan.bnote.widget.WidgetUpdater

class BnoteApplication : Application() {

	// 화면에 보이는(started) 액티비티 수. 0이 되면 앱 전체가 화면에서 사라진 것(홈으로 나감 등)이다.
	private var startedActivityCount = 0

	override fun onCreate() {
		super.onCreate()
		CrashLogger.install(this)
		// 다크모드는 어떤 화면보다도 먼저 정해져야 한다.
		AppCompatDelegate.setDefaultNightMode(
			if (AppSettings.isDarkMode(this)) AppCompatDelegate.MODE_NIGHT_YES
			else AppCompatDelegate.MODE_NIGHT_NO
		)
		refreshWidgetsWhenAppGoesBackground()
		// 태블릿 같은 넓은 화면에서 내용 폭을 제한해 가운데에 둔다.
		com.chan.bnote.ui.common.MaxContentWidth.install(this)
		// 하루 한 번 백그라운드에서 새 버전을 확인해 알림을 보낸다(이미 예약돼 있으면 그대로 둔다).
		com.chan.bnote.data.update.UpdateCheckWorker.schedule(this)
		// 알림 채널은 만들어져야 핸드폰 설정의 알림 목록에 보인다. 알림을 아직 한 번도 안 보냈어도
		// 사용자가 미리 켜고 끌 수 있도록 앱이 시작될 때 두 채널을 만들어 둔다(이미 있으면 그대로).
		com.chan.bnote.notification.NotificationHelper.ensureChannel(this)
		com.chan.bnote.notification.NotificationHelper.ensureUpdateChannel(this)
	}

	/**
	 * 앱 안에서 바뀐 것(암송 구절 추가/삭제, 데이터 불러오기, 첫 실행 뒤 성경 데이터 준비 등)이
	 * 홈 화면 위젯에 반영되도록, 앱이 화면에서 사라지는 순간 위젯을 한 번 다시 그린다. 암송 구절을 고치는
	 * 곳이 여러 화면이라 각각에서 위젯을 부르는 대신 여기서 한 번에 처리한다.
	 */
	private fun refreshWidgetsWhenAppGoesBackground() {
		registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
			override fun onActivityStarted(activity: Activity) {
				startedActivityCount++
			}

			override fun onActivityStopped(activity: Activity) {
				startedActivityCount--
				// 화면 회전·다크모드 전환처럼 액티비티가 다시 만들어지는 중일 땐 건너뛴다.
				if (startedActivityCount == 0 && !activity.isChangingConfigurations) {
					WidgetUpdater.requestUpdateAll(applicationContext)
				}
			}

			override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
			override fun onActivityResumed(activity: Activity) {}
			override fun onActivityPaused(activity: Activity) {}
			override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
			override fun onActivityDestroyed(activity: Activity) {}
		})
	}
}