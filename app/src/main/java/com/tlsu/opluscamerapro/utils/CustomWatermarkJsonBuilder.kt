package com.tlsu.opluscamerapro.utils

import com.tlsu.opluscamerapro.data.CustomWatermarkConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Генерирует нативный ColorOS 16/17 WatermarkMasterStyle JSON,
 * полностью совместимый с OppoGallery2 (WatermarkMasterStyle) и OplusCamera (MasterWatermarkElementProcessor).
 */
object CustomWatermarkJsonBuilder {

    data class SlotInfo(
        val styleId: String,
        val isFrame: Boolean,
        val videoStyleId: String? = null,
        val sketchDrawables: List<String> = emptyList()
    )

    const val DEFAULT_OVERLAY_SLOT = "text_style_2"
    const val DEFAULT_FRAME_SLOT = "realme_brand_imprint_inspirationPhoto_1"

    val SUPPORTED_SLOTS = listOf(
        // Overlay slots (WatermarkMasterStyle.Companion.isOnlyOverlayStyle == true) -> MUST use direction = 4
        SlotInfo(
            styleId = "text_style_2",
            isFrame = false,
            videoStyleId = "video_text_style_2",
            sketchDrawables = listOf(
                "sketch_camera_text_style_2",
                "sketch_camera_text_style_2_4k_live",
                "sketch_text_style_2",
                "sketch_text_style_2_land",
                "sketch_text_style_2_4k_live",
                "sketch_text_style_2_land_4k_live"
            )
        ),
        SlotInfo(
            styleId = "text_style_1",
            isFrame = false,
            videoStyleId = "video_text_style_1",
            sketchDrawables = listOf(
                "sketch_camera_text_style_1",
                "sketch_text_style_1",
                "sketch_text_style_1_land"
            )
        ),
        SlotInfo(
            styleId = "text_style_3",
            isFrame = false,
            videoStyleId = "video_text_style_3",
            sketchDrawables = listOf(
                "sketch_camera_text_style_3",
                "sketch_text_style_3",
                "sketch_text_style_3_land"
            )
        ),
        SlotInfo(
            styleId = "hassel_text_style_1",
            isFrame = false,
            videoStyleId = "video_hassel_text_style_1",
            sketchDrawables = listOf(
                "sketch_camera_hassel_text_style_1",
                "sketch_hassel_text_style_1",
                "sketch_hassel_text_style_1_land"
            )
        ),
        // Frame slots (WatermarkMasterStyle.Companion.isOnlyFrameStyle == true) -> MUST use direction = 3
        SlotInfo(
            styleId = "realme_brand_imprint_inspirationPhoto_1",
            isFrame = true,
            videoStyleId = null,
            sketchDrawables = listOf(
                "sketch_camera_realme_brand_inspation_photo_1",
                "sketch_realme_brand_inspation_photo_1",
                "sketch_realme_brand_inspation_photo_1_land"
            )
        ),
        SlotInfo(
            styleId = "personalize_masterSign_1",
            isFrame = true,
            videoStyleId = null,
            sketchDrawables = listOf(
                "sketch_personalize_camera_master_sign_1",
                "sketch_personalize_master_sign_1",
                "sketch_personalize_master_sign_1_land"
            )
        ),
        SlotInfo(
            styleId = "hassel_style_1",
            isFrame = true,
            videoStyleId = null,
            sketchDrawables = listOf(
                "sketch_camera_hassel_style_1",
                "sketch_hassel_style_1",
                "sketch_hassel_style_1_land"
            )
        )
    )

    private const val SYSTEM_FONT_PATH = "/system/fonts/SysSans-En-Regular.ttf"

    fun getSlotInfo(targetSlot: String): SlotInfo? {
        return SUPPORTED_SLOTS.firstOrNull { it.styleId == targetSlot || it.videoStyleId == targetSlot }
    }

    /**
     * Гарантирует строгое соответствие между layoutMode и типом штатного слота ColorOS.
     * В Gallery WatermarkMasterStyle.Companion.isOnlyOverlayStyle / isOnlyFrameStyle
     * проверяется по styleId, тогда как TBLUniformEditor смотрит на direction (4 vs 3).
     * Рассинхрон приводит к [removeOverlayWatermark] data is null (errorCode = -6).
     */
    fun sanitizeConfig(config: CustomWatermarkConfig): CustomWatermarkConfig {
        val normalizedMode = if (config.layoutMode == "frame") "frame" else "overlay"
        val wantFrame = normalizedMode == "frame"
        val currentSlot = getSlotInfo(config.targetSlot)
        val safeSlot = if (currentSlot != null && currentSlot.isFrame == wantFrame) {
            currentSlot.styleId
        } else {
            if (wantFrame) DEFAULT_FRAME_SLOT else DEFAULT_OVERLAY_SLOT
        }
        return if (config.layoutMode == normalizedMode && config.targetSlot == safeSlot) {
            config
        } else {
            config.copy(layoutMode = normalizedMode, targetSlot = safeSlot)
        }
    }

