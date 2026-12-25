package com.chan.bnote.ui.mypage.guide

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.chan.bnote.R
import com.chan.bnote.data.AppSettings

/** 가이드 항목 하나(GuideItem)만 따로 보여주는 화면. 예전에는 카테고리 안 항목을 전부 한 화면에
 * 이어 붙여서 보여줬는데, 사진이 붙으면서 한 카테고리에 20장 넘게 쌓여 너무 길고 복잡해졌다.
 * 이제 카테고리를 누르면 항목 "목록"만 보여주고(UserGuideDetailActivity), 항목 하나를 또
 * 누르면 이 화면으로 넘어와 그 항목만 본다.
 *
 * 설명([UserGuideContent.GuideItem.description])이 여러 줄이면 "단계형"으로 그린다:
 * - 첫 줄: 한 줄 요약(굵게)
 * - "1. " 번호(옅은 갈색 배지) · "・ " 점 · "## " 소제목 줄: 줄마다 하나씩 그린다(웹 앱과 같은 모양)
 * - "・ 이름: 설명"의 이름은 굵게, 큰따옴표로 적은 버튼 이름은 칩으로(GuideText)
 * - "💡 "로 시작하는 줄: 단계 아래의 옅은 참고 박스로 모은다
 * - 사진은 맨 아래에 모아서(캡션이 있어서 어느 단계 사진인지 알 수 있다)
 * 설명이 한 줄(예전 문단 형식)이면 예전처럼 옅은 카드 안 문단 + 맨 아래 사진으로 그린다 —
 * 아직 단계형으로 옮기지 않은 항목도 그대로 보인다. */
class UserGuideItemDetailActivity : AppCompatActivity() {

	companion object {
		private const val EXTRA_CATEGORY_ID = "extra_category_id"
		private const val EXTRA_ITEM_TITLE = "extra_item_title"

		private const val TIP_PREFIX = "💡"

		/** "1. 설명" 형식의 단계 줄 / "이름: 설명" 형식의 항목(이름을 굵게). */
		private val STEP = Regex("^(\\d+)\\.\\s*(.*)$")
		private val LABELED = Regex("^([^:\"(]{2,16}): (.*)$")

		fun createIntent(context: Context, categoryId: String, itemTitle: String): Intent {
			return Intent(context, UserGuideItemDetailActivity::class.java).apply {
				putExtra(EXTRA_CATEGORY_ID, categoryId)
				putExtra(EXTRA_ITEM_TITLE, itemTitle)
			}
		}
	}

