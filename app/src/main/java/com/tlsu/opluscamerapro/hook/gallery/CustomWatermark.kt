package com.tlsu.opluscamerapro.hook.gallery

import android.content.res.Resources
import android.content.res.XResources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import com.github.kyuubiran.ezxhelper.EzXHelper.safeClassLoader
import com.tlsu.opluscamerapro.data.ConfigManager
import com.tlsu.opluscamerapro.hook.BaseHook
import com.tlsu.opluscamerapro.utils.CustomWatermarkAssetHelper
import com.tlsu.opluscamerapro.utils.CustomWatermarkJsonBuilder
import com.tlsu.opluscamerapro.utils.DeviceCheck
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_InitPackageResources
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

/**
 * Нативный хук кастомных водяных знаков для OppoGallery2 (ColorOS 15/16/17).
 *
 * 1. Узкий хук WatermarkStyleOperatorImpl.E() — подменяет WatermarkMasterStyle (как из assets d75,
 *    так и с диска pbj), не перехватывая глобальный AssetManager.open по всей Галерее.
 * 2. Защита WatermarkStyleOperatorImpl.p() — не даёт ColorOS перезаписать bitmap стикеров opcp_*
 *    на "<resName>_dark" при смене фона рамки, чтобы WatermarkStyleDataProcessor.g() не резал ".png".
 * 3. XResources.DrawableLoader с кэшированием Bitmap — подменяет миниатюру карточки стиля без
 *    повторного декодирования PNG при каждой прокрутке.
 */
object CustomWatermark : BaseHook() {
    private const val LOG_TAG = "OPCameraPro[CustomWM]"
    private const val OPERATOR_CLASS = "com.oplus.gallery.framework.abilities.watermarkmaster.WatermarkStyleOperatorImpl"
    private const val STYLE_CLASS = "com.oplus.gallery.framework.abilities.watermark.masterstyle.WatermarkMasterStyle"
    private const val FRAME_BG_COLOR_CLASS = "com.oplus.gallery.framework.abilities.watermark.FrameBackgroundColor"
    private const val ASSET_SOURCE_CLASS = "com.oplus.aiunit.vision.d75"
    private const val FILE_SOURCE_CLASS = "com.oplus.aiunit.vision.pbj"
    private const val PUF0_CLASS = "com.oplus.aiunit.vision.puf0"
    private const val LUF0_CLASS = "com.oplus.aiunit.vision.luf0"
    private const val CCG0_CLASS = "com.oplus.aiunit.vision.ccg0"
    private const val WYF0_CLASS = "com.oplus.aiunit.vision.wyf0"
    private const val URX_CLASS = "com.oplus.aiunit.vision.urx"
    private const val BJB_CLASS = "com.oplus.aiunit.vision.bjb"
    private const val B670_CLASS = "com.oplus.aiunit.vision.b670"
    private const val HQF0_CLASS = "com.oplus.aiunit.vision.hqf0"
    private const val EXTRA_SAVED_OPCP_IMAGES = "opcp_saved_images"

    private val previewBitmapCache = ConcurrentHashMap<String, Pair<Long, Bitmap>>()
    private val cachedMarketName: String by lazy {
        runCatching {
            val market = DeviceCheck.getProp("ro.vendor.oplus.market.name").trim()
            if (market.isNotEmpty() && !market.contains('?')) market else ""
        }.getOrDefault("")
    }

    private data class SavedImageElement(
        val content: Any,
        val bitmap: String,
        val bitmapResName: String
    )

    override fun init() {
        ConfigManager.reloadConfig()
        val initialWm = CustomWatermarkJsonBuilder.sanitizeConfig(ConfigManager.getConfig().customWatermark)

        hookUtf8DeviceName()

        val operatorHooked = hookStyleOperator(initialWm)
        if (!operatorHooked) {
            hookAssetManagerFallback(initialWm)
        }
    }

    /**
     * Восстанавливает UTF-8 эмодзи/символы (например, ❤️) в имени устройства, которые
     * сырой EXIF-парсер OppoGallery2 заменяет на '??????'. Срабатывает для всех стилей
     * (и кастомных, и стоковых Hasselblad/Flux/Text).
     */
    private fun repairDeviceName(raw: String?, fallbackEn: String?): String? {
        if (raw.isNullOrEmpty() || !raw.contains('?')) return raw
        val nonQCount = raw.count { it != '?' }
        if (nonQCount < 2) return raw

        val candidates = listOfNotNull(
            fallbackEn?.takeIf { it.isNotEmpty() && !it.contains('?') },
            cachedMarketName.takeIf { it.isNotEmpty() && !it.contains('?') }
        )
        if (candidates.isEmpty()) return raw

        val pattern = raw.split(Regex("\\?+")).joinToString(".*") { Regex.escape(it) }
        val regex = Regex("^$pattern$")
        return candidates.firstOrNull { regex.matches(it) } ?: raw
    }