    fun matchesAssetPath(assetPath: String, targetSlot: String): String? {
        val slot = getSlotInfo(targetSlot) ?: return null
        val photoAsset = "watermark_master_styles/${slot.styleId}.json"
        if (assetPath == photoAsset) return slot.styleId
        val videoId = slot.videoStyleId
        if (videoId != null && assetPath == "watermark_master_styles/$videoId.json") return videoId
        return null
    }

    fun buildJson(config: CustomWatermarkConfig, styleId: String): String {
        val slot = getSlotInfo(styleId)
        val isFrame = slot?.isFrame ?: (config.layoutMode == "frame")
        val hasLeftImg = config.leftImageEnabled && config.leftImagePath.isNotBlank() && File(config.leftImagePath).let { it.isFile && it.length() > 0L }
        val hasRightImg = config.rightImageEnabled && config.rightImagePath.isNotBlank() && File(config.rightImagePath).let { it.isFile && it.length() > 0L }
        val hasTitle = config.useDeviceModelName || config.titleText.isNotBlank()
        val hasSubtitle = when (config.subtitleMode) {
            "exif", "datetime", "location" -> true
            "custom" -> config.subtitleText.isNotBlank()
            else -> false
        }

        val titleLineH = (config.titleSize * 1.22f)
        val subLineH = (config.subtitleSize * 1.22f)
        val textBlockHeight = (if (hasTitle) titleLineH else 0f) +
            (if (hasTitle && hasSubtitle) 2.5f else 0f) +
            (if (hasSubtitle) subLineH else 0f)

        val leftH = if (hasLeftImg) config.leftImageHeight.coerceIn(8f, 64f) else 0f
        val rightH = if (hasRightImg) config.rightImageHeight.coerceIn(8f, 64f) else 0f
        val contentHeight = max(max(leftH, rightH), max(textBlockHeight, 14f))
        val stripHeight = if (isFrame) {
            max(config.frameHeight.coerceIn(36f, 96f), contentHeight + 12f)
        } else {
            (contentHeight + 6f)
        }

        val elements = JSONArray()
        var nextId = 1

        if (config.horizontalAlign == "center" || config.horizontalAlign == "right") {
            elements.put(buildSpace(nextId++, if (config.horizontalAlign == "right") "rightAlign" else "occupy"))
        }

        if (hasLeftImg) {
            val h = leftH
            val w = (h * config.leftImageAspect.coerceIn(0.2f, 5.0f))
            elements.put(
                buildImageElement(
                    id = nextId++,
                    path = config.leftImagePath,
                    resName = "opcp_left_${config.assetRevision}",
                    width = w,
                    height = h,
                    leftMargin = 0f,
                    rightMargin = if (hasTitle || hasSubtitle || hasRightImg) config.leftImageMargin.coerceIn(0f, 28f) else 0f,
                    alpha = config.leftImageAlpha.coerceIn(0.1f, 1f)
                )
            )
        }

        if (hasTitle || hasSubtitle) {
            val textElements = JSONArray()
            val textGravity = when (config.horizontalAlign) {
                "left" -> "leftTop"
                "right" -> "rightTop"
                else -> "horCenter"
            }

            if (hasTitle) {
                textElements.put(
                    buildTextElement(
                        id = nextId++,
                        textSource = if (config.useDeviceModelName) 0 else -1,
                        customText = if (config.useDeviceModelName) "" else config.titleText,
                        textSize = config.titleSize.coerceIn(6f, 22f),
                        lineHeight = titleLineH,
                        fontWeight = config.titleWeight.coerceIn(400, 800),
                        colorHex = normalizeColorHex(config.titleColor, if (isFrame && isLightColor(config.frameBgColor)) "#111111" else "#FFFFFF"),
                        withShadow = config.textShadow && !isFrame,
                        layoutGravity = textGravity,
                        bottomMargin = if (hasSubtitle) 2.2f else 0f
                    )
                )
            }

            if (hasSubtitle) {
                val subSource = when (config.subtitleMode) {
                    "exif" -> 1
                    "datetime" -> 3
                    "location" -> 4
                    else -> -1
                }
                textElements.put(
                    buildTextElement(
                        id = nextId++,
                        textSource = subSource,
                        customText = if (subSource == -1) config.subtitleText else "",
                        textSize = config.subtitleSize.coerceIn(5f, 16f),
                        lineHeight = subLineH,
                        fontWeight = 500,
                        colorHex = normalizeColorHex(config.subtitleColor, if (isFrame && isLightColor(config.frameBgColor)) "#99111111" else "#E0FFFFFF"),
                        withShadow = config.textShadow && !isFrame,
                        layoutGravity = textGravity,
                        bottomMargin = 0f
                    )
                )
            }

            elements.put(
                JSONObject().apply {
                    put("id", nextId++)
                    put("groupId", 0)
                    put("visible", true)
                    put("editable", false)
                    put("isHighPixel4kLiveImage", false)
                    put("isXpanImage", false)
                    put("spaceUse", "occupy")
                    put("content", JSONObject().apply {
                        put("aiContentIndex", 0)
                        put("type", "elements")
                        put("orientation", 1)
                    })
                    put("position", JSONObject().apply {
                        put("layoutGravity", "verticalCenter")
                        put("layoutGravityEnable", true)
                        put("leftMargin", 0)
                        put("topMargin", 0)
                        put("rightMargin", 0)
                        put("bottomMargin", 0)
                    })
                    put("elements", textElements)
                }
            )
        }

        if (hasRightImg) {
            val h = rightH
            val w = (h * config.rightImageAspect.coerceIn(0.2f, 5.0f))
            elements.put(
                buildImageElement(
                    id = nextId++,
                    path = config.rightImagePath,
                    resName = "opcp_right_${config.assetRevision}",
                    width = w,
                    height = h,
                    leftMargin = if (hasTitle || hasSubtitle) config.rightImageMargin.coerceIn(0f, 28f) else 0f,
                    rightMargin = 0f,
                    alpha = config.rightImageAlpha.coerceIn(0.1f, 1f)
                )
            )
        }

        if (config.horizontalAlign == "center" || config.horizontalAlign == "left") {
            elements.put(buildSpace(nextId++, "occupy"))
        }

        val gravity = if (isFrame) {
            "center"
        } else {
            val isTop = config.verticalPosition == "top"
            when (config.horizontalAlign) {
                "left" -> if (isTop) "leftTop" else "leftBottom"
                "right" -> if (isTop) "rightTop" else "rightBottom"
                else -> "center"
            }
        }

        val compositePos = run {
            val isTop = config.verticalPosition == "top"
            when (config.horizontalAlign) {
                "left" -> if (isTop) 0 else 1
                "right" -> if (isTop) 4 else 5
                else -> if (isTop) 6 else 3
            }
        }

        val bitmapObj = JSONObject().apply {
            put("colors", JSONArray())
            put("colorsNormal", JSONArray())
            put("colorsP3", JSONArray())
            put("direction", if (isFrame) 3 else 4)
            put("gradientOrientation", 1)
            put("heightIncludeMargin", false)
            put("needDrawFirst", false)
            put("widthIncludeMargin", false)
            put("orientation", 0)
            put("position", JSONObject().apply {
                put("borderX", if (isFrame) config.borderX.coerceIn(0f, 36f).roundToInt() else config.borderX.coerceIn(4f, 44f).roundToInt())
                put("borderY", if (isFrame) 0 else config.borderY.coerceIn(4f, 44f).roundToInt())
                put("gravity", gravity)
            })
            if (!isFrame) {
                put("composite", JSONObject().apply {
                    put("textSize", 1)
                    put("position", compositePos)
                })
            }
            put("width", -1)
            put("height", round2(stripHeight))
            put("elements", elements)
        }

        val root = JSONObject().apply {
            put("styleId", styleId)
            put("version", 1)
            put("baseImageSize", 360)
            put("isNeedShootingInfo", false)
            put("isUseEnMarkName", false)
            put("supportBg", JSONArray())
            put("supportLogos", JSONArray())
            put("titles", JSONArray())
            put("titlesMap", JSONObject())
            put("size", JSONObject().apply {
                put("leftMargin", 0)
                put("topMargin", 0)
                put("rightMargin", 0)
                put("bottomMargin", if (isFrame) stripHeight.roundToInt() else 0)
            })
            put("imageOffset", JSONObject().apply {
                put("startX", 0)
                put("startY", 0)
            })
            if (isFrame) {
                put("background", JSONObject().apply {
                    put("backgroundType", 0)
                    put("color", normalizeColorHex(config.frameBgColor, "#FFFFFF"))
                    put("needSelectColor", false)
                    put("needSyncBitmap", false)
                })
            } else {
                put("background", JSONObject().apply {
                    put("backgroundType", 0)
                    put("needSelectColor", false)
                    put("needSyncBitmap", false)
                })
            }
            put("bitmaps", JSONArray().apply { put(bitmapObj) })
        }

        return root.toString(2)
    }

