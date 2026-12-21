package com.chan.bnote.ui.sermon.bypreacher

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.chan.bnote.R
import com.chan.bnote.data.sermon.preacher.Preacher

data class PreacherRow(val preacher: Preacher, val count: Int)

class PreacherManageAdapter(
	initialRows: List<PreacherRow>,
	private var isEditMode: Boolean,
	private val onClick: (Preacher) -> Unit,
	private val onEdit: (Preacher) -> Unit,
	private val onDelete: (Preacher) -> Unit,
	private val onStartDrag: (RecyclerView.ViewHolder) -> Unit = {}
) : RecyclerView.Adapter<PreacherManageAdapter.ViewHolder>() {

	// 드래그로 순서를 바꿀 때 어댑터를 통째로 새로 만들지 않고 이 리스트만 직접 움직인다
	// (재생성하면 드래그 도중 ItemTouchHelper 상태가 꼬여서 튕기는 문제가 있었음).
	private val rows = initialRows.toMutableList()

	class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
		val dragHandle: TextView = view.findViewById(R.id.text_drag_handle)
		val name: TextView = view.findViewById(R.id.text_preacher_name)
		val count: TextView = view.findViewById(R.id.text_preacher_count)
		val chevron: View = view.findViewById(R.id.icon_row_chevron)
		val editBtn: ImageView = view.findViewById(R.id.btn_edit_preacher)
		val deleteBtn: ImageView = view.findViewById(R.id.btn_delete_preacher)
	}

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
		val view =
			LayoutInflater.from(parent.context).inflate(R.layout.item_preacher_row, parent, false)
		return ViewHolder(view)
	}

	@SuppressLint("ClickableViewAccessibility")
	override fun onBindViewHolder(holder: ViewHolder, position: Int) {
		val row = rows[position]
		holder.name.text = row.preacher.name
		holder.count.visibility = if (isEditMode) View.GONE else View.VISIBLE
		holder.chevron.visibility = if (isEditMode) View.GONE else View.VISIBLE
		holder.count.text = "${row.count}개"

		holder.editBtn.visibility = if (isEditMode) View.VISIBLE else View.GONE
		holder.deleteBtn.visibility = if (isEditMode) View.VISIBLE else View.GONE
		holder.dragHandle.visibility = if (isEditMode) View.VISIBLE else View.GONE
		holder.editBtn.setOnClickListener { onEdit(row.preacher) }
		holder.deleteBtn.setOnClickListener { onDelete(row.preacher) }

		// 관리 모드가 아닐 땐 ≡ 손잡이가 아예 없어지니, 이름이 화면 맨 왼쪽에 바짝 붙지 않도록
		// 그때만 이름 쪽에 왼쪽 여백을 따로 준다(관리 모드일 땐 손잡이 자체의 여백으로 충분하다).
		val context = holder.itemView.context
		val nameParams = holder.name.layoutParams as ViewGroup.MarginLayoutParams
		nameParams.marginStart = if (isEditMode) 0 else dp(context, 16)
		holder.name.layoutParams = nameParams

		val handleParams = holder.dragHandle.layoutParams as ViewGroup.MarginLayoutParams
		handleParams.marginStart = dp(context, 8)
		holder.dragHandle.layoutParams = handleParams

		holder.itemView.setOnClickListener {
			if (!isEditMode) onClick(row.preacher)
		}

		// ≡ 손잡이를 터치하는 순간 바로 드래그가 시작되게 한다(길게 누를 필요 없이).
		holder.dragHandle.setOnTouchListener { _, event ->
			if (event.actionMasked == MotionEvent.ACTION_DOWN && isEditMode) {
				onStartDrag(holder)
			}
			false
		}
	}

	override fun getItemCount() = rows.size

	fun setEditMode(enabled: Boolean) {
		isEditMode = enabled
		notifyDataSetChanged()
	}

	/** 드래그 도중 호출됨. 리스트 순서만 바꾸고 애니메이션으로 이동만 알려준다 (전체 재로딩 없음). */
	fun moveItem(from: Int, to: Int) {
		if (from !in rows.indices || to !in rows.indices) return
		val item = rows.removeAt(from)
		rows.add(to, item)
		notifyItemMoved(from, to)
	}

	fun currentOrderIds(): List<Long> = rows.map { it.preacher.id }

	fun currentPreachers(): List<Preacher> = rows.map { it.preacher }

	private fun dp(context: android.content.Context, value: Int): Int =
		(value * context.resources.displayMetrics.density).toInt()
}