    private fun repairWatermarkObject(obj: Any?, fallbackEn: String?): Boolean {
        if (obj == null) return false
        val current = runCatching { XposedHelpers.getObjectField(obj, "b") as? String }.getOrNull() ?: return false
        if (!current.contains('?')) return false
        val fixed = repairDeviceName(current, fallbackEn) ?: return false
        if (fixed == current) return false
        XposedHelpers.setObjectField(obj, "b", fixed)
        return true
    }

    @Suppress("UNCHECKED_CAST")
    private fun patchArgMapField(
        rootArgs: MutableMap<String, Any?>,
        mapKey: String,
        fieldKey: String,
        fallback: String,
        createIfMissing: () -> MutableMap<String, Any?>
    ): Boolean {
        val existing = rootArgs[mapKey] as? MutableMap<String, Any?>
        if (existing == null) {
            val created = createIfMissing()
            created[fieldKey] = fallback
            rootArgs[mapKey] = created
            return true
        }
        val cur = existing[fieldKey] as? String
        val target = when {
            cur.isNullOrBlank() -> fallback
            cur.contains('?') -> repairDeviceName(cur, fallback) ?: cur
            else -> cur
        }
        if (target != cur) {
            existing[fieldKey] = target
            return true
        }
        return false
    }

    private fun hookUtf8DeviceName() {
        var hookedCount = 0

        runCatching {
            val puf0Class = XposedHelpers.findClass(PUF0_CLASS, safeClassLoader)
            XposedHelpers.findAndHookConstructor(
                puf0Class,
                Boolean::class.javaPrimitiveType,
                String::class.java,
                Int::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
                String::class.java,
                Boolean::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val enName = param.args.getOrNull(4) as? String
                        repairWatermarkObject(param.thisObject, enName)
                    }
                }
            )
            hookedCount++
        }.onFailure { err ->
            XposedBridge.log("$LOG_TAG: puf0 UTF-8 hook skipped: ${err.message}")
        }

        runCatching {
            val luf0Class = XposedHelpers.findClass(LUF0_CLASS, safeClassLoader)
            val b670Class = XposedHelpers.findClass(B670_CLASS, safeClassLoader)
            val hqf0Class = XposedHelpers.findClass(HQF0_CLASS, safeClassLoader)
            XposedHelpers.findAndHookConstructor(
                luf0Class,
                String::class.java,
                String::class.java,
                String::class.java,
                String::class.java,
                b670Class,
                DoubleArray::class.java,
                hqf0Class,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        repairWatermarkObject(param.thisObject, null)
                    }
                }
            )
            hookedCount++
        }.onFailure { err ->
            XposedBridge.log("$LOG_TAG: luf0 UTF-8 hook skipped: ${err.message}")
        }

        runCatching {
            val ccg0Class = XposedHelpers.findClass(CCG0_CLASS, safeClassLoader)
            val wyf0Class = XposedHelpers.findClass(WYF0_CLASS, safeClassLoader)
            val urxClass = XposedHelpers.findClass(URX_CLASS, safeClassLoader)
            val bjbClass = XposedHelpers.findClass(BJB_CLASS, safeClassLoader)
            XposedHelpers.findAndHookConstructor(
                ccg0Class,
                String::class.java,
                wyf0Class,
                urxClass,
                String::class.java,
                Boolean::class.javaPrimitiveType,
                bjbClass,
                String::class.java,
                Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val cmd = param.args.getOrNull(0) as? String
                        val wyf0Obj = param.args.getOrNull(1) ?: return
                        val urxObj = param.args.getOrNull(2)
                        val marketName = urxObj?.let {
                            runCatching { XposedHelpers.getObjectField(it, "a") as? String }.getOrNull()
                        }
                        val puf0Obj = runCatching { XposedHelpers.getObjectField(wyf0Obj, "a") }.getOrNull()
                        val enName = puf0Obj?.let {
                            runCatching { XposedHelpers.getObjectField(it, "e") as? String }.getOrNull()
                        } ?: marketName
                        val luf0Obj = runCatching { XposedHelpers.getObjectField(wyf0Obj, "e") }.getOrNull()
                        val fixedPuf0 = repairWatermarkObject(puf0Obj, enName ?: marketName)
                        val fixedLuf0 = repairWatermarkObject(luf0Obj, enName ?: marketName)
                        if (fixedPuf0 || fixedLuf0) {
                            XposedBridge.log("$LOG_TAG: Restored UTF-8 deviceName in WatermarkRecord (cmd=$cmd, puf0=$fixedPuf0, luf0=$fixedLuf0)")
                        }
                    }

                    @Suppress("UNCHECKED_CAST")
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val cmd = param.args.getOrNull(0) as? String
                        if (cmd == "cmd_remove") return
                        val populated = runCatching { XposedHelpers.getBooleanField(param.thisObject, "p") }.getOrDefault(false)
                        if (!populated) return
                        val wyf0Obj = param.args.getOrNull(1)
                        val urxObj = param.args.getOrNull(2)
                        val puf0Obj = wyf0Obj?.let { runCatching { XposedHelpers.getObjectField(it, "a") }.getOrNull() }
                        val enName = puf0Obj?.let { runCatching { XposedHelpers.getObjectField(it, "e") as? String }.getOrNull() }
                        val marketName = urxObj?.let { runCatching { XposedHelpers.getObjectField(it, "a") as? String }.getOrNull() }
                        val fallback = listOfNotNull(enName, marketName, cachedMarketName)
                            .firstOrNull { it.isNotBlank() && !it.contains('?') }
                            ?: return
                        val argsMap = runCatching {
                            XposedHelpers.callMethod(param.thisObject, "h") as? MutableMap<String, Any?>
                        }.getOrNull() ?: return

                        val fixedPhoto = patchArgMapField(argsMap, "key_photo_info", "key_market_name", fallback) {
                            linkedMapOf()
                        }
                        val fixedDevice = patchArgMapField(argsMap, "key_device_info", "key_device_name", fallback) {
                            linkedMapOf(
                                "key_is_hassel_device" to false,
                                "key_sub_watermark_type" to 0
                            )
                        }
                        val fixedContent = patchArgMapField(argsMap, "key_content_info", "key_device_name", fallback) {
                            linkedMapOf()
                        }
                        if (fixedPhoto || fixedDevice || fixedContent) {
                            XposedBridge.log("$LOG_TAG: Filled/repaired deviceName in WatermarkRecord (cmd=$cmd, photo=$fixedPhoto, device=$fixedDevice, content=$fixedContent, name='$fallback')")
                        }
                    }
                }
            )
            hookedCount++
        }.onFailure { err ->
            XposedBridge.log("$LOG_TAG: ccg0 UTF-8 hook skipped: ${err.message}")
        }

        XposedBridge.log("$LOG_TAG: Hooked UTF-8 deviceName repair ($hookedCount/3, marketName='$cachedMarketName')")
    }

    private fun extractAssetPath(source: Any): String? {
        return when (source.javaClass.name) {
            ASSET_SOURCE_CLASS -> runCatching {
                XposedHelpers.getObjectField(source, "b") as? String
            }.getOrNull()
            FILE_SOURCE_CLASS -> runCatching {
                val filePath = XposedHelpers.getObjectField(source, "a") as? String ?: return null
                "watermark_master_styles/${File(filePath).name}"
            }.getOrNull()
            else -> {
                val desc = source.toString()
                when {
                    desc.startsWith("AssetStyleFileSource(assetName='") && desc.endsWith("')") ->
                        desc.removePrefix("AssetStyleFileSource(assetName='").removeSuffix("')")
                    desc.startsWith("FileStyleSource(filePath='") && desc.endsWith("')") -> {
                        val filePath = desc.removePrefix("FileStyleFileSource(filePath='").removeSuffix("')")
                        "watermark_master_styles/${File(filePath).name}"
                    }
                    else -> null
                }
            }
        }
    }

    private fun hookStyleOperator(initialWm: com.tlsu.opluscamerapro.data.CustomWatermarkConfig): Boolean {
        return runCatching {
            val operatorClass = XposedHelpers.findClass(OPERATOR_CLASS, safeClassLoader)
            val styleClass = XposedHelpers.findClass(STYLE_CLASS, safeClassLoader)

            XposedHelpers.findAndHookMethod(operatorClass, "E", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val source = XposedHelpers.getObjectField(param.thisObject, "a") ?: return
                    val assetPath = extractAssetPath(source) ?: return
                    if (!assetPath.startsWith("watermark_master_styles/")) return

                    val current = runCatching {
                        ConfigManager.reloadConfig()
                        CustomWatermarkJsonBuilder.sanitizeConfig(ConfigManager.getConfig().customWatermark)
                    }.getOrDefault(initialWm)
                    if (!current.enabled) return

                    val matchedStyleId = CustomWatermarkJsonBuilder.matchesAssetPath(assetPath, current.targetSlot)
                        ?: return

                    runCatching {
                        val json = CustomWatermarkJsonBuilder.buildJson(current, matchedStyleId)
                        val gson = XposedHelpers.getObjectField(param.thisObject, "d")
                        val parsed = XposedHelpers.callMethod(gson, "fromJson", json, styleClass)
                            ?: error("Gson.fromJson returned null")
                        XposedHelpers.setObjectField(param.thisObject, "c", parsed)
                        param.result = parsed
                        XposedBridge.log(
                            "$LOG_TAG: Injected custom watermark via Operator.E() for '$assetPath' " +
                                "(slot=${current.targetSlot}, mode=${current.layoutMode}, align=${current.horizontalAlign}, " +
                                "leftImg=${current.leftImageEnabled}, rightImg=${current.rightImageEnabled})"
                        )
                    }.onFailure { err ->
                        XposedBridge.log("$LOG_TAG: Failed Operator.E() injection for '$assetPath': ${err.message}")
                    }
                }
            })

            runCatching {
                val frameBgColorClass = XposedHelpers.findClass(FRAME_BG_COLOR_CLASS, safeClassLoader)
                XposedHelpers.findAndHookMethod(
                    operatorClass,
                    "p",
                    frameBgColorClass,
                    String::class.java,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            val style = XposedHelpers.getObjectField(param.thisObject, "c") ?: return
                            val imageElements = XposedHelpers.callMethod(style, "getImageElements") as? List<*> ?: return
                            val saved = mutableListOf<SavedImageElement>()
                            for (el in imageElements) {
                                if (el == null) continue
                                val content = XposedHelpers.callMethod(el, "getContent") ?: continue
                                val resName = XposedHelpers.callMethod(content, "getBitmapResName") as? String ?: continue
                                if (!resName.startsWith("opcp_")) continue
                                val bitmap = XposedHelpers.callMethod(content, "getBitmap") as? String ?: continue
                                saved += SavedImageElement(content, bitmap, resName)
                            }
                            if (saved.isNotEmpty()) {
                                param.setObjectExtra(EXTRA_SAVED_OPCP_IMAGES, saved)
                            }
                        }

                        override fun afterHookedMethod(param: MethodHookParam) {
                            @Suppress("UNCHECKED_CAST")
                            val saved = param.getObjectExtra(EXTRA_SAVED_OPCP_IMAGES) as? List<SavedImageElement>
                                ?: return
                            for (item in saved) {
                                XposedHelpers.callMethod(item.content, "setBitmap", item.bitmap)
                                XposedHelpers.callMethod(item.content, "setBitmapResName", item.bitmapResName)
                            }
                            XposedHelpers.callMethod(param.thisObject, "H")
                        }
                    }
                )
            }.onFailure { err ->
                XposedBridge.log("$LOG_TAG: Optional Operator.p() guard skipped: ${err.message}")
            }

            runCatching {
                XposedHelpers.findAndHookMethod(operatorClass, "j", object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        // Не даём WatermarkMasterVM скрывать textSource=0 (имя устройства) на скриншотах и фото без EXIF Model
                        if (cachedMarketName.isNotEmpty()) {
                            param.result = null
                        }
                    }
                })
            }.onFailure { err ->
                XposedBridge.log("$LOG_TAG: Optional Operator.j() guard skipped: ${err.message}")
            }

            XposedBridge.log("$LOG_TAG: Hooked WatermarkStyleOperatorImpl.E() (enabled=${initialWm.enabled}, targetSlot=${initialWm.targetSlot}, mode=${initialWm.layoutMode})")
            true
        }.onFailure { err ->
            XposedBridge.log("$LOG_TAG: Operator.E() unavailable, falling back to AssetManager.open: ${err.message}")
        }.getOrDefault(false)
    }

    private fun hookAssetManagerFallback(initialWm: com.tlsu.opluscamerapro.data.CustomWatermarkConfig) {
        val hookCallback = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val fileName = param.args.firstOrNull() as? String ?: return
                if (!fileName.startsWith("watermark_master_styles/")) return

                val current = runCatching {
                    ConfigManager.reloadConfig()
                    CustomWatermarkJsonBuilder.sanitizeConfig(ConfigManager.getConfig().customWatermark)
                }.getOrDefault(initialWm)
                if (!current.enabled) return

                val matchedStyleId = CustomWatermarkJsonBuilder.matchesAssetPath(fileName, current.targetSlot)
                    ?: return

                runCatching {
                    val json = CustomWatermarkJsonBuilder.buildJson(current, matchedStyleId)
                    param.result = ByteArrayInputStream(json.toByteArray(StandardCharsets.UTF_8))
                    XposedBridge.log("$LOG_TAG: Injected custom watermark via AssetManager fallback for '$fileName' (slot=${current.targetSlot}, mode=${current.layoutMode})")
                }.onFailure { err ->
                    XposedBridge.log("$LOG_TAG: Failed fallback JSON for '$fileName': ${err.message}")
                }
            }
        }

        runCatching {
            XposedHelpers.findAndHookMethod(
                "android.content.res.AssetManager",
                safeClassLoader,
                "open",
                String::class.java,
                hookCallback
            )
            XposedHelpers.findAndHookMethod(
                "android.content.res.AssetManager",
                safeClassLoader,
                "open",
                String::class.java,
                Int::class.javaPrimitiveType,
                hookCallback
            )
            XposedBridge.log("$LOG_TAG: Hooked AssetManager.open fallback (enabled=${initialWm.enabled}, targetSlot=${initialWm.targetSlot})")
        }.onFailure { err ->
            XposedBridge.log("$LOG_TAG: Failed to hook AssetManager.open fallback: ${err.message}")
        }
    }

    private fun loadCachedPreviewBitmap(path: String): Bitmap? {
        val file = File(path)
        if (!file.isFile) {
            previewBitmapCache.remove(path)
            return null
        }
        val mtime = file.lastModified()
        val cached = previewBitmapCache[path]
        if (cached != null && cached.first == mtime && !cached.second.isRecycled) {
            return cached.second
        }
        val decoded = BitmapFactory.decodeFile(path) ?: return null
        previewBitmapCache[path] = mtime to decoded
        return decoded
    }

    fun initResourceHook(resparam: XC_InitPackageResources.InitPackageResourcesParam) {
        runCatching {
            ConfigManager.reloadConfig()
            val wm = CustomWatermarkJsonBuilder.sanitizeConfig(ConfigManager.getConfig().customWatermark)
            if (!wm.enabled) return

            val slotInfo = CustomWatermarkJsonBuilder.getSlotInfo(wm.targetSlot) ?: return
            val portraitFile = File(CustomWatermarkAssetHelper.CARD_PREVIEW_PORTRAIT)
            val landFile = File(CustomWatermarkAssetHelper.CARD_PREVIEW_LAND)
            if (!portraitFile.isFile && !landFile.isFile) {
                XposedBridge.log("$LOG_TAG: Card preview PNG not found yet, skipping sketch replacement")
                return
            }

            var replacedCount = 0
            slotInfo.sketchDrawables.forEach { drawableName ->
                val resId = resparam.res.getIdentifier(drawableName, "drawable", resparam.packageName)
                if (resId == 0) return@forEach
                val isLand = drawableName.contains("_land")
                val targetPath = if (isLand && landFile.isFile) landFile.absolutePath else portraitFile.absolutePath
                resparam.res.setReplacement(
                    resparam.packageName,
                    "drawable",
                    drawableName,
                    object : XResources.DrawableLoader() {
                        override fun newDrawable(res: XResources, id: Int): Drawable {
                            val bmp = loadCachedPreviewBitmap(targetPath)
                            return if (bmp != null) {
                                BitmapDrawable(res as Resources, bmp)
                            } else {
                                ColorDrawable(Color.TRANSPARENT)
                            }
                        }
                    }
                )
                replacedCount++
            }
            XposedBridge.log("$LOG_TAG: Replaced $replacedCount sketch preview drawables for slot=${wm.targetSlot}")
        }.onFailure { err ->
            XposedBridge.log("$LOG_TAG: Failed to replace sketch drawables: ${err.message}")
        }
    }
}

object CustomWatermarkHook : BaseHook() {
    private val TARGET_PACKAGES = setOf("com.coloros.gallery3d", "com.oneplus.gallery")

    override fun init() {
        CustomWatermark.init()
    }

    fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName in TARGET_PACKAGES) {
            init()
        }
    }

    fun handleInitPackageResources(resparam: XC_InitPackageResources.InitPackageResourcesParam) {
        if (resparam.packageName in TARGET_PACKAGES) {
            CustomWatermark.initResourceHook(resparam)
        }
    }
}
