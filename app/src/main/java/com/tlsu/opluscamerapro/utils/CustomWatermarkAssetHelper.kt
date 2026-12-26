package com.tlsu.opluscamerapro.utils

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.util.Log
import com.tlsu.opluscamerapro.data.CustomWatermarkConfig
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Помощник для сохранения PNG-стикеров водяного знака, генерации миниатюр карточек
 * для меню выбора Камеры/Галереи и синхронизации JSON напрямую с Камерой.
 */
object CustomWatermarkAssetHelper {
    private const val TAG = "CustomWmAssets"

    @SuppressLint("SdCardPath")
    const val WATERMARK_DIR = "/sdcard/Android/OplusCameraPro/custom_watermark"

    @SuppressLint("SdCardPath")
    const val CARD_PREVIEW_PORTRAIT = "$WATERMARK_DIR/card_preview.png"

    @SuppressLint("SdCardPath")
    const val CARD_PREVIEW_LAND = "$WATERMARK_DIR/card_preview_land.png"

    @SuppressLint("SdCardPath")
    private const val LEGACY_LEFT_STICKER =
        "/sdcard/Android/OPCameraPro/custom_watermark_runtime/ab69a9110005/assets/image_31_ab69a9110005.png"

    @SuppressLint("SdCardPath")
    private const val LEGACY_RIGHT_STICKER =
        "/sdcard/Android/OPCameraPro/custom_watermark_runtime/ab69a9110005/assets/image_30_ab69a9110005.png"

    private const val MAX_STICKER_DIMENSION = 512

    data class SavedSticker(
        val path: String,
        val aspectRatio: Float,
        val widthPx: Int,
        val heightPx: Int
    )

