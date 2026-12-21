package com.chan.bnote.ui.mypage.profile

import android.os.Bundle
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.chan.bnote.R
import com.chan.bnote.data.BibleDatabase
import com.chan.bnote.data.mypage.profile.ProfilePhotoStorage
import com.chan.bnote.data.mypage.profile.UserProfile
import com.chan.bnote.ui.common.OptionDialog
import com.chan.bnote.ui.common.UnsavedChangesDialog
import kotlinx.coroutines.launch

class ProfileEditActivity : AppCompatActivity() {

	private lateinit var imgPhoto: ImageView
	private lateinit var inputName: EditText
	private lateinit var inputChurch: EditText
	private lateinit var inputDepartment: EditText
	private lateinit var inputPosition: EditText

	// 갤러리에서 새로 고른 사진 경로. 저장을 눌러야 실제로 반영된다.
	private var pendingPhotoPath: String? = null
	private var existingPhotoPath: String? = null

	// 화면을 처음 열었을 때의 글 값. 저장 안 한 변경이 있는지 비교하는 기준이다.
	private var originalName = ""
	private var originalChurch = ""
	private var originalDepartment = ""
	private var originalPosition = ""

	private val pickPhotoLauncher = registerForActivityResult(
		ActivityResultContracts.PickVisualMedia()
	) { uri ->
		if (uri == null) return@registerForActivityResult
		ProfilePhotoStorage.copyToInternalStorage(this, uri)?.let { path ->
			// 저장하기 전에 사진을 다시 골랐으면 앞서 골라 둔 사진 파일은 지운다.
			pendingPhotoPath?.takeIf { it.isNotEmpty() }?.let { ProfilePhotoStorage.deleteFile(it) }
			pendingPhotoPath = path
			imgPhoto.loadProfilePhoto(path)
		}
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		setContentView(R.layout.activity_profile_edit)

		ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.profile_edit_root)) { v, insets ->
			val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
			val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
			// enableEdgeToEdge()로 decorFitsSystemWindows가 꺼져 있어서, adjustResize만으로는
			// 키보드가 떠도 화면이 자동으로 줄어들지 않는다 - 키보드 인셋을 직접 소비해줘야 한다.
			v.setPadding(
				systemBars.left,
				systemBars.top,
				systemBars.right,
				maxOf(systemBars.bottom, ime.bottom)
			)
			insets
		}

		findViewById<TextView>(R.id.text_top_bar_title).text = "내 정보 수정"
		findViewById<ImageView>(R.id.btn_top_bar_back).setOnClickListener { handleBackPress() }
		onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
			override fun handleOnBackPressed() {
				handleBackPress()
			}
		})

		imgPhoto = findViewById(R.id.img_edit_photo)
		imgPhoto.loadProfilePhoto(null) // 데이터 로드 전까지는 연한 회색 기본 아이콘을 보여준다
		inputName = findViewById(R.id.input_name)
		inputChurch = findViewById(R.id.input_church)
		inputDepartment = findViewById(R.id.input_department)
		inputPosition = findViewById(R.id.input_position)

		findViewById<android.view.View>(R.id.btn_edit_photo).setOnClickListener {
			showPhotoOptionsDialog()
		}

		findViewById<TextView>(R.id.btn_save_profile).setOnClickListener {
			saveProfile()
		}

		loadExistingProfile()
	}

	private fun loadExistingProfile() {
		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(applicationContext)
			val profile = db.userProfileDao().get() ?: return@launch

			inputName.setText(profile.name)
			inputChurch.setText(profile.church)
			inputDepartment.setText(profile.department)
			inputPosition.setText(profile.position)
			originalName = profile.name
			originalChurch = profile.church
			originalDepartment = profile.department
			originalPosition = profile.position

			existingPhotoPath = profile.photoPath
			imgPhoto.loadProfilePhoto(profile.photoPath)
		}
	}

	/** 글을 고쳤거나 사진을 새로 골랐으면(또는 기본 이미지로 바꿨으면) 저장 안 한 변경이 있는 것이다. */
	private fun hasUnsavedChanges(): Boolean =
		inputName.text.toString().trim() != originalName.trim() ||
			inputChurch.text.toString().trim() != originalChurch.trim() ||
			inputDepartment.text.toString().trim() != originalDepartment.trim() ||
			inputPosition.text.toString().trim() != originalPosition.trim() ||
			pendingPhotoPath != null

	private fun handleBackPress() {
		if (!hasUnsavedChanges()) {
			finish()
			return
		}
		UnsavedChangesDialog.show(this) {
			// 저장하지 않고 나가면 새로 골라서 앱 안에 복사해 둔 사진 파일도 지운다.
			pendingPhotoPath?.takeIf { it.isNotEmpty() }?.let { ProfilePhotoStorage.deleteFile(it) }
			finish()
		}
	}

	/** 프로필 사진을 누르면 뜨는 창(문의하기 창과 같은 모양). 사진을 넣어 둔 상태면 "기본 이미지로 변경"도 보인다. */
	private fun showPhotoOptionsDialog() {
		val hasPhoto = !existingPhotoPath.isNullOrBlank() || pendingPhotoPath?.isNotEmpty() == true
		val options = mutableListOf(OptionDialog.Option("갤러리에서 선택"))
		if (hasPhoto) options.add(OptionDialog.Option("기본 이미지로 변경"))
		OptionDialog.show(this, "프로필 사진", options) { index ->
			when (index) {
				0 -> pickPhotoLauncher.launch(
					PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
				)

				1 -> {
					// 빈 문자열을 "기본으로 재설정"의 표식으로 쓴다(null은 "안 바꿈"이라는 뜻이라서).
					pendingPhotoPath = ""
					imgPhoto.loadProfilePhoto(null)
				}
			}
		}
	}

	private fun saveProfile() {
		lifecycleScope.launch {
			val db = BibleDatabase.getInstance(applicationContext)

			// 새 사진을 골랐거나 기본으로 재설정했으면 이전 사진 파일은 지워서 내부 저장소에
			// 계속 쌓이지 않게 한다.
			if (pendingPhotoPath != null && !existingPhotoPath.isNullOrBlank()) {
				ProfilePhotoStorage.deleteFile(existingPhotoPath!!)
			}

			val finalPhotoPath: String? = when {
				pendingPhotoPath == "" -> null
				pendingPhotoPath != null -> pendingPhotoPath
				else -> existingPhotoPath
			}

			db.userProfileDao().upsert(
				UserProfile(
					id = 1,
					photoPath = finalPhotoPath,
					name = inputName.text.toString().trim(),
					church = inputChurch.text.toString().trim(),
					department = inputDepartment.text.toString().trim(),
					position = inputPosition.text.toString().trim()
				)
			)
			finish()
		}
	}
}