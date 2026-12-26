package com.tlsu.opluscamerapro.utils

import android.annotation.SuppressLint
import android.content.Context
import com.tlsu.opluscamerapro.R
import com.tlsu.opluscamerapro.data.DefaultTagInfo
import com.tlsu.opluscamerapro.data.DefaultValueConfig
import de.robv.android.xposed.XposedBridge
import org.json.JSONArray
import org.json.JSONObject
import com.topjohnwu.superuser.Shell
import java.io.File

/**
 * 默认配置管理器
 * 负责解析原始相机配置、保存默认配置文件、加载默认配置
 */
object DefaultConfigManager {
    private const val TAG = "OPCameraPro"
    
    @SuppressLint("SdCardPath")
    private const val ORIGIN_CONFIG_FILE = "/sdcard/Android/OplusCameraPro/oplus_camera_config_origin.json"

    private const val ORIGIN_CONFIG_PATH = "/sdcard/Android/OplusCameraPro"

    @SuppressLint("SdCardPath")
    private const val MODIFY_CONFIG_FILE = "/sdcard/Android/OplusCameraPro/oplus_camera_config_modify.json"
    
    @SuppressLint("SdCardPath")
    private const val DEFAULT_CONFIG_FILE = "/sdcard/Android/OplusCameraPro/configDefault.json"

    @SuppressLint("SdCardPath")
    private const val CAMERA_PRIVATE_DEFAULT_FILE = "/data/user/0/com.oplus.camera/files/opcamerapro_default.json"
    
    // 用于缓存加载的默认配置
    @Volatile
    private var cachedConfig: DefaultValueConfig? = null

    fun clearCache() {
        cachedConfig = null
    }

