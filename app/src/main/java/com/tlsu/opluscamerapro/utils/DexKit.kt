package com.tlsu.opluscamerapro.utils

import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam
import org.luckypray.dexkit.DexKitBridge

object DexKit {
    private var hostDir: String = ""
    @Volatile
    private var nativeLoaded = false
    @Volatile
    private var bridgeInstance: DexKitBridge? = null

    val dexKitBridge: DexKitBridge
        @Synchronized
        get() {
            bridgeInstance?.let { return it }
            if (!nativeLoaded) {
                System.loadLibrary("dexkit")
                nativeLoaded = true
            }
            return DexKitBridge.create(hostDir).also {
                bridgeInstance = it
            }
        }

    /**
     * 初始化 DexKit 的 apk 完整路径
     */
    @Synchronized
    fun initDexKit(loadPackageParam: LoadPackageParam) {
        val newDir = loadPackageParam.appInfo?.sourceDir ?: return
        if (hostDir != newDir) {
            closeDexKit()
            hostDir = newDir
        }
    }

    /**
     * 关闭 DexKit bridge，释放 mmap 内存
     */
    @Synchronized
    fun closeDexKit() {
        runCatching { bridgeInstance?.close() }
        bridgeInstance = null
    }
}