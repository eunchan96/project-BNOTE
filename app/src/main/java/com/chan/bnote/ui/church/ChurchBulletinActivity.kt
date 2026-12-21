package com.chan.bnote.ui.church

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.chan.bnote.MainActivity
import com.chan.bnote.R
import com.chan.bnote.data.AppSettings
import com.chan.bnote.data.church.Bulletin
import com.chan.bnote.data.church.BulletinActions
import com.chan.bnote.data.church.BulletinItem
import com.chan.bnote.data.church.BulletinPresentation
import com.chan.bnote.data.church.BulletinReferences
import com.chan.bnote.data.church.BulletinStore
import com.chan.bnote.data.church.BulletinSummary
import com.chan.bnote.data.church.WorshipRow
import com.chan.bnote.data.church.formatServiceDate
import com.chan.bnote.data.church.normalizeLabel
import com.chan.bnote.data.church.shortServiceDate
import com.chan.bnote.ui.bible.hymn.HymnDetailActivity
import com.chan.bnote.ui.common.EmptyStateView
import com.chan.bnote.ui.mypage.memorization.MemorizationGroupPickerBottomSheet
import com.chan.bnote.ui.mypage.memorization.MemorizationVerseDetailActivity
import com.chan.bnote.ui.sermon.addsermon.AddSermonActivity
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 교회 주보(꿈꾸는좋은교회). 마이페이지에서 열면 가장 최근 주보가 바로 나오고, 위쪽의 < 날짜 >로 앞뒤 주보로, 날짜를 눌러
 * 날짜 목록에서 골라 이동한다. 예배 순서와 토라&토브만 가져오고 나머지는 홈페이지로 안내한다. 웹 앱의 ChurchClient와 같다.
 * 가져온 주보는 최근 10편을 저장해 두어 인터넷이 없어도 열린다(BulletinStore).
 */
class ChurchBulletinActivity : AppCompatActivity() {

	companion object {
		private const val SITE = "https://towbchurch.com/bulletins"
		private const val WIDE_DP = 520

		// 홈페이지 주보의 색(paper.module.css "classic"). 글자색은 앱의 라이트/다크를 따른다.
	}

	private var list: List<BulletinSummary>? = null
	private var cursor: String? = null
	private var offline = false
	private var selectedId: String? = null
	private var moreBusy = false
	private var detailJob: Job? = null

	private lateinit var barDate: View
	private lateinit var textDate: TextView
	private lateinit var btnOlder: ImageView
	private lateinit var btnNewer: ImageView
	private lateinit var scrollPaper: ScrollView
	private lateinit var containerPaper: LinearLayout
	private lateinit var textMessage: TextView
	private lateinit var emptyView: EmptyStateView