    // VendorTag到ConfigBasedAddConfig中功能的映射关系（支持一个Tag对应多个功能，避免重复键覆盖）
    private val vendorTagToFeatures: Map<String, List<String>> = mapOf(
        "com.oplus.turboraw.re.support" to listOf("enable25MP"),
        "com.oplus.feature.master.mode.version" to listOf("enableMasterMode"),
        "com.oplus.feature.master.hq.raw.support" to listOf("enableMasterRawMax"),
        "com.oplus.rear.portrait.zoom.support" to listOf("enablePortraitZoom"),
        "com.oplus.feature.video.720p.60fps.support" to listOf("enable720p60fps"),
        "com.oplus.feature.slowvideo.ultra.wide.480fps.support" to listOf("enableSlowVideo480fps"),
        "com.oplus.feature.macro.closeup.max.zoom.value" to listOf("enableNewMacroMode"),
        "com.oplus.feature.macro.closeup.none.sat.tele.support" to listOf("enableMacroTele"),
        "com.oplus.feature.macro.depth.of.field.fusion.support" to listOf("enableMacroDepthFusion"),
        "com.oplus.heif.blur.edit.in.gallery.support" to listOf("enableHeifBlurEdit"),
        "com.oplus.feature.effect.style.support" to listOf("enableStyleEffect"),
        "com.oplus.camera.feature.scale.focus" to listOf("enableScaleFocus"),
        "com.oplus.camera.livephoto.support.fov.optimize" to listOf("enableLivePhotoFovOptimize"),
        "com.oplus.10bits.heic.encode.support" to listOf("enable10bitPhoto"),
        "com.oplus.camera.heif.support.livephoto" to listOf("enableHeifLivePhoto"),
        "com.oplus.livephoto.support.10bit" to listOf("enable10bitLivePhoto"),
        "com.oplus.tol.style.filter.support" to listOf("enableTolStyleFilter"),
        "com.oplus.support.grand.tour.filter" to listOf("enableGrandTourFilter"),
        "com.oplus.desert.filter.type.support" to listOf("enableDesertFilter"),
        "com.oplus.vignette.grain.filter.type.support" to listOf("enableVignetteGrainFilter"),
        "com.oplus.director.filter.upgrade.support" to listOf("enableDirectorFilter"),
        "com.oplus.director.filter.support" to listOf("enableJiangWenFilter"),
        "com.oplus.support.jzk.movie.filter" to listOf("enableJzkMovieFilter"),
        "com.oplus.feature.face.beauty.custom.menu.version" to listOf("enableNewBeautyMenu"),
        "com.oplus.feature.super.text.scanner.support" to listOf("enableSuperTextScanner"),
        "com.ocs.camera.ipu.soft.light.photo.mode.support" to listOf("enableSoftLightPhotoMode"),
        "com.ocs.camera.ipu.soft.light.night.mode.support" to listOf("enableSoftLightNightMode"),
        "com.ocs.camera.ipu.soft.light.professional.mode.support" to listOf("enableSoftLightProMode"),
        "com.ocs.camera.ipu.meishe.filter.support" to listOf("enableMeisheFilter"),
        "com.oplus.camera.preview.hdr.support" to listOf("enablePreviewHdr"),
        "com.oplus.video.auto.fps.setting.support" to listOf("enableVideoAutoFps"),
        "com.oplus.feature.quick.launch.support" to listOf("enableQuickLaunch"),
        "com.oplus.camera.livephoto.video.bitrate" to listOf("enableLivePhotoHighBitrate"),
        "com.oplus.video.stop.record.sound.play.immediate" to listOf("enableVideoStopSoundImmediate"),
        "com.oplus.force.portrait.when.parse.intent" to listOf("enableForcePortraitForThirdParty"),
        "com.oplus.feature.front.camera.wide.zoom.support" to listOf("enableFrontCameraZoom"),
        "com.oplus.portrait.rear.flash.support" to listOf("enablePortraitRearFlash"),
        "com.oplus.ai.hd.switch.support" to listOf("enableAiHdSwitch"),
        "com.oplus.tele.sdsr.support" to listOf("enableTeleSdsr"),
        "com.oplus.feature.video.dv.support" to listOf("enableDolbyVideo"),
        "com.oplus.feature.video.dv.60fps.support" to listOf("enableDolbyVideo60fps"),
        "com.oplus.feature.video.dv.sat.support" to listOf("enableDolbyVideoSat"),
        "com.oplus.feature.video.front.dv.support" to listOf("enableFrontDolbyVideo"),
        "com.oplus.video.lock.lens.support" to listOf("enableVideoLockLens"),
        "com.oplus.video.lock.wb.support" to listOf("enableVideoLockWb"),
        "com.oplus.feature.mic.status.check.support" to listOf("enableMicStatusCheck"),
        "com.oplus.xpan.legacy.ui.style" to listOf("enableMasterFilter"),
        "com.oplus.hasselblad.watermark.guide.support" to listOf("enableHasselbladWatermarkGuide"),
        "com.oplus.camera.support.custom.hasselblad.watermark" to listOf("enableHasselbladWatermark"),
        "com.oplus.camera.support.custom.hasselblad.watermark.sellmode.default.open" to listOf("enableHasselbladWatermarkDefault"),
        "com.oplus.portrait.global.ev.support" to listOf("enableGlobalEv"),
        "com.oplus.feature.os15.new.filter.support" to listOf("enableOs15NewFilter"),
        "com.oplus.switch.lens.focal.length.support" to listOf("enableSwitchLensFocalLength"),
        "com.oplus.motion.capture.support" to listOf("enableMotionCapture"),
        "com.oplus.feature.video.4k.120fps.support" to listOf("enable4K120fpsVideo"),
        "com.oplus.feature.video.1080p.120fps.support" to listOf("enable1080p120fpsVideo"),
        "com.oplus.feature.video.dv.120fps.support" to listOf("enableDolbyVideo120fps"),
        "com.oplus.support.multi.frame.burst.shot" to listOf("enableMultiFrameBurstShot"),
        "com.oplus.video.sound.focus.support" to listOf("enableVideoSoundFocus"),
        "com.oplus.feature.front.video.4k.support" to listOf("enableFront4KVideo"),
        "com.oplus.ai.scene.preset.support" to listOf("enableAiScenePreset"),
        "com.oplus.camera.livephoto.support" to listOf("enableLivePhoto"),
        "com.oplus.camera.livephoto.mastermode.support" to listOf("enableMasterModeLivePhoto"),
        "com.oplus.feature.soft.light.filter.support" to listOf("enableSoftLightFilter"),
        "com.oplus.feature.flash.filter.support" to listOf("enableFlashFilter"),
        "com.oplus.xpan.mode.version" to listOf("enableXPAN"),
        "com.oplus.gr.mode.support" to listOf("enableGRFilter", "enableGRWatermark"),
        "com.oplus.video.guide.support" to listOf("enableLUMO"),
        "com.oplus.camera.hasselblad.super.definition.support" to listOf("enableHasselbladHighPixel"),
    )

