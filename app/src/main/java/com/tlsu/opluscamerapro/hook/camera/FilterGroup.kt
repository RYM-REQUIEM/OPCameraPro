package com.tlsu.opluscamerapro.hook.camera

import android.content.Context
import com.github.kyuubiran.ezxhelper.ClassUtils.loadClass
import com.tlsu.opluscamerapro.hook.BaseHook
import com.tlsu.opluscamerapro.utils.ConfigBasedAddConfig
import com.tlsu.opluscamerapro.utils.DefaultConfigManager.isDefaultValueEnableFunction
import com.tlsu.opluscamerapro.utils.DeviceCheck.isV15
import com.tlsu.opluscamerapro.utils.DeviceCheck.isV1501
import com.tlsu.opluscamerapro.utils.DeviceCheck.isV16
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

object FilterGroup : BaseHook() {
    override fun init() {
        try {
            val vendorTags = ConfigBasedAddConfig.getVendorTagSettings()

            val legacyMgrClazz = runCatching {
                loadClass("com.oplus.ocs.camera.ipusdk.processunit.filter.list.FilterGroupManager")
            }.getOrNull()
            val legacyFilterClazz = runCatching {
                loadClass("com.oplus.ocs.camera.ipusdk.processunit.filter.list.FilterGroup")
            }.getOrNull()

            val hasLegacyOplusRField = legacyMgrClazz != null &&
                XposedHelpers.findFieldIfExists(legacyMgrClazz, "sbIsBrandOplusR") != null

            if (hasLegacyOplusRField && legacyMgrClazz != null && legacyFilterClazz != null) {
                XposedHelpers.setStaticBooleanField(legacyMgrClazz, "sbIsBrandOplusR", false)
                if (XposedHelpers.findFieldIfExists(legacyMgrClazz, "sbIsExport") != null) {
                    XposedHelpers.setStaticBooleanField(legacyMgrClazz, "sbIsExport", false)
                }

                val hasOs15Init = XposedHelpers.findMethodExactIfExists(
                    legacyMgrClazz, "initOS15FilmFilterGroup", legacyFilterClazz
                ) != null
                if (isV15() && hasOs15Init) {
                    XposedHelpers.findAndHookMethod(
                        legacyMgrClazz,
                        "initOS15FilmFilterGroup",
                        legacyFilterClazz,
                        object : XC_MethodReplacement() {
                            @Throws(Throwable::class)
                            override fun replaceHookedMethod(param: MethodHookParam) {
                                val filterGroup = param.args[0]
                                invokeAddFrontAndBack(filterGroup, "fuji_cc.bin", "R.string.camera_filter_oplus_qing_xin")
                                invokeAddFrontAndBack(filterGroup, "fuji-nc.bin", "R.string.camera_filter_oplus_fu_gu")
                                invokeAddFrontAndBack(filterGroup, "fuji-proNegHi.bin", "R.string.camera_filter_oplus_tong_tou")

                                if (isDefaultValueEnableFunction("enableMasterFilter") || vendorTags.enableMasterFilter) {
                                    invokeAddFrontAndBack(filterGroup, "Serenity.cube.rgb.bin", "R.string.camera_filter_oplus_master_serenity")
                                    invokeAddFrontAndBack(filterGroup, "Radiance.cube.rgb.bin", "R.string.camera_filter_oplus_master_radiance")
                                    invokeAddFrontAndBack(filterGroup, "Emerald.cube.rgb.bin", "R.string.camera_filter_oplus_master_emerald")
                                    if (XposedHelpers.findFieldIfExists(legacyMgrClazz, "sMasterFilterSize") != null) {
                                        XposedHelpers.setStaticIntField(legacyMgrClazz, "sMasterFilterSize", 3)
                                    }
                                }

                                if (isDefaultValueEnableFunction("enableJzkMovieFilter") || vendorTags.enableJzkMovieFilter) {
                                    invokeAddFrontAndBack(filterGroup, "jzk-movie.cube.rgb.bin", "R.string.camera_filter_type_director_joint_filter_JZK")
                                }
                                if (isDefaultValueEnableFunction("enableTolStyleFilter") || vendorTags.enableTolStyleFilter) {
                                    invokeAddFrontAndBack(filterGroup, "tone-of-light.cube.rgb.bin", "R.string.tol_filter_type")
                                }
                                if (isV1501() && XposedHelpers.findFieldIfExists(legacyMgrClazz, "sFujiFilterSize") != null) {
                                    XposedHelpers.setStaticIntField(legacyMgrClazz, "sFujiFilterSize", 3)
                                }
                                if (isDefaultValueEnableFunction("enableGRWatermark") || (isV16() && vendorTags.enableGRFilter)) {
                                    invokeAddFrontAndBack(filterGroup, "gr.posi.rgba.bin", "R.string.camera_gr_filter_posi")
                                    invokeAddFrontAndBack(filterGroup, "gr.nega.rgba.bin", "R.string.camera_gr_filter_nega")
                                    invokeAddFrontAndBack(filterGroup, "gr.bw.rgba.bin", "R.string.camera_gr_filter_bw")
                                    invokeAddFrontAndBack(filterGroup, "gr.hi.bw.rgba.bin", "R.string.camera_gr_filter_hi_bw")
                                }
                            }
                        }
                    )
                }

                if (isV1501() && vendorTags.unlockFilterInMasterMode &&
                    XposedHelpers.findMethodExactIfExists(legacyMgrClazz, "initProFilterGroup") != null
                ) {
                    XposedHelpers.findAndHookMethod(
                        legacyMgrClazz,
                        "initProFilterGroup",
                        object : XC_MethodReplacement() {
                            @Throws(Throwable::class)
                            override fun replaceHookedMethod(param: MethodHookParam) {
                                val sFilterGroup = XposedHelpers.getStaticObjectField(legacyMgrClazz, "sFilterGroup")
                                XposedHelpers.setStaticObjectField(legacyMgrClazz, "sProFilterGroup", sFilterGroup)
                            }
                        }
                    )
                }
                if (isV16() && vendorTags.enableXPAN &&
                    XposedHelpers.findMethodExactIfExists(legacyMgrClazz, "initHasselbladXpanFilterGroup") != null
                ) {
                    XposedHelpers.findAndHookMethod(
                        legacyMgrClazz,
                        "initHasselbladXpanFilterGroup",
                        object : XC_MethodReplacement() {
                            @Throws(Throwable::class)
                            override fun replaceHookedMethod(param: MethodHookParam) {
                                val sFilterGroup = XposedHelpers.getStaticObjectField(legacyMgrClazz, "sHasselbladXpanFilterGroup")
                                invokeAddBack(sFilterGroup, "default", "R.string.camera_filter_none")
                                invokeAddBack(sFilterGroup, "Delta400.3dl.rgb.bin", "R.string.camera_filter_oplus_soft")
                                invokeAddBack(sFilterGroup, "fuji_cc.bin", "R.string.camera_filter_oplus_qing_xin")
                                invokeAddBack(sFilterGroup, "fuji-nc.bin", "R.string.camera_filter_oplus_fu_gu")
                                invokeAddBack(sFilterGroup, "fuji-proNegHi.bin", "R.string.camera_filter_oplus_tong_tou")
                            }
                        }
                    )
                }
            }

            // C16/C17 OplusCamera filter manager: com.oplus.camera.filter.FilterGroupManager
            val modernMgrClazz = runCatching {
                loadClass("com.oplus.camera.filter.FilterGroupManager")
            }.getOrNull()
            if (modernMgrClazz != null) {
                val initFromIpuMethod = XposedHelpers.findMethodExactIfExists(
                    modernMgrClazz, "initFromIpu", Context::class.java, HashMap::class.java
                )
                if (initFromIpuMethod != null) {
                    XposedBridge.hookMethod(initFromIpuMethod, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val context = param.args[0] as? Context ?: return
                            runCatching {
                                if (vendorTags.unlockFilterInMasterMode) {
                                    val photoGroup = XposedHelpers.getStaticObjectField(modernMgrClazz, "sFilterGroup")
                                    if (photoGroup != null) {
                                        val copied = runCatching {
                                            XposedHelpers.callMethod(photoGroup, "copy")
                                        }.getOrNull() ?: photoGroup
                                        XposedHelpers.setStaticObjectField(modernMgrClazz, "sProFilterGroup", copied)
                                    }
                                }
                                if (vendorTags.enableMasterFilter) {
                                    val photoGroup = XposedHelpers.getStaticObjectField(modernMgrClazz, "sFilterGroup")
                                    if (photoGroup != null) {
                                        addFilterByResName(context, photoGroup, "Serenity.cube.rgb.bin", "camera_filter_oplus_master_serenity", frontAndBack = true)
                                        addFilterByResName(context, photoGroup, "Radiance.cube.rgb.bin", "camera_filter_oplus_master_radiance", frontAndBack = true)
                                        addFilterByResName(context, photoGroup, "Emerald.cube.rgb.bin", "camera_filter_oplus_master_emerald", frontAndBack = true)
                                        if (XposedHelpers.findFieldIfExists(modernMgrClazz, "sMasterFilterSize") != null) {
                                            val cur = XposedHelpers.getStaticIntField(modernMgrClazz, "sMasterFilterSize")
                                            if (cur < 3) XposedHelpers.setStaticIntField(modernMgrClazz, "sMasterFilterSize", 3)
                                        }
                                    }
                                }
                                if (vendorTags.enableGRFilter) {
                                    XposedHelpers.getStaticObjectField(modernMgrClazz, "sFilterGroup")?.let {
                                        addFilterByResName(context, it, "gr.posi.rgba.bin", "camera_gr_filter_posi", frontAndBack = true)
                                        addFilterByResName(context, it, "gr.nega.rgba.bin", "camera_gr_filter_nega", frontAndBack = true)
                                        addFilterByResName(context, it, "gr.bw.rgba.bin", "camera_gr_filter_bw", frontAndBack = true)
                                        addFilterByResName(context, it, "gr.hi.bw.rgba.bin", "camera_gr_filter_hi_bw", frontAndBack = true)
                                    }
                                }
                                if (vendorTags.enableJzkMovieFilter) {
                                    XposedHelpers.getStaticObjectField(modernMgrClazz, "sFilterGroup")?.let {
                                        addFilterByResName(context, it, "jzk-movie.cube.rgb.bin", "camera_filter_type_director_joint_filter_JZK", frontAndBack = true)
                                    }
                                }
                                if (vendorTags.enableTolStyleFilter) {
                                    XposedHelpers.getStaticObjectField(modernMgrClazz, "sFilterGroup")?.let {
                                        addFilterByResName(context, it, "tone-of-light.cube.rgb.bin", "tol_filter_type", frontAndBack = true)
                                    }
                                }
                                if (vendorTags.enableXPAN) {
                                    val xpanGroup = XposedHelpers.getStaticObjectField(modernMgrClazz, "sHasselbladXpanFilterGroup")
                                    if (xpanGroup != null) {
                                        addFilterByResName(context, xpanGroup, "Delta400.3dl.rgb.bin", "camera_filter_oplus_soft", frontAndBack = false)
                                        addFilterByResName(context, xpanGroup, "fuji_cc.bin", "camera_filter_oplus_qing_xin", frontAndBack = false)
                                        addFilterByResName(context, xpanGroup, "fuji-nc.bin", "camera_filter_oplus_fu_gu", frontAndBack = false)
                                        addFilterByResName(context, xpanGroup, "fuji-proNegHi.bin", "camera_filter_oplus_tong_tou", frontAndBack = false)
                                    }
                                }
                            }.onFailure {
                                XposedBridge.log("OPCameraPro: C17 FilterGroupManager hook error: ${it.message}")
                            }
                        }
                    })
                }
            }

            XposedBridge.log("OPCameraPro: hook FilterGroup successfully")
        } catch (e: Throwable) {
            XposedBridge.log("OPCameraPro: hook FilterGroup failed!")
            XposedBridge.log(e)
        }
    }

    private fun addFilterByResName(
        context: Context,
        filterGroup: Any,
        bin: String,
        resName: String,
        frontAndBack: Boolean
    ) {
        val typeList = runCatching {
            XposedHelpers.getObjectField(filterGroup, "mBackTypeList") as? List<*>
        }.getOrNull()
        if (typeList != null && typeList.contains(bin)) return
        val resId = context.resources.getIdentifier(resName, "string", context.packageName)
        if (resId == 0) return
        val method = if (frontAndBack) "addFrontAndBack" else "addBack"
        runCatching {
            XposedHelpers.callMethod(filterGroup, method, bin, Integer.valueOf(resId))
        }
    }

    private fun invokeAddFrontAndBack(filterGroup: Any, bin: String, res: String) {
        XposedHelpers.callMethod(filterGroup, "addFrontAndBack", bin, res)
    }

    private fun invokeAddBack(filterGroup: Any, bin: String, res: String) {
        XposedHelpers.callMethod(filterGroup, "addBack", bin, res)
    }
}