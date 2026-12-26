package com.tlsu.opluscamerapro.hook.camera

import com.github.kyuubiran.ezxhelper.EzXHelper.safeClassLoader
import com.github.kyuubiran.ezxhelper.HookFactory.`-Static`.createHook
import com.tlsu.opluscamerapro.hook.BaseHook
import com.tlsu.opluscamerapro.utils.ConfigBasedAddConfig
import com.tlsu.opluscamerapro.utils.DexKit.dexKitBridge
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage

object DeviceName: BaseHook() {
    private lateinit var lpparam: XC_LoadPackage.LoadPackageParam
    override fun init() {
        // 获取配置
        val vendorTags = ConfigBasedAddConfig.getVendorTagSettings()

        if (vendorTags.enableCustomWatermarkName && vendorTags.deviceName.isNotBlank()) {
            val customName = vendorTags.deviceName
            try {
                val bridge = dexKitBridge
                val systemProp =
                    bridge.findMethod {
                        matcher {
                            usingStrings("SystemPropertiesAddonUt", "getSystemProperties fail, return default value")
                        }
                    }.singleOrNull()

                XposedBridge.log("OPCameraPro: find systemProp Method: $systemProp")
                systemProp?.getMethodInstance(safeClassLoader)?.createHook {
                    before { param ->
                        val key = param.args.firstOrNull() as? String ?: return@before
                        if (key == "ro.vendor.oplus.market.name" ||
                            key == "ro.vendor.oplus.market.enname" ||
                            key == "ro.vendor.oplus.market.watermark"
                        ) {
                            param.result = customName
                        }
                    }
                }

                // 同时覆盖相机主 UI 水印预览的机型读取器 (e.g. pa.r3.e() / bu.e.b())
                val marketNameGetters = bridge.findMethod {
                    matcher {
                        usingStrings("ro.vendor.oplus.market.enname", "ro.vendor.oplus.market.name")
                        returnType = "java.lang.String"
                        paramCount = 0
                    }
                }
                marketNameGetters.forEach { m ->
                    runCatching {
                        m.getMethodInstance(safeClassLoader).createHook {
                            returnConstant(customName)
                        }
                        XposedBridge.log("OPCameraPro: hooked marketName getter ${m.className}.${m.name}")
                    }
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

object DeviceNameHook: BaseHook() {
    override fun init() {
        DeviceName.init()
    }

    fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName == "com.oplus.camera") {
            DeviceName.setLoadPackageParam(lpparam)
            init()
        }
    }
}



