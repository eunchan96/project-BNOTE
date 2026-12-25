package com.chan.bnote.ui.bible

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.chan.bnote.R
import com.chan.bnote.data.AppSettings
import com.chan.bnote.data.BibleDatabase
import com.chan.bnote.data.bible.BibleBooks
import com.chan.bnote.data.bible.BibleSeeder
import com.chan.bnote.data.bible.BibleVerse
import com.chan.bnote.data.bible.SecondaryVerseText
import com.chan.bnote.data.bible.Translation
import com.chan.bnote.data.bible.bookmark.BibleBookmark
import com.chan.bnote.data.bible.memo.VerseMemo
import com.chan.bnote.data.bible.memo.WordMemo
import com.chan.bnote.data.bible.partialhighlight.PartialHighlight
import com.chan.bnote.data.bible.scrap.Scrap
import com.chan.bnote.data.mypage.CopyFormatter
import com.chan.bnote.data.mypage.RecentChapterView
import com.chan.bnote.data.mypage.readingplan.ReadingProgress
import com.chan.bnote.ui.TopBarActionHandler
import com.chan.bnote.ui.TopBarConfig
import com.chan.bnote.ui.TopBarConfigListener
import com.chan.bnote.ui.appendix.AppendixTextActivity
import com.chan.bnote.ui.appendix.AppendixTextType
import com.chan.bnote.ui.appendix.ResponsiveReadingListActivity
import com.chan.bnote.ui.appendix.TenCommandmentsActivity
import com.chan.bnote.ui.bible.hymn.HymnListActivity
import com.chan.bnote.ui.bible.memo.MemoListActivity
import com.chan.bnote.ui.bible.memo.VerseMemoEditorBottomSheet
import com.chan.bnote.ui.bible.memo.WordMemoEditorBottomSheet
import com.chan.bnote.ui.bible.picker.BookChapterPickerBottomSheet
import com.chan.bnote.ui.bible.picker.TranslationPickerBottomSheet
import com.chan.bnote.ui.bible.scrap.ScrapActivity
import com.chan.bnote.ui.bible.scrap.ScrapGroupPickerBottomSheet
import com.chan.bnote.ui.common.ColorPickerBottomSheet
import com.chan.bnote.ui.common.HighlightColors
import com.chan.bnote.ui.knowledge.BibleKnowledgeHubActivity
import kotlinx.coroutines.launch

/** 부분 하이라이트 대상 (segment: 0=본문, 1=절이 소제목으로 쪼개진 경우의 뒷부분). */
private data class HighlightSelection(
	val verse: Int,
	val start: Int,
	val end: Int,
	val segment: Int
)

/** 한 페이지(장) 분량의 데이터 + 이미 다 만들어진 실제 인터랙티브 어댑터. */
class BiblePageData(
	val verses: List<BibleVerse>,
	val secondaryMap: Map<Int, SecondaryVerseText>?,
	val highlights: Map<Int, List<PartialHighlight>>,
	val verseMemos: Map<Int, VerseMemo>,
	val wordMemos: Map<Int, List<WordMemo>>,
	val isRead: Boolean,
	val hasSermon: Boolean,
	val adapter: VerseAdapter
)

class BibleFragment : Fragment(), TopBarActionHandler {

	companion object {
		/** 재생 툴바의 3초 뒤로/앞으로 버튼이 한 번에 옮기는 길이. */
		private const val AUDIO_SKIP_MS = 3000

		private const val ARG_BOOK_ID = "bookId"
		private const val ARG_CHAPTER = "chapter"
		private const val ARG_VERSE = "verse"

		fun newInstance(bookId: Int, chapter: Int, verse: Int? = null): BibleFragment {
			val fragment = BibleFragment()
			fragment.arguments = android.os.Bundle().apply {
				putInt(ARG_BOOK_ID, bookId)
				putInt(ARG_CHAPTER, chapter)
				if (verse != null) putInt(ARG_VERSE, verse)
			}
			return fragment
		}
	}

	private lateinit var viewPager: ViewPager2
	private lateinit var pageAdapter: BiblePageAdapter

	// 지금 실제로 보이는 페이지(장)의 RecyclerView/VerseAdapter. ViewPager2가 페이지를 바꿀 때마다
	// onPageSelected에서 갱신된다 — 그 외 코드는 예전처럼 이 필드들만 보고 그대로 쓰면 된다.
	private lateinit var recyclerView: RecyclerView
	private lateinit var adapter: VerseAdapter

	private val pageFooters = mutableMapOf<Pair<Int, Int>, BibleReadingFooterAdapter>()
	private var pendingScrollBookId: Int? = null
	private var pendingScrollChapter: Int? = null
	private var pendingScrollVerse: Int? = null

	// 메모 목록/최근 활동에서 "그 구절로 이동한 뒤 메모 편집 시트를 자동으로 띄워달라"는 요청을
	// 잠깐 담아둔다. consumePendingScrollVerse와 같은 시점(페이지 데이터가 다 준비된 뒤)에 함께
	// 소비한다 — 그래야 시트를 열 때 필요한 절 본문 등이 이미 로드돼 있다.
	private var pendingOpenVerseMemo: PendingVerseMemoOpen? = null
	private var pendingOpenWordMemo: PendingWordMemoOpen? = null

	private data class PendingVerseMemoOpen(val bookId: Int, val chapter: Int, val verse: Int)
	private data class PendingWordMemoOpen(
		val bookId: Int,
		val chapter: Int,
		val verse: Int,
		val startOffset: Int,
		val endOffset: Int,
		val segment: Int
	)

	private var currentBookId = 1
	private var currentChapter = 1
	private var primaryTranslation: Translation = Translation.NKRV
	private var secondaryTranslation: Translation? = null
	private var currentFontSize: Int = 16
	private var currentScrollbarVisible = true
	private var currentRedLetterEnabled = true
	private var scrollSpeed = AppSettings.DEFAULT_SCROLL_SPEED

	private var isReadingPlanEnabled = false
	private var isChapterRead = false
	private var isAutoScrollEnabled = false
	private var isAutoScrolling = false

	/** 자동 스크롤 버튼을 상단바 아이콘 대신 오른쪽 아래 플로팅 버튼으로 보여줄지(설정). */
	private var isAutoScrollFloating = false
	private lateinit var autoScrollFab: android.widget.ImageView
	private var autoScrollFabShowsPause = false
	private val autoScrollFabLayoutListener =
		android.view.ViewTreeObserver.OnGlobalLayoutListener { updateAutoScrollFab() }
	private var hasSermonForChapter = false

	/** 지금 장에 해당하는 성경 본문 오류 공지(없으면 null). 있으면 상단바에 경고 아이콘을 띄운다. */
	private var errataNotice: com.chan.bnote.data.notice.Notice? = null

	private val selectedVerses = mutableSetOf<Int>()
	private lateinit var selectionToolbar: View

	private var currentVerses: List<BibleVerse> = emptyList()
	private var currentSecondaryMap: Map<Int, SecondaryVerseText>? = null
	private var currentHighlights: Map<Int, List<PartialHighlight>> = emptyMap()

	private lateinit var highlightColorToolbar: View
	private var pendingHighlightVerses: List<Int>? = null   // 절 탭 선택 → 전체 하이라이트용
	private var pendingHighlightRange: HighlightSelection? = null // 부분 하이라이트용

	private var currentVerseMemos: Map<Int, VerseMemo> = emptyMap()
	private var currentWordMemos: Map<Int, List<WordMemo>> = emptyMap()

	private var audioController: BibleAudioController? = null

	// 하단바의 성경 탭 아이콘을 길게 누르면 뜨는 재생 툴바(3초 뒤로·재생/일시정지·3초 앞으로 + 재생바 + 설정).
	private lateinit var audioToolbar: View
	private lateinit var audioPlayPauseButton: android.widget.ImageView
	private lateinit var audioRewindButton: View
	private lateinit var audioForwardButton: View
	private lateinit var audioSeekBar: android.widget.SeekBar
	private lateinit var audioSettingsButton: android.widget.ImageView
	private var isUserSeekingAudio = false

	// 재생 툴바가 열려 있을 때만 켜져서, 뒤로가기를 누르면 앱을 나가는 대신 툴바를 닫는다.
	private val audioToolbarBackCallback = object : androidx.activity.OnBackPressedCallback(false) {
		override fun handleOnBackPressed() {
			hideAudioToolbar()
		}
	}

	private val audioProgressRunnable = object : Runnable {
		override fun run() {
			updateAudioToolbar()
			autoScrollHandler.postDelayed(this, 500L)
		}
	}

	private val autoScrollHandler = android.os.Handler(android.os.Looper.getMainLooper())

	/**
	 * 자동 스크롤. 화면이 그려지는 매 프레임마다(Choreographer) 지난 프레임 이후 흐른 시간만큼만 내려서
	 * 부드럽게 움직인다. 소수점 아래로 남은 픽셀은 모아 뒀다가 1px이 되면 함께 움직인다.
	 *
	 * 예전엔 smoothScrollBy를 일정 간격으로 불렀는데, 그러면 목록이 계속 "스크롤 중" 상태라 절을 탭해도
	 * 스크롤을 멈추는 데만 터치가 쓰여서 절이 선택되지 않았다. 그래서 scrollBy(바로 이동)로 바꿨더니
	 * 20~50ms마다 3~7px씩 뚝뚝 끊겨 보였다 — 이제 같은 속도를 프레임 단위로 잘게 나눠서 부드럽게 한다.
	 */
	private val choreographer: android.view.Choreographer by lazy { android.view.Choreographer.getInstance() }
	private var lastAutoScrollFrameNanos = 0L
	private var autoScrollRemainderPx = 0f

	private val autoScrollFrameCallback = object : android.view.Choreographer.FrameCallback {
		override fun doFrame(frameTimeNanos: Long) {
			if (!::recyclerView.isInitialized) return
			// 장의 맨 끝(하단 여백까지)에 닿으면 더 내려갈 곳이 없으니 자동 스크롤을 멈추고, 상단바 버튼도 재생 아이콘으로 되돌린다.
			if (!recyclerView.canScrollVertically(1)) {
				isAutoScrolling = false
				notifyTopBarChanged()
				return
			}
			if (lastAutoScrollFrameNanos != 0L) {
				// 앱이 잠깐 멈췄다 돌아온 경우 한 번에 크게 튀지 않도록 프레임 간격은 최대 50ms로 본다.
				val elapsedMs =
					((frameTimeNanos - lastAutoScrollFrameNanos) / 1_000_000f).coerceIn(0f, 50f)
				autoScrollRemainderPx += autoScrollPxPerMs() * elapsedMs
				val dy = autoScrollRemainderPx.toInt()
				if (dy > 0) {
					recyclerView.scrollBy(0, dy)
					autoScrollRemainderPx -= dy
				}
			}
			lastAutoScrollFrameNanos = frameTimeNanos
			choreographer.postFrameCallback(this)
		}
	}

