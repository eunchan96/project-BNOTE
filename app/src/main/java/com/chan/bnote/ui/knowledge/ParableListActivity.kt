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
import com.chan.bnote.data.knowledge.ParableOrMiracle
import com.chan.bnote.data.knowledge.ParableRepository
import kotlinx.coroutines.launch

class ParableListActivity : AppCompatActivity() {

	private val typeOrder = listOf("비유", "이적")

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		setContentView(R.layout.activity_parable_list)

		ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.parable_list_root)) { v, insets ->
			val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
			v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
			insets
		}

		findViewById<TextView>(R.id.text_top_bar_title).text = "예수님의 비유와 이적"
		findViewById<ImageView>(R.id.btn_top_bar_back).setOnClickListener { finish() }

		lifecycleScope.launch {
			val items = ParableRepository.getAll(applicationContext)
			renderList(items)
		}
	}

	private fun renderList(items: List<ParableOrMiracle>) {
		val container = findViewById<LinearLayout>(R.id.container_list)
		container.removeAllViews()

		val grouped = items.groupBy { it.type }
		val ordered = typeOrder.filter { grouped.containsKey(it) } +
				grouped.keys.filter { it !in typeOrder }

		for (group in ordered) {
			CardRows.addSectionTitle(container, group)
			val card = CardRows.addCard(container)
			grouped[group]?.forEach { entry ->
				CardRows.addRow(card, entry.title, entry.summary) {
					startActivity(ParableDetailActivity.createIntent(this, entry.id))
				}
			}
		}
	}
}
