package com.chan.bnote.ui.sermon

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.viewpager2.widget.ViewPager2
import com.chan.bnote.R
import com.chan.bnote.data.draft.DraftStore
import com.chan.bnote.ui.FabAddHandler
import com.chan.bnote.ui.SubtabRefreshable
import com.chan.bnote.ui.TopBarActionHandler
import com.chan.bnote.ui.TopBarConfig
import com.chan.bnote.ui.sermon.addsermon.AddSermonActivity
import com.chan.bnote.ui.sermon.bybook.SermonByBookActivity
import com.chan.bnote.ui.sermon.category.CategoryManageActivity

class SermonFragment : Fragment(), TopBarActionHandler {

	companion object {
		/** 서브탭 순서(SermonSubPagerAdapter와 같음). selectSubtab()·MainActivity.EXTRA_NAVIGATE_SERMON_SUBTAB에 쓴다. */
		const val SUBTAB_SERMON = 0
		const val SUBTAB_APPLICATION = 1
	}

	private lateinit var subtabSermon: TextView
	private lateinit var subtabApplication: TextView
	private lateinit var viewPager: ViewPager2

	private val subtabs get() = listOf(subtabSermon, subtabApplication)

	override fun onCreateView(
		inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
	): View {
		return inflater.inflate(R.layout.fragment_sermon, container, false)
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)

		subtabSermon = view.findViewById(R.id.subtab_sermon)
		subtabApplication = view.findViewById(R.id.subtab_application)

		viewPager = view.findViewById(R.id.sermon_view_pager)
		val pagerAdapter = SermonSubPagerAdapter(this)
		viewPager.adapter = pagerAdapter

		// 예전엔 어댑터가 자체적으로 만든 프래그먼트를 Map에 담아뒀다가 그걸로 FAB 클릭을
		// 처리했는데, ViewPager2가 화면 밖 페이지를 파괴했다가 다시 만드는 시점과 그 Map이
		// 어긋나면(예: 스와이프를 빠르게 여러 번 하거나 스크롤이 많이 밀렸다 온 경우) 이미
		// 뷰가 없어진 옛 프래그먼트 참조가 남아있어서 버튼을 눌러도 아무 반응이 없는 문제가
		// 있었다. FragmentManager에 실제로 붙어 있는(지금 화면에 보이는) 프래그먼트를 태그로
		// 직접 찾으면 이런 어긋남이 생기지 않는다. FragmentStateAdapter는 각 페이지를
		// "f" + position 태그로 등록해서 관리한다.
		view.findViewById<TextView>(R.id.fab_add_sermon_tab).setOnClickListener {
			val currentFragment =
				childFragmentManager.findFragmentByTag("f${viewPager.currentItem}")
			(currentFragment as? FabAddHandler)?.onFabAddClicked()
		}

		subtabSermon.setOnClickListener { viewPager.setCurrentItem(SUBTAB_SERMON, true) }
		subtabApplication.setOnClickListener { viewPager.setCurrentItem(SUBTAB_APPLICATION, true) }

		viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
			override fun onPageSelected(position: Int) {
				updateSelectedTab(position)
				// 다른 서브탭에서 방금 추가·수정·삭제했을 수 있으니, 스와이프로 넘어온 서브탭도
				// 다시 불러오게 한다(아래 refreshCurrentSubtab()과 같은 이유).
				refreshCurrentSubtab()
			}
		})

		updateSelectedTab(SUBTAB_SERMON)
	}

	/** 하단 탭은 hide()/show() 방식이라, 다른 탭(성경·마이페이지)에 갔다가 이 탭으로 돌아와도
	 * onResume은 다시 안 불린다. 그 사이 어느 서브탭에서든 생겼을 변경을 반영하도록, 돌아올 때마다
	 * 지금 보이는 서브탭을 다시 불러온다(MyPageFragment.onHiddenChanged와 같은 이유). */
	override fun onHiddenChanged(hidden: Boolean) {
		super.onHiddenChanged(hidden)
		if (!hidden) refreshCurrentSubtab()
	}

	/** 메뉴(≡)의 "성경별로 보기"처럼 별도 화면(Activity)에서 설교를 추가·수정·삭제하고 돌아왔을 때도
	 * 지금 보이는 서브탭에 반영되도록 다시 불러온다. */
	override fun onResume() {
		super.onResume()
		refreshCurrentSubtab()
	}

	/** 저장하지 않고 나간 설교 노트(초안)를 "이어 쓰기 · 지우기" 줄로 알려 준다. 설교노트 서브탭에서만 보인다. */
	private fun refreshDraftNotice() {
		val container = view?.findViewById<LinearLayout>(R.id.container_draft_notice) ?: return
		container.removeAllViews()
		val onSermonTab = ::viewPager.isInitialized && viewPager.currentItem == SUBTAB_SERMON
		val drafts = if (onSermonTab) DraftStore.list(requireContext(), "sermon:") else emptyList()
		container.visibility = if (drafts.isEmpty()) View.GONE else View.VISIBLE
		val density = resources.displayMetrics.density
		for (draft in drafts) {
			val sermonId = draft.key.removePrefix("sermon:").toLongOrNull()
			val row = LinearLayout(requireContext()).apply {
				orientation = LinearLayout.HORIZONTAL
				gravity = android.view.Gravity.CENTER_VERTICAL
				setBackgroundResource(R.drawable.bg_guide_tips)
				layoutParams = LinearLayout.LayoutParams(
					LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
				).apply {
					setMargins((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), 0)
				}
			}
			val label = TextView(requireContext()).apply {
				val kind = if (sermonId == null) "저장하지 않은 설교 노트가 있어요 · " else "저장하지 않은 설교 노트 수정이 있어요 · "
				text = android.text.SpannableStringBuilder(kind).apply {
					val start = length
					append("이어 쓰기")
					setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), start, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
				}
				textSize = 13f
				setTextColor(resources.getColor(R.color.chip_soft_text, null))
				setPadding((14 * density).toInt(), (10 * density).toInt(), (8 * density).toInt(), (10 * density).toInt())
				isClickable = true
				isFocusable = true
				setOnClickListener {
					startActivity(
						if (sermonId == null) AddSermonActivity.createIntent(requireContext())
						else AddSermonActivity.editIntent(requireContext(), sermonId)
					)
				}
				layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
			}
			val clear = TextView(requireContext()).apply {
				text = "지우기"
				textSize = 13f
				setTextColor(resources.getColor(R.color.text_hint, null))
				setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
				isClickable = true
				isFocusable = true
				setOnClickListener {
					com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_BNOTE_Dialog)
						.setTitle("쓰던 내용 지우기")
						.setMessage("저장하지 않은 내용을 지울까요?")
						.setPositiveButton("지우기") { _, _ ->
							DraftStore.delete(requireContext(), draft.key)
							refreshDraftNotice()
						}
						.setNegativeButton("취소", null)
						.show()
				}
			}
			row.addView(label)
			row.addView(clear)
			container.addView(row)
		}
	}

	private fun refreshCurrentSubtab() {
		refreshDraftNotice()
		if (!::viewPager.isInitialized) return
		val currentFragment =
			childFragmentManager.findFragmentByTag("f${viewPager.currentItem}")
		(currentFragment as? SubtabRefreshable)?.onSubtabBecameVisible()
	}

	/** 내 정보 화면의 "설교노트"/"적용노트" 기록 카드처럼, 다른 화면에서 이 탭으로 이동하면서
	 * 특정 서브탭(SUBTAB_SERMON / SUBTAB_APPLICATION)까지 바로 보여주고 싶을 때 MainActivity가 부른다.
	 * onViewCreated가 아직 안 끝났으면(뷰페이저가 없으면) 조용히 무시한다 — switchTo(...)가
	 * commitNow()를 쓰므로 실제로는 이 프래그먼트가 막 add()된 경우에도 항상 뷰가 준비된 뒤에
	 * 불린다. */
	fun selectSubtab(index: Int) {
		if (!::viewPager.isInitialized) return
		viewPager.setCurrentItem(index, false)
	}

	private fun updateSelectedTab(position: Int) {
		subtabs.forEachIndexed { index, tab ->
			val selected = index == position
			// 고른 탭은 갈색 굵은 글씨 + 아래 밑줄(bg_subtab이 isSelected일 때 그린다), 나머지는 보통 굵기의 회색 글씨.
			tab.isSelected = selected
			tab.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
			tab.setTextColor(
				resources.getColor(if (selected) R.color.brown_text else R.color.text_secondary, null)
			)
		}
	}

	override fun getTopBarConfig() = TopBarConfig(
		title = "설교 · 적용",
		showMenu = true,
		showSearch = true
	)

	override fun onMenuClicked() {
		val dialog = SermonMenuDialogFragment()
		dialog.onByBookClicked = {
			startActivity(Intent(requireContext(), SermonByBookActivity::class.java))
		}
		dialog.onCategoryManageClicked = {
			startActivity(Intent(requireContext(), CategoryManageActivity::class.java))
		}
		dialog.onPreacherManageClicked = {
			startActivity(
				Intent(
					requireContext(),
					com.chan.bnote.ui.sermon.bypreacher.PreacherManageActivity::class.java
				)
			)
		}
		dialog.onApplicationCategoryManageClicked = {
			startActivity(
				Intent(
					requireContext(),
					com.chan.bnote.ui.application.category.ApplicationCategoryManageActivity::class.java
				)
			)
		}
		dialog.show(parentFragmentManager, "sermon_menu")
	}

	override fun onSearchClicked() {
		startActivity(Intent(requireContext(), SermonSearchActivity::class.java))
	}
}