    private fun buildSpace(id: Int, spaceUse: String): JSONObject {
        return JSONObject().apply {
            put("id", id)
            put("groupId", 0)
            put("visible", true)
            put("editable", false)
            put("isHighPixel4kLiveImage", false)
            put("isXpanImage", false)
            put("spaceUse", spaceUse)
            put("layoutWeight", 1)
            put("content", JSONObject().apply {
                put("aiContentIndex", 0)
                put("type", "space")
            })
        }
    }

    private fun buildImageElement(
        id: Int,
        path: String,
        resName: String,
        width: Float,
        height: Float,
        leftMargin: Float,
        rightMargin: Float,
        alpha: Float
    ): JSONObject {
        return JSONObject().apply {
            put("id", id)
            put("groupId", 0)
            put("visible", true)
            put("editable", false)
            put("isHighPixel4kLiveImage", false)
            put("isXpanImage", false)
            put("spaceUse", "occupy")
            put("content", JSONObject().apply {
                put("aiContent", "")
                put("aiContentIndex", 0)
                put("type", "image")
                put("bitmapSourceType", 1)
                put("bitmap", path)
                put("bitmapResName", resName)
                put("width", round2(width))
                put("height", round2(height))
                put("scaleType", 3)
            })
            put("paint", JSONObject().apply {
                put("alpha", round2(alpha))
            })
            put("position", JSONObject().apply {
                put("layoutGravity", "verticalCenter")
                put("layoutGravityEnable", true)
                put("leftMargin", round2(leftMargin))
                put("topMargin", 0)
                put("rightMargin", round2(rightMargin))
                put("bottomMargin", 0)
            })
        }
    }

