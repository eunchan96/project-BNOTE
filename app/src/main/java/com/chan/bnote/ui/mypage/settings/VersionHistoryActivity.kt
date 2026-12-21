package com.chan.bnote.ui.mypage.settings

import android.graphics.Typeface
import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.chan.bnote.R
import com.chan.bnote.ui.common.ListRows
import com.chan.bnote.ui.common.ListText

class VersionHistoryActivity : AppCompatActivity() {

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		setContentView(R.layout.activity_version_history)

		ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.version_history_root)) { v, insets ->
			val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
			v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
			insets
		}

		findViewById<TextView>(R.id.text_top_bar_title).text = "업데이트 내역"
		findViewById<ImageView>(R.id.btn_top_bar_back).setOnClickListener { finish() }

		val container = findViewById<LinearLayout>(R.id.container_version_history)
		val reversed = VersionHistory.entries.reversed()
		for ((index, entry) in reversed.withIndex()) {
			// 최신 버전(맨 위)만 기본으로 펼쳐두고, 나머지는 접어둔다.
			addEntry(container, entry, isNotFirst = index != 0, initiallyExpanded = index == 0)
		}
	}

	private fun addEntry(
		container: LinearLayout,
		entry: VersionHistory.Entry,
		isNotFirst: Boolean,
		initiallyExpanded: Boolean
	) {
		// 버전마다 둥근 카드로 묶는다(PWA와 같은 모양). 첫 카드만 위 여백을 더 준다.
		val block = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			background = ContextCompat.getDrawable(this@VersionHistoryActivity, R.drawable.bg_settings_card)
			clipToOutline = true
			layoutParams = LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.MATCH_PARENT,
				LinearLayout.LayoutParams.WRAP_CONTENT
			).apply {
				setMargins(dp(16), if (isNotFirst) dp(12) else dp(16), dp(16), 0)
			}
		}

		var isExpanded = initiallyExpanded

		val header = LinearLayout(this).apply {
			orientation = LinearLayout.HORIZONTAL
			gravity = android.view.Gravity.CENTER_VERTICAL
			setPadding(dp(16), dp(16), dp(16), dp(16))
			isClickable = true
			isFocusable = true
			background = ListRows.rippleBackground(this@VersionHistoryActivity)
		}

		val versionView = TextView(this).apply {
			text = "v${entry.version}"
			textSize = 16f
			setTypeface(typeface, Typeface.BOLD)
			setTextColor(ContextCompat.getColor(this@VersionHistoryActivity, R.color.brown_text))
			layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
		}
		// 부록 펼침 아이콘과 똑같은 방식: 접혀있으면 ∨(0도), 펼쳐지면 ∧(180도)로 회전한다.
		val arrowView = ImageView(this).apply {
			setImageResource(R.drawable.ic_chevron_down)
			imageTintList =
				ContextCompat.getColorStateList(this@VersionHistoryActivity, R.color.text_hint)
			layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
			rotation = if (isExpanded) 180f else 0f
		}
		header.addView(versionView)
		header.addView(arrowView)

		val changesContainer = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(dp(16), 0, dp(16), dp(16))
			visibility = if (isExpanded) android.view.View.VISIBLE else android.view.View.GONE
		}
		for (change in entry.changes) {
			val changeView = TextView(this).apply {
				textSize = 14f
				setTextColor(
					ContextCompat.getColor(
						this@VersionHistoryActivity,
						R.color.text_primary
					)
				)
				setPadding(0, dp(6), 0, 0)
				setLineSpacing(dp(2).toFloat(), 1f)
			}
			// "・ " 뒤로 줄이 넘어가도 둘째 줄부터 글자 시작 위치에 맞춰 들여쓰고, 불릿 점은 조금 크게 그린다
			// (알림 상세와 같은 ListText). textSize를 먼저 정한 뒤라야 "・ "의 실제 폭을 정확히 잴 수 있다.
			changeView.text = ListText.style("・ $change", changeView)
			changesContainer.addView(changeView)
		}

		header.setOnClickListener {
			isExpanded = !isExpanded
			changesContainer.visibility =
				if (isExpanded) android.view.View.VISIBLE else android.view.View.GONE
			arrowView.animate().rotation(if (isExpanded) 180f else 0f).setDuration(150).start()
		}

		block.addView(header)
		block.addView(changesContainer)
		container.addView(block)
	}

	private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}