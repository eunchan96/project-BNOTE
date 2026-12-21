package com.chan.bnote.ui.church

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
		private const val RED = "#E0261B"
		private const val GREEN = "#0B7D38"
	}

	private var list: List<BulletinSummary>? = null
	private var cursor: String? = null
	private var offline = false
	private var selectedId: String? = null
	private var moreBusy = false
	private var detailJob: Job? = null

	private lateinit var barDate: View
	private lateinit var dividerDate: View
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
		dividerDate = findViewById(R.id.divider_church_date)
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
	private val canOlder: Boolean get() = currentIndex >= 0 && ((currentIndex + 1 < (list?.size ?: 0)) || cursor != null)
	private val canNewer: Boolean get() = currentIndex > 0

	/** 날짜 줄과 본문을 현재 상태에 맞게 다시 그린다. 보고 있는 주보가 그대로면 본문은 다시 받지 않는다. */
	private fun renderAll() {
		val current = list
		if (current == null) return
		emptyView.visibility = View.GONE
		textMessage.visibility = View.GONE
		if (current.isEmpty()) {
			barDate.visibility = View.GONE
			dividerDate.visibility = View.GONE
			scrollPaper.visibility = View.GONE
			emptyView.visibility = View.VISIBLE
			// 제목은 상황에 따라 바꾼다.
			emptyView.setTitle(if (offline) "주보를 불러오지 못했어요" else "게시된 주보가 없어요")
			return
		}
		barDate.visibility = View.VISIBLE
		dividerDate.visibility = View.VISIBLE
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
		root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

		var lastMonth = ""
		for (b in items) {
			val month = "${b.serviceDate.substring(0, 4).toInt()}년 ${b.serviceDate.substring(5, 7).toInt()}월"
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
				setTextColor(ContextCompat.getColor(context, if (selected) R.color.brown_text else R.color.text_primary))
				if (selected) setBackgroundColor(ContextCompat.getColor(context, R.color.ripple_brown))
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
			if (saved != null) showPaper(saved)
			val fresh = BulletinStore.fetchBulletin(this@ChurchBulletinActivity, id)
			if (fresh != null) {
				showPaper(fresh)
			} else if (saved == null) {
				scrollPaper.visibility = View.GONE
				textMessage.visibility = View.VISIBLE
				textMessage.text = "주보를 불러오지 못했어요. 인터넷 연결을 확인해 주세요."
			}
		}
	}

	private fun showPaper(bulletin: Bulletin) {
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

		if (order != null) views.add(buildOrderSection(bulletin, order))
		if (torah.isNotEmpty()) views.add(buildTorahSection(torah).also {
			if (order != null) (it.layoutParams as LinearLayout.LayoutParams).topMargin = (1.6f * emPx).toInt()
		})
		if (order == null && torah.isEmpty()) {
			views.add(plainText("예배 순서를 찾지 못했어요. 아래에서 홈페이지 주보를 확인해 주세요.").apply {
				gravity = Gravity.CENTER
				setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
			})
		}

		views.add(TextView(this).apply {
			text = "주보 보러 가기"
			textSize = 15f
			setTypeface(typeface, Typeface.BOLD)
			gravity = Gravity.CENTER
			setTextColor(ContextCompat.getColor(context, R.color.brown_text))
			setBackgroundResource(R.drawable.bg_editor_field)
			setPadding(0, dp(14), 0, dp(14))
			isClickable = true
			isFocusable = true
			layoutParams = LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
			).apply { topMargin = dp(32); bottomMargin = dp(32) }
			setOnClickListener {
				startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$SITE/${bulletin.serviceDate}")))
			}
		})
		return views
	}

	// ---- 예배 순서 ----

	private fun buildOrderSection(bulletin: Bulletin, order: BulletinItem.Worship): View {
		val section = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			layoutParams = LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
			)
		}

		// 날개 두 개 달린 제목. 날개 그림은 모양만 쓰고 앱의 갈색으로 칠한다.
		section.addView(LinearLayout(this).apply {
			orientation = LinearLayout.HORIZONTAL
			gravity = Gravity.CENTER
			layoutParams = LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
			).apply { bottomMargin = emPx.toInt() }
			fun wing(res: Int) = ImageView(context).apply {
				setImageResource(res)
				imageTintList = ContextCompat.getColorStateList(context, R.color.brown_text)
				scaleType = ImageView.ScaleType.FIT_CENTER
				layoutParams = LinearLayout.LayoutParams((2.15f * emPx).toInt(), (1.5f * emPx).toInt())
			}
			addView(wing(R.drawable.church_wing_left))
			addView(TextView(context).apply {
				text = if (order.title.trim() == "예배 순서") "주일 하늘보좌 예배" else order.title
				setTextSize(TypedValue.COMPLEX_UNIT_PX, emPx * 1.36f)
				setTypeface(typeface, Typeface.BOLD)
				setTextColor(ContextCompat.getColor(context, R.color.brown_text))
				gravity = Gravity.CENTER
				setPadding((0.6f * emPx).toInt(), 0, (0.6f * emPx).toInt(), 0)
				setLineSpacing(0f, 1.2f)
			})
			addView(wing(R.drawable.church_wing_right))
		})

		val sermonTitle = BulletinActions.sermonTitleOf(bulletin)
		for (row in order.rows) {
			if (row.full) {
				section.addView(plainText(row.label.replace(Regex("^\\s*↑\\s*"), "")).apply {
					gravity = Gravity.CENTER
					setTextColor(ContextCompat.getColor(context, R.color.brown_text))
					setLineSpacing(0f, 1.85f)
					layoutParams = LinearLayout.LayoutParams(
						ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
					).apply { bottomMargin = (0.6f * emPx).toInt() }
				})
			} else {
				val sermon = normalizeLabel(row.label) == "말씀선포" && sermonTitle.isNotEmpty()
				section.addView(if (isWide) wideRow(row, bulletin, sermon) else narrowRow(row, bulletin, sermon))
			}
		}
		return section
	}

	private fun emphColor(row: WorshipRow): Int? = when (normalizeLabel(row.label)) {
		"성경봉독" -> Color.parseColor(RED)
		"말씀선포" -> Color.parseColor(GREEN)
		else -> null
	}

	/** 좁은 화면: 이름 | 값 (2열, 좌측 정렬). 이름 칸 오른쪽의 세로선은 줄 사이에 틈이 없어 한 줄로 이어진다. */
	private fun narrowRow(row: WorshipRow, bulletin: Bulletin, sermon: Boolean): View {
		val line = BulletinPresentation.orderLine(row)
		val vPad = (0.4f * emPx).toInt()
		val container = LinearLayout(this).apply {
			orientation = LinearLayout.HORIZONTAL
			layoutParams = LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
			)
		}
		container.addView(plainText(line.label).apply {
			setPadding(0, vPad, (0.4f * emPx).toInt(), vPad)
			layoutParams = LinearLayout.LayoutParams((6f * emPx).toInt(), ViewGroup.LayoutParams.MATCH_PARENT)
		})
		container.addView(View(this).apply {
			setBackgroundColor(ContextCompat.getColor(context, R.color.divider_light))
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
				setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
			})
		}
		container.addView(valueCell)
		if (sermon) {
			container.addView(actionButton("설교 추가") { addSermon(bulletin) }.apply {
				(layoutParams as LinearLayout.LayoutParams).apply {
					gravity = Gravity.TOP
					topMargin = vPad
					marginStart = (0.3f * emPx).toInt()
				}
			})
		}
		return container
	}

	/** 넓은 화면: 홈페이지처럼 3열(↑ 이름 ···· 내용 ···· 맡은 이). */
	private fun wideRow(row: WorshipRow, bulletin: Bulletin, sermon: Boolean): View {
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
			layoutParams = LinearLayout.LayoutParams((1.2f * emPx).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
		})
		container.addView(SpreadTextView(this).apply {
			setSpreadText(name, emPx, ContextCompat.getColor(context, R.color.text_primary))
			layoutParams = LinearLayout.LayoutParams((6.2f * emPx).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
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
			if (sermon) {
				leader.addView(actionButton("설교 추가") { addSermon(bulletin) }.apply {
					(layoutParams as LinearLayout.LayoutParams).marginStart = (0.5f * emPx).toInt()
				})
			}
			leader.addView(dots())
		}
		container.addView(leader)

		val person = row.person.trim()
		val squashed = person.replace(Regex("\\s+"), "")
		if (squashed.length <= 6) {
			container.addView(SpreadTextView(this).apply {
				setSpreadText(squashed, emPx, ContextCompat.getColor(context, R.color.text_primary))
				layoutParams = LinearLayout.LayoutParams((6.2f * emPx).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
					.apply { marginStart = (0.7f * emPx).toInt() }
			})
		} else {
			container.addView(plainText(person).apply {
				gravity = Gravity.END
				setLineSpacing(0f, 1.3f)
				layoutParams = LinearLayout.LayoutParams((6.2f * emPx).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
					.apply { marginStart = (0.7f * emPx).toInt() }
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
		section.addView(TextView(this).apply {
			text = "토라&토브"
			setTextSize(TypedValue.COMPLEX_UNIT_PX, emPx * 1.2f)
			setTypeface(typeface, Typeface.BOLD)
			setTextColor(Color.WHITE)
			letterSpacing = 0.42f
			background = BandDrawable()
			setPadding((0.9f * emPx).toInt(), (0.28f * emPx).toInt(), (0.9f * emPx).toInt(), (0.28f * emPx).toInt())
			layoutParams = LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
			).apply { bottomMargin = emPx.toInt() }
		})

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
				setPadding((0.3f * emPx).toInt(), (0.45f * emPx).toInt(), (0.3f * emPx).toInt(), (0.45f * emPx).toInt())
				layoutParams = LinearLayout.LayoutParams((7f * emPx).toInt(), ViewGroup.LayoutParams.MATCH_PARENT)
			}
			head.addView(plainText("< ${BulletinPresentation.displayTitle(item.title)} >").apply {
				setTextColor(Color.parseColor(GREEN))
				setTypeface(typeface, Typeface.BOLD)
				gravity = Gravity.CENTER
			})
			if (item.reference.isNotEmpty()) {
				head.addView(scriptureText(item.reference).apply {
					setTextColor(Color.parseColor(RED))
					setTypeface(typeface, Typeface.BOLD)
					gravity = Gravity.CENTER
				})
			}
			if (normalizeLabel(item.title) == "토라&토브" && BulletinReferences.memorizableRange(item.reference) != null) {
				head.addView(actionButton("암송에 추가") { addToMemorization(item.reference) }.apply {
					(layoutParams as LinearLayout.LayoutParams).apply {
						topMargin = (0.25f * emPx).toInt()
						gravity = Gravity.CENTER_HORIZONTAL
					}
				})
			}
			row.addView(head)
			row.addView(View(this).apply {
				setBackgroundColor(ContextCompat.getColor(context, R.color.divider_light))
				layoutParams = LinearLayout.LayoutParams(dp(1), ViewGroup.LayoutParams.MATCH_PARENT)
			})
			row.addView(plainText(item.body.trim()).apply {
				setTextColor(ContextCompat.getColor(context, R.color.chip_soft_text))
				setLineSpacing(0f, 1.75f)
				setPadding((0.7f * emPx).toInt(), (0.45f * emPx).toInt(), (0.7f * emPx).toInt(), (0.45f * emPx).toInt())
				layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
			})
			section.addView(row)
			if (index < items.lastIndex) {
				section.addView(View(this).apply {
					setBackgroundColor(ContextCompat.getColor(context, R.color.divider_light))
					layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
				})
			}
		}
		return section
	}

	/** 색 띠: 짙은 갈색 66% · 중간 갈색 14% · 연한 갈색 20%(홈페이지의 띠 모양). */
	private class BandDrawable : Drawable() {
		private val paint = Paint()
		private val stops = listOf(
			0.66f to Color.parseColor("#795548"),
			0.14f to Color.parseColor("#A1887F"),
			0.20f to Color.parseColor("#D7CCC8")
		)

		override fun draw(canvas: Canvas) {
			var left = bounds.left.toFloat()
			for ((fraction, color) in stops) {
				val right = left + bounds.width() * fraction
				paint.color = color
				canvas.drawRect(left, bounds.top.toFloat(), right, bounds.bottom.toFloat(), paint)
				left = right
			}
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
		setTextColor(ContextCompat.getColor(context, R.color.text_primary))
		setLineSpacing(0f, 1.4f)
		layoutParams = LinearLayout.LayoutParams(
			ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
		)
	}

	private fun actionButton(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
		text = label
		setTextSize(TypedValue.COMPLEX_UNIT_PX, emPx * 0.88f)
		setTextColor(Color.parseColor("#7B5548"))
		gravity = Gravity.CENTER
		minimumHeight = (2f * emPx).toInt()
		setPadding((0.7f * emPx).toInt(), 0, (0.7f * emPx).toInt(), 0)
		setBackgroundResource(R.drawable.bg_church_action)
		isClickable = true
		isFocusable = true
		maxLines = 1
		layoutParams = LinearLayout.LayoutParams(
			ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
		)
		setOnClickListener { onClick() }
	}

	private fun underlineSpan(onClick: () -> Unit) = object : ClickableSpan() {
		override fun onClick(widget: View) = onClick()
		override fun updateDrawState(ds: TextPaint) {
			ds.isUnderlineText = true
		}
	}

	/**
	 * 이동할 수 있는 글자에 밑줄을 그어 누르게 한다: 찬송 줄의 "114장"은 그 찬송으로, 성경봉독은 그 본문으로.
	 * 읽지 못하는 글은 그냥 글자로 둔다.
	 */
	private fun linkedText(row: WorshipRow, text: String, color: Int?): TextView {
		val view = plainText(text)
		if (color != null) view.setTextColor(color)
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
				spannable.setSpan(underlineSpan { openBible(ref) }, 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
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
		spannable.setSpan(underlineSpan { openBible(ref) }, 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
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
				val prefill = BulletinActions.buildSermonPrefill(this@ChurchBulletinActivity, bulletin)
				startActivity(AddSermonActivity.bulletinIntent(this@ChurchBulletinActivity, prefill))
			} catch (e: Exception) {
				Toast.makeText(this@ChurchBulletinActivity, "설교를 추가하지 못했어요", Toast.LENGTH_SHORT).show()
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
					val id = BulletinActions.addScriptureToMemorization(this@ChurchBulletinActivity, group.id, range)
					if (id == null) {
						Toast.makeText(this@ChurchBulletinActivity, "이미 등록된 구절이에요", Toast.LENGTH_SHORT).show()
					} else {
						startActivity(MemorizationVerseDetailActivity.createIntent(this@ChurchBulletinActivity, id))
					}
				} catch (e: Exception) {
					Toast.makeText(this@ChurchBulletinActivity, "암송에 추가하지 못했어요", Toast.LENGTH_SHORT).show()
				}
			}
		}
		picker.show(supportFragmentManager, "church_memorize_group")
	}

	private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
