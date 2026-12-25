package com.chan.bnote.ui.sermon.addsermon

import android.Manifest
import android.app.Activity
import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.Spannable
import android.text.SpannableString
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import coil.load
import com.chan.bnote.R
import com.chan.bnote.data.BibleDatabase
import com.chan.bnote.data.DateUtils
import com.chan.bnote.data.draft.DraftStore
import com.chan.bnote.data.sermon.Sermon
import com.chan.bnote.data.sermon.SermonBibleRef
import com.chan.bnote.data.sermon.SermonLinks
import com.chan.bnote.data.sermon.sermonphoto.SermonPhoto
import com.chan.bnote.data.sermon.sermonphoto.SermonPhotoStorage
import com.chan.bnote.ui.bible.picker.BibleRangePickerBottomSheet
import com.chan.bnote.ui.common.RefBoxRow
import com.chan.bnote.ui.common.DialogStyle
import com.chan.bnote.ui.common.KeyboardBar
import com.chan.bnote.ui.common.KeyboardFormatHandler
import com.chan.bnote.ui.common.OptionDialog
import com.chan.bnote.ui.sermon.detail.SermonDetailActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.Calendar

class AddSermonActivity : AppCompatActivity() {

	companion object {
		private const val EXTRA_SERMON_ID = "extra_sermon_id"
		private const val EXTRA_INITIAL_DATE_MILLIS = "extra_initial_date_millis"
		private const val MAX_PHOTOS = 5

		// 메모에서 텍스트를 길게 눌러 선택하면 뜨는 메뉴에 추가하는 항목들(적용 작성 화면의 "굵게"와 같은 방식).
		private const val ID_MENU_BOLD = 2001
		private const val ID_MENU_UNDERLINE = 2002

		// 화면 회전이나 백그라운드에서 시스템이 메모리를 확보하려고 이 화면을 다시 만들 때도,
		// "새로 쓰던 중 자동 저장으로 이미 DB에 생긴 설교"를 잊지 않도록 여기 같이 저장해둔다.
		private const val KEY_SAVED_SERMON_ID = "saved_sermon_id"

		/** 신규 등록용 Intent. */
		fun createIntent(
			context: Context,
			initialDateMillis: Long = DateUtils.normalizeToDayStart(System.currentTimeMillis())
		): Intent {
			return Intent(context, AddSermonActivity::class.java).apply {
				putExtra(EXTRA_INITIAL_DATE_MILLIS, initialDateMillis)
			}
		}

		// 교회 주보의 "설교 추가"로 열 때: 미리 채울 값들. 새 설교지만 날짜만으로 연 새 설교 초안과 따로 보관한다.
		private const val EXTRA_FROM_BULLETIN = "extra_from_bulletin"
		private const val EXTRA_PREFILL_TITLE = "extra_prefill_title"
		private const val EXTRA_PREFILL_PREACHER_ID = "extra_prefill_preacher_id"
		private const val EXTRA_PREFILL_CATEGORY_ID = "extra_prefill_category_id"
		private const val EXTRA_PREFILL_REF = "extra_prefill_ref"

		/** 초안 열쇠: 주보에서 연 새 설교. */
		const val BULLETIN_DRAFT_KEY = "sermon:new:bulletin"

		/**
		 * 교회 주보에서 여는 새 설교 작성 화면. [prefill]이 있으면 날짜 · 제목 · 설교자 · 카테고리 · 본문을 채워서 열고,
		 * null이면(이어 쓰기) 남아 있는 초안만 불러온다. 저장은 이 화면에서 기존 방식 그대로 한다.
		 */
		fun bulletinIntent(
			context: Context,
			prefill: com.chan.bnote.data.church.BulletinActions.SermonPrefill?
		): Intent = Intent(context, AddSermonActivity::class.java).apply {
			putExtra(EXTRA_FROM_BULLETIN, true)
			if (prefill != null) {
				putExtra(EXTRA_INITIAL_DATE_MILLIS, prefill.dateMillis)
				putExtra(EXTRA_PREFILL_TITLE, prefill.title)
				prefill.preacherId?.let { putExtra(EXTRA_PREFILL_PREACHER_ID, it) }
				prefill.categoryId?.let { putExtra(EXTRA_PREFILL_CATEGORY_ID, it) }
				prefill.ref?.let {
					putExtra(
						EXTRA_PREFILL_REF,
						intArrayOf(it.startBookId, it.startChapter, it.startVerse, it.endBookId, it.endChapter, it.endVerse)
					)
				}
			}
		}

		/** 기존 설교 수정용 Intent. */
		fun editIntent(context: Context, sermonId: Long): Intent {
			return Intent(context, AddSermonActivity::class.java).apply {
				putExtra(EXTRA_SERMON_ID, sermonId)
			}
		}
	}

	private var existingSermon: Sermon? = null
	private var selectedDateMillis: Long = DateUtils.normalizeToDayStart(System.currentTimeMillis())
	private var selectedCategoryId: Long? = null
	private var selectedPreacherId: Long? = null
	private val bibleRefs = mutableListOf<SermonBibleRef>()
	private val photoPaths = mutableListOf<String>()
	private var isEditMode = false