    suspend fun saveImageFromUri(
        context: Context,
        uri: Uri,
        side: String,
        revision: Long
    ): SavedSticker? = withContext(Dispatchers.IO) {
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext null
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: return@withContext null
            saveBitmapToWatermarkDir(bitmap, side, revision)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save sticker from uri=$uri", e)
            null
        }
    }

    suspend fun saveImageFromFile(
        sourcePath: String,
        side: String,
        revision: Long
    ): SavedSticker? = withContext(Dispatchers.IO) {
        try {
            val bitmap = BitmapFactory.decodeFile(sourcePath) ?: run {
                val tmp = File.createTempFile("wm_src_", ".png")
                val res = Shell.cmd("cp \"$sourcePath\" \"${tmp.absolutePath}\"", "chmod 644 \"${tmp.absolutePath}\"").exec()
                val decoded = if (res.isSuccess) BitmapFactory.decodeFile(tmp.absolutePath) else null
                tmp.delete()
                decoded
            } ?: return@withContext null
            saveBitmapToWatermarkDir(bitmap, side, revision)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to import sticker from $sourcePath", e)
            null
        }
    }

    private fun saveBitmapToWatermarkDir(
        rawBitmap: Bitmap,
        side: String,
        revision: Long
    ): SavedSticker? {
        val scaled = scaleDownIfNeeded(rawBitmap)
        val aspect = if (scaled.height > 0) scaled.width.toFloat() / scaled.height.toFloat() else 1f
        val tempFile = File.createTempFile("opcp_${side}_", ".png")
        try {
            FileOutputStream(tempFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val fileName = "${side}_${revision}.png"
            val targetPath = "$WATERMARK_DIR/$fileName"
            copyToWatermarkDir(tempFile, targetPath, cleanPrefix = "${side}_")

            return SavedSticker(
                path = targetPath,
                aspectRatio = aspect.coerceIn(0.2f, 5.0f),
                widthPx = scaled.width,
                heightPx = scaled.height
            )
        } finally {
            tempFile.delete()
            if (scaled !== rawBitmap) scaled.recycle()
            rawBitmap.recycle()
        }
    }

    private fun copyToWatermarkDir(srcFile: File, targetPath: String, cleanPrefix: String? = null) {
        if (Shell.getShell().isRoot) {
            val cmds = mutableListOf(
                "mkdir -p \"$WATERMARK_DIR\"",
                "chmod 755 \"$WATERMARK_DIR\""
            )
            if (cleanPrefix != null) {
                cmds += "rm -f \"$WATERMARK_DIR/${cleanPrefix}\"*.png"
            }
            cmds += "cp \"${srcFile.absolutePath}\" \"$targetPath\""
            cmds += "chmod 644 \"$targetPath\""
            cmds += "touch \"$WATERMARK_DIR/.nomedia\""
            Shell.cmd(*cmds.toTypedArray()).exec()
        } else {
            val dir = File(WATERMARK_DIR)
            dir.mkdirs()
            if (cleanPrefix != null) {
                dir.listFiles { f -> f.name.startsWith(cleanPrefix) && f.name.endsWith(".png") }
                    ?.forEach { it.delete() }
            }
            srcFile.copyTo(File(targetPath), overwrite = true)
            File(dir, ".nomedia").createNewFile()
        }
    }

    private fun scaleDownIfNeeded(src: Bitmap): Bitmap {
        val maxSide = max(src.width, src.height)
        if (maxSide <= MAX_STICKER_DIMENSION) return src
        val ratio = MAX_STICKER_DIMENSION.toFloat() / maxSide.toFloat()
        val dstW = max(1, (src.width * ratio).roundToInt())
        val dstH = max(1, (src.height * ratio).roundToInt())
        return Bitmap.createScaledBitmap(src, dstW, dstH, true)
    }

    suspend fun hasLegacyStickersPack(): Boolean = withContext(Dispatchers.IO) {
        if (File(LEGACY_LEFT_STICKER).isFile || File(LEGACY_RIGHT_STICKER).isFile) return@withContext true
        if (!Shell.getShell().isRoot) return@withContext false
        val res = Shell.cmd("[ -f \"$LEGACY_LEFT_STICKER\" ] || [ -f \"$LEGACY_RIGHT_STICKER\" ] && echo yes").exec()
        res.out.joinToString("").trim() == "yes"
    }

    suspend fun importLegacyStickersPack(revision: Long): Pair<SavedSticker?, SavedSticker?> {
        val left = saveImageFromFile(LEGACY_LEFT_STICKER, "left", revision)
        val right = saveImageFromFile(LEGACY_RIGHT_STICKER, "right", revision)
        return left to right
    }

    suspend fun loadPreviewBitmap(path: String): Bitmap? = withContext(Dispatchers.IO) {
        if (path.isBlank()) return@withContext null
        loadBitmapSync(path)
    }

    private fun loadBitmapSync(path: String): Bitmap? {
        if (path.isBlank()) return null
        return runCatching {
            val direct = BitmapFactory.decodeFile(path)
            if (direct != null) return@runCatching direct
            if (Shell.getShell().isRoot) {
                val tmp = File.createTempFile("wm_prev_", ".png")
                val res = Shell.cmd("cp \"$path\" \"${tmp.absolutePath}\"", "chmod 644 \"${tmp.absolutePath}\"").exec()
                val bmp = if (res.isSuccess) BitmapFactory.decodeFile(tmp.absolutePath) else null
                tmp.delete()
                bmp
            } else null
        }.getOrNull()
    }

    /**
     * Генерирует PNG-карточки для плитки в меню выбора Камеры и Галереи (portrait + landscape),
     * чтобы пользователь видел свой кастомный водяной знак прямо на карточке стиля.
     */
    private fun renderAndSaveCardPreviews(config: CustomWatermarkConfig) {
        val leftBmp = if (config.leftImageEnabled) loadBitmapSync(config.leftImagePath) else null
        val rightBmp = if (config.rightImageEnabled) loadBitmapSync(config.rightImagePath) else null
        val deviceName = getDeviceMarketNamePreview()
        try {
            listOf(
                Triple(360, 480, CARD_PREVIEW_PORTRAIT),
                Triple(480, 360, CARD_PREVIEW_LAND)
            ).forEach { (w, h, outPath) ->
                val bmp = renderCardBitmap(config, leftBmp, rightBmp, deviceName, w, h)
                val tmp = File.createTempFile("opcp_card_", ".png")
                try {
                    FileOutputStream(tmp).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 95, out) }
                    copyToWatermarkDir(tmp, outPath)
                } finally {
                    tmp.delete()
                    bmp.recycle()
                }
            }
        } finally {
            leftBmp?.recycle()
            rightBmp?.recycle()
        }
    }

    private fun renderCardBitmap(
        config: CustomWatermarkConfig,
        leftBmp: Bitmap?,
        rightBmp: Bitmap?,
        deviceName: String,
        width: Int,
        height: Int
    ): Bitmap {
        val isFrame = config.layoutMode == "frame"
        val frameH = if (isFrame) {
            max(config.frameHeight.coerceIn(36f, 96f), max(config.leftImageHeight, config.rightImageHeight) + 12f)
        } else 0f
        val totalH = if (isFrame) (height + frameH.roundToInt()) else height
        val out = Bitmap.createBitmap(width, totalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Фон превью-фото
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(0xFF151926.toInt(), 0xFF2B354C.toInt(), 0xFF1C202E.toInt()),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Декоративная рамка-сетка сцены, чтобы карточка читалась как фото
        val decoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x18FFFFFF
            style = Paint.Style.FILL
        }
        canvas.drawCircle(width * 0.72f, height * 0.28f, width * 0.14f, decoPaint)

        if (isFrame) {
            val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = parseColorInt(config.frameBgColor, Color.WHITE)
            }
            canvas.drawRect(0f, height.toFloat(), width.toFloat(), totalH.toFloat(), framePaint)
        }

        val titleStr = if (config.useDeviceModelName) deviceName else config.titleText
        val subStr = when (config.subtitleMode) {
            "exif" -> "24mm f/1.8 1/100s ISO100"
            "datetime" -> "2026.12.27"
            "location" -> "OnePlus"
            "custom" -> config.subtitleText
            else -> ""
        }

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = config.titleSize.coerceIn(6f, 22f)
            color = parseColorInt(config.titleColor, if (isFrame) Color.BLACK else Color.WHITE)
            typeface = Typeface.create(Typeface.SANS_SERIF, if (config.titleWeight >= 600) Typeface.BOLD else Typeface.NORMAL)
            if (config.textShadow && !isFrame) setShadowLayer(2f, 0f, 1f, 0x99000000.toInt())
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = config.subtitleSize.coerceIn(5f, 16f)
            color = parseColorInt(config.subtitleColor, if (isFrame) 0x99111111.toInt() else 0xE0FFFFFF.toInt())
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            if (config.textShadow && !isFrame) setShadowLayer(2f, 0f, 1f, 0x99000000.toInt())
        }

        val leftW = if (leftBmp != null) config.leftImageHeight * config.leftImageAspect else 0f
        val leftH = if (leftBmp != null) config.leftImageHeight else 0f
        val rightW = if (rightBmp != null) config.rightImageHeight * config.rightImageAspect else 0f
        val rightH = if (rightBmp != null) config.rightImageHeight else 0f

        val titleW = if (titleStr.isNotBlank()) titlePaint.measureText(titleStr) else 0f
        val subW = if (subStr.isNotBlank()) subPaint.measureText(subStr) else 0f
        val textColW = max(titleW, subW)
        val titleH = if (titleStr.isNotBlank()) config.titleSize * 1.2f else 0f
        val subH = if (subStr.isNotBlank()) config.subtitleSize * 1.2f else 0f
        val textColH = titleH + (if (titleH > 0 && subH > 0) 2.5f else 0f) + subH

        val leftGap = if (leftBmp != null && (textColW > 0f || rightBmp != null)) config.leftImageMargin else 0f
        val rightGap = if (rightBmp != null && textColW > 0f) config.rightImageMargin else 0f
        val rowW = leftW + leftGap + textColW + rightGap + rightW
        val rowH = max(max(leftH, rightH), max(textColH, 14f))

        val bx = config.borderX.coerceIn(4f, 40f)
        val by = config.borderY.coerceIn(4f, 40f)
        val startX = when (config.horizontalAlign) {
            "left" -> bx
            "right" -> width - bx - rowW
            else -> (width - rowW) / 2f
        }
        val centerY = if (isFrame) {
            height + frameH / 2f
        } else if (config.verticalPosition == "top") {
            by + rowH / 2f
        } else {
            height - by - rowH / 2f
        }

        var cursorX = startX
        if (leftBmp != null) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (config.leftImageAlpha.coerceIn(0.1f, 1f) * 255).roundToInt()
            }
            val dst = RectF(cursorX, centerY - leftH / 2f, cursorX + leftW, centerY + leftH / 2f)
            canvas.drawBitmap(leftBmp, null, dst, p)
            cursorX += leftW + leftGap
        }

        if (textColW > 0f) {
            var ty = centerY - textColH / 2f
            if (titleStr.isNotBlank()) {
                val tx = when (config.horizontalAlign) {
                    "left" -> cursorX
                    "right" -> cursorX + textColW - titleW
                    else -> cursorX + (textColW - titleW) / 2f
                }
                val fm = titlePaint.fontMetrics
                canvas.drawText(titleStr, tx, ty - fm.ascent, titlePaint)
                ty += titleH + 2.5f
            }
            if (subStr.isNotBlank()) {
                val sx = when (config.horizontalAlign) {
                    "left" -> cursorX
                    "right" -> cursorX + textColW - subW
                    else -> cursorX + (textColW - subW) / 2f
                }
                val fm = subPaint.fontMetrics
                canvas.drawText(subStr, sx, ty - fm.ascent, subPaint)
            }
            cursorX += textColW + rightGap
        }

        if (rightBmp != null) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (config.rightImageAlpha.coerceIn(0.1f, 1f) * 255).roundToInt()
            }
            val dst = RectF(cursorX, centerY - rightH / 2f, cursorX + rightW, centerY + rightH / 2f)
            canvas.drawBitmap(rightBmp, null, dst, p)
        }

        return out
    }

    private fun parseColorInt(hex: String, fallback: Int): Int {
        return runCatching { Color.parseColor(hex) }.getOrDefault(fallback)
    }

    /**
     * Генерирует миниатюры, синхронизирует JSON напрямую с Камерой (photo_watermark)
     * и чистит кэш слота в Галерее + перезапускает Камеру и Галерею.
     */
    suspend fun applyAndSyncWatermark(config: CustomWatermarkConfig): Boolean = withContext(Dispatchers.IO) {
        try {
            val safeConfig = CustomWatermarkJsonBuilder.sanitizeConfig(config)
            if (safeConfig.enabled) {
                renderAndSaveCardPreviews(safeConfig)
            }

            val targetSlot = safeConfig.targetSlot
            val cmds = mutableListOf(
                "am force-stop com.oplus.camera",
                "am force-stop com.oneplus.gallery",
                "am force-stop com.coloros.gallery3d"
            )

            val galleryPkgs = listOf("com.oneplus.gallery", "com.coloros.gallery3d")
            val tempJson = if (safeConfig.enabled) {
                File.createTempFile("opcp_wm_", ".json").apply {
                    writeText(CustomWatermarkJsonBuilder.buildJson(safeConfig, targetSlot))
                }
            } else null

            try {
                for (pkg in galleryPkgs) {
                    val wmDir = "/data/user/0/$pkg/files/watermark_master"
                    // Сбрасываем кэш всех поддерживаемых слотов, чтобы при смене слота не оставался старый JSON
                    for (slotInfo in CustomWatermarkJsonBuilder.SUPPORTED_SLOTS) {
                        cmds += "rm -f \"$wmDir/${slotInfo.styleId}.json\""
                        slotInfo.videoStyleId?.let { vid ->
                            cmds += "rm -f \"$wmDir/${vid}.json\""
                        }
                    }
                    cmds += "rm -f \"/data/user/0/$pkg/files/watermark_master_user_config\""
                }

                // Чистим в Камере устаревшие opcp_-файлы от других слотов и обновляем целевой слот, если он уже выбран
                val camPhotoWmDir = "/data/user/0/com.oplus.camera/files/photo_watermark"
                for (slotInfo in CustomWatermarkJsonBuilder.SUPPORTED_SLOTS) {
                    if (!safeConfig.enabled || slotInfo.styleId != targetSlot) {
                        val staleFile = "$camPhotoWmDir/${slotInfo.styleId}.json"
                        cmds += "if [ -f \"$staleFile\" ] && grep -q 'opcp_' \"$staleFile\" 2>/dev/null; then rm -f \"$staleFile\"; fi"
                    }
                }
                val camTargetFile = "$camPhotoWmDir/${targetSlot}.json"
                if (safeConfig.enabled && tempJson != null) {
                    cmds += "if [ -d \"$camPhotoWmDir\" ]; then " +
                        "OWNER=\$(stat -c %u:%g /data/user/0/com.oplus.camera/files 2>/dev/null); " +
                        "if [ -f \"$camTargetFile\" ]; then " +
                        "cp \"${tempJson.absolutePath}\" \"$camTargetFile\" && " +
                        "chmod 600 \"$camTargetFile\" && " +
                        "[ -n \"\$OWNER\" ] && chown \"\$OWNER\" \"$camTargetFile\"; " +
                        "fi; fi"
                } else {
                    cmds += "rm -f \"$camTargetFile\""
                }

                Shell.cmd(*cmds.toTypedArray()).exec().isSuccess
            } finally {
                tempJson?.delete()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to apply custom watermark", e)
            false
        }
    }

    fun getDeviceMarketNamePreview(): String {
        return runCatching {
            val prop = DeviceCheck.getProp("ro.vendor.oplus.market.name").trim()
            if (prop.isNotBlank()) prop else android.os.Build.MODEL
        }.getOrDefault(android.os.Build.MODEL)
    }
}