    private fun buildTextElement(
        id: Int,
        textSource: Int,
        customText: String,
        textSize: Float,
        lineHeight: Float,
        fontWeight: Int,
        colorHex: String,
        withShadow: Boolean,
        layoutGravity: String,
        bottomMargin: Float
    ): JSONObject {
        val (rgbHex, alpha) = splitHexAlpha(colorHex)
        return JSONObject().apply {
            put("id", id)
            put("groupId", 0)
            put("visible", true)
            put("editable", false)
            put("isHighPixel4kLiveImage", false)
            put("isXpanImage", false)
            put("spaceUse", "occupy")
            put("content", JSONObject().apply {
                put("aiContent", "")
                put("aiContentIndex", 0)
                put("type", "text")
                put("textSource", textSource)
                put("content", if (textSource == -1) customText else "")
                if (textSource == -1) {
                    put("displayContent", customText)
                }
            })
            put("paint", JSONObject().apply {
                put("fontType", 0)
                put("fontName", "OplusSans")
                put("font", SYSTEM_FONT_PATH)
                put("fontFileType", 1)
                put("ttcIndex", 0)
                put("textSize", round2(textSize))
                put("fontWeight", fontWeight)
                put("letterSpacing", 0.02)
                put("lineHeight", round2(lineHeight))
                put("alpha", round2(alpha))
                put("colors", JSONArray().apply { put(rgbHex) })
                put("gradientType", -1)
                put("withShadow", withShadow)
                if (withShadow) {
                    put("shadowValues", JSONArray().apply {
                        put(1.2)
                        put(0)
                        put(0.4)
                    })
                    put("shadowColor", "#80000000")
                }
            })
            put("position", JSONObject().apply {
                put("layoutGravity", layoutGravity)
                put("layoutGravityEnable", true)
                put("leftMargin", 0)
                put("topMargin", 0)
                put("rightMargin", 0)
                put("bottomMargin", round2(bottomMargin))
            })
        }
    }

    private fun round2(v: Float): Double = ((v * 100.0).roundToInt() / 100.0)

    fun normalizeColorHex(raw: String, fallback: String): String {
        val clean = raw.trim().removePrefix("#").uppercase()
        return when {
            clean.length == 6 && clean.all { it in '0'..'9' || it in 'A'..'F' } -> "#$clean"
            clean.length == 8 && clean.all { it in '0'..'9' || it in 'A'..'F' } -> "#$clean"
            else -> fallback
        }
    }

    private fun splitHexAlpha(hex: String): Pair<String, Float> {
        val clean = hex.trim().removePrefix("#").uppercase()
        return if (clean.length == 8) {
            val a = clean.substring(0, 2).toIntOrNull(16) ?: 255
            "#${clean.substring(2)}" to (a / 255f).coerceIn(0.05f, 1f)
        } else if (clean.length == 6) {
            "#$clean" to 1f
        } else {
            "#FFFFFF" to 1f
        }
    }

    private fun isLightColor(hex: String): Boolean {
        val clean = hex.trim().removePrefix("#")
        val rgb = if (clean.length == 8) clean.substring(2) else clean
        if (rgb.length != 6) return false
        val r = rgb.substring(0, 2).toIntOrNull(16) ?: return false
        val g = rgb.substring(2, 4).toIntOrNull(16) ?: return false
        val b = rgb.substring(4, 6).toIntOrNull(16) ?: return false
        val luma = 0.299 * r + 0.587 * g + 0.114 * b
        return luma > 160.0
    }
}