	private val baseSp: Float by lazy { AppSettings.getListPreviewFontSize(this).toFloat() }
	private val emPx: Float by lazy {
		TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, baseSp, resources.displayMetrics)
	}
	private val isWide: Boolean get() = resources.configuration.screenWidthDp >= WIDE_DP

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		setContentView(R.layout.activity_church_bulletin)

		ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.church_bulletin_root)) { v, insets ->
			val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
			v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
			insets
		}

		findViewById<TextView>(R.id.text_top_bar_title).text = "교회 주보"
		findViewById<ImageView>(R.id.btn_top_bar_back).setOnClickListener { finish() }

		barDate = findViewById(R.id.bar_church_date)
		textDate = findViewById(R.id.text_church_date)
		btnOlder = findViewById(R.id.btn_church_older)
		btnNewer = findViewById(R.id.btn_church_newer)
		scrollPaper = findViewById(R.id.scroll_church_paper)
		containerPaper = findViewById(R.id.container_church_paper)
		textMessage = findViewById(R.id.text_church_message)
		emptyView = findViewById(R.id.empty_church)

		btnOlder.setOnClickListener { goOlder() }
		btnNewer.setOnClickListener { goNewer() }
		textDate.setOnClickListener { showDateSheet() }

		loadList()
	}

	// ---- 목록 · 이동 ----

	private fun loadList() {
		lifecycleScope.launch {
			val saved = BulletinStore.getSavedList(this@ChurchBulletinActivity)
			if (saved.bulletins.isNotEmpty()) {
				list = saved.bulletins
				cursor = saved.nextCursor
				renderAll()
			}
			val fresh = BulletinStore.refreshList(this@ChurchBulletinActivity)
			if (fresh != null) {
				list = fresh.bulletins
				cursor = fresh.nextCursor
				offline = false
			} else {
				if (list == null) list = emptyList()
				offline = true
			}
			renderAll()
		}
	}

	private val currentId: String? get() = selectedId ?: list?.firstOrNull()?.id
	private val currentIndex: Int get() = list?.indexOfFirst { it.id == currentId } ?: -1
	private val canOlder: Boolean
		get() = currentIndex >= 0 && ((currentIndex + 1 < (list?.size ?: 0)) || cursor != null)
	private val canNewer: Boolean get() = currentIndex > 0

	/** 날짜 줄과 본문을 현재 상태에 맞게 다시 그린다. 보고 있는 주보가 그대로면 본문은 다시 받지 않는다. */
	private fun renderAll() {
		val current = list
		if (current == null) return
		emptyView.visibility = View.GONE
		textMessage.visibility = View.GONE
		if (current.isEmpty()) {
			barDate.visibility = View.GONE
			scrollPaper.visibility = View.GONE
			emptyView.visibility = View.VISIBLE
			// 제목은 상황에 따라 바꾼다.
			emptyView.setTitle(if (offline) "주보를 불러오지 못했어요" else "게시된 주보가 없어요")
			return
		}
		barDate.visibility = View.VISIBLE
		val index = currentIndex
		textDate.text = if (index >= 0) formatServiceDate(current[index].serviceDate) else "날짜 선택"
		btnOlder.alpha = if (canOlder && !moreBusy) 1f else 0.3f
		btnNewer.alpha = if (canNewer) 1f else 0.3f
		val id = currentId ?: return
		if (shownId != id) loadDetail(id)
	}

	private fun select(id: String) {
		selectedId = id
		renderAll()
	}

	private fun goNewer() {
		val index = currentIndex
		if (index > 0) select(list!![index - 1].id)
	}

	private fun goOlder() {
		val items = list ?: return
		val index = currentIndex
		if (index < 0 || moreBusy) return
		if (index + 1 < items.size) {
			select(items[index + 1].id)
			return
		}
		lifecycleScope.launch {
			val added = loadMore()
			if (!added.isNullOrEmpty()) select(added.first().id)
		}
	}

	/** 지난 주보를 더 불러와 목록 뒤에 붙인다. 붙은 것(없으면 빈 목록), 실패하면 null. */
	private suspend fun loadMore(): List<BulletinSummary>? {
		val before = cursor
		if (before == null || moreBusy) return null
		moreBusy = true
		renderAll()
		val older = BulletinStore.fetchOlder(before)
		moreBusy = false
		if (older == null) {
			Toast.makeText(this, "지난 주보를 불러오지 못했어요", Toast.LENGTH_SHORT).show()
			renderAll()
			return null
		}
		val known = list.orEmpty()
		val added = older.bulletins.filter { b -> known.none { it.id == b.id } }
		list = known + added
		cursor = older.nextCursor
		renderAll()
		return added
	}

	// ---- 날짜 목록 ----

	/** 달별로 묶어 보여 주고 고르면 그 주보로 간다. 맨 아래에 "더 보기". */
	private fun showDateSheet() {
		val items = list ?: return
		val dialog = BottomSheetDialog(this)
		val density = resources.displayMetrics.density
		fun px(dp: Int) = (dp * density).toInt()

		val root = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			setBackgroundColor(ContextCompat.getColor(context, R.color.surface_elevated))
		}
		root.addView(TextView(this).apply {
			text = "날짜 선택"
			textSize = 18f
			setTypeface(typeface, Typeface.BOLD)
			setTextColor(ContextCompat.getColor(context, R.color.text_primary))
			setPadding(px(16), px(16), px(16), px(8))
		})
		root.addView(View(this).apply {
			setBackgroundColor(ContextCompat.getColor(context, R.color.divider_light))
			layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(1))
		})
		val scroll = ScrollView(this)
		val body = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(0, px(4), 0, px(16))
		}
		scroll.addView(body)
		root.addView(
			scroll,
			LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT
			)
		)

		var lastMonth = ""
		for (b in items) {
			val month = "${b.serviceDate.substring(0, 4).toInt()}년 ${
				b.serviceDate.substring(5, 7).toInt()
			}월"
			if (month != lastMonth) {
				lastMonth = month
				body.addView(TextView(this).apply {
					text = month
					textSize = 13f
					setTypeface(typeface, Typeface.BOLD)
					setTextColor(ContextCompat.getColor(context, R.color.text_hint))
					setPadding(px(16), px(12), px(16), px(4))
				})
			}
			val selected = b.id == currentId
			body.addView(TextView(this).apply {
				text = shortServiceDate(b.serviceDate)
				textSize = 15f
				if (selected) setTypeface(typeface, Typeface.BOLD)
				setTextColor(
					ContextCompat.getColor(
						context,
						if (selected) R.color.brown_text else R.color.text_primary
					)
				)
				if (selected) setBackgroundColor(
					ContextCompat.getColor(
						context,
						R.color.ripple_brown
					)
				)
				setPadding(px(16), px(12), px(16), px(12))
				isClickable = true
				isFocusable = true
				setOnClickListener {
					dialog.dismiss()
					select(b.id)
				}
			})
		}
		if (cursor != null) {
			body.addView(TextView(this).apply {
				text = "더 보기"
				textSize = 15f
				setTypeface(typeface, Typeface.BOLD)
				gravity = Gravity.CENTER
				setTextColor(ContextCompat.getColor(context, R.color.brown_text))
				setBackgroundResource(R.drawable.bg_editor_field)
				setPadding(px(16), px(12), px(16), px(12))
				isClickable = true
				isFocusable = true
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
				).apply { setMargins(px(16), px(12), px(16), px(4)) }
				setOnClickListener {
					dialog.dismiss()
					lifecycleScope.launch {
						loadMore()
						showDateSheet()
					}
				}
			})
		}
		dialog.setContentView(root)
		dialog.show()
	}

	// ---- 주보 한 편 ----

	private var shownId: String? = null

	/** 저장해 둔 것을 먼저 보이고, 최신으로 바꾼다. */
	private fun loadDetail(id: String) {
		shownId = id
		detailJob?.cancel()
		scrollPaper.visibility = View.GONE
		textMessage.visibility = View.GONE
		detailJob = lifecycleScope.launch {
			val saved = BulletinStore.getSavedBulletin(this@ChurchBulletinActivity, id)
			if (saved != null) showPaper(saved) else showSkeleton()
			val fresh = BulletinStore.fetchBulletin(this@ChurchBulletinActivity, id)
			if (fresh != null) {
				showPaper(fresh)
			} else if (saved == null) {
				stopSkeleton()
				scrollPaper.visibility = View.GONE
				textMessage.visibility = View.VISIBLE
				textMessage.text = "주보를 불러오지 못했어요. 인터넷 연결을 확인해 주세요."
			}
		}
	}

	private var skeletonAnimator: android.animation.ValueAnimator? = null

	override fun onDestroy() {
		skeletonAnimator?.cancel()
		super.onDestroy()
	}

	private fun stopSkeleton() {
		skeletonAnimator?.cancel()
		skeletonAnimator = null
		containerPaper.alpha = 1f
	}

	/**
	 * 불러오는 동안의 자리 표시: 띠 제목 · 이름 | 값 줄들 · 토라&토브(웹 앱 BulletinSkeleton과 같은 모양). 상단바와 날짜 줄은
	 * 이미 있으므로 본문 모양만 그리고, 천천히 깜빡인다.
	 */
	private fun showSkeleton() {
		stopSkeleton()
		textMessage.visibility = View.GONE
		scrollPaper.visibility = View.VISIBLE
		containerPaper.removeAllViews()

		fun bar(widthPx: Int, heightDp: Int, alpha: Float = 1f) = View(this).apply {
			background = android.graphics.drawable.GradientDrawable().apply {
				cornerRadius = dp(4).toFloat()
				setColor(ContextCompat.getColor(context, R.color.skeleton_bar))
			}
			this.alpha = alpha
			layoutParams = LinearLayout.LayoutParams(widthPx, dp(heightDp))
		}

		fun group(rows: LinearLayout.() -> Unit) = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			layoutParams = LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
			).apply { bottomMargin = dp(24) }
			rows()
		}

		val nameWidth = (5.5f * emPx).toInt()
		val screenWidth = resources.displayMetrics.widthPixels - dp(40)
		containerPaper.addView(group {
			addView(bar(ViewGroup.LayoutParams.MATCH_PARENT, 36))
			for (percent in listOf(48, 62, 40, 70, 54, 44, 66, 58)) {
				addView(LinearLayout(context).apply {
					orientation = LinearLayout.HORIZONTAL
					gravity = Gravity.CENTER_VERTICAL
					layoutParams = LinearLayout.LayoutParams(
						ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
					).apply { topMargin = dp(16) }
					addView(bar(nameWidth, 16))
					addView(
						bar(
							(screenWidth * percent / 100f).toInt()
								.coerceAtMost(screenWidth - nameWidth - dp(16)), 16, 0.7f
						).apply {
							(layoutParams as LinearLayout.LayoutParams).marginStart = dp(16)
						})
				})
			}
		})
		containerPaper.addView(group {
			addView(bar(ViewGroup.LayoutParams.MATCH_PARENT, 36))
			repeat(2) {
				addView(LinearLayout(context).apply {
					orientation = LinearLayout.HORIZONTAL
					layoutParams = LinearLayout.LayoutParams(
						ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
					).apply { topMargin = dp(16) }
					addView(bar(nameWidth, 48))
					addView(LinearLayout(context).apply {
						orientation = LinearLayout.VERTICAL
						layoutParams =
							LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
								.apply { marginStart = dp(16) }
						addView(bar(ViewGroup.LayoutParams.MATCH_PARENT, 16, 0.7f))
						addView(bar((screenWidth * 0.5f).toInt(), 16, 0.7f).apply {
							(layoutParams as LinearLayout.LayoutParams).topMargin = dp(8)
						})
					})
				})
			}
		})

		skeletonAnimator = android.animation.ValueAnimator.ofFloat(1f, 0.55f).apply {
			duration = 800
			repeatMode = android.animation.ValueAnimator.REVERSE
			repeatCount = android.animation.ValueAnimator.INFINITE
			addUpdateListener { containerPaper.alpha = it.animatedValue as Float }
			start()
		}
	}

	private fun showPaper(bulletin: Bulletin) {
		stopSkeleton()
		textMessage.visibility = View.GONE
		scrollPaper.visibility = View.VISIBLE
		containerPaper.removeAllViews()
		buildPaper(bulletin).forEach { containerPaper.addView(it) }
		scrollPaper.scrollTo(0, 0)
	}

	private fun buildPaper(bulletin: Bulletin): List<View> {
		val views = mutableListOf<View>()
		val order = BulletinPresentation.worshipOrderOf(bulletin)
		val torah = BulletinPresentation.torahItemsOf(bulletin)

		if (order != null) views.add(buildOrderSection(order))
		if (torah.isNotEmpty()) views.add(buildTorahSection(torah).also {
			if (order != null) (it.layoutParams as LinearLayout.LayoutParams).topMargin =
				(1.6f * emPx).toInt()
		})
		if (order == null && torah.isEmpty()) {
			views.add(plainText("예배 순서를 찾지 못했어요. 아래에서 홈페이지 주보를 확인해 주세요.").apply {
				gravity = Gravity.CENTER
				setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
			})
		}

		// 설교 추가 · 암송에 추가는 맨 아래에 두 칸을 같은 폭으로 나란히, 그 아래에 주보 보러 가기.
		val canAddSermon = order != null &&
				order.rows.any { normalizeLabel(it.label) == "말씀선포" } &&
				BulletinActions.sermonTitleOf(bulletin).isNotEmpty()
		val torahRef = torah.firstOrNull {
			normalizeLabel(it.title) == "토라&토브" && BulletinReferences.memorizableRange(it.reference) != null
		}?.reference
		if (canAddSermon || torahRef != null) {
			views.add(LinearLayout(this).apply {
				orientation = LinearLayout.HORIZONTAL
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
				).apply { topMargin = dp(32) }
				if (canAddSermon) addView(
					bottomButton(
						"설교 추가",
						R.drawable.bg_book_button,
						R.color.brown_text
					) { addSermon(bulletin) })
				if (torahRef != null) addView(
					bottomButton(
						"암송에 추가",
						R.drawable.bg_book_button,
						R.color.brown_text
					) { addToMemorization(torahRef) })
			})
		}

		views.add(bottomButton("주보 보러 가기", R.drawable.bg_save_button, R.color.white) {
			openSite("$SITE/${bulletin.serviceDate}")
		}.apply {
			(layoutParams as LinearLayout.LayoutParams).apply {
				width = ViewGroup.LayoutParams.MATCH_PARENT
				weight = 0f
				topMargin = dp(if (canAddSermon || torahRef != null) 8 else 32)
				bottomMargin = dp(32)
				marginStart = 0
				marginEnd = 0
			}
		})
		return views
	}

	/**
	 * 홈페이지 주소를 연다. 이 홈페이지를 앱으로 설치(웹앱)해 둔 폰이면 그 앱으로, 아니면 브라우저로 연다.
	 * 웹앱은 브라우저가 아니라 그 주소 범위만 받는 앱으로 등록되므로, 이 주소를 열 수 있는 앱 중 "브라우저가 아닌 것"이
	 * 있으면 그 앱을 직접 지정한다(브라우저는 모든 https 주소를 받는 앱이라 구분된다).
	 */
	private fun openSite(url: String) {
		val view = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
		try {
			val flags = android.content.pm.PackageManager.MATCH_ALL
			val browserProbe = Intent(Intent.ACTION_VIEW, Uri.parse("https://")).addCategory(Intent.CATEGORY_BROWSABLE)
			val browsers = packageManager.queryIntentActivities(browserProbe, flags).map { it.activityInfo.packageName }.toSet()
			val appPackage = packageManager.queryIntentActivities(view, flags)
				.map { it.activityInfo.packageName }
				.firstOrNull { it !in browsers }
			if (appPackage != null) {
				startActivity(Intent(view).setPackage(appPackage))
				return
			}
		} catch (e: Exception) {
			// 앱을 찾지 못하면 아래에서 브라우저로 연다.
		}
		try {
			startActivity(view)
		} catch (e: Exception) {
			Toast.makeText(this, "주보를 열 수 있는 앱이 없어요", Toast.LENGTH_SHORT).show()
		}
	}

	/** 하단 버튼: 감사 노트 편집 화면의 "항목 추가 / 순서 변경"처럼 같은 폭으로 나란히(위 두 칸은 weight 1). */
	private fun bottomButton(
		label: String,
		background: Int,
		textColor: Int,
		onClick: () -> Unit
	): TextView =
		TextView(this).apply {
			text = label
			textSize = 15f
			setTypeface(
				typeface,
				if (background == R.drawable.bg_save_button) Typeface.BOLD else Typeface.NORMAL
			)
			gravity = Gravity.CENTER
			setTextColor(ContextCompat.getColor(context, textColor))
			setBackgroundResource(background)
			setPadding(dp(8), dp(13), dp(8), dp(13))
			isClickable = true
			isFocusable = true
			layoutParams =
				LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
					marginStart = dp(4)
					marginEnd = dp(4)
				}
			setOnClickListener { onClick() }
		}

	// ---- 색 ----

	/** 홈페이지 주보의 색(paper.module.css "classic") + 다크 모드에서 읽히는 톤(웹 앱 bulletin.module.css와 같은 값). */
	private class Palette(private val dark: Boolean) {
		private fun c(light: String, night: String) = Color.parseColor(if (dark) night else light)
		val ink = c("#3D342B", "#E6DDD6")
		val name = c("#4A4036", "#E6DDD6")
		val sub = c("#5A4D3E", "#B9ABA0")
		val line = c("#CFC6B8", "#4A423D")
		val dot = c("#8F8476", "#77695F")
		val tName = c("#5D4037", "#7A5F55")
		val tRef = c("#7A5545", "#B58F7E")
		val c1 = c("#795548", "#6D4C41")
		val c2 = c("#A1887F", "#5A4038")
		val c3 = c("#D7CCC8", "#3E2F2A")
		val red = c("#E0261B", "#FF8A7A")
		val green = c("#0B7D38", "#7FD18F")
		val goldInk = c("#5D4037", "#DCD0C7")
		val intro = c("#6D4C41", "#CDB8AC")
	}

	private val palette: Palette by lazy {
		val night =
			resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
		Palette(night == android.content.res.Configuration.UI_MODE_NIGHT_YES)
	}

	// ---- 예배 순서 ----

	/** 색 띠 제목(예배 순서 · 토라&토브): 흰 굵은 글씨, 넓은 글자 간격, 사선으로 나뉜 세 가지 갈색. */
	private fun bandTitle(title: String): TextView = TextView(this).apply {
		text = title
		setTextSize(TypedValue.COMPLEX_UNIT_PX, emPx * 1.2f)
		setTypeface(typeface, Typeface.BOLD)
		setTextColor(Color.WHITE)
		letterSpacing = 0.42f
		background = BandDrawable(palette.c1, palette.c2, palette.c3)
		setPadding(
			(0.9f * emPx).toInt(),
			(0.28f * emPx).toInt(),
			(0.9f * emPx).toInt(),
			(0.28f * emPx).toInt()
		)
		layoutParams = LinearLayout.LayoutParams(
			ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
		).apply { bottomMargin = emPx.toInt() }
	}

	private fun buildOrderSection(order: BulletinItem.Worship): View {
		val section = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			layoutParams = LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
			)
		}
		section.addView(bandTitle(if (order.title.trim() == "예배 순서") "주일 하늘보좌 예배" else order.title))

		for (row in order.rows) {
			if (row.full) {
				section.addView(plainText(row.label.replace(Regex("^\\s*↑\\s*"), "")).apply {
					gravity = Gravity.CENTER
					setTextColor(palette.intro)
					setLineSpacing(0f, 1.85f)
					layoutParams = LinearLayout.LayoutParams(
						ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
					).apply { bottomMargin = (0.6f * emPx).toInt() }
				})
			} else {
				section.addView(if (isWide) wideRow(row) else narrowRow(row))
			}
		}
		return section
	}

	/** 성경봉독은 빨강, 말씀 선포는 초록(굵게). */
	private fun emphColor(row: WorshipRow): Int? = when (normalizeLabel(row.label)) {
		"성경봉독" -> palette.red
		"말씀선포" -> palette.green
		else -> null
	}

	/** 좁은 화면: 이름 | 값 (2열, 좌측 정렬). 이름 칸 오른쪽의 세로선은 줄 사이에 틈이 없어 한 줄로 이어진다. */
	private fun narrowRow(row: WorshipRow): View {
		val line = BulletinPresentation.orderLine(row)
		val vPad = (0.4f * emPx).toInt()
		val container = LinearLayout(this).apply {
			orientation = LinearLayout.HORIZONTAL
			layoutParams = LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
			)
		}
		container.addView(plainText(line.label).apply {
			setTextColor(palette.name)
			setPadding(0, vPad, (0.4f * emPx).toInt(), vPad)
			layoutParams =
				LinearLayout.LayoutParams((6f * emPx).toInt(), ViewGroup.LayoutParams.MATCH_PARENT)
		})
		container.addView(View(this).apply {
			setBackgroundColor(palette.line)
			layoutParams = LinearLayout.LayoutParams(dp(1), ViewGroup.LayoutParams.MATCH_PARENT)
		})
		val valueCell = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			setPadding((0.8f * emPx).toInt(), vPad, 0, vPad)
			layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
		}
		valueCell.addView(linkedText(row, line.value, emphColor(row)))
		if (line.sub.isNotEmpty()) {
			valueCell.addView(plainText(line.sub).apply {
				setTextSize(TypedValue.COMPLEX_UNIT_PX, emPx * 0.88f)
				setTextColor(palette.sub)
			})
		}
		container.addView(valueCell)
		return container
	}

	/** 넓은 화면: 홈페이지처럼 3열(↑ 이름 ···· 내용 ···· 맡은 이). */
	private fun wideRow(row: WorshipRow): View {
		val emph = emphColor(row)
		val standing = row.label.trim().startsWith("↑")
		val name = row.label.replace(Regex("^\\s*↑\\s*"), "").replace(Regex("\\s+"), "")
		val container = LinearLayout(this).apply {
			orientation = LinearLayout.HORIZONTAL
			gravity = Gravity.CENTER_VERTICAL
			minimumHeight = ((if (emph != null) 2.9f else 2.35f) * emPx).toInt()
			layoutParams = LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
			).apply { bottomMargin = (0.1f * emPx).toInt() }
		}
		val gap = (0.3f * emPx).toInt()
		container.addView(plainText(if (standing) "\u2191\uFE0E" else "").apply {
			gravity = Gravity.CENTER
			layoutParams = LinearLayout.LayoutParams(
				(1.2f * emPx).toInt(),
				ViewGroup.LayoutParams.WRAP_CONTENT
			)
		})
		container.addView(SpreadTextView(this).apply {
			setSpreadText(name, emPx, palette.ink)
			layoutParams = LinearLayout.LayoutParams(
				(6.2f * emPx).toInt(),
				ViewGroup.LayoutParams.WRAP_CONTENT
			)
				.apply { marginStart = gap }
		})

		// 이름과 맡은 이 사이: 점선 · 내용 · 점선
		val leader = LinearLayout(this).apply {
			orientation = LinearLayout.HORIZONTAL
			gravity = Gravity.CENTER_VERTICAL
			layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
				.apply { marginStart = gap }
		}

		fun dots() = View(this).apply {
			setBackgroundResource(R.drawable.bg_church_dots)
			backgroundTintList = android.content.res.ColorStateList.valueOf(palette.dot)
			// 점선은 가속 그리기에서 안 보이는 기기가 있어 소프트웨어로 그린다.
			setLayerType(View.LAYER_TYPE_SOFTWARE, null)
			layoutParams = LinearLayout.LayoutParams(0, dp(2), 1f).apply {
				marginStart = (0.35f * emPx).toInt()
				marginEnd = (0.35f * emPx).toInt()
			}
		}
		leader.addView(dots())
		if (row.text.isNotEmpty()) {
			leader.addView(linkedText(row, row.text, emph).apply {
				gravity = Gravity.CENTER
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
				)
			})
			leader.addView(dots())
		}
		container.addView(leader)

		val person = row.person.trim()
		val squashed = person.replace(Regex("\\s+"), "")
		if (squashed.length <= 6) {
			container.addView(SpreadTextView(this).apply {
				setSpreadText(squashed, emPx, palette.ink)
				layoutParams = LinearLayout.LayoutParams(
					(6.2f * emPx).toInt(),
					ViewGroup.LayoutParams.WRAP_CONTENT
				)
					.apply { marginStart = (0.7f * emPx).toInt() }
			})
		} else {
			// "원추옥, 백선남"처럼 긴 맡은 이는 내용만큼 칸을 넓혀 한 줄로 보인다(너무 길면 11em에서 줄이 바뀐다).
			container.addView(plainText(person).apply {
				gravity = Gravity.END
				setLineSpacing(0f, 1.3f)
				maxWidth = (11f * emPx).toInt()
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
				).apply { marginStart = (0.7f * emPx).toInt() }
			})
		}
		return container
	}

	// ---- 토라&토브 ----

	private fun buildTorahSection(items: List<BulletinItem.Sermon>): View {
		val section = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			layoutParams = LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
			)
		}
		section.addView(bandTitle("토라&토브"))

		items.forEachIndexed { index, item ->
			val row = LinearLayout(this).apply {
				orientation = LinearLayout.HORIZONTAL
				layoutParams = LinearLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
				)
			}
			val head = LinearLayout(this).apply {
				orientation = LinearLayout.VERTICAL
				gravity = Gravity.CENTER
				setPadding(
					(0.3f * emPx).toInt(),
					(0.45f * emPx).toInt(),
					(0.3f * emPx).toInt(),
					(0.45f * emPx).toInt()
				)
				layoutParams = LinearLayout.LayoutParams(
					(7f * emPx).toInt(),
					ViewGroup.LayoutParams.MATCH_PARENT
				)
			}
			head.addView(plainText("< ${BulletinPresentation.displayTitle(item.title)} >").apply {
				setTextColor(palette.tName)
				setTypeface(typeface, Typeface.BOLD)
				gravity = Gravity.CENTER
			})
			if (item.reference.isNotEmpty()) {
				head.addView(scriptureText(item.reference).apply {
					setTextColor(palette.tRef)
					setTypeface(typeface, Typeface.BOLD)
					gravity = Gravity.CENTER
				})
			}
			row.addView(head)
			row.addView(View(this).apply {
				setBackgroundColor(palette.line)
				layoutParams = LinearLayout.LayoutParams(dp(1), ViewGroup.LayoutParams.MATCH_PARENT)
			})
			row.addView(plainText(item.body.trim()).apply {
				setTextColor(palette.goldInk)
				// 구절 줄 사이는 촘촘하게(웹 앱은 1.75지만 안드로이드 화면에서는 너무 넓어 보여 줄였다).
				setLineSpacing(0f, 1.3f)
				setPadding(
					(0.7f * emPx).toInt(),
					(0.45f * emPx).toInt(),
					(0.7f * emPx).toInt(),
					(0.45f * emPx).toInt()
				)
				layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
			})
			section.addView(row)
			if (index < items.lastIndex) {
				section.addView(View(this).apply {
					setBackgroundColor(palette.line)
					layoutParams =
						LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
				})
			}
		}
		return section
	}

	/**
	 * 색 띠: 짙은 갈색 66% · 중간 갈색 14% · 연한 갈색 20%가 사선으로 나뉜다(웹 앱의 linear-gradient(115deg, …)와 같은 방향).
	 * 띠가 낮고 길어서 경계선이 위쪽이 오른쪽으로 기운 "/" 모양이 된다.
	 */
	private class BandDrawable(c1: Int, c2: Int, c3: Int) : Drawable() {
		private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
		private val path = Path()
		private val stops =
			listOf(Triple(0f, 0.66f, c1), Triple(0.66f, 0.80f, c2), Triple(0.80f, 1f, c3))

		override fun draw(canvas: Canvas) {
			val w = bounds.width().toFloat()
			val h = bounds.height().toFloat()
			if (w <= 0f || h <= 0f) return
			// 115도 그라디언트: 방향 (sin, -cos) = (0.906, 0.423). 등고선은 y가 커질수록 x가 0.423/0.906만큼 왼쪽으로 간다.
			val gx = Math.sin(Math.toRadians(115.0)).toFloat()
			val gy = (-Math.cos(Math.toRadians(115.0))).toFloat()
			val length = w * gx + h * gy
			fun xAt(fraction: Float, y: Float) = (fraction * length - y * gy) / gx
			canvas.save()
			canvas.clipRect(bounds)
			for ((startFraction, endFraction, color) in stops) {
				path.reset()
				path.moveTo(bounds.left + xAt(startFraction, 0f), bounds.top.toFloat())
				path.lineTo(bounds.left + xAt(endFraction, 0f), bounds.top.toFloat())
				path.lineTo(bounds.left + xAt(endFraction, h), bounds.bottom.toFloat())
				path.lineTo(bounds.left + xAt(startFraction, h), bounds.bottom.toFloat())
				path.close()
				paint.color = color
				canvas.drawPath(path, paint)
			}
			canvas.restore()
		}

		override fun setAlpha(alpha: Int) {}
		override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}

		@Deprecated("Deprecated in Java")
		override fun getOpacity(): Int = PixelFormat.OPAQUE
	}

	// ---- 글자 · 이동 ----

	private fun plainText(text: CharSequence): TextView = TextView(this).apply {
		this.text = text
		setTextSize(TypedValue.COMPLEX_UNIT_PX, emPx)
		setTextColor(palette.ink)
		setLineSpacing(0f, 1.4f)
		layoutParams = LinearLayout.LayoutParams(
			ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
		)
	}

	private fun underlineSpan(onClick: () -> Unit) = object : ClickableSpan() {
		override fun onClick(widget: View) = onClick()
		override fun updateDrawState(ds: TextPaint) {
			ds.isUnderlineText = true
			ds.isFakeBoldText = true
		}
	}

	/**
	 * 이동할 수 있는 글자에 밑줄을 그어 누르게 한다: 찬송 줄의 "114장"은 그 찬송으로, 성경봉독은 그 본문으로.
	 * 읽지 못하는 글은 그냥 글자로 둔다.
	 */
	private fun linkedText(row: WorshipRow, text: String, color: Int?): TextView {
		val view = plainText(text)
		if (color != null) {
			view.setTextColor(color)
			view.setTypeface(view.typeface, Typeface.BOLD)
		}
		val hymns = BulletinReferences.parseHymnNumbers(row.label, text)
		if (hymns.isNotEmpty()) {
			val spannable = SpannableString(text)
			Regex("(\\d{1,3})\\s*장").findAll(text).forEach { m ->
				val number = m.groupValues[1].toInt()
				if (number in hymns) {
					spannable.setSpan(
						underlineSpan { HymnDetailActivity.start(this, number) },
						m.range.first, m.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
					)
				}
			}
			view.text = spannable
			enableLinks(view)
		} else if (normalizeLabel(row.label) == "성경봉독") {
			val ref = BulletinReferences.parseScripture(text)
			if (ref != null) {
				val spannable = SpannableString(text)
				spannable.setSpan(
					underlineSpan { openBible(ref) },
					0,
					text.length,
					Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
				)
				view.text = spannable
				enableLinks(view)
			}
		}
		return view
	}

	/** 본문 글자 자체가 링크(밑줄). 읽지 못하면 그냥 글자. */
	private fun scriptureText(text: String): TextView {
		val view = plainText(text)
		val ref = BulletinReferences.parseScripture(text) ?: return view
		val spannable = SpannableString(text)
		spannable.setSpan(
			underlineSpan { openBible(ref) },
			0,
			text.length,
			Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
		)
		view.text = spannable
		enableLinks(view)
		return view
	}

	private fun enableLinks(view: TextView) {
		view.movementMethod = LinkMovementMethod.getInstance()
		view.highlightColor = Color.TRANSPARENT
	}

	private fun openBible(ref: BulletinReferences.ScriptureRef) {
		startActivity(
			Intent(this, MainActivity::class.java).apply {
				putExtra(MainActivity.EXTRA_NAVIGATE_BOOK_ID, ref.bookId)
				putExtra(MainActivity.EXTRA_NAVIGATE_CHAPTER, ref.chapter)
				ref.verse?.let { putExtra(MainActivity.EXTRA_NAVIGATE_VERSE, it) }
				flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
			}
		)
	}

	// ---- 설교 추가 · 암송에 추가 ----

	/** "말씀 선포" 줄: 제목 · 설교자 · 본문 · 날짜를 채운 새 설교 작성 화면을 연다. 저장은 거기서 한다. */
	private fun addSermon(bulletin: Bulletin) {
		lifecycleScope.launch {
			try {
				val prefill =
					BulletinActions.buildSermonPrefill(this@ChurchBulletinActivity, bulletin)
				startActivity(
					AddSermonActivity.bulletinIntent(
						this@ChurchBulletinActivity,
						prefill
					)
				)
			} catch (e: Exception) {
				Toast.makeText(this@ChurchBulletinActivity, "설교를 추가하지 못했어요", Toast.LENGTH_SHORT)
					.show()
			}
		}
	}

	/** 토라&토브 본문을 암송 그룹에 넣는다(한 장 안의 범위만). */
	private fun addToMemorization(reference: String) {
		val range = BulletinReferences.memorizableRange(reference) ?: return
		val picker = MemorizationGroupPickerBottomSheet()
		picker.onGroupSelected = { group ->
			lifecycleScope.launch {
				try {
					val id = BulletinActions.addScriptureToMemorization(
						this@ChurchBulletinActivity,
						group.id,
						range
					)
					if (id == null) {
						Toast.makeText(
							this@ChurchBulletinActivity,
							"이미 등록된 구절이에요",
							Toast.LENGTH_SHORT
						).show()
					} else {
						startActivity(
							MemorizationVerseDetailActivity.createIntent(
								this@ChurchBulletinActivity,
								id
							)
						)
					}
				} catch (e: Exception) {
					Toast.makeText(this@ChurchBulletinActivity, "암송에 추가하지 못했어요", Toast.LENGTH_SHORT)
						.show()
				}
			}
		}
		picker.show(supportFragmentManager, "church_memorize_group")
	}

	private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