    // 保存功能名称到VendorTag的反向映射
    private val featureToVendorTag: Map<String, String> = buildMap {
        vendorTagToFeatures.forEach { (tag, features) ->
            features.forEach { feature -> put(feature, tag) }
        }
    }

    /**
     * 从原始相机配置文件加载默认配置
     * @return 默认配置对象
     */
    fun loadDefaultConfig(): DefaultValueConfig {
        // 如果已有缓存，直接返回缓存的配置
        cachedConfig?.let { return it }

        try {
            val file = File(DEFAULT_CONFIG_FILE)
            val isModuleApp = runCatching {
                android.app.AndroidAppHelper.currentPackageName()
            }.getOrNull() == "com.tlsu.opluscamerapro"

            val jsonStr = when {
                file.isFile && file.canRead() -> file.readText()
                isModuleApp -> {
                    val sdRes = Shell.cmd("cat $DEFAULT_CONFIG_FILE 2>/dev/null").exec()
                    val sdText = if (sdRes.isSuccess) sdRes.out.joinToString("\n") else ""
                    if (sdText.isNotBlank()) {
                        sdText
                    } else {
                        val camRes = Shell.cmd("cat $CAMERA_PRIVATE_DEFAULT_FILE 2>/dev/null").exec()
                        val camText = if (camRes.isSuccess) camRes.out.joinToString("\n") else ""
                        if (camText.isNotBlank()) {
                            runCatching {
                                Shell.cmd("mkdir -p $ORIGIN_CONFIG_PATH && cp $CAMERA_PRIVATE_DEFAULT_FILE $DEFAULT_CONFIG_FILE && chmod 644 $DEFAULT_CONFIG_FILE").exec()
                            }
                        }
                        camText
                    }
                }
                else -> {
                    val privateFile = runCatching {
                        android.app.AndroidAppHelper.currentApplication()?.filesDir?.let { File(it, "opcamerapro_default.json") }
                    }.getOrNull()
                    if (privateFile != null && privateFile.isFile && privateFile.canRead()) privateFile.readText() else ""
                }
            }
            if (jsonStr.isNotBlank()) {
                val json = JSONObject(jsonStr)
                val vendorTagsObj = json.optJSONObject("vendorTags") ?: JSONObject()

                val vendorTags = mutableMapOf<String, DefaultTagInfo>()
                for (key in vendorTagsObj.keys()) {
                    val tagObj = vendorTagsObj.getJSONObject(key)
                    vendorTags[key] = DefaultTagInfo(
                        vendorTag = tagObj.getString("vendorTag"),
                        type = tagObj.getString("type"),
                        value = tagObj.getString("value"),
                        isEnabled = tagObj.getBoolean("isEnabled")
                    )
                }

                return DefaultValueConfig(vendorTags).also { cachedConfig = it }
            }
        } catch (e: Exception) {
            XposedBridge.log("$TAG: Error loading default config: ${e.message}")
        }

        return DefaultValueConfig()
    }
    
