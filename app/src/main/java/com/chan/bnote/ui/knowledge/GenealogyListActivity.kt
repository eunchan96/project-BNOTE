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
import com.chan.bnote.data.knowledge.GenealogyChart
import com.chan.bnote.data.knowledge.GenealogyRepository
import kotlinx.coroutines.launch

class GenealogyListActivity : AppCompatActivity() {

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		setContentView(R.layout.activity_genealogy_list)

		ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.genealogy_list_root)) { v, insets ->
			val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
			v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
			insets
		}

		findViewById<TextView>(R.id.text_top_bar_title).text = "족보"
		findViewById<ImageView>(R.id.btn_top_bar_back).setOnClickListener { finish() }

		lifecycleScope.launch {
			val charts = GenealogyRepository.getAll(applicationContext)
			renderList(charts)
		}
	}

	private fun renderList(charts: List<GenealogyChart>) {
		val container = findViewById<LinearLayout>(R.id.container_list)
		container.removeAllViews()
		val card = CardRows.addCard(container, topDp = 16)
		for (chart in charts) {
			CardRows.addRow(card, chart.title, "${chart.entries.size}명") {
				startActivity(GenealogyDetailActivity.createIntent(this, chart.id))
			}
		}
	}
}