	// 수정 모드에서 뒤로가기 눌렀을 때 "진짜로 뭔가 바뀌었는지" 비교하기 위한 원본 값들.
	private var originalTitle = ""
	private var originalMemo = ""
	private var originalLink = ""
	private var originalDateMillis = 0L
	private var originalCategoryId: Long? = null
	private var originalPreacherId: Long? = null
	private var originalRefsSignature = ""
	private var originalPhotoPaths: List<String> = emptyList()
	private var pendingCaptureFile: File? = null

	// persistSermon()은 "기존 설교가 없으면 새로 만들고, 있으면 수정한다"를 코루틴 시작 시점에 판단한다.
	// 저장이 걸리는 경로가 여럿(저장 버튼 · Ctrl+S · onPause 즉시 저장)이라,
	// 겹치는 타이밍에 두 저장이 동시에 시작되면 둘 다 "기존 설교 없음"으로 보고 각자 새 설교를 하나씩 만들어버릴 수 있었다
	// (예전에 입력 후 3초 자동 저장이 있을 때, 사진 추가로 onPause가 불린 순간 그 타이머도 끝나 설교와 사진이 두 벌 생기던 원인).
	// 이 Mutex로 persistSermon() 전체를 감싸서, 실제 DB 판단·쓰기는 항상 한 번에 하나씩만 실행되게 한다.
	private val persistMutex = kotlinx.coroutines.sync.Mutex()

	private lateinit var flexboxRefs: com.google.android.flexbox.FlexboxLayout
	private lateinit var btnPickPreacher: TextView
	private lateinit var btnPickCategory: TextView
	private lateinit var btnDate: TextView
	private lateinit var btnAddPhoto: TextView
	private lateinit var scrollPhotos: View
	private lateinit var photoContainer: LinearLayout
	private lateinit var editMemo: EditText
	private lateinit var editTitle: EditText
	private lateinit var btnAddLink: TextView

	/** 설교 링크(여러 개). 저장할 땐 줄바꿈으로 이어서 Sermon.link 한 칸에 넣는다(SermonLinks). */
	private val links = mutableListOf<String>()

	private lateinit var keyboardBar: KeyboardBar

	private val pickPhotosLauncher = registerForActivityResult(
		ActivityResultContracts.PickMultipleVisualMedia(MAX_PHOTOS)
	) { uris ->
		if (uris.isEmpty()) return@registerForActivityResult
		val remaining = MAX_PHOTOS - photoPaths.size
		for (uri in uris.take(remaining)) {
			SermonPhotoStorage.copyToInternalStorage(this, uri)?.let { path ->
				photoPaths.add(path)
			}
		}
		renderPhotoThumbnails()
	}

	private val takePictureLauncher = registerForActivityResult(
		ActivityResultContracts.TakePicture()
	) { success ->
		val file = pendingCaptureFile
		pendingCaptureFile = null
		if (success && file != null) {
			photoPaths.add(file.absolutePath)
			renderPhotoThumbnails()
		}
	}

	private val cameraPermissionLauncher = registerForActivityResult(
		ActivityResultContracts.RequestPermission()
	) { granted ->
		if (granted) launchCamera() else {
			Toast.makeText(this, "카메라 권한이 필요해요", Toast.LENGTH_SHORT).show()
		}
	}

	/** 저장하거나 "그냥 나가기"로 끝낸 뒤에는 초안을 다시 남기지 않는다(finish() 직전 onPause가 불리므로). */
	private var draftClosed = false

	override fun onPause() {
		super.onPause()
		// 화면이 백그라운드로 가는 순간(다른 앱으로 전환, 홈 버튼, 사진 고르러 갤러리 · 카메라 등) 쓰던 내용을 초안으로 남긴다 —
		// 그 사이에 시스템이 앱을 종료해버려도 이 시점까지 쓴 내용은 남아있게 하기 위함이다. 설교 목록(DB)에는 넣지 않으므로
		// 제목 · 설교자가 없어도 남고, 원본은 "저장하기"(또는 Ctrl+S)를 눌러야 바뀐다.
		// (입력 중에 주기적으로 저장하지는 않는다. 입력 도중 몰래 저장이 돌면 키보드가 기억하던 단어와 실제 글이 어긋나
		// 글자가 엉키는 일이 있었다.)
		if (!::editTitle.isInitialized || draftClosed) return
		saveDraft()
	}

	private fun currentDraft(): SermonDraft = SermonDraft(
		title = editTitle.text.toString().trim(),
		memo = RichTextUtils.toStorageString(editMemo.text),
		link = linkValue(),
		dateMillis = selectedDateMillis,
		categoryId = selectedCategoryId,
		preacherId = selectedPreacherId,
		refs = bibleRefs.toList(),
		photoPaths = photoPaths.toList()
	)

	/** 교회 주보의 "설교 추가"로 연 새 설교인가(초안을 따로 보관한다). */
	private val fromBulletin: Boolean by lazy { intent.getBooleanExtra(EXTRA_FROM_BULLETIN, false) }

	/** 이 화면의 초안을 가리키는 열쇠: 아직 저장한 적 없는 새 글이면 "new"(주보에서 연 것은 따로), 아니면 그 설교의 id. */
	private fun draftKey(): String =
		if (existingSermon == null && fromBulletin) BULLETIN_DRAFT_KEY else DraftStore.sermonKey(existingSermon?.id)

