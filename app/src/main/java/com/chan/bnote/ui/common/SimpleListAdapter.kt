package com.chan.bnote.ui.common

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.chan.bnote.R

class SimpleListAdapter(
	private val items: List<String>,
	private val selectedIndex: Int = -1,
	// 눌러서 다른 화면이 열리는 목록이면 줄 오른쪽에 > 표시를 둔다(예: 교독문 목록).
	private val showChevron: Boolean = false,
	private val onClick: (Int) -> Unit // 클릭된 position 전달
) : RecyclerView.Adapter<SimpleListAdapter.ViewHolder>() {

	class ViewHolder(view: android.view.View) : RecyclerView.ViewHolder(view) {
		val textView: TextView = view.findViewById(R.id.text_item)
	}

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
		val view = LayoutInflater.from(parent.context)
			.inflate(R.layout.item_simple_text, parent, false)
		return ViewHolder(view)
	}

	override fun onBindViewHolder(holder: ViewHolder, position: Int) {
		holder.textView.text = items[position]
		val isSelected = position == selectedIndex
		holder.textView.setTextColor(
			androidx.core.content.ContextCompat.getColor(
				holder.itemView.context,
				if (isSelected) R.color.brown_text else R.color.text_primary
			)
		)
		holder.textView.setTypeface(
			null,
			if (isSelected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
		)
		holder.textView.setCompoundDrawablesRelativeWithIntrinsicBounds(
			0, 0, if (showChevron) R.drawable.ic_chevron_right else 0, 0
		)
		if (showChevron) {
			holder.textView.compoundDrawableTintList = androidx.core.content.ContextCompat.getColorStateList(
				holder.itemView.context, R.color.text_hint
			)
		}
		holder.itemView.setOnClickListener { onClick(position) }
	}

	override fun getItemCount(): Int = items.size
}