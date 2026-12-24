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
import com.chan.bnote.data.knowledge.TopicalVerseGroup
import com.chan.bnote.data.knowledge.TopicalVerseRepository
import kotlinx.coroutines.launch

class TopicListActivity : AppCompatActivity() {

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		setContentView(R.layout.activity_topic_list)

		ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.topic_list_root)) { v, insets ->
			val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
			v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
			insets
		}

		findViewById<TextView>(R.id.text_top_bar_title).text = "상황에 따라 찾는 말씀"
		findViewById<ImageView>(R.id.btn_top_bar_back).setOnClickListener { finish() }

		lifecycleScope.launch {
			val topics = TopicalVerseRepository.getAll(applicationContext)
			renderList(topics)
		}
	}

	private fun renderList(topics: List<TopicalVerseGroup>) {
		val container = findViewById<LinearLayout>(R.id.container_list)
		container.removeAllViews()
		val card = CardRows.addCard(container, topDp = 16)
		for (topic in topics) {
			CardRows.addRow(card, topic.title) {
				startActivity(TopicDetailActivity.createIntent(this, topic.id))
			}
		}
	}
}