	/** 주보에서 넘어온 값으로 새 설교 작성 화면을 미리 채운다(초안이 있으면 그 위에 초안이 덮는다). */
	private fun applyBulletinPrefill() {
		if (existingSermon != null || !intent.hasExtra(EXTRA_PREFILL_TITLE)) return
		editTitle.setText(intent.getStringExtra(EXTRA_PREFILL_TITLE).orEmpty())
		intent.getLongExtra(EXTRA_PREFILL_PREACHER_ID, -1L).takeIf { it != -1L }?.let { selectedPreacherId = it }
		intent.getLongExtra(EXTRA_PREFILL_CATEGORY_ID, -1L).takeIf { it != -1L }?.let { selectedCategoryId = it }
		intent.getIntArrayExtra(EXTRA_PREFILL_REF)?.takeIf { it.size == 6 }?.let { n ->
			bibleRefs.clear()
			bibleRefs.add(
				SermonBibleRef(
					sermonId = 0,
					startBookId = n[0], startChapter = n[1], startVerse = n[2],
					endBookId = n[3], endChapter = n[4], endVerse = n[5]
				)
			)
			renderBibleRefBoxes()
		}
		updateDateText()
	}

	/** 쓰기 시작할 때의 원본을 나타내는 문자열(새 글은 "new"). 원본이 바뀌면 초안은 버려진다. */
	private fun draftBase(): String {
		if (existingSermon == null) return DraftStore.BASE_NEW
		return listOf(
			originalTitle, originalMemo, originalLink, originalDateMillis, originalCategoryId,
			originalPreacherId, originalRefsSignature, originalPhotoPaths.joinToString(",")
		).joinToString("\u0001").hashCode().toString()
	}

	private fun saveDraft() {
		if (hasUnsavedContent()) {
			DraftStore.write(this, draftKey(), draftBase(), currentDraft().toJson())
		} else {
			DraftStore.delete(this, draftKey())
		}
	}

	/** 저장했거나 버리기로 했을 때: 새 글 초안과 이 설교의 초안을 지우고 더는 남기지 않는다. */
	private fun closeDraft() {
		draftClosed = true
		DraftStore.delete(this, draftKey())
		DraftStore.delete(this, DraftStore.sermonKey(null))
		existingSermon?.let { DraftStore.delete(this, DraftStore.sermonKey(it.id)) }
	}

