package com.chan.bnote.ui

import android.app.Dialog
import android.os.Bundle
import android.view.View
import com.chan.bnote.ui.common.UnsavedChangesDialog
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * 앱 안의 bottom sheet들은 대부분 "손가락으로 끌어 내려서 닫는" 동작을 실제로 쓰지 않는다 —
 * 항목을 고르면 알아서 닫히거나, 상단 바깥(스크림)을 눌러서 닫으니까. 그런데 기본
 * BottomSheetDialogFragment는 드래그가 항상 켜져 있어서, 시트 안에서 위로 스크롤하려는
 * 제스처가 스크롤 대신 시트 자체를 끌어올리거나(또는 내려서 닫아버리는) 것으로 오인식되는
 * 문제가 있었다.
 *
 * 이 클래스를 상속하면: 드래그(끌어서 닫기 포함)를 완전히 끄고, 시트를 펼쳐진 높이로 고정한다.
 * 닫는 방법은 그대로 유지된다 — 항목 선택 후 dismiss() 호출, 바깥 스크림 탭, 시스템 뒤로가기.
 */
abstract class FixedBottomSheetDialogFragment : BottomSheetDialogFragment() {

	/**
	 * 시트가 화면 높이의 몇 배까지 커질 수 있는지(예: 0.6f = 화면의 60%). null이면 제한 없음(기본).
	 * 목록이 길어질 수 있는 시트(설교자·카테고리 선택 등)에서 덮어쓰면, 항목이 많아져도 시트가 화면
	 * 위쪽까지 올라오지 않고 그 높이에서 멈춘 채 안의 목록만 스크롤된다. 항목이 적을 땐 지금처럼
	 * 내용만큼만 차지한다.
	 */
	protected open val maxHeightRatio: Float? = null

	/**
	 * 글을 쓰는 시트에서 덮어쓴다. 저장 안 한 내용이 있으면 true — 그러면 바깥을 누르거나 뒤로가기를
	 * 해도 바로 닫지 않고 확인 창을 먼저 띄운다. 저장 후 dismiss()는 묻지 않는다.
	 */
	protected open fun hasUnsavedChanges(): Boolean = false

	override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
		object : BottomSheetDialog(requireContext(), theme) {
			// 바깥 탭 · 뒤로가기는 모두 cancel()로 들어온다.
			override fun cancel() {
				if (!hasUnsavedChanges()) {
					super.cancel()
					return
				}
				// 뒤로가기 제스처로 시트가 이미 내려갔으면 다시 올려 둔다.
				behavior.state = BottomSheetBehavior.STATE_EXPANDED
				UnsavedChangesDialog.show(context) { dismiss() }
			}
		}

	override fun onStart() {
		super.onStart()
		val bottomSheet = dialog?.findViewById<View>(
			com.google.android.material.R.id.design_bottom_sheet
		) ?: return

		val behavior = BottomSheetBehavior.from(bottomSheet)
		behavior.isDraggable = false
		behavior.skipCollapsed = true
		maxHeightRatio?.let { ratio ->
			behavior.maxHeight = (resources.displayMetrics.heightPixels * ratio).toInt()
			bottomSheet.requestLayout()
		}
		behavior.state = BottomSheetBehavior.STATE_EXPANDED
	}
}