    /**
     * 解析原始相机配置并保存默认配置
     * @param originalJson 原始相机配置JSON字符串
     */
    fun parseAndSaveDefaultConfig(originalJson: String) {
        try {
            // 保存原始配置
            saveOriginConfig(originalJson)
            
            // 解析原始配置 - 适配两种不同的JSON格式
            val jsonArray = try {
                // 尝试直接解析为JSONArray（格式1: 直接的数组）
                if (originalJson.trim().startsWith("[")) {
                    JSONArray(originalJson)
                } else {
                    // 尝试解析为JSONObject，然后获取file_data字段（格式2: {file_version:x, file_data:[...]}）
                    val jsonObject = JSONObject(originalJson)
                    if (jsonObject.has("file_data")) {
                        jsonObject.getJSONArray("file_data")
                    } else {
                        // 如果既不是数组开头，也没有file_data字段，记录错误并创建空数组
                        XposedBridge.log("$TAG: Unrecognized JSON format, neither direct array nor object with file_data")
                        JSONArray()
                    }
                }
            } catch (e: Exception) {
                XposedBridge.log("$TAG: Error parsing JSON: ${e.message}")
                JSONArray() // 出错时返回空数组
            }
            
            val defaultTags = mutableMapOf<String, DefaultTagInfo>()
            
            // 创建一个集合来跟踪已处理的标签
            val processedTags = mutableSetOf<String>()
            
            // 先遍历原始配置中的标签
            for (i in 0 until jsonArray.length()) {
                val tagObj = jsonArray.getJSONObject(i)
                val vendorTag = tagObj.getString("VendorTag")
                
                // 检查是否是我们关心的标签
                vendorTagToFeatures[vendorTag]?.let { featureNames ->
                    val type = tagObj.getString("Type")
                    val value = tagObj.getString("Value")
                    val isEnabled = when (type) {
                        "Byte" -> value == "1"
                        "Float" -> value.toFloatOrNull()?.let { it > 0 } ?: false
                        "Int32" -> value.toIntOrNull()?.let { it > 0 } ?: false
                        else -> false
                    }

                    featureNames.forEach { featureName ->
                        defaultTags[featureName] = DefaultTagInfo(
                            vendorTag = vendorTag,
                            type = type,
                            value = value,
                            isEnabled = isEnabled
                        )
                        processedTags.add(featureName)
                    }
                }
            }
            
            // 现在处理未在原始配置中找到的标签
            for (featureName in featureToVendorTag.keys) {
                if (!processedTags.contains(featureName)) {
                    val vendorTag = featureToVendorTag[featureName]!!
                    
                    // 确定默认类型（大多数情况为"Byte"）
                    val defaultType = when {
                        vendorTag.contains("version", ignoreCase = true) -> "Float"
                        vendorTag.contains("bitrate", ignoreCase = true) -> "Int32"
                        vendorTag.contains("value", ignoreCase = true) && 
                            (vendorTag.contains("zoom", ignoreCase = true) || 
                             vendorTag.contains("ratio", ignoreCase = true)) -> "Float"
                        else -> "Byte"
                    }
                    
                    // 创建一个默认的关闭状态标签
                    defaultTags[featureName] = DefaultTagInfo(
                        vendorTag = vendorTag,
                        type = defaultType,
                        value = "0",
                        isEnabled = false
                    )
                }
            }
            
            // 创建默认配置对象
            val config = DefaultValueConfig(defaultTags)
            
            // 保存配置到文件
            saveDefaultConfig(config)
            
            // 更新缓存
            cachedConfig = config
            
            XposedBridge.log("$TAG: Default config parsed and saved successfully")
        } catch (e: Exception) {
            XposedBridge.log("$TAG: Error parsing and saving default config: ${e.message}")
            e.printStackTrace()
        }
    }
    
