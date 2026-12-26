package com.tlsu.opluscamerapro.hook.gallery

import com.github.kyuubiran.ezxhelper.ClassUtils.loadClass
import com.github.kyuubiran.ezxhelper.finders.MethodFinder.`-Static`.methodFinder
import com.github.kyuubiran.ezxhelper.HookFactory.`-Static`.createHook
import com.tlsu.opluscamerapro.hook.BaseHook
import com.tlsu.opluscamerapro.data.ConfigManager
import com.tlsu.opluscamerapro.utils.DexKit.dexKitBridge
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage

import java.util.Collections

object FeatureHook : BaseHook() {
    
    private lateinit var lpparam: XC_LoadPackage.LoadPackageParam
    private val loggedKeys = Collections.synchronizedSet(mutableSetOf<String>())
    
    override fun init() {
        try {
            XposedBridge.log("OPCameraPro: finding Config method")
            
            // 加载配置
            ConfigManager.reloadConfig()
            val config = ConfigManager.getConfig()
            val enableAIComposition = config.gallerySettings.enableAIComposition
            val enableAIEliminate = config.gallerySettings.enableAIEliminate
            val enableAIDeblur = config.gallerySettings.enableAIDeblur
            val enableAIQualityEnhance = config.gallerySettings.enableAIQualityEnhance
            val enableAIDeReflection = config.gallerySettings.enableAIDeReflection
            val enableAIBestTake = config.gallerySettings.enableAIBestTake
            val enableHasselblad = config.vendorTags.enableHasselbladWatermark
            val enableGRWatermark = config.vendorTags.enableGRWatermark
            val enableOliveCoverProXDR = config.gallerySettings.enableOliveCoverProXDR
            val enableLumoWatermark = config.gallerySettings.enableLumoWatermark
            val enableAILighting = config.gallerySettings.enableAILighting

            val enabledFeatures = buildSet {
                if (enableAIComposition) add("feature_is_support_ai_composition")
                if (enableAIEliminate) add("feature_is_support_ai_eliminate")
                if (enableAIDeblur) add("feature_is_support_ai_deblur")
                if (enableAIQualityEnhance) add("feature_is_support_image_quality_enhance")
                if (enableAIDeReflection) add("feature_is_support_ai_dereflection")
                if (enableAIBestTake) add("feature_is_support_ai_best_take")
                if (enableHasselblad) {
                    add("feature_is_support_hassel_watermark")
                    add("is_support_hassel_device")
                    add("is_hassel_watermark_supported")
                    add("feature_is_support_hassel_device")
                    add("is_camera_support_hasseblad_super_definition")
                }
                if (enableGRWatermark) {
                    add("feature_is_camera_gr_supported")
                    add("is_camera_gr_supported")
                }
                if (enableOliveCoverProXDR) {
                    add("feature_is_support_olive_sdr_to_hdr")
                    add("feature_is_support_olive_extract_uhdr_frame")
                }
                if (enableLumoWatermark) add("feature_is_support_lumo_watermark")
                if (enableAILighting) add("feature_is_support_ai_lighting")
            }

            if (enabledFeatures.isEmpty()) {
                XposedBridge.log("OPCameraPro: No Gallery feature toggles enabled, skipping ConfigAbilityWrapper hook")
                return
            }

            val bridge = dexKitBridge
            val className = bridge.findClass {
                searchPackages("com.oplus.aiunit.vision")
                matcher {
                    methods {
                        add {
                            usingStrings("ConfigAbilityWrapper")
                            usingStrings("getInt configAbility is null, configId:")
                        }
                    }
                }
            }.singleOrNull()
            if (className == null) {
                XposedBridge.log("OPCameraPro: ConfigAbilityWrapper class not found in Gallery")
                return
            }

            val targetClass = loadClass(className.name)
            val targetMethod = targetClass
                .methodFinder()
                .filterByParamCount(4)
                .filterByParamTypes(String::class.java, Boolean::class.java, Boolean::class.java, Int::class.java)
                .filterStatic()
                .filterByReturnType(Boolean::class.java)
                .firstOrNull()
                ?: targetClass
                    .methodFinder()
                    .filterByParamCount(3)
                    .filterByParamTypes(String::class.java, Boolean::class.java, Boolean::class.java)
                    .filterStatic()
                    .filterByReturnType(Boolean::class.java)
                    .firstOrNull()
            if (targetMethod == null) {
                XposedBridge.log("OPCameraPro: ConfigAbilityWrapper boolean lookup method not found in ${className.name}")
                return
            }
            XposedBridge.log("OPCameraPro: Hook Feature method ${className.name}.${targetMethod.name} (${enabledFeatures.size} keys active)")
            targetMethod
                .createHook {
                    before {
                        val key = it.args[0] as? String ?: return@before
                        if (key in enabledFeatures) {
                            it.args[0] = "feature_is_support_olive"
                            if (loggedKeys.add(key)) {
                                XposedBridge.log("OPCameraPro: Gallery feature unlocked: $key")
                            }
                        }
                    }
                }

            XposedBridge.log("OPCameraPro: Hook ${className.name} success")
        } catch (e: Throwable) {
            XposedBridge.log("OPCameraPro: Hook error! ${e.message}")
            e.printStackTrace()
        }
    }
    
    fun setLoadPackageParam(param: XC_LoadPackage.LoadPackageParam) {
        lpparam = param
    }
}

object GalleryHook : BaseHook() {
    override fun init() {
        FeatureHook.init()
    }
    
    fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName == "com.coloros.gallery3d" || lpparam.packageName == "com.oneplus.gallery") {
            FeatureHook.setLoadPackageParam(lpparam)
            init()
        }
    }
}