	/** 본문 글자 크기: 스크랩 · 북마크 목록과 같은 규칙(설정의 글자 크기 − 2)에서 0.5 작게(기본 15.5sp). */
	private val bodyTextSp: Float by lazy {
		AppSettings.getListPreviewFontSize(this) - 0.5f
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		setContentView(R.layout.activity_user_guide_item_detail)

		ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.user_guide_item_detail_root)) { v, insets ->
			val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
			v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
			insets
		}

		val categoryId = intent.getStringExtra(EXTRA_CATEGORY_ID)
		val itemTitle = intent.getStringExtra(EXTRA_ITEM_TITLE)
		val category = categoryId?.let { UserGuideContent.findCategory(it) }
		val item = category?.items?.find { it.title == itemTitle }

		findViewById<ImageView>(R.id.btn_top_bar_back).setOnClickListener { finish() }
		findViewById<TextView>(R.id.text_top_bar_title).text = item?.title ?: "사용 가이드"

		if (item == null || categoryId == null) {
			finish()
			return
		}

		val container = findViewById<LinearLayout>(R.id.container_guide_item_detail)
		// 리소스가 없는 사진은 조용히 건너뛴다. 전체화면 뷰어는 이 목록 순서로 넘겨 본다.
		val validImages = item.images.filter {
			resources.getIdentifier(it.resName, "drawable", packageName) != 0
		}
		if (item.description.contains('\n')) {
			renderSteps(container, item.description, validImages)
		} else {
			renderParagraph(container, item.description)
			renderImageGrid(container, validImages, validImages)
		}
	}

	/** 예전 형식(문단 하나): 옅은 카드 안에 글자 크기 · 줄간격을 넉넉히 줘서 보여준다. */
	private fun renderParagraph(container: LinearLayout, description: String) {
		container.addView(GuideText.GuideTextView(this).apply {
			text = GuideText.rich(this@UserGuideItemDetailActivity, description)
			textSize = bodyTextSp
			setTextColor(color(R.color.text_primary))
			setLineSpacing(dp(6).toFloat(), 1.05f)
			setPadding(dp(16), dp(16), dp(16), dp(16))
			background = ContextCompat.getDrawable(
				this@UserGuideItemDetailActivity, R.drawable.bg_book_button
			)
		})
	}

	/** 단계형: 요약 → 단계 · 항목(번호 배지 · 점 · 소제목) → 참고 박스 → 사진. */
	private fun renderSteps(
		container: LinearLayout,
		description: String,
		validImages: List<UserGuideContent.GuideImage>
	) {
		val lines = description.lines().map { it.trim() }.filter { it.isNotEmpty() }
		if (lines.isEmpty()) return

		// 한 줄 요약
		container.addView(GuideText.GuideTextView(this).apply {
			text = GuideText.rich(this@UserGuideItemDetailActivity, lines.first())
			textSize = bodyTextSp + 1f
			setTypeface(typeface, Typeface.BOLD)
			setTextColor(color(R.color.text_primary))
			setLineSpacing(0f, 1.3f)
		})

		val (tips, steps) = lines.drop(1).partition { it.startsWith(TIP_PREFIX) }
		if (steps.isNotEmpty()) addLines(container, steps, topMarginDp = 16, gapDp = 10)
		if (tips.isNotEmpty()) addTipBox(container, tips)
		renderImageGrid(container, validImages, validImages)
	}

	/** 줄마다 하나씩 그린다: "## " 소제목, "1. " 번호 배지, "・ " 점, "💡 " 참고. */
	private fun addLines(container: LinearLayout, lines: List<String>, topMarginDp: Int, gapDp: Int) {
		val box = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			layoutParams = LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
			).apply { topMargin = dp(topMarginDp) }
		}
		lines.forEachIndexed { index, line ->
			val view = buildLine(line)
			val extra = if (line.startsWith("## ") && index > 0) dp(12) else 0
			view.layoutParams = LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
			).apply { topMargin = if (index == 0) 0 else dp(gapDp) + extra }
			box.addView(view)
		}
		container.addView(box)
	}

	private fun bodyView(textSp: Float): TextView = GuideText.GuideTextView(this).apply {
		textSize = textSp
		setTextColor(color(R.color.text_primary))
		setLineSpacing(0f, 1.4f)
	}

	private fun buildLine(line: String): android.view.View {
		if (line.startsWith("## ")) {
			return TextView(this).apply {
				text = GuideText.keepAll(line.removePrefix("## "))
				textSize = bodyTextSp
				setTypeface(typeface, Typeface.BOLD)
				setTextColor(color(R.color.chip_soft_text))
			}
		}
		val step = STEP.matchEntire(line)
		if (step != null) {
			val text = bodyView(bodyTextSp).apply {
				text = GuideText.rich(this@UserGuideItemDetailActivity, step.groupValues[2])
			}
			val size = (text.textSize * 1.5f).toInt()
			val badge = TextView(this).apply {
				this.text = step.groupValues[1]
				textSize = bodyTextSp * 0.85f
				setTypeface(typeface, Typeface.BOLD)
				gravity = android.view.Gravity.CENTER
				setTextColor(color(R.color.chip_soft_text))
				setBackgroundResource(R.drawable.bg_guide_step_badge)
				includeFontPadding = false
				layoutParams = android.widget.FrameLayout.LayoutParams(size, size, android.view.Gravity.CENTER)
			}
			return markedRow(text, badge, size)
		}
		val isTip = line.startsWith(TIP_PREFIX)
		val body = line.replace(Regex("^(・|💡)\\s*"), "")
		val text = bodyView(if (isTip) bodyTextSp - 0.5f else bodyTextSp)
		val labeled = LABELED.matchEntire(body)
		text.text = if (labeled != null) {
			val name = GuideText.keepAll(labeled.groupValues[1])
			val rest = GuideText.rich(this, labeled.groupValues[2])
			android.text.SpannableStringBuilder().apply {
				append(name)
				setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
				append('\n')
				append(rest)
			}
		} else {
			GuideText.rich(this, body)
		}
		val size = (text.textSize * 1.5f).toInt()
		val mark: android.view.View = if (isTip) {
			TextView(this).apply {
				this.text = "💡"
				textSize = bodyTextSp - 0.5f
				gravity = android.view.Gravity.CENTER
				layoutParams = android.widget.FrameLayout.LayoutParams(
					android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
					android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
					android.view.Gravity.CENTER
				)
			}
		} else {
			android.view.View(this).apply {
				setBackgroundResource(R.drawable.bg_guide_dot)
				layoutParams = android.widget.FrameLayout.LayoutParams(dp(6), dp(6), android.view.Gravity.CENTER)
			}
		}
		return markedRow(text, mark, size)
	}

	/** 앞 표시(번호 · 점 · 💡) 칸 + 글. 표시 칸의 높이를 글 한 줄 높이에 맞춰 첫 줄의 가운데에 온다. */
	private fun markedRow(text: TextView, mark: android.view.View, cellWidthPx: Int): android.view.View {
		val cell = android.widget.FrameLayout(this).apply {
			addView(mark)
			layoutParams = LinearLayout.LayoutParams(cellWidthPx, text.lineHeight).apply { marginEnd = dp(8) }
		}
		return LinearLayout(this).apply {
			orientation = LinearLayout.HORIZONTAL
			addView(cell)
			addView(text, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
		}
	}

	/** "💡 참고" 줄들을 옅은 갈색 상자에 모은다. */
	private fun addTipBox(container: LinearLayout, tips: List<String>) {
		val box = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			background = ContextCompat.getDrawable(
				this@UserGuideItemDetailActivity, R.drawable.bg_guide_tips
			)
			setPadding(dp(16), dp(14), dp(16), dp(14))
			layoutParams = LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
			).apply { topMargin = dp(20) }
		}
		tips.forEachIndexed { index, line ->
			val view = buildLine(line)
			view.layoutParams = LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
			).apply { topMargin = if (index == 0) 0 else dp(8) }
			box.addView(view)
		}
		container.addView(box)
	}

	/** 사진들을 2열 그리드로 보여준다. 화면이 아주 좁은 폰(가장 짧은 변이 360dp 미만)에서는
	 * 그리드가 너무 빽빽해지니 한 줄에 한 장씩만 보여준다.
	 * 어느 사진이든 누르면 이 항목의 사진 전체([allImages])를 스와이프로 넘겨보는 전체화면 뷰어가 열린다. */
	private fun renderImageGrid(
		container: LinearLayout,
		images: List<UserGuideContent.GuideImage>,
		allImages: List<UserGuideContent.GuideImage>
	) {
		if (images.isEmpty()) return

		val columns = if (resources.configuration.smallestScreenWidthDp < 360) 1 else 2
		val allResNames = allImages.map { it.resName }

		// 칸 너비를 고정 픽셀로 미리 계산해서 모든 칸에 그대로 쓴다.
		// weight로 나누면 한 줄에 사진이 하나뿐일 때 그 하나가 weight 몫(=줄 전체)을 다 차지해버려서 전체 너비로 커지는 문제가 있었다
		// 고정 너비를 쓰면 사진이 하나여도 칸 하나 크기만 차지하고 나머지는 그냥 빈 공간으로 남는다.
		val screenWidthPx = resources.displayMetrics.widthPixels
		val containerPaddingPx = dp(20) * 2
		val gapPx = dp(10) * (columns - 1)
		val columnWidthPx = (screenWidthPx - containerPaddingPx - gapPx) / columns

		var index = 0
		while (index < images.size) {
			val rowImages = images.subList(index, minOf(index + columns, images.size))
			val row = LinearLayout(this).apply {
				orientation = LinearLayout.HORIZONTAL
				layoutParams = LinearLayout.LayoutParams(
					LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
				).apply { topMargin = dp(16) }
			}
			// 사진이 한 장뿐이어도 그리드 칸(2열이면 절반 너비) 크기 그대로 보여준다
			// 항목마다 사진 개수가 달라도 사진 크기가 들쭉날쭉해 보이지 않게 항상 같은 칸 크기를 쓴다.
			for ((offsetInRow, image) in rowImages.withIndex()) {
				val cell = buildImageCell(image, allResNames, allImages.indexOf(image))
				val cellParams =
					LinearLayout.LayoutParams(columnWidthPx, LinearLayout.LayoutParams.WRAP_CONTENT)
				if (offsetInRow > 0) cellParams.marginStart = dp(10)
				cell.layoutParams = cellParams
				row.addView(cell)
			}
			container.addView(row)
			index += columns
		}
	}

	private fun buildImageCell(
		image: UserGuideContent.GuideImage,
		allResNames: List<String>,
		indexInList: Int
	): LinearLayout {
		val resId = resources.getIdentifier(image.resName, "drawable", packageName)
		return LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL

			val imageView = ImageView(this@UserGuideItemDetailActivity).apply {
				setImageResource(resId)
				adjustViewBounds = true
				scaleType = ImageView.ScaleType.FIT_CENTER
				layoutParams = LinearLayout.LayoutParams(
					LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
				)
				background = ContextCompat.getDrawable(
					this@UserGuideItemDetailActivity, R.drawable.bg_book_button
				)
				setPadding(dp(4), dp(4), dp(4), dp(4))
				isClickable = true
				isFocusable = true
				setOnClickListener {
					UserGuideImageViewerActivity.start(
						this@UserGuideItemDetailActivity, allResNames, indexInList.coerceAtLeast(0)
					)
				}
			}
			addView(imageView)

			if (image.caption != null) {
				val captionView = TextView(this@UserGuideItemDetailActivity).apply {
					text = image.caption
					textSize = 12f
					gravity = android.view.Gravity.CENTER
					setTextColor(color(R.color.text_hint))
					layoutParams = LinearLayout.LayoutParams(
						LinearLayout.LayoutParams.MATCH_PARENT,
						LinearLayout.LayoutParams.WRAP_CONTENT
					).apply { topMargin = dp(4) }
				}
				addView(captionView)
			}
		}
	}

	private fun color(resId: Int): Int = ContextCompat.getColor(this, resId)

	private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}