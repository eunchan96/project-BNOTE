package com.chan.bnote.ui.common

import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.chan.bnote.R

class GridNumberAdapter(
	private val items: List<Int>,
	// 선택된 값(위치가 아니라 실제 숫자)들을 갈색으로 표시한다. 여러 구절 시작/끝 절을 직접 탭해서
	// 고를 때(시작 절 하나만 눌렀을 때, 끝 절까지 두 개 다 눌렀을 때) 쓰기 위한 것.
	private var selectedItems: Set<Int> = emptySet(),
	// 숫자 뒤에 붙이는 글자(예: 월 선택 창의 "월" → "3월").
	private val labelSuffix: String = "",
	private val onClick: (position: Int) -> Unit
) : RecyclerView.Adapter<GridNumberAdapter.ViewHolder>() {

	class ViewHolder(view: android.view.View) : RecyclerView.ViewHolder(view) {
		val textView: TextView = view.findViewById(R.id.text_item)
	}

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
		val view = LayoutInflater.from(parent.context)
			.inflate(R.layout.item_grid_number, parent, false)
		return ViewHolder(view)
	}

	override fun onBindViewHolder(holder: ViewHolder, position: Int) {
		val value = items[position]
		holder.textView.text = "$value$labelSuffix"

		val isSelected = value in selectedItems
		holder.textView.setBackgroundResource(
			if (isSelected) R.drawable.bg_book_button_selected else R.drawable.bg_book_button
		)
		holder.textView.setTextColor(
			ContextCompat.getColor(
				holder.itemView.context,
				if (isSelected) R.color.white else R.color.text_primary
			)
		)

		holder.itemView.setOnClickListener { onClick(position) }

		// 키보드(물리/블루투스) 좌우 화살표: 한 줄의 끝에서 오른쪽을 누르면 다음 줄 첫 칸으로, 줄의 처음에서
		// 왼쪽을 누르면 윗줄 마지막 칸으로 이어 간다(위아래 화살표는 기본 동작 그대로).
		holder.itemView.setOnKeyListener { v, keyCode, event ->
			if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
			val step = when (keyCode) {
				KeyEvent.KEYCODE_DPAD_RIGHT -> 1
				KeyEvent.KEYCODE_DPAD_LEFT -> -1
				else -> return@setOnKeyListener false
			}
			val current = holder.bindingAdapterPosition
			val recycler = v.parent as? RecyclerView ?: return@setOnKeyListener false
			if (current == RecyclerView.NO_POSITION) return@setOnKeyListener false
			// 맨 처음·맨 끝에서는 포커스가 엉뚱한 곳으로 빠지지 않게 그 자리에 둔다.
			val target = current + step
			if (target in 0 until itemCount) focusPosition(recycler, target)
			true
		}
	}

	/** [position]번 칸으로 포커스를 옮긴다. 화면 밖이면 먼저 그 칸이 보이게 스크롤한다. */
	private fun focusPosition(recycler: RecyclerView, position: Int) {
		val holder = recycler.findViewHolderForAdapterPosition(position)
		if (holder != null) {
			holder.itemView.requestFocus()
			return
		}
		recycler.scrollToPosition(position)
		recycler.post { recycler.findViewHolderForAdapterPosition(position)?.itemView?.requestFocus() }
	}

	/**
	 * [value]가 적힌 칸에서 키보드 이동이 이어지게 한다. 손(터치)으로 칸을 누르면 그 칸은 포커스를 받지
	 * 않아서, 이어서 화살표를 누르면 맨 위 칸부터 시작해 버린다. 그렇다고 터치하는 순간 포커스를 주면
	 * 화면이 움직이므로, 터치 중이면 화살표를 처음 눌러 터치 상태가 풀릴 때 옮긴다.
	 */
	fun focusValue(recycler: RecyclerView, value: Int) {
		val position = items.indexOf(value)
		if (position == -1) return
		if (!recycler.isInTouchMode) {
			focusPosition(recycler, position)
			return
		}
		recycler.viewTreeObserver.addOnTouchModeChangeListener(object :
			ViewTreeObserver.OnTouchModeChangeListener {
			override fun onTouchModeChanged(isInTouchMode: Boolean) {
				if (isInTouchMode) return
				recycler.viewTreeObserver.removeOnTouchModeChangeListener(this)
				// 기본 포커스가 먼저 잡힌 뒤에 옮긴다. 그사이 다른 화면(장·책)으로 바뀌었으면 두지 않는다.
				recycler.post {
					if (recycler.adapter === this@GridNumberAdapter) focusPosition(recycler, position)
				}
			}
		})
	}

	override fun getItemCount(): Int = items.size

	fun updateSelection(newSelected: Set<Int>) {
		val old = selectedItems
		selectedItems = newSelected
		// 전체를 다시 그리면(notifyDataSetChanged) 포커스를 가진 칸이 새로 만들어지면서 포커스가 사라져
		// 키보드 이동이 맨 위부터 다시 시작된다. 바뀐 칸만 갱신하고(payload가 있으면 같은 칸을 재사용),
		// 눌러 둔 칸의 포커스를 유지한다.
		items.forEachIndexed { index, value ->
			if ((value in old) != (value in newSelected)) {
				notifyItemChanged(index, PAYLOAD_SELECTION)
			}
		}
	}

	private companion object {
		const val PAYLOAD_SELECTION = "selection"
	}
}