	/**
	 * 속도 1~10 → 초당 3~28.5dp(1단계 오를 때마다 약 2.8dp씩). 기본 5는 초당 약 14dp, 7은 초당 20dp.
	 * dp로 정해서 화면 밀도가 다른 폰에서도 같은 빠르기로 보이게 한다.
	 * (1.15까지의 가장 느린 1단계가 초당 약 20dp였다 — 그 빠르기를 7단계에 맞췄다.)
	 */
	private fun autoScrollPxPerMs(): Float {
		val dpPerSecond = 3f + (scrollSpeed - 1) * (17f / 6f)
		return dpPerSecond * resources.displayMetrics.density / 1000f
	}

	private val scrapLauncher = registerForActivityResult(
		androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
	) { result ->
		if (result.resultCode == android.app.Activity.RESULT_OK) {
			val bookId = result.data?.getIntExtra("bookId", -1) ?: return@registerForActivityResult
			val chapter =
				result.data?.getIntExtra("chapter", -1) ?: return@registerForActivityResult
			val verse = result.data?.getIntExtra("verse", -1) ?: return@registerForActivityResult
			if (bookId > 0 && chapter > 0) {
				loadChapter(bookId, chapter, scrollToVerse = if (verse > 0) verse else null)
			}
		}
	}

	private val bibleSearchLauncher = registerForActivityResult(
		ActivityResultContracts.StartActivityForResult()
	) { result ->
		if (result.resultCode == Activity.RESULT_OK) {
			val data = result.data ?: return@registerForActivityResult
			val bookId = data.getIntExtra(BibleSearchActivity.EXTRA_RESULT_BOOK_ID, -1)
			val chapter = data.getIntExtra(BibleSearchActivity.EXTRA_RESULT_CHAPTER, -1)
			val verse = data.getIntExtra(BibleSearchActivity.EXTRA_RESULT_VERSE, -1)
			if (bookId > 0 && chapter > 0) {
				loadChapter(bookId, chapter, scrollToVerse = if (verse > 0) verse else null)
			}
		}
	}

	private val bookmarkLauncher = registerForActivityResult(
		ActivityResultContracts.StartActivityForResult()
	) { result ->
		if (result.resultCode == Activity.RESULT_OK) {
			val data = result.data ?: return@registerForActivityResult
			val bookId = data.getIntExtra(BookmarkListActivity.EXTRA_RESULT_BOOK_ID, -1)
			val chapter = data.getIntExtra(BookmarkListActivity.EXTRA_RESULT_CHAPTER, -1)
			val verse = data.getIntExtra(BookmarkListActivity.EXTRA_RESULT_VERSE, -1)
			if (bookId > 0 && chapter > 0) {
				loadChapter(bookId, chapter, scrollToVerse = if (verse > 0) verse else null)
			}
		}
	}

	override fun onCreateView(
		inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
	): View {
		return inflater.inflate(R.layout.fragment_bible, container, false)
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)

		val savedPrimaryCode = AppSettings.getPrimaryTranslation(requireContext())
		primaryTranslation =
			Translation.values().firstOrNull { it.code == savedPrimaryCode } ?: Translation.NKRV

		val savedSecondaryCode = AppSettings.getSecondaryTranslation(requireContext())
		secondaryTranslation = Translation.values().firstOrNull { it.code == savedSecondaryCode }

		currentFontSize = AppSettings.getFontSize(requireContext())
		currentScrollbarVisible = AppSettings.isBibleScrollbarVisible(requireContext())
		currentRedLetterEnabled = AppSettings.isRedLetterEnabled(requireContext())
		isReadingPlanEnabled = AppSettings.isReadingPlanEnabled(requireContext())
		isAutoScrollEnabled = AppSettings.isAutoScrollEnabled(requireContext())
		isAutoScrollFloating = AppSettings.isAutoScrollFloatingMode(requireContext())
		scrollSpeed = AppSettings.getScrollSpeed(requireContext())

