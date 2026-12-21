package com.chan.bnote.data.mypage.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.util.UUID

/**
 * 프로필 사진은 외부 content:// URI 권한이 재부팅/시간 경과로 사라질 수 있어서,
 * 앱 내부 저장소(files/profile_photo/)로 복사해서 절대경로로 들고 있는다.
 * (SermonPhotoStorage와 동일한 패턴)
 */
object ProfilePhotoStorage {

	private const val DIR_NAME = "profile_photo"
	private const val MAX_SIDE = 1024
	private const val JPEG_QUALITY = 85

	private fun photoDir(context: Context): File {
		val dir = File(context.filesDir, DIR_NAME)
		if (!dir.exists()) dir.mkdirs()
		return dir
	}

	/**
	 * 갤러리 등에서 고른 content:// Uri를 앱 내부 저장소로 저장하고 절대경로를 돌려준다.
	 * 원본을 그대로 복사하지 않고, 긴 변을 [MAX_SIDE]px로 줄여 JPEG로 저장한다(백업 파일이 커지지 않게, 그리고
	 * PNG · WebP 같은 다른 형식도 확장자(.jpg)와 실제 형식이 맞게). 휴대폰으로 찍은 사진의 회전 정보도 반영한다.
	 * 그림으로 읽지 못하는 파일이면 예전처럼 그대로 복사한다.
	 */
	fun copyToInternalStorage(context: Context, sourceUri: Uri): String? {
		return try {
			val destFile = File(photoDir(context), "${UUID.randomUUID()}.jpg")
			if (!saveResized(context, sourceUri, destFile)) {
				context.contentResolver.openInputStream(sourceUri)?.use { input ->
					destFile.outputStream().use { output -> input.copyTo(output) }
				}
			}
			destFile.absolutePath
		} catch (e: Exception) {
			null
		}
	}

	private fun saveResized(context: Context, sourceUri: Uri, destFile: File): Boolean {
		val resolver = context.contentResolver
		val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
		resolver.openInputStream(sourceUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
		if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

		// 너무 큰 사진을 통째로 메모리에 올리지 않게 먼저 2의 거듭제곱 배로 줄여 읽는다.
		var sample = 1
		while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE * 2) sample *= 2
		val decoded = resolver.openInputStream(sourceUri)?.use {
			BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
		} ?: return false

		val rotation = try {
			resolver.openInputStream(sourceUri)?.use {
				when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
					ExifInterface.ORIENTATION_ROTATE_90 -> 90f
					ExifInterface.ORIENTATION_ROTATE_180 -> 180f
					ExifInterface.ORIENTATION_ROTATE_270 -> 270f
					else -> 0f
				}
			} ?: 0f
		} catch (e: Exception) {
			0f
		}

		val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height))
		val matrix = Matrix().apply {
			postScale(scale, scale)
			if (rotation != 0f) postRotate(rotation)
		}
		val scaled = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)

		// 투명한 부분이 있는 PNG · WebP는 JPEG로 저장하면 검게 되므로 흰 바탕 위에 올린다.
		val flattened = Bitmap.createBitmap(scaled.width, scaled.height, Bitmap.Config.ARGB_8888)
		Canvas(flattened).apply {
			drawColor(Color.WHITE)
			drawBitmap(scaled, 0f, 0f, null)
		}
		destFile.outputStream().use { flattened.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
		if (scaled !== decoded) decoded.recycle()
		scaled.recycle()
		flattened.recycle()
		return true
	}

	fun deleteFile(path: String) {
		try {
			File(path).delete()
		} catch (e: Exception) {
			// 무시 - 파일이 이미 없거나 지울 수 없어도 앱 동작엔 지장 없음
		}
	}
}