	/** 남아 있는 초안이 있으면 화면에 채운다. 원본(DB)을 다 불러와 기준값이 정해진 뒤에 부른다. */
	private fun applyDraftIfAny() {
		val json = DraftStore.read(this, draftKey(), draftBase()) ?: return
		val draft = SermonDraft.fromJson(json)
		editTitle.setText(draft.title)
		editMemo.setText(RichTextUtils.toEditable(draft.memo))
		links.clear()
		links.addAll(SermonLinks.split(draft.link))
		updateLinkButton()
		selectedDateMillis = draft.dateMillis
		selectedCategoryId = draft.categoryId
		selectedPreacherId = draft.preacherId
		bibleRefs.clear()
		bibleRefs.addAll(draft.refs)
		photoPaths.clear()
		// 앱 안에 복사해 둔 사진 파일 중 지금도 있는 것만 다시 붙인다.
		photoPaths.addAll(draft.photoPaths.filter { File(it).exists() })
		updateDateText()
		renderBibleRefBoxes()
		renderPhotoThumbnails()
		Toast.makeText(this, "쓰던 내용을 불러왔어요", Toast.LENGTH_SHORT).show()
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		setContentView(R.layout.activity_add_sermon)

		// 키보드 위 편집 바: 실행 취소/다시 실행은 모든 칸, 굵게 · 밑줄 · 색은 메모 칸에 커서가 있을 때만.
		// (editMemo는 아래에서 찾지만, 이 콜백들은 화면이 다 만들어진 뒤 커서가 옮겨가거나 버튼을 누를 때에야 불리므로 괜찮다.)
		keyboardBar = KeyboardBar(
			this,
			findViewById(R.id.keyboard_bar),
			object : KeyboardFormatHandler {
				override fun supportsFormatting(editText: EditText) = editText === editMemo
				override fun onBold() = applyFormatting(bold = true)
				override fun onUnderline() = applyFormatting(bold = false)
				override fun onColor() = showColorPicker()
			}
		)

		ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.add_sermon_root)) { v, insets ->
			val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
			val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
			// enableEdgeToEdge()로 인해 decorFitsSystemWindows가 꺼져 있어서, 키보드가 떠도
			// 기존 windowSoftInputMode="adjustResize"만으로는 화면이 자동으로 줄어들지 않는다.
			// 키보드 인셋을 직접 소비해서(하단 패딩으로) 삼성노트처럼 키보드 위 공간을 확보해야 한다.
			v.setPadding(
				systemBars.left,
				systemBars.top,
				systemBars.right,
				maxOf(systemBars.bottom, ime.bottom)
			)
			keyboardBar.onInsetsChanged(insets)
			insets
		}

		val sermonId = savedInstanceState?.getLong(KEY_SAVED_SERMON_ID, -1L)
			?.takeIf { it != -1L }
			?: intent.getLongExtra(EXTRA_SERMON_ID, -1L)
		isEditMode = sermonId != -1L

		if (intent.hasExtra(EXTRA_INITIAL_DATE_MILLIS)) {
			selectedDateMillis = intent.getLongExtra(EXTRA_INITIAL_DATE_MILLIS, selectedDateMillis)
		}

		findViewById<TextView>(R.id.text_top_bar_title).text =
			if (isEditMode) "설교 노트 수정" else "설교 노트 작성"
		findViewById<ImageView>(R.id.btn_top_bar_back).setOnClickListener { handleBackPress() }
		onBackPressedDispatcher.addCallback(
			this,
			object : androidx.activity.OnBackPressedCallback(true) {
				override fun handleOnBackPressed() {
					handleBackPress()
				}
			})

		editTitle = findViewById(R.id.edit_title)
		editMemo = findViewById(R.id.edit_memo)
		com.chan.bnote.ui.common.TextAutoReplace.attachArrowReplacement(editMemo)
		// 블루투스/물리 키보드를 연결했을 때, 드래그로 선택한 뒤 Ctrl+B/Ctrl+U로도 굵게/밑줄을 바로
		// 적용할 수 있게 한다(툴바 버튼 누르는 것과 동일하게 동작).
		editMemo.setOnKeyListener { _, keyCode, event ->
			if (event.action == android.view.KeyEvent.ACTION_DOWN && event.isCtrlPressed) {
				when (keyCode) {
					android.view.KeyEvent.KEYCODE_B -> {
						applyFormatting(bold = true)
						true
					}

					android.view.KeyEvent.KEYCODE_U -> {
						applyFormatting(bold = false)
						true
					}

					else -> false
				}
			} else {
				false
			}
		}
		// 메모에서 텍스트를 길게 눌러 선택하면 뜨는 메뉴(복사·붙여넣기 등)에 "굵게"·"밑줄"을 추가한다.
		// 적용 작성 화면의 묵상하기 메모와 같은 방식이며, 메모 박스 아래 굵게/밑줄 버튼과 똑같이 동작한다.
		editMemo.customSelectionActionModeCallback = object : android.view.ActionMode.Callback {
			override fun onCreateActionMode(
				mode: android.view.ActionMode?,
				menu: android.view.Menu?
			): Boolean {
				menu?.add(0, ID_MENU_BOLD, 0, "굵게")
				menu?.add(0, ID_MENU_UNDERLINE, 1, "밑줄")
				return true
			}

			override fun onPrepareActionMode(
				mode: android.view.ActionMode?,
				menu: android.view.Menu?
			): Boolean = false

			override fun onActionItemClicked(
				mode: android.view.ActionMode?,
				item: android.view.MenuItem?
			): Boolean {
				val bold = when (item?.itemId) {
					ID_MENU_BOLD -> true
					ID_MENU_UNDERLINE -> false
					else -> return false
				}
				applyFormatting(bold = bold)
				mode?.finish()
				return true
			}

			override fun onDestroyActionMode(mode: android.view.ActionMode?) {}
		}
		btnAddLink = findViewById(R.id.btn_add_link)
		btnAddLink.setOnClickListener {
			releaseTextFocus()
			showLinksDialog()
		}
		updateLinkButton()

		btnDate = findViewById(R.id.btn_pick_date)
		btnPickPreacher = findViewById(R.id.btn_pick_preacher)
		btnPickCategory = findViewById(R.id.btn_pick_category)
		flexboxRefs = findViewById(R.id.flexbox_bible_refs)
		btnAddPhoto = findViewById(R.id.btn_add_photo)
		scrollPhotos = findViewById(R.id.scroll_photo_thumbnails)
		photoContainer = findViewById(R.id.container_photo_thumbnails)

		updateDateText()
		renderPhotoThumbnails()
		renderBibleRefBoxes()

		btnDate.setOnClickListener {
			releaseTextFocus()
			val cal = Calendar.getInstance().apply { timeInMillis = selectedDateMillis }
			DatePickerDialog(
				this,
				{ _, year, month, day ->
					val picked = Calendar.getInstance()
					picked.set(year, month, day, 0, 0, 0)
					selectedDateMillis = DateUtils.normalizeToDayStart(picked.timeInMillis)
					updateDateText()
				},
				cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)
			).show()
		}

		btnPickPreacher.setOnClickListener {
			releaseTextFocus()
			val picker = PreacherPickerBottomSheet()
			picker.onPreacherSelected = { preacher ->
				selectedPreacherId = preacher.id
				btnPickPreacher.text = preacher.name
			}
			picker.show(supportFragmentManager, "preacher_picker")
		}

		btnPickCategory.setOnClickListener {
			releaseTextFocus()
			val picker = CategoryPickerBottomSheet()
			picker.onCategorySelected = { category ->
				selectedCategoryId = category?.id
				btnPickCategory.text = category?.name ?: "카테고리 선택"
			}
			picker.show(supportFragmentManager, "category_picker")
		}

		btnAddPhoto.setOnClickListener {
			releaseTextFocus()
			showPhotoSourceMenu()
		}

		findViewById<TextView>(R.id.btn_save_sermon).setOnClickListener {
			save(editTitle.text.toString().trim(), editMemo.text, linkValue())
		}

		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(applicationContext)

			if (isEditMode) {
				val sermon = db.sermonDao().getById(sermonId)
				existingSermon = sermon
				if (sermon != null) {
					editTitle.setText(sermon.title)
					editMemo.setText(RichTextUtils.toEditable(sermon.memo))
					links.clear()
					links.addAll(SermonLinks.split(sermon.link))
					updateLinkButton()
					selectedDateMillis = sermon.sermonDate
					selectedCategoryId = sermon.categoryId
					selectedPreacherId = sermon.preacherId
					updateDateText()

					bibleRefs.addAll(db.sermonBibleRefDao().getBySermon(sermon.id))
					renderBibleRefBoxes()

					photoPaths.addAll(
						db.sermonPhotoDao().getBySermon(sermon.id).map { it.filePath })
					renderPhotoThumbnails()

					// 뒤로가기 시 "진짜로 뭔가 바뀌었는지" 비교하기 위한 원본 스냅샷.
					originalTitle = sermon.title
					originalMemo = sermon.memo
					originalLink = linkValue()
					originalDateMillis = sermon.sermonDate
					originalCategoryId = sermon.categoryId
					originalPreacherId = sermon.preacherId
					originalRefsSignature = refsSignature(bibleRefs)
					originalPhotoPaths = photoPaths.toList()
				}
			}

			// 교회 주보에서 넘어왔으면 먼저 미리 채우고, 쓰던 내용(초안)이 있으면 그 위에 채운다.
			applyBulletinPrefill()
			applyDraftIfAny()

			selectedPreacherId?.let { id ->
				db.preacherDao().getById(id)?.let { btnPickPreacher.text = it.name }
			}
			selectedCategoryId?.let { id ->
				db.sermonCategoryDao().getById(id)?.let { btnPickCategory.text = it.name }
			}
		}
	}

	/**
	 * 이 화면은 키보드 연결/해제·화면 회전·창 크기 변경에도 다시 만들어지지 않는다(매니페스트의
	 * configChanges — 다시 만들어지면 쓰던 내용이 날아가던 문제 때문). 대신 화면 폭이 바뀌면, 본문 박스들은
	 * 예전 폭에 맞춰 직접 늘려둔 너비(RefBoxRow)를 그대로 갖고 있으므로 새 폭에 맞게 다시 그린다.
	 */
	override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
		super.onConfigurationChanged(newConfig)
		if (::flexboxRefs.isInitialized) renderBibleRefBoxes()
	}

	override fun onSaveInstanceState(outState: Bundle) {
		super.onSaveInstanceState(outState)
		existingSermon?.let { outState.putLong(KEY_SAVED_SERMON_ID, it.id) }
	}

	/** "사진 추가"를 누르면 갤러리/카메라 중에서 고르는 창을 띄운다(문의하기 창과 같은 모양). */
	private fun showPhotoSourceMenu() {
		if (photoPaths.size >= MAX_PHOTOS) {
			Toast.makeText(this, "사진은 최대 ${MAX_PHOTOS}장까지 추가할 수 있어요", Toast.LENGTH_SHORT).show()
			return
		}
		OptionDialog.show(
			this,
			"사진 추가 ${photoPaths.size}/$MAX_PHOTOS",
			listOf(
				OptionDialog.Option("갤러리에서 선택", "여러 장을 한 번에 고를 수 있어요."),
				OptionDialog.Option("카메라로 촬영", "바로 찍어서 첨부해요.")
			)
		) { which ->
			when (which) {
				0 -> pickPhotosLauncher.launch(
					androidx.activity.result.PickVisualMediaRequest(
						ActivityResultContracts.PickVisualMedia.ImageOnly
					)
				)

				1 -> requestCameraAndLaunch()
			}
		}
	}

	private fun linkValue(): String = SermonLinks.join(links).orEmpty()

	/**
	 * "링크 추가"를 누르면 넣어 둔 링크 목록 창을 띄운다. 링크를 누르면 고치거나 지울 수 있고,
	 * 맨 아래 "새 링크 추가"로 더 넣을 수 있다. 아직 링크가 없으면 바로 새 링크 입력 창을 띄운다.
	 */
	private fun showLinksDialog() {
		if (links.isEmpty()) {
			showLinkEditDialog(null)
			return
		}
		val options = links.map { OptionDialog.Option(it, "눌러서 수정 · 삭제") } +
				OptionDialog.Option("＋ 새 링크 추가")
		OptionDialog.show(this, "링크 ${links.size}", options, negativeText = "닫기") { which ->
			showLinkEditDialog(if (which < links.size) which else null)
		}
	}

	/**
	 * 링크 하나를 넣거나([index]가 null) 고치는 창. 고칠 때는 "삭제"도 있다.
	 * 추가 · 저장 · 삭제한 뒤에는 창을 닫는다. 목록은 "링크 추가"를 눌렀을 때만 띄운다.
	 */
	private fun showLinkEditDialog(index: Int?) {
		// 다른 이름 입력 창(설교자 · 그룹 등)과 같은 테두리 입력칸(DialogStyle).
		val input =
			DialogStyle.buildEditText(this, "https://", index?.let { links[it] }.orEmpty()).apply {
				inputType =
					android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
				maxLines = 1
				isSingleLine = true
				setSelection(text.length)
			}
		val box = DialogStyle.wrapInDialogContainer(this, input)
		// 안내 글을 setMessage로 넣으면 글 영역의 최소 높이(48dp) 때문에 입력칸과의 사이가 크게 벌어져,
		// 입력칸과 한 덩어리로 넣는다.
		val dp = resources.displayMetrics.density
		box.setPadding(box.paddingLeft, (10 * dp).toInt(), box.paddingRight, box.paddingBottom)
		val content = android.widget.LinearLayout(this).apply {
			orientation = android.widget.LinearLayout.VERTICAL
			addView(android.widget.TextView(this@AddSermonActivity).apply {
				text = "유튜브 링크는 설교 상세 화면에서 바로 재생돼요."
				textSize = 14f
				setTextColor(getColor(R.color.text_secondary))
				setPadding(box.paddingLeft, (12 * dp).toInt(), box.paddingRight, 0)
			})
			addView(box)
		}
		val builder = MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_BNOTE_Dialog)
			.setTitle(if (index == null) "새 링크 추가" else "링크 수정")
			.setView(content)
			.setPositiveButton(if (index == null) "추가" else "저장", null)
			.setNegativeButton("취소", null)
		if (index != null) {
			builder.setNeutralButton("삭제") { _, _ ->
				links.removeAt(index)
				onLinksChanged()
			}
		}
		val dialog = builder.show()
		// "추가/저장"을 눌러도 주소가 비어 있거나 이미 있는 링크면 창을 닫지 않는다.
		dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
			val link = SermonLinks.normalize(input.text.toString())
			val duplicate =
				links.withIndex().any { (i, existing) -> existing == link && i != index }
			when {
				link.isEmpty() -> input.error = "링크를 붙여넣어 주세요"
				duplicate -> input.error = "이미 넣은 링크예요"
				else -> {
					if (index == null) links.add(link) else links[index] = link
					onLinksChanged()
					dialog.dismiss()
				}
			}
		}
		input.requestFocus()
		dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
	}

	private fun onLinksChanged() {
		updateLinkButton()
	}

	private fun updateLinkButton() {
		btnAddLink.text = addButtonLabel("링크 추가", "${links.size}")
	}

	/** "사진 추가 0/5"처럼 버튼 글자는 갈색, 개수는 짙은 회색으로. */
	private fun addButtonLabel(label: String, count: String): CharSequence {
		val text = android.text.SpannableString("$label  $count")
		text.setSpan(
			android.text.style.ForegroundColorSpan(
				ContextCompat.getColor(
					this,
					R.color.brown_text
				)
			),
			0, label.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
		)
		text.setSpan(
			android.text.style.ForegroundColorSpan(
				ContextCompat.getColor(
					this,
					R.color.text_secondary
				)
			),
			label.length, text.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
		)
		return text
	}

	private fun requestCameraAndLaunch() {
		val granted = ContextCompat.checkSelfPermission(
			this, Manifest.permission.CAMERA
		) == PackageManager.PERMISSION_GRANTED
		if (granted) {
			launchCamera()
		} else {
			cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
		}
	}

	private fun launchCamera() {
		val (file, uri) = SermonPhotoStorage.createCaptureTarget(this)
		pendingCaptureFile = file
		takePictureLauncher.launch(uri)
	}

	private fun renderPhotoThumbnails() {
		btnAddPhoto.text = addButtonLabel("사진 추가", "${photoPaths.size}/$MAX_PHOTOS")
		photoContainer.removeAllViews()
		scrollPhotos.visibility = if (photoPaths.isEmpty()) View.GONE else View.VISIBLE

		for (path in photoPaths) {
			val thumb = LayoutInflater.from(this)
				.inflate(R.layout.item_sermon_photo_thumbnail, photoContainer, false)
			thumb.findViewById<ImageView>(R.id.image_photo_thumbnail).load(File(path))
			// 잘못 눌러서 사진이 빠지지 않게 한 번 확인한다.
			thumb.findViewById<ImageView>(R.id.btn_remove_photo).setOnClickListener {
				MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_BNOTE_Dialog)
					.setTitle("사진 삭제")
					.setMessage("이 사진을 설교 노트에서 뺄까요?")
					.setPositiveButton("삭제") { _, _ ->
						photoPaths.remove(path)
						renderPhotoThumbnails()
					}
					.setNegativeButton("취소", null)
					.show()
			}
			photoContainer.addView(thumb)
		}
	}

	/**
	 * 제목·메모 칸에 커서가 있는 채로 다른 박스(날짜 · 설교자 · 카테고리 · 본문 · 사진 · 링크)를 누르면,
	 * 커서를 거두고 키보드도 내린다. 커서를 그대로 두면 창이 닫힐 때 화면이 커서 위치(메모 아래쪽)로 다시
	 * 내려가 버린다. 포커스를 그냥 비우면 안드로이드가 첫 입력칸(제목)으로 되돌려 주므로, 그 순간만
	 * 하위 뷰가 포커스를 받지 못하게 막는다.
	 */
	private fun releaseTextFocus() {
		val focused = currentFocus as? EditText ?: return
		val root = findViewById<ViewGroup>(R.id.add_sermon_root)
		val previous = root.descendantFocusability
		root.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
		focused.clearFocus()
		root.descendantFocusability = previous
		(getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
			.hideSoftInputFromWindow(focused.windowToken, 0)
	}

	private fun renderBibleRefBoxes() {
		RefBoxRow.render(
			flexboxRefs,
			bibleRefs.map { it.toDisplayLabel() },
			onRefClick = { openBibleRangePicker(existing = bibleRefs[it]) },
			onAddClick = { openBibleRangePicker(existing = null) }
		)
	}

	private fun openBibleRangePicker(existing: SermonBibleRef?) {
		releaseTextFocus()
		val rangePicker = BibleRangePickerBottomSheet()
		rangePicker.existingRef = existing
		rangePicker.onRangeSelected = { ref ->
			if (existing != null) {
				val index = bibleRefs.indexOf(existing)
				if (index != -1) bibleRefs[index] = ref else bibleRefs.add(ref)
			} else {
				bibleRefs.add(ref)
			}
			renderBibleRefBoxes()
		}
		rangePicker.onDeleteRequested = {
			bibleRefs.remove(existing)
			renderBibleRefBoxes()
		}
		rangePicker.show(supportFragmentManager, "bible_range_picker")
	}

	/** 선택한 텍스트에 굵게/밑줄을 씌우거나 벗긴다. 선택 영역이 없으면 안내만 한다. */
	private fun applyFormatting(bold: Boolean) {
		val range = requireSelection() ?: return
		RichTextUtils.toggleStyle(editMemo.text, range.first, range.second, bold)
	}

	private fun showColorPicker() {
		val range = requireSelection() ?: return
		RichTextColorPicker.show(this) { color ->
			RichTextUtils.applyColor(editMemo.text, range.first, range.second, color)
		}
	}

	/** 서식을 적용할 선택 영역을 확인한다. 선택이 없으면 안내 토스트를 띄우고 null을 반환한다. */
	private fun requireSelection(): Pair<Int, Int>? {
		val start = editMemo.selectionStart
		val end = editMemo.selectionEnd
		if (start == end || start < 0 || end < 0) {
			Toast.makeText(this, "서식을 적용할 텍스트를 먼저 선택해주세요", Toast.LENGTH_SHORT).show()
			return null
		}
		return minOf(start, end) to maxOf(start, end)
	}

	private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

	private fun refsSignature(refs: List<SermonBibleRef>): String =
		refs.joinToString("|") {
			"${it.startBookId}-${it.startChapter}-${it.startVerse}-${it.endBookId}-${it.endChapter}-${it.endVerse}"
		}

	private fun hasUnsavedContent(): Boolean {
		// 자동 저장 덕분에 "새로 작성 중"이던 설교도 중간에 한 번 저장돼서 existingSermon이 생길
		// 수 있다 — 그 뒤로는(원래부터 수정 모드였든, 자동 저장으로 방금 생겼든) 항상 "마지막으로
		// 저장된 상태"와 비교해야 한다. 아직 한 번도 저장된 적 없을 때만 단순히 "뭐라도 썼는지"를 본다.
		if (existingSermon == null) {
			return editTitle.text.toString().isNotBlank() ||
					editMemo.text.toString().isNotBlank() ||
					links.isNotEmpty() ||
					bibleRefs.isNotEmpty() ||
					photoPaths.isNotEmpty() ||
					selectedCategoryId != null ||
					selectedPreacherId != null
		}
		// 원본(또는 마지막 자동 저장 시점)과 실제로 달라진 게 있을 때만 "저장 안 된 변경사항"으로 본다.
		return editTitle.text.toString().trim() != originalTitle ||
				RichTextUtils.toStorageString(editMemo.text) != originalMemo ||
				linkValue() != originalLink ||
				selectedDateMillis != originalDateMillis ||
				selectedCategoryId != originalCategoryId ||
				selectedPreacherId != originalPreacherId ||
				refsSignature(bibleRefs) != originalRefsSignature ||
				photoPaths != originalPhotoPaths
	}

	private fun handleBackPress() {
		if (!hasUnsavedContent()) {
			// 자동 저장 덕분에, "지금은 더 바뀐 게 없어도" 이 화면에 머무는 동안 이미 DB에 실제로
			// 저장이 됐을 수 있다 — 그런 경우 호출한 화면(설교 상세 등)이 최신 내용으로 새로고침
			// 되도록 RESULT_OK를 같이 넘겨준다.
			if (existingSermon != null) setResult(Activity.RESULT_OK)
			finish()
			return
		}
		com.chan.bnote.ui.common.UnsavedChangesDialog.show(
			context = this,
			onDiscard = {
				closeDraft()
				if (existingSermon != null) setResult(Activity.RESULT_OK)
				finish()
			}
		)
	}

	private fun save(
		title: String,
		memo: CharSequence,
		link: String,
		exitAfterSave: Boolean = true
	) {
		if (title.isEmpty()) {
			Toast.makeText(this, "제목을 입력해주세요", Toast.LENGTH_SHORT).show()
			return
		}
		val preacherId = selectedPreacherId
		if (preacherId == null) {
			Toast.makeText(this, "설교자를 선택해주세요", Toast.LENGTH_SHORT).show()
			return
		}

		lifecycleScope.launch {
			val sermonId = persistSermon(title, memo, link, preacherId)

			if (exitAfterSave) {
				draftClosed = true
				setResult(Activity.RESULT_OK)
				if (isNewlyCreated) {
					// 새로 작성한 설교는 어디서 시작했든(캘린더 등) 그 설교의 상세 화면으로 바로
					// 이동해줘야 하므로 새로 연다.
					SermonDetailActivity.start(this@AddSermonActivity, sermonId)
				}
				// 수정인 경우엔 항상 설교 상세 화면(editSermonLauncher)에서 열렸으므로, 여기서 새
				// 상세 화면을 또 띄우면 뒤로가기 시 상세 화면이 중복으로 쌓인다. RESULT_OK로 finish만
				// 하면 원래 상세 화면이 자기 자신을 다시 불러온다(editSermonLauncher 콜백 참고).
				finish()
			} else {
				Toast.makeText(this@AddSermonActivity, "저장했어요", Toast.LENGTH_SHORT).show()
			}
		}
	}

	/** 실제로 DB에 쓰는 부분만 따로 뗀 것. 자동 저장·Ctrl+S·저장 버튼이 전부 이 함수를 공유한다.
	 * 저장이 끝나면 existingSermon과 "원본" 비교값들을 지금 상태로 갱신해서, 이 화면을 계속
	 * 붙잡고 있는 동안 (1) 다음 저장은 새로 만들지 않고 이어서 수정하고 (2) hasUnsavedContent()가
	 * "방금 자동 저장된 상태"를 기준으로 다시 비교하도록 한다.
	 *
	 * persistMutex로 전체를 감싸는 이유는 위 persistMutex 필드 선언부 주석 참고 — 겹치는 저장
	 * 요청이 동시에 "기존 설교 없음"으로 판단해 각자 insert해버리는 걸 막는다. */
	private var isNewlyCreated = false

	private suspend fun persistSermon(
		title: String,
		memo: CharSequence,
		link: String,
		preacherId: Long
	): Long = persistMutex.withLock {
		val memoText = RichTextUtils.toStorageString(memo)
		// 검색용 순수 텍스트. memo(CharSequence)는 서식(스팬)이 있어도 .toString()하면 글자만 남는다 — 아직 HTML로 저장되기 전이라 문자 참조로 안 바뀐, 진짜 글자 그대로다.
		val memoSearchText = memo.toString()
		val linkValue = link.trim().ifEmpty { null }
		val db = BibleDatabase.getInstance(applicationContext)

		val sermonId: Long
		val current = existingSermon
		if (current == null) {
			sermonId = db.sermonDao().insert(
				Sermon(
					title = title, preacherId = preacherId, sermonDate = selectedDateMillis,
					categoryId = selectedCategoryId, memo = memoText,
					memoSearchText = memoSearchText, link = linkValue
				)
			)
			isNewlyCreated = true
		} else {
			sermonId = current.id
			db.sermonDao().update(
				current.copy(
					title = title, preacherId = preacherId, sermonDate = selectedDateMillis,
					categoryId = selectedCategoryId, memo = memoText,
					memoSearchText = memoSearchText, link = linkValue
				)
			)
			db.sermonBibleRefDao().deleteBySermon(sermonId)
		}

		if (bibleRefs.isNotEmpty()) {
			db.sermonBibleRefDao().insertAll(bibleRefs.map { it.copy(sermonId = sermonId) })
		}

		db.sermonPhotoDao().deleteBySermon(sermonId)
		if (photoPaths.isNotEmpty()) {
			db.sermonPhotoDao().insertAll(
				photoPaths.mapIndexed { index, path ->
					SermonPhoto(sermonId = sermonId, filePath = path, sortOrder = index)
				}
			)
		}

		// 방금 저장한 내용을 새 "기준값"으로 삼는다 — 그래야 이 화면에 계속 머무는 동안(자동 저장
		// 등으로) 다음 비교/저장이 지금 막 저장한 상태를 기준으로 정확히 이어진다.
		existingSermon = db.sermonDao().getById(sermonId)
		originalTitle = title
		originalMemo = memoText
		originalLink = linkValue ?: ""
		originalDateMillis = selectedDateMillis
		originalCategoryId = selectedCategoryId
		originalPreacherId = preacherId
		originalRefsSignature = refsSignature(bibleRefs)
		originalPhotoPaths = photoPaths.toList()

		// 저장했으니 쓰던 내용(초안)은 필요 없다.
		DraftStore.delete(this, DraftStore.sermonKey(null))
		DraftStore.delete(this, BULLETIN_DRAFT_KEY)
		DraftStore.delete(this, DraftStore.sermonKey(sermonId))

		return sermonId
	}

	override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
		// 물리/블루투스 키보드에서 Ctrl+S를 누르면, 화면을 나가지 않고 그 자리에서 바로 저장한다
		// (일반 저장 버튼은 저장 후 상세 화면으로 이동하지만, 이건 계속 이어서 쓸 수 있게 그대로 둔다).
		if (event.action == android.view.KeyEvent.ACTION_DOWN &&
			event.isCtrlPressed &&
			event.keyCode == android.view.KeyEvent.KEYCODE_S
		) {
			save(
				editTitle.text.toString().trim(),
				editMemo.text,
				linkValue(),
				exitAfterSave = false
			)
			return true
		}
		return super.dispatchKeyEvent(event)
	}

	private fun updateDateText() {
		val label = DateUtils.formatDate(selectedDateMillis)
		val spannable = SpannableString(label)
		spannable.setSpan(
			UnderlineSpan(),
			0, label.length,
			Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
		)
		btnDate.text = spannable
	}
}