		viewPager = view.findViewById(R.id.view_pager_bible)
		pageAdapter = BiblePageAdapter(this)
		viewPager.offscreenPageLimit = 1
		viewPager.isUserInputEnabled = AppSettings.isChapterSwipeEnabled(requireContext())
		viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
			override fun onPageSelected(position: Int) {
				super.onPageSelected(position)
				onBiblePageSettled(position)
			}
		})

		selectionToolbar = view.findViewById(R.id.container_selection_toolbar)
		highlightColorToolbar = view.findViewById(R.id.scroll_highlight_toolbar)

		audioController = BibleAudioController(
			context = requireContext(),
			scope = viewLifecycleOwner.lifecycleScope,
			currentChapter = { currentBookId to currentChapter },
			onChapterFinished = {
				// 한 장을 다 들으면 다음 장으로 넘긴다 — 페이지가 바뀌면 onBiblePageSettled에서 이어서 재생된다.
				if (viewPager.currentItem < pageAdapter.itemCount - 1) {
					viewPager.currentItem = viewPager.currentItem + 1
				} else {
					audioController?.release()
					onAudioStateChanged()
				}
			},
			onStateChanged = { onAudioStateChanged() }
		)
		setupAudioToolbar(view)
		audioController?.refreshAvailability()

		// 자동 스크롤 플로팅 버튼. 하단 툴바가 뜨고 닫힐 때마다 레이아웃이 다시 잡히므로, 그때 위치를 맞춘다.
		autoScrollFab = view.findViewById(R.id.btn_auto_scroll_floating)
		autoScrollFab.setOnClickListener { onAutoScrollButtonClicked() }
		view.viewTreeObserver.addOnGlobalLayoutListener(autoScrollFabLayoutListener)
		updateAutoScrollFab()

		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(requireContext().applicationContext)
			BibleSeeder.seedIfEmpty(requireContext().applicationContext, db)
			BibleChapterIndex.ensureLoaded(db, primaryTranslation.code)

			val startBookId = arguments?.getInt(ARG_BOOK_ID)
				?: AppSettings.getLastReadBookId(requireContext())
			val startChapter = arguments?.getInt(ARG_CHAPTER)
				?: AppSettings.getLastReadChapter(requireContext())
			val startVerse = arguments?.takeIf { it.containsKey(ARG_VERSE) }?.getInt(ARG_VERSE)

			currentBookId = startBookId
			currentChapter = startChapter
			pendingScrollBookId = startBookId
			pendingScrollChapter = startChapter
			pendingScrollVerse = startVerse

			viewPager.adapter = pageAdapter
			viewPager.setCurrentItem(BibleChapterIndex.positionOf(startBookId, startChapter), false)
		}

		view.findViewById<TextView>(R.id.btn_cancel_selection).setOnClickListener {
			clearSelection()
		}
		view.findViewById<TextView>(R.id.btn_toolbar_bookmark).setOnClickListener {
			onBookmarkButtonClicked()
		}
		view.findViewById<TextView>(R.id.btn_toolbar_scrap).setOnClickListener {
			onScrapButtonClicked()
		}
		view.findViewById<TextView>(R.id.btn_toolbar_highlight).setOnClickListener {
			pendingHighlightVerses = selectedVerses.toList()
			pendingHighlightRange = null
			showHighlightColorToolbar()
		}
		view.findViewById<TextView>(R.id.btn_toolbar_copy).setOnClickListener {
			onCopyButtonClicked()
		}
		view.findViewById<TextView>(R.id.btn_cancel_highlight_toolbar).setOnClickListener {
			hideHighlightColorToolbar()
		}
		view.findViewById<TextView>(R.id.btn_remove_highlight).setOnClickListener {
			removeHighlight()
		}
		view.findViewById<TextView>(R.id.btn_toolbar_memo).setOnClickListener {
			onMemoButtonClicked()
		}
		view.findViewById<TextView>(R.id.btn_toolbar_memorize).setOnClickListener {
			onMemorizeButtonClicked()
		}
	}

	override fun getTopBarConfig() = TopBarConfig(
		title = "${BibleBooks.nameOf(currentBookId)} ${currentChapter}${
			BibleBooks.chapterUnit(
				currentBookId
			)
		}",
		showTranslationButton = true,
		showSearch = true,
		showBookmarks = true,
		showMenu = true,
		showChapterNav = true,
		showReadingPlanCheck = isReadingPlanEnabled && !AppSettings.isReadingCheckBottomButtonMode(
			requireContext()
		),
		isChapterRead = isChapterRead,
		showAutoScrollButton = isAutoScrollEnabled && !isAutoScrollFloating,
		isAutoScrolling = isAutoScrolling,
		showSermonIcon = hasSermonForChapter,
		showErrataIcon = errataNotice != null
	)

	override fun onLocationClicked() {
		val sheet = BookChapterPickerBottomSheet(primaryTranslation.code, currentBookId)
		sheet.onVerseSelected = { bookId, chapter, verse ->
			loadChapter(bookId, chapter, scrollToVerse = verse)
		}
		sheet.show(parentFragmentManager, "book_chapter_picker")
	}

	override fun onTranslationClicked() {
		val sheet = TranslationPickerBottomSheet(primaryTranslation, secondaryTranslation)
		sheet.onTranslationsSelected = { primary, secondary ->
			primaryTranslation = primary
			secondaryTranslation = secondary
			AppSettings.setPrimaryTranslation(requireContext(), primary.code)
			AppSettings.setSecondaryTranslation(requireContext(), secondary?.code)

			// 번역본만 바뀌는 거라 지금 보고 있던 절 그대로 유지해야 하는데, 그냥 다시 그리면 맨 위(1절)로
			// 올라가 버린다. 그래서 지금 화면에 보이는 첫 절을 미리 기억해뒀다가 그 절로 다시 스크롤한다.
			if (::recyclerView.isInitialized) {
				val layoutManager =
					recyclerView.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager
				val firstVisiblePosition = layoutManager?.findFirstVisibleItemPosition() ?: -1
				val visibleVerse = currentVerses.getOrNull(firstVisiblePosition)?.verse
				if (visibleVerse != null) {
					pendingScrollBookId = currentBookId
					pendingScrollChapter = currentChapter
					pendingScrollVerse = visibleVerse
				}
			}

			// 번역본이 바뀌면 모든 페이지의 본문이 다 바뀌어야 하니, 지금 페이지들을 전부 다시 그리게 한다.
			pageFooters.clear()
			pageAdapter.notifyDataSetChanged()
			onBiblePageSettled(viewPager.currentItem)
		}
		sheet.show(parentFragmentManager, "translation_picker")
	}

	override fun onSearchClicked() {
		bibleSearchLauncher.launch(
			BibleSearchActivity.createIntent(
				requireContext(),
				primaryTranslation.code
			)
		)
	}

	override fun onBookmarksClicked() {
		bookmarkLauncher.launch(BookmarkListActivity.createIntent(requireContext()))
	}

	override fun onMenuClicked() {
		val dialog = BibleMenuDialogFragment(
			isReadingPlanEnabled = isReadingPlanEnabled,
			isAutoScrollEnabled = isAutoScrollEnabled,
			isDndEnabled = isDndCurrentlyOn()
		)
		dialog.onScrapClicked = {
			scrapLauncher.launch(
				android.content.Intent(
					requireContext(),
					ScrapActivity::class.java
				)
			)
		}
		dialog.onHymnClicked = {
			HymnListActivity.start(requireContext())
		}
		dialog.onHighlightClicked = {
			startActivity(Intent(requireContext(), HighlightListActivity::class.java))
		}
		dialog.onMemoClicked = {
			startActivity(MemoListActivity.verseMemoIntent(requireContext()))
		}
		dialog.onAppendixItemSelected = { itemName ->
			when (itemName) {
				"주기도문" -> AppendixTextActivity.start(
					requireContext(),
					AppendixTextType.LORDS_PRAYER
				)

				"사도신경" -> AppendixTextActivity.start(
					requireContext(),
					AppendixTextType.APOSTLES_CREED
				)

				"십계명" -> startActivity(
					Intent(
						requireContext(),
						TenCommandmentsActivity::class.java
					)
				)

				"교독문" -> startActivity(
					Intent(
						requireContext(),
						ResponsiveReadingListActivity::class.java
					)
				)
			}
		}
		dialog.onReadingPlanToggled = { enabled ->
			isReadingPlanEnabled = enabled
			AppSettings.setReadingPlanEnabled(requireContext(), enabled)
			notifyTopBarChanged()
			updateReadingCheckBottomButton()
		}
		dialog.onAutoScrollToggled = { enabled ->
			isAutoScrollEnabled = enabled
			AppSettings.setAutoScrollEnabled(requireContext(), enabled)
			if (!enabled) {
				isAutoScrolling = false
				stopAutoScroll()
			}
			notifyTopBarChanged()
		}
		dialog.onDndToggleRequested = { checked -> requestDndToggle(checked) }
		dialog.onBibleKnowledgeClicked = {
			startActivity(Intent(requireContext(), BibleKnowledgeHubActivity::class.java))
		}
		dialog.show(parentFragmentManager, "bible_menu")
	}

	/** 방해금지 권한이 있고, 실제로 지금 방해금지 모드가 켜져 있는지. */
	private fun isDndCurrentlyOn(): Boolean {
		val nm = requireContext().getSystemService(android.content.Context.NOTIFICATION_SERVICE)
				as android.app.NotificationManager
		if (!nm.isNotificationPolicyAccessGranted) return false
		return nm.currentInterruptionFilter != android.app.NotificationManager.INTERRUPTION_FILTER_ALL
	}

	/** 방해금지 모드를 켜거나 끈다. 권한이 없으면 설정 화면으로 보내고 false를 반환한다(스위치는 다시
	 * 원래대로 되돌아간다 — 실제로 권한을 받고 나서 다시 켜야 한다). */
	private fun requestDndToggle(turnOn: Boolean): Boolean {
		val context = requireContext()
		val nm = context.getSystemService(android.content.Context.NOTIFICATION_SERVICE)
				as android.app.NotificationManager

		if (!nm.isNotificationPolicyAccessGranted) {
			Toast.makeText(
				context,
				"방해금지 모드를 켜려면 '방해금지 권한'을 허용해야 해요. 설정 화면에서 BNOTE를 찾아 허용해주세요.",
				Toast.LENGTH_LONG
			).show()
			try {
				startActivity(
					android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
				)
			} catch (e: Exception) {
				// 일부 기기/OS 버전에서 이 설정 화면 자체가 없을 수 있음 — 조용히 무시.
			}
			return false
		}

		nm.setInterruptionFilter(
			if (turnOn) android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
			else android.app.NotificationManager.INTERRUPTION_FILTER_ALL
		)
		return true
	}

	/** ViewPager2가 새 페이지에 자리잡았을 때(스와이프든, setCurrentItem 호출이든) 불린다.
	 * 이 장을 "진짜 현재 장"으로 취급하도록 프래그먼트 레벨 상태를 전부 다시 맞춘다. */
	/** 페이지 하나의 데이터/어댑터가 다 준비됐을 때 BiblePageAdapter가 불러준다. onBiblePageSettled의
	 * 뷰홀더 조회가 타이밍상 아직 준비 안 된 페이지를 못 찾는 경우가 있어서, 그 보완으로 여기서도
	 * "지금 보이는 장이 맞으면" recyclerView/adapter를 채워준다. 이게 없으면 lateinit adapter가 아직
	 * 초기화되기 전에 절을 탭했을 때 앱이 튕길 수 있다.
	 *
	 * 절 선택 배경색이 가끔 안 바뀌던 버그: loadPageData()는 로딩을 "시작하는" 시점에 selectedVerses를
	 * 스냅샷으로 찍어서 새 VerseAdapter의 초기 선택 상태로 넘기는데, 그 로딩(코루틴으로 DB 조회 여러
	 * 번)이 끝나기 전에 사용자가 절을 탭하면 selectedVerses(진짜 소스)는 정확히 바뀌지만 화면엔 아직
	 * 옛 어댑터가 붙어있어서(새 어댑터로 막 교체되는 중) 그 탭이 반영될 화면이 없다. 로딩이 끝나고
	 * 새 어댑터가 붙을 땐 이미 지나버린 스냅샷을 쓰므로 그 사이에 탭한 절이 빠진 채로 나온다.
	 * 그래서 새 어댑터를 붙인 직후 스냅샷이 아니라 "지금" 진짜 selectedVerses로 한 번 더 강제
	 * 동기화한다. */
	fun onPageDataReady(
		bookId: Int,
		chapter: Int,
		pageRecyclerView: RecyclerView,
		pageAdapter: VerseAdapter
	) {
		if (bookId != currentBookId || chapter != currentChapter) return
		recyclerView = pageRecyclerView
		adapter = pageAdapter
		adapter.updateSelection(selectedVerses.toSet())
	}

	private fun onBiblePageSettled(position: Int) {
		val (bookId, chapter) = BibleChapterIndex.chapterAt(position) ?: return
		val changed = bookId != currentBookId || chapter != currentChapter
		currentBookId = bookId
		currentChapter = chapter

		if (changed) {
			clearSelection()
			stopAutoScroll()
			isAutoScrolling = false
			audioController?.onChapterChanged(bookId, chapter)
		}
		AppSettings.setLastRead(requireContext(), bookId, chapter)

		// ViewPager2가 인접 페이지를 미리 만들어둔(prefetch) 경우 BiblePageAdapter.bind()가 다시
		// 안 불릴 수 있어서, 그 안에서만 소비하던 "이동 후 메모 시트 자동 열기" 요청이 놓치는 문제가
		// 있었다(다른 장으로 이동하면 스크롤만 되고 시트가 안 뜨다가, 나중에 그 페이지가 결국
		// bind()될 때—예: 다른 메모 칩을 눌렀을 때—뒤늦게 그 옛날 요청이 실행돼서 엉뚱한 메모가
		// 열리는 것처럼 보였다). onPageSelected로 항상 확실히 불리는 여기서도 같이 소비한다.
		consumePendingMemoOpen(bookId, chapter)

		// ViewPager2 안쪽 RecyclerView에서 지금 페이지의 뷰홀더를 찾아 recyclerView/adapter를 갱신한다.
		val innerRecyclerView = viewPager.getChildAt(0) as? RecyclerView
		val holder =
			innerRecyclerView?.findViewHolderForAdapterPosition(position) as? BiblePageAdapter.PageViewHolder
		// 뷰홀더를 찾았으면 recyclerView/adapter 필드를 이 페이지 것으로 맞춰 둔다(절 스크롤은 아래 코루틴의
		// applyPendingScrollWhenPageReady가 페이지가 준비됐는지 직접 확인하고 처리한다).
		holder?.currentRecyclerView()?.let { rv ->
			recyclerView = rv
			(rv.adapter as? androidx.recyclerview.widget.ConcatAdapter)
				?.adapters
				?.filterIsInstance<VerseAdapter>()
				?.firstOrNull()
				?.let {
					adapter = it
					// onPageDataReady와 같은 이유로, 여기서 찾은 어댑터도 스냅샷이 아니라
					// 지금 진짜 selectedVerses로 강제 동기화해서 선택 배경색이 어긋나지 않게 한다.
					adapter.updateSelection(selectedVerses.toSet())
				}
		}

		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(requireContext().applicationContext)
			currentVerses = db.bibleDao().getVerses(primaryTranslation.code, bookId, chapter)

			// 전에 열어둔 페이지라 bind()가 다시 안 불려도 요청한 절로 가도록, 여기서도 처리한다.
			applyPendingScrollWhenPageReady(bookId, chapter)

			currentSecondaryMap = secondaryTranslation?.let { sec ->
				db.bibleDao().getVerses(sec.code, bookId, chapter)
					.associate { it.verse to SecondaryVerseText(it.text, it.text2) }
			}
			currentHighlights = db.partialHighlightDao()
				.getForChapter(primaryTranslation.code, bookId, chapter)
				.groupBy { it.verse }
			currentVerseMemos =
				db.verseMemoDao().getForChapter(bookId, chapter).associateBy { it.verse }
			currentWordMemos =
				db.wordMemoDao().getForChapter(primaryTranslation.code, bookId, chapter)
					.groupBy { it.verse }
			isChapterRead = db.readingProgressDao().get(bookId, chapter) != null
			hasSermonForChapter = db.sermonDao().getByBookChapter(bookId, chapter).isNotEmpty()
			refreshErrataNotice()
			db.recentChapterViewDao().upsert(RecentChapterView(bookId = bookId, chapter = chapter))

			notifyTopBarChanged()
			updateReadingCheckBottomButton()
		}
	}

	/** 한 페이지(장) 분량의 본문 · 하이라이트 · 북마크 · 메모를 전부 불러와서 실제 인터랙티브
	 * VerseAdapter까지 만들어서 반환한다. BiblePageAdapter가 페이지를 바인딩할 때 이걸 부른다.
	 * 콜백들은 currentBookId/currentChapter를 참조하는데, 이 값들은 onBiblePageSettled에서 항상
	 * "지금 보이는 페이지"에 맞게 갱신돼 있으므로 실제로 상호작용이 일어날 땐 항상 정확하다. */
	suspend fun loadPageData(bookId: Int, chapter: Int): BiblePageData {
		val db = BibleDatabase.getInstance(requireContext().applicationContext)
		val verses = db.bibleDao().getVerses(primaryTranslation.code, bookId, chapter)
		val secondaryMap = secondaryTranslation?.let { sec ->
			db.bibleDao().getVerses(sec.code, bookId, chapter)
				.associate { it.verse to SecondaryVerseText(it.text, it.text2) }
		}
		val bookmarkMap = db.bookmarkDao().getBookmarksForChapter(bookId, chapter)
			.associateBy { it.verse }.toMutableMap()
		val isRead = db.readingProgressDao().get(bookId, chapter) != null
		val hasSermon = db.sermonDao().getByBookChapter(bookId, chapter).isNotEmpty()
		val highlights = db.partialHighlightDao()
			.getForChapter(primaryTranslation.code, bookId, chapter)
			.groupBy { it.verse }
		val verseMemos = db.verseMemoDao().getForChapter(bookId, chapter).associateBy { it.verse }
		val wordMemos = db.wordMemoDao().getForChapter(primaryTranslation.code, bookId, chapter)
			.groupBy { it.verse }

		val initialSelection = if (bookId == currentBookId && chapter == currentChapter) {
			selectedVerses.toSet()
		} else {
			emptySet()
		}

		val pageAdapterInstance = VerseAdapter(
			verses = verses,
			secondaryTextByVerse = secondaryMap,
			bookmarks = bookmarkMap,
			fontSize = currentFontSize,
			selectedVerses = initialSelection,
			highlightsByVerse = highlights,
			verseMemos = verseMemos,
			wordMemosByVerse = wordMemos,
			showRedLetter = currentRedLetterEnabled,
			onVerseTap = { verseNum -> toggleVerseSelection(verseNum) },
			onVerseMemoView = { verseNum, memo -> showVerseMemoDialog(verseNum, memo) },
			onHighlightRequested = { verseNum, start, end, segment ->
				pendingHighlightRange = HighlightSelection(verseNum, start, end, segment)
				pendingHighlightVerses = null
				showHighlightColorToolbar()
			},
			onWordMemoCreate = { verseNum, start, end, segment ->
				showWordMemoEditDialog(verseNum, start, end, segment, null)
			},
			onWordMemoView = { verseNum, memo -> showWordMemoViewDialog(verseNum, memo) },
			onGestureHoldStart = {
				if (::viewPager.isInitialized) viewPager.isUserInputEnabled = false
			},
			onGestureHoldEnd = {
				if (::viewPager.isInitialized) {
					viewPager.isUserInputEnabled =
						AppSettings.isChapterSwipeEnabled(requireContext())
				}
			}
		)

		return BiblePageData(
			verses,
			secondaryMap,
			highlights,
			verseMemos,
			wordMemos,
			isRead,
			hasSermon,
			pageAdapterInstance
		)
	}

	/** 페이지마다 자기만의 "읽음 표시" 하단 버튼(footer)을 갖는다. */
	fun createFooterAdapterFor(
		bookId: Int,
		chapter: Int,
		isRead: Boolean
	): BibleReadingFooterAdapter {
		val bottomSpace = (resources.displayMetrics.heightPixels * 0.3f).toInt()
		val footer =
			BibleReadingFooterAdapter(bottomSpace) { onReadingCheckToggledForPage(bookId, chapter) }
		val shouldShow =
			isReadingPlanEnabled && AppSettings.isReadingCheckBottomButtonMode(requireContext())
		footer.update(shouldShow, isRead)
		return footer
	}

	fun registerPageFooter(bookId: Int, chapter: Int, footer: BibleReadingFooterAdapter) {
		pageFooters[bookId to chapter] = footer
	}

	/**
	 * "그 장에 도착하면 이 절로 스크롤" 요청을, 그 장 페이지가 실제로 화면에 붙고 본문까지 채워진 뒤에 처리한다.
	 *
	 * 전에 한 번 열어서 ViewPager2가 들고 있던 페이지로 이동하면 BiblePageAdapter.bind()가 다시 불리지 않아서
	 * 그쪽에서 요청을 처리하지 못하고, 이동 직후엔 뷰홀더를 바로 못 찾는 경우도 있었다. 그래서 장 선택 · 하이라이트
	 * 절 이동처럼 특정 절로 가야 하는 경우에도 그 페이지가 마지막으로 보던 위치에 그대로 머물렀다.
	 * 이제 페이지가 준비될 때까지 잠깐씩(최대 [attemptsLeft]번) 다시 확인해서 처리한다. 이전 · 다음 장 이동은
	 * 요청 자체를 만들지 않으므로 지금처럼 그 장을 마지막으로 보던 위치가 유지된다.
	 */
	private fun applyPendingScrollWhenPageReady(bookId: Int, chapter: Int, attemptsLeft: Int = 10) {
		if (pendingScrollBookId != bookId || pendingScrollChapter != chapter) return // 이미 처리됨(bind 쪽 등)
		if (!::viewPager.isInitialized || view == null) return

		val holder = resolveCurrentPageViewHolder()
		val pageRecyclerView = holder?.currentRecyclerView()
		val ready =
			holder != null && holder.boundBookId == bookId && holder.boundChapter == chapter &&
					pageRecyclerView?.adapter != null
		if (!ready) {
			if (attemptsLeft > 0) {
				viewPager.postDelayed({
					applyPendingScrollWhenPageReady(
						bookId,
						chapter,
						attemptsLeft - 1
					)
				}, 50)
			}
			return
		}

		val verseNum = consumePendingScrollVerse(bookId, chapter) ?: return
		val index = currentVerses.indexOfFirst { it.verse == verseNum }.coerceAtLeast(0)
		recyclerView = pageRecyclerView!!
		// scrollToPosition은 아래쪽 절로 갈 때 그 절을 화면 맨 아래에 맞추므로, 맨 위에 오도록 offset 0으로 맞춘다.
		(pageRecyclerView.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(
			index,
			0
		)
			?: pageRecyclerView.scrollToPosition(index)
	}

	/** loadChapter(bookId, chapter, scrollToVerse)로 요청해둔 "그 장에 도착하면 이 절로 스크롤"
	 * 요청을 페이지가 로드될 때 한 번만 꺼내 쓴다. */
	fun consumePendingScrollVerse(bookId: Int, chapter: Int): Int? {
		if (pendingScrollBookId == bookId && pendingScrollChapter == chapter) {
			val verse = pendingScrollVerse
			pendingScrollBookId = null
			pendingScrollChapter = null
			pendingScrollVerse = null
			return verse
		}
		return null
	}

	/** 메모 목록 화면·마이페이지 최근 활동에서 "이 구절 메모 보러 가기"를 눌렀을 때 호출한다.
	 * 실제로 그 장으로 이동해서 페이지가 다 준비된 뒤(consumePendingMemoOpen) 시트가 뜬다. */
	fun requestOpenVerseMemoAfterNavigate(bookId: Int, chapter: Int, verse: Int) {
		pendingOpenVerseMemo = PendingVerseMemoOpen(bookId, chapter, verse)
	}

	/** 위와 같은 이유로, 단어 메모 버전. 시작/끝 오프셋까지 알아야 어떤 단어 메모인지 특정할 수 있다. */
	fun requestOpenWordMemoAfterNavigate(
		bookId: Int,
		chapter: Int,
		verse: Int,
		startOffset: Int,
		endOffset: Int,
		segment: Int
	) {
		pendingOpenWordMemo =
			PendingWordMemoOpen(bookId, chapter, verse, startOffset, endOffset, segment)
	}

	/** consumePendingScrollVerse와 같은 시점에 불러준다 — 스크롤까지 끝난 뒤 시트를 띄워야
	 * 자연스럽다. 요청이 지금 페이지(bookId, chapter) 것이 아니면 조용히 버린다(다른 데로
	 * 이동해버린 경우 등). */
	fun consumePendingMemoOpen(bookId: Int, chapter: Int) {
		pendingOpenVerseMemo?.let { req ->
			pendingOpenVerseMemo = null
			if (req.bookId == bookId && req.chapter == chapter) {
				showVerseMemoEditDialog(req.verse, currentVerseMemos[req.verse])
			}
		}
		pendingOpenWordMemo?.let { req ->
			pendingOpenWordMemo = null
			if (req.bookId == bookId && req.chapter == chapter) {
				showWordMemoEditDialog(req.verse, req.startOffset, req.endOffset, req.segment, null)
			}
		}
	}

	/** 상단 아이콘이든 하단 버튼이든, 읽음 표시를 누르면 결국 이걸 탄다. */
	private fun onReadingCheckToggledForPage(bookId: Int, chapter: Int) {
		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(requireContext().applicationContext)
			val wasRead = db.readingProgressDao().get(bookId, chapter) != null
			if (wasRead) {
				db.readingProgressDao().delete(bookId, chapter)
			} else {
				db.readingProgressDao().upsert(ReadingProgress(bookId = bookId, chapter = chapter))
			}
			val nowRead = !wasRead

			val shouldShow =
				isReadingPlanEnabled && AppSettings.isReadingCheckBottomButtonMode(requireContext())
			pageFooters[bookId to chapter]?.update(shouldShow, nowRead)

			if (bookId == currentBookId && chapter == currentChapter) {
				isChapterRead = nowRead
				notifyTopBarChanged()
			}
		}
	}

	override fun onPrevChapterClicked() {
		val position = viewPager.currentItem
		if (position > 0) {
			viewPager.currentItem = position - 1
		} else {
			Toast.makeText(requireContext(), "첫 장입니다", Toast.LENGTH_SHORT).show()
		}
	}

	override fun onNextChapterClicked() {
		val position = viewPager.currentItem
		if (position < pageAdapter.itemCount - 1) {
			viewPager.currentItem = position + 1
		} else {
			Toast.makeText(requireContext(), "마지막 장입니다", Toast.LENGTH_SHORT).show()
		}
	}

	/** 탭이 유지되는 프래그먼트라 onViewCreated는 다시 안 불리므로, 설정 화면에서 바뀐 값(글자 크기 등)을
	 * 여기서 다시 확인해서 반영한다. hide()/show() 방식의 탭 전환은 onResume이 아니라 이 콜백을 탄다. */
	override fun onHiddenChanged(hidden: Boolean) {
		super.onHiddenChanged(hidden)
		// 다른 탭에 다녀와도 멈춰 둔 재생 위치는 그대로 둔다 — 같은 장으로 돌아오면 이어서 들을 수 있다.
		// (다른 책이나 장으로 넘기면 그때 BibleAudioController.onChapterChanged가 위치를 잊는다.)
		if (hidden) hideAudioToolbar()
		if (!hidden) refreshOnReturnToTab()
	}

	override fun onResume() {
		super.onResume()
		refreshOnReturnToTab()
	}

	/**
	 * 장을 넘길 때만 기록하면, 한 장을 띄워 둔 채 다른 탭에 다녀오거나 앱을 다시 열어 읽는 경우가
	 * 마이페이지 "최근 활동"에서 뒤로 밀린다. 성경 화면으로 돌아올 때도 지금 장을 다시 기록한다.
	 */
	private fun recordRecentChapter() {
		// 다른 탭을 보는 중에도 onResume은 불리므로, 성경 탭이 실제로 보일 때만 남긴다.
		if (isHidden) return
		val bookId = currentBookId
		val chapter = currentChapter
		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(requireContext().applicationContext)
			db.recentChapterViewDao().upsert(RecentChapterView(bookId = bookId, chapter = chapter))
		}
	}

	/** 탭 전환이나 설정 화면 등 다른 곳에서 돌아왔을 때, 그 사이에 바뀌었을 수 있는 것들을 다시 확인한다:
	 * 글자 크기, 성경읽기표 표시 방식/상태, 그리고 그 사이에 이 장에 설교노트가 추가/삭제됐을 수도 있으니
	 * 설교 아이콘 표시 여부까지. */
	private fun refreshOnReturnToTab() {
		// 앱 정보에서 음성 폴더를 고르거나 해제하고 돌아왔을 수 있다(본문 로딩 여부와 무관하게 확인).
		audioController?.refreshAvailability()
		if (!::adapter.isInitialized) return
		recordRecentChapter()
		val newFontSize = AppSettings.getFontSize(requireContext())
		if (newFontSize != currentFontSize) {
			currentFontSize = newFontSize
			adapter.updateFontSize(currentFontSize)
			// ViewPager2가 offscreenPageLimit만큼 앞뒤 장을 미리 로드해두는데, 그 페이지들은 설정을 바꾸기 전에 이미 만들어진 오래된 크기를 그대로 들고 있다.
			// 게다가 RecyclerView 자체 prefetch(GapWorker)가 스크롤 방향으로 offscreenPageLimit보다 더 미리 로드해두는 경우도 있어서, 정확히 몇 칸까지 미리 로드됐는지 예측하는 대신 지금 페이지만 빼고 나머지 전체를 "다시 그려야 함"으로 표시한다.
			// 실제로 화면에 붙어있는(이미 로드된) 페이지만 다시 로드되므로 성능 부담은 없고, 지금 페이지는 위에서 이미 가볍게 갱신했으니 화면이 튀거나 스크롤 위치가 흐트러지지 않는다.
			if (::viewPager.isInitialized && ::pageAdapter.isInitialized) {
				val position = viewPager.currentItem
				if (position > 0) pageAdapter.notifyItemRangeChanged(0, position)
				val afterCount = pageAdapter.itemCount - position - 1
				if (afterCount > 0) pageAdapter.notifyItemRangeChanged(position + 1, afterCount)
			}
		}
		val newScrollbarVisible = AppSettings.isBibleScrollbarVisible(requireContext())
		if (newScrollbarVisible != currentScrollbarVisible) {
			currentScrollbarVisible = newScrollbarVisible
			// 지금 보이는 페이지는 바로 적용하고, 나머지 페이지는 bind() 시점에 다시 확인해서
			// 반영하도록 다시 그려야 함으로 표시한다(폰트 크기 변경과 동일한 방식).
			resolveCurrentPageViewHolder()?.setScrollbarEnabled(newScrollbarVisible)
			if (::viewPager.isInitialized && ::pageAdapter.isInitialized) {
				val position = viewPager.currentItem
				if (position > 0) pageAdapter.notifyItemRangeChanged(0, position)
				val afterCount = pageAdapter.itemCount - position - 1
				if (afterCount > 0) pageAdapter.notifyItemRangeChanged(position + 1, afterCount)
			}
		}

		val newRedLetterEnabled = AppSettings.isRedLetterEnabled(requireContext())
		if (newRedLetterEnabled != currentRedLetterEnabled) {
			currentRedLetterEnabled = newRedLetterEnabled
			// 지금 보이는 장은 바로 다시 그리고, 미리 만들어 둔 앞뒤 장은 다시 그려야 함으로 표시한다(스크롤바와 같은 방식).
			resolveCurrentVerseAdapter()?.updateRedLetter(newRedLetterEnabled)
			if (::viewPager.isInitialized && ::pageAdapter.isInitialized) {
				val position = viewPager.currentItem
				if (position > 0) pageAdapter.notifyItemRangeChanged(0, position)
				val afterCount = pageAdapter.itemCount - position - 1
				if (afterCount > 0) pageAdapter.notifyItemRangeChanged(position + 1, afterCount)
			}
		}
		scrollSpeed = AppSettings.getScrollSpeed(requireContext())
		// 설정에서 자동 스크롤 버튼 표시 방식(상단바 / 플로팅)을 바꾸고 돌아왔을 수 있다.
		val newAutoScrollFloating = AppSettings.isAutoScrollFloatingMode(requireContext())
		if (newAutoScrollFloating != isAutoScrollFloating) {
			isAutoScrollFloating = newAutoScrollFloating
			notifyTopBarChanged()
		}
		updateAutoScrollFab()
		updateReadingCheckBottomButton()
		if (::viewPager.isInitialized) {
			viewPager.isUserInputEnabled = AppSettings.isChapterSwipeEnabled(requireContext())
		}

		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(requireContext().applicationContext)
			hasSermonForChapter =
				db.sermonDao().getByBookChapter(currentBookId, currentChapter).isNotEmpty()
			// 그 사이 새 공지를 받았거나(알림 화면에서 새로고침 등) 번역본을 바꿨을 수 있어서 다시 확인한다.
			refreshErrataNotice()
			notifyTopBarChanged()
		}
	}

	override fun onSermonIconClicked() {
		ChapterSermonsActivity.start(requireContext(), currentBookId, currentChapter)
	}

	/** 지금 장 · 번역본에 맞는 성경 본문 오류 공지를 찾아둔다(저장된 공지 목록에서 찾으므로 인터넷은 필요 없다). */
	private fun refreshErrataNotice() {
		val context = context ?: return
		errataNotice = com.chan.bnote.data.notice.BibleErrataNotices.findFor(
			context, currentBookId, currentChapter, primaryTranslation, secondaryTranslation
		)
	}

	override fun onErrataIconClicked() {
		val notice = errataNotice ?: return
		startActivity(
			com.chan.bnote.ui.mypage.notice.NoticeDetailActivity.createIntent(
				requireContext(),
				notice.id
			)
		)
	}

	/** 탭을 새로 만들지 않고 기존 인스턴스에서 특정 장으로 이동할 때 (MainActivity에서 호출). */
	fun navigateTo(bookId: Int, chapter: Int, scrollToVerse: Int? = null) {
		loadChapter(bookId, chapter, scrollToVerse)
	}

	/** 지정한 (책, 장)으로 이동한다. 이미 그 장을 보고 있으면 그냥 그 자리에서 절로만 스크롤하고,
	 * 다른 장이면 ViewPager2로 그 페이지까지 이동한다(애니메이션 없이 바로 점프). */
	private fun loadChapter(bookId: Int, chapter: Int, scrollToVerse: Int? = null) {
		if (!::viewPager.isInitialized) return

		if (!BibleChapterIndex.isReady) {
			lifecycleScope.launch {
				val db = BibleDatabase.getInstance(requireContext().applicationContext)
				BibleChapterIndex.ensureLoaded(db, primaryTranslation.code)
				loadChapter(bookId, chapter, scrollToVerse)
			}
			return
		}

		if (bookId == currentBookId && chapter == currentChapter) {
			scrollToVerse?.let { verseNum ->
				val index = currentVerses.indexOfFirst { it.verse == verseNum }
				// 캐시해둔 recyclerView 필드를 그냥 믿지 않는다 — 앱이 잠깐 백그라운드로 갔다가
				// 돌아오는 등의 상황에서 이 필드가 실제로 화면에 붙어있는 페이지와 어긋나 있을 수
				// 있다(같은 장으로 연달아 두 번째 이동할 때만 이 분기를 타는데, 그때 하필 낡은
				// 참조를 쓰면 스크롤이 안 먹혔다). 매번 지금 진짜 보이는 페이지에서 다시 찾는다.
				val liveRecyclerView = resolveCurrentPageViewHolder()?.currentRecyclerView()
				if (liveRecyclerView != null) recyclerView = liveRecyclerView
				if (index >= 0 && ::recyclerView.isInitialized) {
					(recyclerView.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(
						index,
						0
					)
						?: recyclerView.scrollToPosition(index)
				}
			}
			// 이미 보고 있는 장이면 페이지가 다시 만들어지지 않아서(BiblePageAdapter.bind()가 다시 안 불림)
			// consumePendingMemoOpen이 호출될 기회가 없었다 — 여기서 바로 소비해준다.
			consumePendingMemoOpen(bookId, chapter)
			return
		}

		// 장 선택 · 하이라이트 · 위젯 등으로 특정 장에 "찾아가는" 이동이라, 절을 따로 안 정했으면 1절부터 보여준다
		// (전에 보던 페이지라도 마지막으로 보던 위치가 아니라). 이전 · 다음 장 버튼/스와이프는 이 함수를 안 거친다.
		pendingScrollBookId = bookId
		pendingScrollChapter = chapter
		pendingScrollVerse = scrollToVerse ?: 1
		viewPager.setCurrentItem(BibleChapterIndex.positionOf(bookId, chapter), false)
	}


	private fun toggleField(verseNum: Int, current: BibleBookmark?, isHighlightToggle: Boolean) {
		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(requireContext().applicationContext)
			val updated = if (isHighlightToggle) {
				(current ?: BibleBookmark(
					bookId = currentBookId,
					chapter = currentChapter,
					verse = verseNum
				))
					.copy(
						isHighlighted = !(current?.isHighlighted ?: false),
						updatedAt = System.currentTimeMillis()
					)
			} else {
				(current ?: BibleBookmark(
					bookId = currentBookId,
					chapter = currentChapter,
					verse = verseNum
				))
					.copy(
						isBookmarked = !(current?.isBookmarked ?: false),
						updatedAt = System.currentTimeMillis()
					)
			}
			db.bookmarkDao().upsert(updated)

			val refreshed = db.bookmarkDao().getBookmarksForChapter(currentBookId, currentChapter)
				.associateBy { it.verse }.toMutableMap()
			adapter.updateBookmarks(refreshed)
		}
	}

	private fun startAutoScroll() {
		choreographer.removeFrameCallback(autoScrollFrameCallback)
		lastAutoScrollFrameNanos = 0L
		autoScrollRemainderPx = 0f
		choreographer.postFrameCallback(autoScrollFrameCallback)
	}

	private fun stopAutoScroll() {
		choreographer.removeFrameCallback(autoScrollFrameCallback)
	}

	override fun onDestroyView() {
		super.onDestroyView()
		stopAutoScroll() // 화면 벗어나면 반드시 정지 (메모리 누수 방지)
		autoScrollHandler.removeCallbacks(audioProgressRunnable)
		view?.viewTreeObserver?.takeIf { it.isAlive }
			?.removeOnGlobalLayoutListener(autoScrollFabLayoutListener)
		audioController?.release()
		audioController = null
	}

	// --- 음성 재생(개인용 숨김 기능) ---

	/** 하단바의 성경 탭 아이콘을 길게 눌렀을 때. 음성 폴더를 고른 기기에서만 재생 툴바를 열고 닫는다.
	 * 그 외엔 false를 돌려줘서 평소처럼 탭 전환(클릭)만 일어나게 한다. */
	override fun onNavTabLongClicked(): Boolean {
		if (audioController?.isAvailable != true) return false
		if (audioToolbar.visibility == View.VISIBLE) hideAudioToolbar() else showAudioToolbar()
		return true
	}

	/**
	 * 성경 탭을 보고 있을 때 하단바 성경 아이콘을 다시 누른 경우.
	 * - 재생 중이면: 일시정지하고 재생 툴바를 띄운다.
	 * - 이 장을 듣다가 멈춰 둔 상태면: 툴바가 닫혀 있어도 이어서 재생한다(다른 탭 · 화면에 갔다 오면 이 상태는 초기화).
	 * - 재생 툴바가 떠 있고 멈춰 있으면: 다시 재생한다(툴바의 재생 버튼과 같은 동작 — 다른 장으로 넘어가 있으면 그 장부터).
	 * - 그 밖에는 처리하지 않는다(false → 평소대로 탭 전환).
	 */
	override fun onNavTabReselected(): Boolean {
		val controller = audioController ?: return false
		if (controller.pauseIfListening()) {
			if (audioToolbar.visibility != View.VISIBLE) showAudioToolbar() else updateAudioToolbar()
			return true
		}
		// 이 장을 듣다가 멈춰 둔 상태면 툴바가 닫혀 있어도 한 번 누르면 이어서 재생한다.
		if (controller.resumeIfPausedOnCurrentChapter()) {
			if (audioToolbar.visibility == View.VISIBLE) updateAudioToolbar()
			return true
		}
		if (audioToolbar.visibility == View.VISIBLE && controller.isAvailable) {
			controller.toggle()
			return true
		}
		return false
	}

	/** 재생/일시정지·장 변경·배속 변경 등 재생 상태가 바뀔 때마다 BibleAudioController가 불러준다. */
	private fun onAudioStateChanged() {
		if (audioController?.isAvailable != true) {
			hideAudioToolbar()
		} else if (audioToolbar.visibility == View.VISIBLE) {
			updateAudioToolbar()
		}
	}

	private fun setupAudioToolbar(view: View) {
		audioToolbar = view.findViewById(R.id.container_audio_toolbar)
		audioPlayPauseButton = view.findViewById(R.id.btn_audio_play_pause)
		audioRewindButton = view.findViewById(R.id.btn_audio_rewind)
		audioForwardButton = view.findViewById(R.id.btn_audio_forward)
		audioSeekBar = view.findViewById(R.id.seek_audio_position)
		audioSettingsButton = view.findViewById(R.id.btn_audio_settings)

		audioPlayPauseButton.setOnClickListener { audioController?.toggle() }
		audioRewindButton.setOnClickListener {
			audioController?.seekBy(-AUDIO_SKIP_MS)
			updateAudioToolbar()
		}
		audioForwardButton.setOnClickListener {
			audioController?.seekBy(AUDIO_SKIP_MS)
			updateAudioToolbar()
		}
		audioSeekBar.setOnSeekBarChangeListener(object :
			android.widget.SeekBar.OnSeekBarChangeListener {
			override fun onProgressChanged(
				seekBar: android.widget.SeekBar,
				progress: Int,
				fromUser: Boolean
			) = Unit

			override fun onStartTrackingTouch(seekBar: android.widget.SeekBar) {
				// 손가락으로 끌어서 옮기는 동안에는 0.5초마다 하는 위치 갱신이 손가락 위치를 덮어쓰지 않게 한다.
				isUserSeekingAudio = true
			}

			override fun onStopTrackingTouch(seekBar: android.widget.SeekBar) {
				isUserSeekingAudio = false
				audioController?.seekTo(seekBar.progress)
			}
		})
		audioSettingsButton.setOnClickListener { showAudioSettingsDialog() }

		// 툴바 바깥(본문 등)을 누르면 닫는다. 누른 동작(스크롤·절 탭)은 그대로 실행된다.
		(view as? TouchObservingFrameLayout)?.onTouchDown = { event ->
			if (audioToolbar.visibility == View.VISIBLE && !isInsideAudioToolbar(event)) {
				hideAudioToolbar()
			}
		}
		requireActivity().onBackPressedDispatcher.addCallback(
			viewLifecycleOwner,
			audioToolbarBackCallback
		)
	}

	/** 툴바는 최상위 레이아웃의 바로 아래 자식이라, 터치 좌표와 툴바의 left/top/right/bottom이
	 * 같은 좌표계다. */
	private fun isInsideAudioToolbar(event: android.view.MotionEvent): Boolean =
		event.x >= audioToolbar.left && event.x <= audioToolbar.right &&
				event.y >= audioToolbar.top && event.y <= audioToolbar.bottom

	private fun showAudioToolbar() {
		// 절 선택 툴바·하이라이트 툴바와 같은 자리에 뜨므로, 열려 있던 것은 닫는다.
		clearSelection()
		audioToolbar.visibility = View.VISIBLE
		audioToolbarBackCallback.isEnabled = true
		updateAudioToolbar()
		autoScrollHandler.removeCallbacks(audioProgressRunnable)
		autoScrollHandler.post(audioProgressRunnable)
	}

	private fun hideAudioToolbar() {
		if (!::audioToolbar.isInitialized) return
		audioToolbar.visibility = View.GONE
		audioToolbarBackCallback.isEnabled = false
		autoScrollHandler.removeCallbacks(audioProgressRunnable)
	}

	private fun updateAudioToolbar() {
		val controller = audioController ?: return
		val listening = controller.isListening
		audioPlayPauseButton.setImageResource(if (listening) R.drawable.ic_pause else R.drawable.ic_play)
		audioPlayPauseButton.contentDescription = if (listening) "음성 일시정지" else "음성 재생"

		val duration = controller.durationMs()
		// 아직 재생을 시작하지 않았거나 파일을 준비하는 중이면 옮길 위치가 없으므로 재생바와
		// 3초 앞/뒤 버튼을 잠근다(살짝 흐리게 보여서 지금은 못 쓴다는 걸 알 수 있게).
		val seekable = duration > 0
		audioSeekBar.isEnabled = seekable
		listOf(audioRewindButton, audioForwardButton).forEach {
			it.isEnabled = seekable
			it.alpha = if (seekable) 1f else 0.4f
		}
		audioSeekBar.max = duration.coerceAtLeast(1)
		if (!isUserSeekingAudio) audioSeekBar.progress = controller.positionMs()

		// 취침 타이머가 켜져 있으면 설정 아이콘을 갈색으로 — 창을 열지 않아도 켜져 있는 걸 알 수 있게.
		if (controller.isSleepTimerOn) {
			audioSettingsButton.setColorFilter(
				androidx.core.content.ContextCompat.getColor(requireContext(), R.color.brown_light)
			)
		} else {
			audioSettingsButton.clearColorFilter()
		}
	}

	/** 재생 속도와 취침 타이머를 한 창에서 고른다. 칩을 누르면 바로 적용되고(선택 표시도 그 자리에서
	 * 다시 그린다), 창은 "닫기"로 닫는다. */
	private fun showAudioSettingsDialog() {
		val controller = audioController ?: return
		val content = layoutInflater.inflate(R.layout.dialog_audio_settings, null)
		val speedRow = content.findViewById<android.widget.LinearLayout>(R.id.row_audio_speed)
		val timerRow = content.findViewById<android.widget.LinearLayout>(R.id.row_sleep_timer)
		val timerStatus = content.findViewById<TextView>(R.id.text_sleep_timer_status)

		// (보이는 이름, 값) — 값: null = 끄기, 0 = 이 장이 끝나면, 양수 = 분.
		val timerOptions = listOf<Pair<String, Int?>>(
			"끄기" to null,
			"이 장 끝나면" to 0,
			"15분" to 15,
			"30분" to 30,
			"60분" to 60
		)

		fun render() {
			speedRow.removeAllViews()
			for (speed in com.chan.bnote.data.bible.BibleAudioLibrary.SPEED_OPTIONS) {
				speedRow.addView(
					buildAudioSettingChip(
						speedRow,
						formatAudioSpeed(speed),
						controller.speed == speed
					) {
						controller.changeSpeed(speed)
						render()
					}
				)
			}

			timerRow.removeAllViews()
			for ((label, minutes) in timerOptions) {
				timerRow.addView(
					buildAudioSettingChip(
						timerRow,
						label,
						controller.sleepTimerMinutes == minutes
					) {
						controller.setSleepTimer(minutes)
						render()
					}
				)
			}

			val minutes = controller.sleepTimerMinutes
			val remaining = controller.sleepTimerRemainingMinutes()
			timerStatus.text = when {
				minutes == null -> "끝까지 이어서 재생해요"
				controller.isWaitingForChapterEnd -> "지금 듣는 장이 끝나면 멈춰요"
				minutes == 0 -> "재생하면 그 장이 끝날 때 멈춰요"
				remaining != null -> "${remaining}분 뒤, 그때 듣던 장이 끝나면 멈춰요"
				else -> "재생을 시작하면 ${minutes}분 뒤, 그때 듣던 장이 끝나면 멈춰요"
			}
		}

		render()

		com.google.android.material.dialog.MaterialAlertDialogBuilder(
			requireContext(),
			R.style.ThemeOverlay_BNOTE_Dialog
		)
			.setTitle("재생 설정")
			.setView(content)
			.setPositiveButton("닫기", null)
			.show()
	}

	/** 복사 형식 수정 화면과 같은 모양의 칩. 선택된 칩은 갈색 배경·흰 글자. */
	private fun buildAudioSettingChip(
		parent: android.view.ViewGroup,
		label: String,
		selected: Boolean,
		onSelect: () -> Unit
	): TextView {
		val chip = layoutInflater.inflate(R.layout.item_copy_format_chip, parent, false) as TextView
		chip.text = label
		chip.maxLines = 1
		chip.setBackgroundResource(
			if (selected) R.drawable.bg_book_button_selected else R.drawable.bg_book_button
		)
		chip.setTextColor(
			androidx.core.content.ContextCompat.getColor(
				requireContext(),
				if (selected) R.color.white else R.color.text_primary
			)
		)
		chip.setOnClickListener {
			onSelect()
			if (audioToolbar.visibility == View.VISIBLE) updateAudioToolbar()
		}
		return chip
	}

	private fun formatAudioSpeed(speed: Float): String =
		String.format(java.util.Locale.US, "%.1fx", speed)

	/** 플로팅 모드일 때만 오른쪽 아래에 작은 버튼을 보여준다. 선택 · 하이라이트 · 재생 툴바가 떠 있으면
	 * 그 위로 올려서 겹치지 않게 한다. */
	private fun updateAutoScrollFab() {
		if (!::autoScrollFab.isInitialized) return
		val show = isAutoScrollEnabled && isAutoScrollFloating
		autoScrollFab.visibility = if (show) View.VISIBLE else View.GONE
		if (!show) return

		// 레이아웃이 잡힐 때마다 불리므로, 아이콘은 바뀔 때만 지정한다(지정하면 다시 레이아웃이 잡혀서 끝없이 반복된다).
		if (autoScrollFabShowsPause != isAutoScrolling) {
			autoScrollFabShowsPause = isAutoScrolling
			autoScrollFab.setImageResource(if (isAutoScrolling) R.drawable.ic_pause else R.drawable.ic_play)
		}
		val toolbarVisible = selectionToolbar.visibility == View.VISIBLE ||
				highlightColorToolbar.visibility == View.VISIBLE ||
				audioToolbar.visibility == View.VISIBLE
		autoScrollFab.translationY =
			if (toolbarVisible) -(64 * resources.displayMetrics.density) else 0f
	}

	private fun notifyTopBarChanged() {
		updateAutoScrollFab()
		if (isHidden) return // 숨겨진(다른 탭이 보이는) 상태에서는 상단바를 건드리면 안 된다
		(activity as? TopBarConfigListener)?.onTopBarConfigChanged(getTopBarConfig())
	}

	override fun onAutoScrollButtonClicked() {
		isAutoScrolling = !isAutoScrolling
		if (isAutoScrolling) startAutoScroll() else stopAutoScroll()
		notifyTopBarChanged()
	}

	override fun onReadingPlanCheckClicked() {
		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(requireContext().applicationContext)
			if (isChapterRead) {
				db.readingProgressDao().delete(currentBookId, currentChapter)
			} else {
				db.readingProgressDao().upsert(
					ReadingProgress(
						bookId = currentBookId,
						chapter = currentChapter
					)
				)
			}
			isChapterRead = !isChapterRead
			updateReadingCheckBottomButton()
			notifyTopBarChanged()
		}
	}

	/** 설정에서 "하단 버튼으로 표시"를 켰을 때만 스크롤 맨 끝 여백에 이 버튼을 보여주고, 읽음 여부에
	 * 따라 문구를 바꾼다. 다시 누르면 읽음 표시를 취소할 수 있다(onReadingCheckToggledForPage가
	 * 토글이라 그대로 재사용). */
	private fun updateReadingCheckBottomButton() {
		val shouldShow = isReadingPlanEnabled &&
				AppSettings.isReadingCheckBottomButtonMode(requireContext())
		pageFooters[currentBookId to currentChapter]?.update(shouldShow, isChapterRead)
	}

	private fun toggleVerseSelection(verseNum: Int) {
		// 자동 스크롤 중에 절을 고르면, 고른 절이 화면 밖으로 흘러가지 않도록 자동 스크롤을 멈춘다(재생 아이콘으로 다시 시작).
		if (isAutoScrolling) {
			isAutoScrolling = false
			stopAutoScroll()
			notifyTopBarChanged()
		}

		if (selectedVerses.contains(verseNum)) {
			selectedVerses.remove(verseNum)
		} else {
			selectedVerses.add(verseNum)
		}
		resolveCurrentVerseAdapter()?.updateSelection(selectedVerses.toSet())

		// 절을 골라 "하이라이트"를 눌러 색 툴바가 떠 있는 상태에서도 절을 더 고르거나 뺄 수 있다.
		if (highlightColorToolbar.visibility == View.VISIBLE && pendingHighlightVerses != null) {
			if (selectedVerses.isEmpty()) {
				clearSelection()
			} else {
				pendingHighlightVerses = selectedVerses.toList()
				view?.findViewById<TextView>(R.id.btn_remove_highlight)?.visibility =
					if (hasExistingHighlightForPending()) View.VISIBLE else View.GONE
			}
			return
		}
		updateToolbarVisibility()
	}

	/** this.adapter 필드를 그냥 믿는 대신, 지금 실제로 화면에 붙어 있는 페이지의 VerseAdapter를
	 * ViewPager2에서 직접 다시 찾아온다(onBiblePageSettled와 같은 방식). 캐시된 필드가 어떤
	 * 이유로든 최신 상태와 어긋나 있어도, 탭할 때마다 이렇게 다시 확인하면 항상 지금 보이는
	 * 화면에 정확히 반영된다 — 선택 배경색이 가끔 안 바뀌던 문제의 근본 대책. */
	private fun resolveCurrentVerseAdapter(): VerseAdapter? {
		if (!::viewPager.isInitialized) return if (::adapter.isInitialized) adapter else null

		val position = viewPager.currentItem
		val innerRecyclerView = viewPager.getChildAt(0) as? RecyclerView
		val holder =
			innerRecyclerView?.findViewHolderForAdapterPosition(position) as? BiblePageAdapter.PageViewHolder
		val rv = holder?.currentRecyclerView()
		val live = (rv?.adapter as? androidx.recyclerview.widget.ConcatAdapter)
			?.adapters
			?.filterIsInstance<VerseAdapter>()
			?.firstOrNull()

		if (live != null && rv != null) {
			recyclerView = rv
			adapter = live
			return live
		}
		return if (::adapter.isInitialized) adapter else null
	}

	/** resolveCurrentVerseAdapter()와 같은 방식으로, 지금 보이는 페이지의 PageViewHolder 자체를
	 * 찾아온다(스크롤바처럼 뷰홀더 단위로 상태를 갖는 것을 즉시 갱신할 때 쓴다). */
	private fun resolveCurrentPageViewHolder(): BiblePageAdapter.PageViewHolder? {
		if (!::viewPager.isInitialized) return null
		val position = viewPager.currentItem
		val innerRecyclerView = viewPager.getChildAt(0) as? RecyclerView
		return innerRecyclerView?.findViewHolderForAdapterPosition(position) as? BiblePageAdapter.PageViewHolder
	}

	private fun clearSelection() {
		selectedVerses.clear()
		resolveCurrentVerseAdapter()?.updateSelection(emptySet())
		selectionToolbar.visibility = View.GONE
		highlightColorToolbar.visibility = View.GONE
		pendingHighlightVerses = null
		pendingHighlightRange = null
	}

	private fun updateToolbarVisibility() {
		if (selectedVerses.isEmpty()) {
			selectionToolbar.visibility = View.GONE
			highlightColorToolbar.visibility = View.GONE
			pendingHighlightVerses = null
			return
		}
		selectionToolbar.visibility = View.VISIBLE
		hideAudioToolbar()
		val singleSelected = selectedVerses.size == 1
		view?.findViewById<TextView>(R.id.btn_toolbar_bookmark)?.visibility =
			if (singleSelected) View.VISIBLE else View.GONE
		view?.findViewById<TextView>(R.id.btn_toolbar_memo)?.visibility =
			if (singleSelected) View.VISIBLE else View.GONE
	}

	/**
	 * 선택 툴바의 북마크 버튼. 스크랩·암송과 달리 고르는 단계 없이 바로 바뀌어서, 잘못 눌러도 알아챌 수 있게
	 * 추가/해제 전에 한 번 확인한다. 취소하면 선택은 그대로 둬서 다른 동작을 이어서 할 수 있다.
	 */
	private fun onBookmarkButtonClicked() {
		val verseNum = selectedVerses.firstOrNull() ?: return
		val bookId = currentBookId
		val chapter = currentChapter
		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(requireContext().applicationContext)
			val current = db.bookmarkDao().getBookmarksForChapter(bookId, chapter)
				.firstOrNull { it.verse == verseNum }
			val willBookmark = !(current?.isBookmarked ?: false)
			val ref =
				"${BibleBooks.nameOf(bookId)} $chapter${BibleBooks.chapterUnit(bookId)} ${verseNum}절"

			com.google.android.material.dialog.MaterialAlertDialogBuilder(
				requireContext(), R.style.ThemeOverlay_BNOTE_Dialog
			)
				.setTitle(if (willBookmark) "북마크 추가" else "북마크 해제")
				.setMessage(
					if (willBookmark) "${ref}을 북마크에 추가할까요?"
					else "${ref}을 북마크에서 해제할까요?"
				)
				.setPositiveButton(if (willBookmark) "추가" else "해제") { _, _ ->
					applyBookmark(bookId, chapter, verseNum, current, willBookmark)
				}
				.setNegativeButton("취소", null)
				.show()
		}
	}

	private fun applyBookmark(
		bookId: Int,
		chapter: Int,
		verseNum: Int,
		current: BibleBookmark?,
		bookmarked: Boolean
	) {
		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(requireContext().applicationContext)
			val updated = (current ?: BibleBookmark(
				bookId = bookId,
				chapter = chapter,
				verse = verseNum
			))
				.copy(
					isBookmarked = bookmarked,
					updatedAt = System.currentTimeMillis()
				)
			db.bookmarkDao().upsert(updated)

			// 확인 창이 떠 있는 사이 다른 장으로 넘어갔을 수 있으니, 지금 보고 있는 장일 때만 화면을 갱신한다.
			if (bookId == currentBookId && chapter == currentChapter) {
				val refreshed =
					db.bookmarkDao().getBookmarksForChapter(currentBookId, currentChapter)
						.associateBy { it.verse }.toMutableMap()
				adapter.updateBookmarks(refreshed)
			}

			val message = if (bookmarked) "북마크에 추가했어요" else "북마크를 해제했어요"
			Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
			clearSelection()
		}
	}

	private fun onCopyButtonClicked() {
		if (selectedVerses.isEmpty()) return

		val includeSecondary = AppSettings.isCopyIncludeSecondary(requireContext())
		val activeConfig = AppSettings.getActiveCopyFormat(requireContext())

		val text = CopyFormatter.format(
			bookId = currentBookId,
			chapter = currentChapter,
			verses = currentVerses,
			selectedVerseNumbers = selectedVerses,
			secondaryMap = if (includeSecondary) currentSecondaryMap else null,
			includeSecondary = includeSecondary,
			config = activeConfig
		)

		val clipboard = requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE)
				as android.content.ClipboardManager
		clipboard.setPrimaryClip(android.content.ClipData.newPlainText("bible_verses", text))

		Toast.makeText(requireContext(), "복사했어요", Toast.LENGTH_SHORT).show()
		clearSelection()
	}

	private fun onScrapButtonClicked() {
		if (selectedVerses.isEmpty()) return
		val sortedSelected = selectedVerses.sorted()

		// 떨어진 절끼리는 하나로 뭉뚱그리지 않고, 연속된 절끼리만 묶어서 각각 따로 스크랩한다.
		val verseGroups = mutableListOf<List<Int>>()
		var currentGroup = mutableListOf(sortedSelected.first())
		for (v in sortedSelected.drop(1)) {
			if (v == currentGroup.last() + 1) {
				currentGroup.add(v)
			} else {
				verseGroups.add(currentGroup)
				currentGroup = mutableListOf(v)
			}
		}
		verseGroups.add(currentGroup)

		val picker = ScrapGroupPickerBottomSheet()
		picker.onGroupSelected = { group ->
			lifecycleScope.launch {
				val db = BibleDatabase.getInstance(requireContext().applicationContext)
				for (verseGroup in verseGroups) {
					val combinedText = currentVerses
						.filter { it.verse in verseGroup }
						.sortedBy { it.verse }
						.joinToString("\n") { it.text }
					db.scrapDao().insertScrap(
						Scrap(
							groupId = group.id,
							bookId = currentBookId,
							chapter = currentChapter,
							startVerse = verseGroup.first(),
							endVerse = verseGroup.last(),
							verseText = combinedText
						)
					)
				}
				val message = if (verseGroups.size > 1) {
					"'${group.name}'에 ${verseGroups.size}개로 나눠서 스크랩했어요"
				} else {
					"'${group.name}'에 스크랩했어요"
				}
				Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
				clearSelection()
			}
		}
		picker.show(parentFragmentManager, "scrap_group_picker")
	}

	/** 선택한 구절 범위(전체를 하나의 연속 구간으로 봄)를 암송 그룹에 추가하고, 그 구절의
	 * 상세(메모) 화면으로 바로 이동한다. */
	private fun onMemorizeButtonClicked() {
		if (selectedVerses.isEmpty()) return
		val sortedSelected = selectedVerses.sorted()
		val startVerse = sortedSelected.first()
		val endVerse = sortedSelected.last()
		val verseText = currentVerses
			.filter { it.verse in startVerse..endVerse }
			.sortedBy { it.verse }
			.joinToString("\n") { it.text }

		val memorizePicker =
			com.chan.bnote.ui.mypage.memorization.MemorizationGroupPickerBottomSheet()
		memorizePicker.onGroupSelected = { group ->
			lifecycleScope.launch {
				val db = BibleDatabase.getInstance(requireContext().applicationContext)
				val alreadyExists = db.memorizationVerseDao().existsCount(
					currentBookId, currentChapter, startVerse,
					currentBookId, currentChapter, endVerse
				) > 0
				if (alreadyExists) {
					Toast.makeText(requireContext(), "이미 등록된 구절이에요", Toast.LENGTH_SHORT).show()
					clearSelection()
					return@launch
				}
				val newVerseId = db.memorizationVerseDao().insert(
					com.chan.bnote.data.mypage.memorization.MemorizationVerse(
						groupId = group.id,
						startBookId = currentBookId,
						startChapter = currentChapter,
						startVerse = startVerse,
						endBookId = currentBookId,
						endChapter = currentChapter,
						endVerse = endVerse,
						verseText = verseText
					)
				)
				clearSelection()
				startActivity(
					com.chan.bnote.ui.mypage.memorization.MemorizationVerseDetailActivity
						.createIntent(requireContext(), newVerseId)
				)
			}
		}
		memorizePicker.show(parentFragmentManager, "memorize_group_picker")
	}

	private fun openHighlightColorPicker(verseNum: Int, start: Int, end: Int) {
		val picker = ColorPickerBottomSheet(includeNoneOption = true)
		picker.onColorSelected = { colorHex ->
			if (colorHex.isEmpty()) {
				clearHighlight(verseNum, start, end)
			} else {
				saveHighlight(verseNum, start, end, colorHex)
			}
		}
		picker.show(parentFragmentManager, "highlight_color_picker")
	}

	private fun clearHighlight(verseNum: Int, start: Int, end: Int) {
		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(requireContext().applicationContext)
			db.partialHighlightDao().deleteOverlapping(
				translation = primaryTranslation.code,
				bookId = currentBookId,
				chapter = currentChapter,
				verse = verseNum,
				start = start,
				end = end
			)
			val refreshed = db.partialHighlightDao()
				.getForChapter(primaryTranslation.code, currentBookId, currentChapter)
				.groupBy { it.verse }
			currentHighlights = refreshed
			adapter.updateHighlights(refreshed)
		}
	}

	private fun saveHighlight(verseNum: Int, start: Int, end: Int, colorHex: String) {
		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(requireContext().applicationContext)
			db.partialHighlightDao().insert(
				PartialHighlight(
					translation = primaryTranslation.code,
					bookId = currentBookId,
					chapter = currentChapter,
					verse = verseNum,
					startOffset = start,
					endOffset = end,
					colorHex = colorHex
				)
			)
			val refreshed = db.partialHighlightDao()
				.getForChapter(primaryTranslation.code, currentBookId, currentChapter)
				.groupBy { it.verse }
			currentHighlights = refreshed
			adapter.updateHighlights(refreshed)
		}
	}

	private fun showHighlightColorToolbar() {
		selectionToolbar.visibility = View.GONE
		hideAudioToolbar()
		populateHighlightSwatches()
		view?.findViewById<TextView>(R.id.btn_remove_highlight)?.visibility =
			if (hasExistingHighlightForPending()) View.VISIBLE else View.GONE
		highlightColorToolbar.visibility = View.VISIBLE
	}

	private fun hasExistingHighlightForPending(): Boolean {
		pendingHighlightRange?.let { (verseNum, start, end, segment) ->
			val overlaps = currentHighlights[verseNum]?.any { h ->
				h.segment == segment && !(end <= h.startOffset || start >= h.endOffset)
			} ?: false
			return overlaps
		}
		pendingHighlightVerses?.let { verseNums ->
			return verseNums.any { verseNum -> !currentHighlights[verseNum].isNullOrEmpty() }
		}
		return false
	}

	private fun hideHighlightColorToolbar() {
		highlightColorToolbar.visibility = View.GONE
		pendingHighlightVerses = null
		pendingHighlightRange = null
		updateToolbarVisibility() // 선택 중이던 절이 남아있으면 선택 툴바 복귀
	}

	private fun populateHighlightSwatches() {
		val container =
			view?.findViewById<android.widget.LinearLayout>(R.id.container_highlight_swatches)
				?: return
		container.removeAllViews()
		val size = (28 * resources.displayMetrics.density).toInt()
		val margin = (4 * resources.displayMetrics.density).toInt()

		for (colorHex in HighlightColors.palette) {
			val swatch = View(requireContext())
			val params = android.widget.LinearLayout.LayoutParams(size, size)
			params.setMargins(margin, margin, margin, margin)
			swatch.layoutParams = params

			val drawable = android.graphics.drawable.GradientDrawable()
			drawable.shape = android.graphics.drawable.GradientDrawable.OVAL
			drawable.setColor(android.graphics.Color.parseColor(colorHex))
			drawable.setStroke(1, android.graphics.Color.parseColor("#55FFFFFF"))
			swatch.background = drawable

			swatch.setOnClickListener { applyHighlightColor(colorHex) }
			container.addView(swatch)
		}
	}

	private fun applyHighlightColor(colorHex: String) {
		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(requireContext().applicationContext)

			pendingHighlightRange?.let { (verseNum, start, end, segment) ->
				db.partialHighlightDao().insert(
					PartialHighlight(
						translation = primaryTranslation.code,
						bookId = currentBookId,
						chapter = currentChapter,
						verse = verseNum,
						startOffset = start,
						endOffset = end,
						segment = segment,
						colorHex = colorHex
					)
				)
			}

			pendingHighlightVerses?.let { verseNums ->
				for (verseNum in verseNums) {
					db.partialHighlightDao().deleteAllForVerse(
						primaryTranslation.code,
						currentBookId,
						currentChapter,
						verseNum
					)
					val verseData = currentVerses.firstOrNull { it.verse == verseNum } ?: continue
					db.partialHighlightDao().insert(
						PartialHighlight(
							translation = primaryTranslation.code,
							bookId = currentBookId,
							chapter = currentChapter,
							verse = verseNum,
							startOffset = 0,
							endOffset = verseData.text.length,
							segment = 0,
							colorHex = colorHex
						)
					)
					// 절이 소제목으로 둘로 나뉘는 극소수 예외 구절(예: 창 35:22)은 뒷부분(text2)도
					// 마저 하이라이트해야 "전체 하이라이트"가 진짜 전체를 덮는다.
					val text2 = verseData.text2
					if (!text2.isNullOrBlank()) {
						db.partialHighlightDao().insert(
							PartialHighlight(
								translation = primaryTranslation.code,
								bookId = currentBookId,
								chapter = currentChapter,
								verse = verseNum,
								startOffset = 0,
								endOffset = text2.length,
								segment = 1,
								colorHex = colorHex
							)
						)
					}
				}
			}

			refreshHighlights()
			hideHighlightColorToolbar()
			clearSelection()
		}
	}

	private fun removeHighlight() {
		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(requireContext().applicationContext)

			pendingHighlightRange?.let { (verseNum, _, _) ->
				db.partialHighlightDao().deleteAllForVerse(
					primaryTranslation.code,
					currentBookId,
					currentChapter,
					verseNum
				)
			}
			pendingHighlightVerses?.let { verseNums ->
				for (verseNum in verseNums) {
					db.partialHighlightDao().deleteAllForVerse(
						primaryTranslation.code,
						currentBookId,
						currentChapter,
						verseNum
					)
				}
			}

			refreshHighlights()
			hideHighlightColorToolbar()
			clearSelection()
		}
	}

	private suspend fun refreshHighlights() {
		val db = BibleDatabase.getInstance(requireContext().applicationContext)
		val refreshed = db.partialHighlightDao()
			.getForChapter(primaryTranslation.code, currentBookId, currentChapter)
			.groupBy { it.verse }
		currentHighlights = refreshed
		resolveCurrentVerseAdapter()?.updateHighlights(refreshed)
	}

	private fun onMemoButtonClicked() {
		val verseNum = selectedVerses.firstOrNull() ?: return
		showVerseMemoEditDialog(verseNum, currentVerseMemos[verseNum])
		clearSelection()
	}

	private fun showVerseMemoEditDialog(verseNum: Int, existing: VerseMemo?) {
		VerseMemoEditorBottomSheet().apply {
			this.bookId = currentBookId
			this.chapter = currentChapter
			this.verse = verseNum
			// 주의: 이 apply 블록 안에서는 그냥 lifecycleScope라고 쓰면 (this = 메모 시트)의 것이 잡힌다.
			// 시트는 저장 직후 dismiss()로 곧바로 파괴돼서, 그 scope에서 띄운 화면 갱신(refreshMemos)이
			// DB 조회 도중에 취소돼 버렸다 → 저장은 되는데 밑줄이 안 생기던 원인. BibleFragment의
			// scope를 명시해서 시트가 닫혀도 갱신이 끝까지 실행되게 한다.
			onChanged = { this@BibleFragment.lifecycleScope.launch { refreshMemos() } }
		}.show(childFragmentManager, "verse_memo_editor")
	}

	private fun showVerseMemoDialog(verseNum: Int, memo: VerseMemo) {
		showVerseMemoEditDialog(verseNum, memo)
	}

	private fun showWordMemoEditDialog(
		verseNum: Int,
		start: Int,
		end: Int,
		segment: Int,
		existing: WordMemo?
	) {
		WordMemoEditorBottomSheet().apply {
			this.translation = primaryTranslation.code
			this.bookId = currentBookId
			this.chapter = currentChapter
			this.verse = verseNum
			this.startOffset = start
			this.endOffset = end
			this.segment = segment
			// 위 구절 메모 시트와 같은 이유로, BibleFragment의 lifecycleScope를 명시한다.
			onChanged = { this@BibleFragment.lifecycleScope.launch { refreshMemos() } }
		}.show(childFragmentManager, "word_memo_editor")
	}

	private fun showWordMemoViewDialog(verseNum: Int, memo: WordMemo) {
		showWordMemoEditDialog(verseNum, memo.startOffset, memo.endOffset, memo.segment, memo)
	}

	private suspend fun refreshMemos() {
		// 갱신이 끝나기 전에 화면이 사라진 경우(context 없음)엔 조용히 건너뛴다.
		val ctx = context ?: return
		val db = BibleDatabase.getInstance(ctx.applicationContext)
		currentVerseMemos =
			db.verseMemoDao().getForChapter(currentBookId, currentChapter).associateBy { it.verse }
		currentWordMemos = db.wordMemoDao()
			.getForChapter(primaryTranslation.code, currentBookId, currentChapter)
			.groupBy { it.verse }
		resolveCurrentVerseAdapter()?.updateMemos(currentVerseMemos, currentWordMemos)
	}
}