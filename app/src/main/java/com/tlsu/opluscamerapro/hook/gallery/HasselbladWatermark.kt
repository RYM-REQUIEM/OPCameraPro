package com.tlsu.opluscamerapro.hook.gallery

import com.tlsu.opluscamerapro.data.ConfigManager
import com.tlsu.opluscamerapro.hook.BaseHook
import com.tlsu.opluscamerapro.utils.DexKit.dexKitBridge
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

object Hasselblad: BaseHook() {
    private lateinit var lpparam: XC_LoadPackage.LoadPackageParam
    override fun init() {
        // 获取配置
        ConfigManager.reloadConfig()
        val config = ConfigManager.getConfig()
        val enableHassel = config.vendorTags.enableHasselbladWatermark
        val enableLumo = config.gallerySettings.enableLumoWatermark

        if (enableHassel || enableLumo) {
            try {
                val bridge = dexKitBridge
                val clas = bridge.findClass {
                    searchPackages("com.oplus.aiunit.vision")
                    matcher {
                        methods {
                            add {
                                usingStrings(", subWatermarkType=")
                            }
                        }
                    }
                }.singleOrNull()
                if (clas == null) {
                    XposedBridge.log("OPCameraPro: Hasselblad target class not found")
                    return
                }

                XposedBridge.log("OPCameraPro: find WatermarkDevice class: $clas")

                var hooked = false
                fun hookWatermarkClass(clazz: Class<*>) {
                    if (hooked) return
                    hooked = true
                    clazz.declaredConstructors.filter { !it.isSynthetic }.forEach { ctor ->
                        XposedBridge.hookMethod(ctor, object : XC_MethodHook() {
                            override fun beforeHookedMethod(param: MethodHookParam) {
                                val args = param.args
                                when {
                                    // C15: (boolean isHasselDevice, String deviceName, int subWatermarkType, ...)
                                    args.size >= 3 && args[0] is Boolean && args[2] is Int -> {
                                        if (enableHassel) args[0] = true
                                    }
                                    // C16/C17: (String deviceName, int subWatermarkType, boolean isHasselDevice, boolean isLumoDevice)
                                    args.size >= 3 && args[0] is String && args[1] is Int && args[2] is Boolean -> {
                                        if (enableHassel) args[2] = true
                                        if (enableLumo && args.size >= 4 && args[3] is Boolean) {
                                            args[3] = true
                                        }
                                    }
                                }
                            }
                        })
                    }
                    XposedBridge.log("OPCameraPro: hooked WatermarkDevice class ${clazz.name} (hassel=$enableHassel, lumo=$enableLumo)")
                }

                val loaded = XposedHelpers.findClassIfExists(clas.name, lpparam.classLoader)
                if (loaded != null) {
                    hookWatermarkClass(loaded)
                } else {
                    XposedHelpers.findAndHookMethod(
                        ClassLoader::class.java,
                        "loadClass",
                        String::class.java,
                        object : XC_MethodHook() {
                            override fun afterHookedMethod(param: MethodHookParam) {
                                if (hooked) return
                                val className = param.args[0] as? String ?: return
                                if (className == clas.name) {
                                    val clazz = param.result as? Class<*> ?: return
                                    hookWatermarkClass(clazz)
                                }
                            }
                        }
                    )
                }
            } catch (e: Throwable) {
                XposedBridge.log("OPCameraPro: find Method error! ${e.message}")
                e.printStackTrace()
            }
        }
    }
    fun setLoadPackageParam(param: XC_LoadPackage.LoadPackageParam) {
        lpparam = param
    }
}

object HasselbladWatermarkHook: BaseHook() {
    override fun init() {
        Hasselblad.init()
    }

    fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName == "com.coloros.gallery3d" || lpparam.packageName == "com.oneplus.gallery") {
            Hasselblad.setLoadPackageParam(lpparam)
            init()
        }
    }
}

