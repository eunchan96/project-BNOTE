package com.chan.bnote.ui.sermon.bycalendar

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.chan.bnote.R
import com.chan.bnote.ui.FixedBottomSheetDialogFragment
import com.chan.bnote.ui.common.GridNumberAdapter

class MonthYearPickerBottomSheet(
	// 지금 달력에서 보고 있는 해·달. 월 목록에서 이 달을 갈색으로 표시한다.
	private val initialYear: Int,
	private val initialMonth0: Int // 0-indexed
) : FixedBottomSheetDialogFragment() {

	var onSelected: ((year: Int, month0: Int) -> Unit)? = null

	private var year = initialYear
	private lateinit var yearText: TextView
	private lateinit var recyclerView: RecyclerView

	override fun onCreateView(
		inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
	): View {
		return inflater.inflate(R.layout.bottom_sheet_month_year, container, false)
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)

		yearText = view.findViewById(R.id.text_year)
		recyclerView = view.findViewById(R.id.recycler_months)
		recyclerView.layoutManager = GridLayoutManager(requireContext(), 3)

		yearText.text = "${year}년"
		renderMonths()

		view.findViewById<View>(R.id.btn_year_prev).setOnClickListener {
			year -= 1
			yearText.text = "${year}년"
			renderMonths()
		}
		view.findViewById<View>(R.id.btn_year_next).setOnClickListener {
			year += 1
			yearText.text = "${year}년"
			renderMonths()
		}
	}

	private fun renderMonths() {
		val months = (1..12).toList()
		// 연도를 바꿔 넘기다가 처음 보던 해로 돌아오면 그 달이 다시 표시된다.
		val selected = if (year == initialYear) setOf(initialMonth0 + 1) else emptySet()
		recyclerView.adapter = GridNumberAdapter(months, selected, "월") { position ->
			onSelected?.invoke(year, position) // position = 0~11 = month0
			dismiss()
		}
	}
}