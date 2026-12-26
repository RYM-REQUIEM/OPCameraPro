package com.tlsu.opluscamerapro.hook.camera

import com.github.kyuubiran.ezxhelper.Log
import com.tlsu.opluscamerapro.hook.BaseHook
import com.tlsu.opluscamerapro.utils.ConfigBasedAddConfig
import com.tlsu.opluscamerapro.utils.DexKit.dexKitBridge
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

object PreviewHDR : BaseHook() {
    private const val FALLBACK_METHOD = "h"
    private const val IS_FRONT_METHOD_NAME = "isFrontCamera"
    private val logTag = "OPCameraPro[PreviewHDRHook]"

    private var lpparam: XC_LoadPackage.LoadPackageParam? = null
    @Volatile
    private var cachedCameraField: java.lang.reflect.Field? = null

    fun setLoadPackageParam(param: XC_LoadPackage.LoadPackageParam) {
        lpparam = param
    }

    override fun init() {
        val vendorTags = ConfigBasedAddConfig.getVendorTagSettings()
        if (!vendorTags.enablePreviewHdr) return

        val currentLpparam = lpparam ?: run {
            Log.e("$logTag: lpparam is null, skipping init.")
            return
        }

        try {
            val bridge = dexKitBridge
            // 优先直接定位 PreviewHDRControl.isSupportPreviewHDR(String): Boolean（不依赖混淆方法名）
            val directMethod = bridge.findMethod {
                matcher {
                    usingStrings("PreviewHDRControl", "com.oplus.camera.preview.hdr.front.portrait.support")
                    returnType = "boolean"
                    paramTypes("java.lang.String")
                }
            }.firstOrNull()

            val targetMethod = if (directMethod != null) {
                directMethod.getMethodInstance(currentLpparam.classLoader)
            } else {
                val previewHDRClass = bridge.findClass {
                    matcher {
                        methods {
                            add {
                                usingStrings("DATASPACE_DISPLAY_P3_HLG")
                            }
                        }
                    }
                }.singleOrNull() ?: run {
                    XposedBridge.log("$logTag: PreviewHDR target class not found")
                    return
                }
                val clazz = XposedHelpers.findClassIfExists(previewHDRClass.name, currentLpparam.classLoader)
                    ?: return
                XposedHelpers.findMethodExactIfExists(clazz, FALLBACK_METHOD, String::class.java)
            }

            if (targetMethod == null) {
                XposedBridge.log("$logTag: PreviewHDR target method not found")
                return
            }

            XposedBridge.log("$logTag: Initializing hook for ${targetMethod.declaringClass.name}.${targetMethod.name}")
            XposedBridge.hookMethod(
                targetMethod,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        try {
                            val c0Instance = param.thisObject ?: return
                            val cameraInstance = resolveCameraInterface(c0Instance) ?: return
                            val isFront = XposedHelpers.callMethod(
                                cameraInstance,
                                IS_FRONT_METHOD_NAME
                            ) as? Boolean

                            if (isFront == true) {
                                param.result = false
                            }
                        } catch (t: Throwable) {
                            XposedBridge.log("$logTag: Error inside afterHookedMethod: $t")
                        }
                    }
                }
            )
            XposedBridge.log("$logTag: Successfully hooked ${targetMethod.declaringClass.name}.${targetMethod.name}")
        } catch (e: Throwable) {
            XposedBridge.log("$logTag: Failed to hook PreviewHDR: $e")
        }
    }

    private fun resolveCameraInterface(instance: Any): Any? {
        cachedCameraField?.let { f ->
            return runCatching { f.get(instance) }.getOrNull()
        }
        val clazz = instance.javaClass
        // 先试常见字段 "b"，再按 isFrontCamera() 方法签名动态查找
        val candidate = runCatching { clazz.getDeclaredField("b") }.getOrNull()
        if (candidate != null) {
            candidate.isAccessible = true
            val v = runCatching { candidate.get(instance) }.getOrNull()
            if (v != null && XposedHelpers.findMethodExactIfExists(v.javaClass, IS_FRONT_METHOD_NAME) != null) {
                cachedCameraField = candidate
                return v
            }
        }
        for (f in clazz.declaredFields) {
            if (f.type.isPrimitive || f.type == String::class.java) continue
            f.isAccessible = true
            val v = runCatching { f.get(instance) }.getOrNull() ?: continue
            if (XposedHelpers.findMethodExactIfExists(v.javaClass, IS_FRONT_METHOD_NAME) != null) {
                cachedCameraField = f
                return v
            }
        }
        return null
    }
}

object PreviewHDRHook: BaseHook() {
    override fun init() {
        PreviewHDR.init()
    }

    fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName == "com.oplus.camera") {
            PreviewHDR.setLoadPackageParam(lpparam)
            init()
        }
    }
}
