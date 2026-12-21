package com.chan.bnote.ui.sermon.bycalendar

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.chan.bnote.R

data class CalendarDayCell(
	val dateMillis: Long,
	val dayOfMonth: Int,
	val isCurrentMonth: Boolean,
	val isToday: Boolean,
	val colors: List<String>
)

/** 앞뒤 달 날짜 칸을 눌렀을 때 그 달로 넘어가기 위한 (연도, 0부터 시작하는 달). */
fun CalendarDayCell.yearAndMonth0(): Pair<Int, Int> {
	val cal = java.util.Calendar.getInstance().apply { timeInMillis = dateMillis }
	return cal.get(java.util.Calendar.YEAR) to cal.get(java.util.Calendar.MONTH)
}

class CalendarGridAdapter(
	private val days: List<CalendarDayCell>,
	private val selectedDate: Long,
	private val onDayClick: (CalendarDayCell) -> Unit
) : RecyclerView.Adapter<CalendarGridAdapter.ViewHolder>() {

	class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
		val dayNumber: TextView = view.findViewById(R.id.text_day_number)
		val barsContainer: LinearLayout = view.findViewById(R.id.container_bars)
	}

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
		val view =
			LayoutInflater.from(parent.context)
				.inflate(R.layout.item_calendar_day_large, parent, false)
		return ViewHolder(view)
	}

	override fun onBindViewHolder(holder: ViewHolder, position: Int) {
		val cell = days[position]
		holder.dayNumber.text = cell.dayOfMonth.toString()

		val isSelected = cell.dateMillis == selectedDate

		val context = holder.itemView.context
		// 오늘은 날짜 글자에 옅은 갈색 둥근 사각형 + 굵게, 고른 날은 숫자를 굵게 하고 칸 전체를 옅은 갈색으로
		// 칠한다(웹 앱과 같다). 앞뒤 달 날짜는 흐린 글자색이다.
		holder.dayNumber.setTextColor(
			androidx.core.content.ContextCompat.getColor(
				context,
				if (!cell.isToday && !cell.isCurrentMonth) R.color.text_hint else R.color.text_primary
			)
		)
		holder.dayNumber.setTypeface(
			null,
			if (isSelected || cell.isToday) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
		)
		holder.dayNumber.setBackgroundResource(if (cell.isToday) R.drawable.bg_calendar_today else 0)
		holder.itemView.setBackgroundResource(
			if (isSelected) R.drawable.bg_calendar_cell_selected else R.drawable.bg_calendar_cell
		)

		holder.barsContainer.removeAllViews()
		val density = holder.itemView.resources.displayMetrics.density
		for (colorHex in cell.colors.take(4)) {
			val bar = View(holder.itemView.context)
			bar.layoutParams = LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.MATCH_PARENT, (3 * density).toInt()
			).apply { topMargin = (2 * density).toInt() }
			bar.setBackgroundColor(
				try {
					Color.parseColor(colorHex)
				} catch (e: Exception) {
					Color.GRAY
				}
			)
			holder.barsContainer.addView(bar)
		}

		holder.itemView.setOnClickListener { onDayClick(cell) }
	}

	override fun getItemCount() = days.size
}