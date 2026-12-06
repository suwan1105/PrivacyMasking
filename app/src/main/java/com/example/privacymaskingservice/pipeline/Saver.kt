package com.example.privacymaskingservice.pipeline

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

object Saver {

    /**
     * 마스킹 결과를 갤러리(Pictures/PrivacyMasking)에 저장한다.
     * API 29+ 에서는 MediaStore 를 쓰면 저장소 권한이 필요 없다 — 시연 중 권한 팝업이 뜨지 않는다.
     */
    fun saveToGallery(context: Context, bitmap: Bitmap, name: String): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/PrivacyMasking")
                put(MediaStore.Images.Media.IS_PENDING, 1)   // 저장 중에는 다른 앱에 노출하지 않는다
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return null
        resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        return uri
    }

    /**
     * 마스킹된 사진을 다른 앱으로 바로 보낸다.
     *
     * 이 서비스가 해결하려는 문제는 "공유 시점의 노출"이므로, 저장에서 끝내면
     * 사용자가 갤러리에서 원본과 결과를 다시 골라야 하고 그 과정에서 원본을 보낼 수 있다.
     * 마스킹 직후 공유로 이어지는 경로를 두어 원본이 선택될 여지를 없앤다.
     *
     * 공유에 넘기는 파일은 캐시에 두고 FileProvider 로 감싼다.
     * 받는 앱은 다른 프로세스이므로 파일 경로를 직접 넘길 수 없고, 읽기 권한을 함께 줘야 한다.
     */
    fun share(context: Context, bitmap: Bitmap) {
        val dir = File(context.cacheDir, "captures").apply { mkdirs() }
        val file = File(dir, "masked_${System.currentTimeMillis()}.jpg")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }

        val uri = FileProvider.getUriForFile(
            context, "${context.packageName}.fileprovider", file
        )
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "마스킹된 사진 공유")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }
}