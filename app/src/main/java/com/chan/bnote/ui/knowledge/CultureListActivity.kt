package com.chan.bnote.ui.knowledge

import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.chan.bnote.R
import com.chan.bnote.ui.common.CardRows
import com.chan.bnote.data.knowledge.CultureRepository
import com.chan.bnote.data.knowledge.CultureTopic
import kotlinx.coroutines.launch

class CultureListActivity : AppCompatActivity() {

	// 목록에서 이 순서대로 카테고리 섹션을 보여준다.
	private val categoryOrder = listOf("가정", "신앙생활", "일상생활", "경제생활", "정치/사회")

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		setContentView(R.layout.activity_culture_list)

		ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.culture_list_root)) { v, insets ->
			val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
			v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
			insets
		}

		findViewById<TextView>(R.id.text_top_bar_title).text = "당시 문화"
		findViewById<ImageView>(R.id.btn_top_bar_back).setOnClickListener { finish() }

		lifecycleScope.launch {
			val topics = CultureRepository.getAll(applicationContext)
			renderList(topics)
		}
	}

	private fun renderList(topics: List<CultureTopic>) {
		val container = findViewById<LinearLayout>(R.id.container_list)
		container.removeAllViews()

		val grouped = topics.groupBy { it.category }
		val ordered = categoryOrder.filter { grouped.containsKey(it) } +
				grouped.keys.filter { it !in categoryOrder }

		for (group in ordered) {
			CardRows.addSectionTitle(container, group)
			val card = CardRows.addCard(container)
			grouped[group]?.forEach { entry ->
				CardRows.addRow(card, entry.title, entry.summary) {
					startActivity(CultureDetailActivity.createIntent(this, entry.id))
				}
			}
		}
	}
}