    /**
     * 保存原始配置文件
     */
    private fun saveOriginConfig(originalJson: String) {
        try {
            val file = File(ORIGIN_CONFIG_FILE)
            file.parentFile?.mkdirs()
            file.writeText(originalJson)
            XposedBridge.log("$TAG: Original config saved successfully")
        } catch (e: Exception) {
            XposedBridge.log("$TAG: Error saving original config: ${e.message}")
        }
    }

    fun saveOriginOtherConfig(originalJsonName: String, originalJson: String) {
        try {
            val targetDir = File(ORIGIN_CONFIG_PATH)
            targetDir.mkdirs()
            val fileName = File(originalJsonName).name
            val file = File(targetDir, fileName)
            file.writeText(originalJson)
            XposedBridge.log("$TAG: Original config saved successfully")
        } catch (e: Exception) {
            XposedBridge.log("$TAG: Error saving original config: ${e.message}")
        }
    }

    /**
     * 保存修改后的配置文件
     */
    fun saveModifyConfig(modifyJson: String) {
        try {
            val file = File(MODIFY_CONFIG_FILE)
            file.parentFile?.mkdirs()
            file.writeText(modifyJson)
            XposedBridge.log("$TAG: Modified config saved successfully")
        } catch (e: Exception) {
            XposedBridge.log("$TAG: Error saving modified config: ${e.message}")
        }
    }

    /**
     * 保存默认配置文件
     */
    private fun saveDefaultConfig(config: DefaultValueConfig) {
        try {
            // 转换为JSON
            val json = JSONObject()
            val vendorTagsObj = JSONObject()
            
            config.vendorTags.forEach { (key, tagInfo) ->
                val tagObj = JSONObject()
                tagObj.put("vendorTag", tagInfo.vendorTag)
                tagObj.put("type", tagInfo.type)
                tagObj.put("value", tagInfo.value)
                tagObj.put("isEnabled", tagInfo.isEnabled)
                vendorTagsObj.put(key, tagObj)
            }
            
            json.put("vendorTags", vendorTagsObj)
            val content = json.toString(4)

            // 优先写入宿主私有目录（Android 16/17 Scoped Storage 下绝对可写，主模块通过 root 读取）
            var saved = false
            runCatching {
                val appFilesDir = android.app.AndroidAppHelper.currentApplication()?.filesDir
                if (appFilesDir != null) {
                    File(appFilesDir, "opcamerapro_default.json").writeText(content)
                    saved = true
                }
            }
            // 同时尝试写入外部目录（若权限允许）
            runCatching {
                val file = File(DEFAULT_CONFIG_FILE)
                file.parentFile?.mkdirs()
                file.writeText(content)
                saved = true
            }
            if (saved) {
                XposedBridge.log("$TAG: Default config saved successfully")
            }
        } catch (e: Exception) {
            XposedBridge.log("$TAG: Error saving default config: ${e.message}")
        }
    }

    /**
     * 获取功能的默认值描述（使用字符串资源）
     * @param context 上下文
     * @param featureName 功能名称
     * @return 默认值描述文本 (例如："默认值：开")
     */
    fun getDefaultValueDescription(context: Context, featureName: String): String {
        val config = loadDefaultConfig()
        val defaultTag = config.vendorTags[featureName]
        
        return if (defaultTag != null) {
            if (defaultTag.isEnabled) {
                context.getString(R.string.default_value_enabled)
            } else {
                context.getString(R.string.default_value_disabled)
            }
        } else {
            context.getString(R.string.default_value_unknown)
        }
    }
    fun isDefaultValueEnableFunction(featureName: String): Boolean {
        val config = loadDefaultConfig()
        val defaultTag = config.vendorTags[featureName]

        return if (defaultTag != null) {
            if (defaultTag.isEnabled) {
                true
            } else {
                false
            }
        } else {
            false
        }
    }
    fun isNullDefaultValueEnableFunction(featureName: String): Boolean {
        val config = loadDefaultConfig()
        val defaultTag = config.vendorTags[featureName]

        return (defaultTag == null)
    }
} 