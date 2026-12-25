package com.chan.bnote.ui.knowledge

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.chan.bnote.R
import com.chan.bnote.ui.common.CardRows
import com.chan.bnote.data.knowledge.BibleUnit
import com.chan.bnote.data.knowledge.UnitRepository
import kotlinx.coroutines.launch

/** UnitListActivity(카테고리 허브)에서 카테고리 하나를 골랐을 때 그 카테고리의 단위들을 보여주는
 * 화면. 두 단계로 소제목을 붙인다.
 *
 * 1) 구약/신약 — 같은 이름의 단위라도 시대에 따라 크기가 달라지는 경우가 많아서(예: 규빗이
 *    구약엔 약 46cm, 신약엔 약 55cm), keyBookId를 기준으로 구약(1~39권)/신약(40~66권)을 나눈다.
 * 2) subcategory — "부피"의 액체/마른 곡물, "화폐"의 은화/동전/주조화폐/무게 단위, "거리·길이"의
 *    거리/길이처럼 카테고리 안에 더 세분화된 갈래가 있으면 그 안에서 한 번 더 나눈다.
 *
 * 두 경우 다, 실제로 나뉠 값이 두 가지 이상 있을 때만 소제목을 보여준다 — 한쪽뿐이면 굳이
 * 나눌 필요가 없어서 소제목 없이 바로 목록만 나온다. */
class UnitCategoryListActivity : AppCompatActivity() {

	companion object {
		private const val EXTRA_CATEGORY = "extra_category"
		private const val OLD_TESTAMENT_LAST_BOOK_ID = 39

		// 소제목이 붙을 때 화면에 보여줄 순서(원본 자료의 순서를 그대로 따름).
		// 이 목록에 없는 subcategory 값이 나오면, 처음 등장한 순서대로 뒤에 붙는다.
		private val SUBCATEGORY_ORDER = listOf(
			"거리", "길이", "액체", "마른 곡물",
			"무게를 달아 값을 치르는 경우의 단위(은화)", "무게를 달아 값을 치르는 경우의 단위(금화)",
			"주조화폐", "무게를 달아 값을 치르는 경우의 단위", "은화 단위", "동전 단위"
		)

		fun createIntent(context: Context, category: String): Intent =
			Intent(context, UnitCategoryListActivity::class.java).putExtra(EXTRA_CATEGORY, category)
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		setContentView(R.layout.activity_unit_category_list)

		ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.unit_category_list_root)) { v, insets ->
			val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
			v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
			insets
		}

		val category = intent.getStringExtra(EXTRA_CATEGORY)
		if (category == null) {
			finish()
			return
		}

		findViewById<TextView>(R.id.text_top_bar_title).text = category
		findViewById<ImageView>(R.id.btn_top_bar_back).setOnClickListener { finish() }

		lifecycleScope.launch {
			val units = UnitRepository.getAll(applicationContext).filter { it.category == category }
			renderList(units)
		}
	}

	private fun renderList(units: List<BibleUnit>) {
		val container = findViewById<LinearLayout>(R.id.container_list)
		container.removeAllViews()

		val oldTestament = units.filter { it.keyBookId <= OLD_TESTAMENT_LAST_BOOK_ID }
		val newTestament = units.filter { it.keyBookId > OLD_TESTAMENT_LAST_BOOK_ID }

		if (oldTestament.isNotEmpty() && newTestament.isNotEmpty()) {
			CardRows.addSectionTitle(container, "구약")
			renderBySubcategory(container, oldTestament, firstTopDp = 0)
			CardRows.addSectionTitle(container, "신약")
			renderBySubcategory(container, newTestament, firstTopDp = 0)
		} else {
			renderBySubcategory(container, units, firstTopDp = 16)
		}
	}

	/** 넘겨받은 단위들을 subcategory별로 묶어서 그린다. 실제로 나뉠 값이 두 가지 이상일 때만
	 * 소제목을 붙이고, 한 가지뿐이거나(예: OT만 있는 "거리·길이") subcategory 자체가 없는
	 * 카테고리(무게, 시간)는 소제목 없이 카드 하나로 그린다. */
	private fun renderBySubcategory(container: LinearLayout, units: List<BibleUnit>, firstTopDp: Int) {
		if (units.mapNotNull { it.subcategory }.distinct().size <= 1) {
			addUnitCard(container, units, firstTopDp)
			return
		}

		val grouped = units.groupBy { it.subcategory }
		val orderedKeys = grouped.keys.sortedBy { key ->
			val index = SUBCATEGORY_ORDER.indexOf(key)
			if (index >= 0) index else SUBCATEGORY_ORDER.size
		}
		orderedKeys.forEachIndexed { index, subcategory ->
			val topDp = if (index == 0) firstTopDp else 12
			if (subcategory != null) addSubHeader(container, subcategory, topDp)
			addUnitCard(container, grouped[subcategory].orEmpty(), if (subcategory != null) 0 else topDp)
		}
	}

	/** 시대 제목보다 작고 연한 소제목. */
	private fun addSubHeader(container: LinearLayout, subcategory: String, topDp: Int) {
		val header = TextView(this).apply {
			text = subcategory
			textSize = 12f
			setTextColor(ContextCompat.getColor(this@UnitCategoryListActivity, R.color.text_hint))
			setPadding(dp(20), dp(topDp), dp(20), dp(6))
		}
		container.addView(header)
	}

	private fun addUnitCard(container: LinearLayout, units: List<BibleUnit>, topDp: Int) {
		val card = CardRows.addCard(container, topDp)
		for (unit in units) {
			CardRows.addRow(card, unit.title, unit.summary) {
				startActivity(UnitDetailActivity.createIntent(this, unit.id))
			}
		}
	}

	private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}