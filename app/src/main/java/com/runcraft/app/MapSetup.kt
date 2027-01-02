package com.runcraft.app

import android.content.Context
import com.amap.api.maps2d.MapsInitializer

internal fun Context.appStorage() = AppStorage(filesDir, cacheDir, getExternalFilesDir(null))

/** SDK 的路径是进程级设置，两个页面必须在首次创建 MapView 之前使用相同的路径。 */
internal fun Context.initializeMap(key: String) {
    val app = applicationContext
    MapsInitializer.sdcardDir = app.appStorage().mapDirectory().absolutePath
    MapsInitializer.setApiKey(key)
    MapsInitializer.setProtocol(MapsInitializer.HTTPS)
    MapsInitializer.initialize(app)
}
