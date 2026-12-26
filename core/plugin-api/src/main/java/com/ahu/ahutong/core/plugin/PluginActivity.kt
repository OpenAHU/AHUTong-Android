package com.ahu.ahutong.core.plugin

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View

/**
 * 可选的 API 2 页面入口，不是系统 Activity，无需注册 Android 组件。
 * 每次打开独立创建实例。构造阶段只声明元数据，界面和服务从 [onCreate] 起可用。
 * 生命周期与返回键在主线程分发；离开页面时在 [onDestroy] 释放页面持有的资源。
 */
abstract class PluginActivity : AhuPlugin, PluginLifecycleObserver {
    protected lateinit var context: Context
        private set
    protected lateinit var host: PluginHostServices
        private set
    private var content: View? = null

    /** 自绘标题栏的页面自行处理系统栏边距和返回按钮。 */
    open val fullScreen: Boolean get() = false

    final override fun createContentView(context: Context, host: PluginHostServices): View =
        createContentView(context, host, null)

    fun createContentView(context: Context, host: PluginHostServices, savedInstanceState: Bundle?): View {
        check(!this::host.isInitialized) { "PluginActivity instances are single-use" }
        this.context = context
        this.host = host
        onCreate(savedInstanceState)
        val view = checkNotNull(content) { "onCreate must call setContentView" }
        host.lifecycle.addObserver(this)
        return view
    }

    protected abstract fun onCreate(savedInstanceState: Bundle?)

    protected fun setContentView(view: View) {
        check(content == null && view.parent == null) { "Expected a single unattached content view" }
        content = view
    }

    protected fun setContentView(layoutResId: Int) {
        setContentView(LayoutInflater.from(context).inflate(layoutResId, null, false))
    }

    protected fun <T : View> findViewById(id: Int): T? = content?.findViewById<T>(id)

    protected fun <T : Any> service(type: Class<T>): T? = (host as? PluginServices)?.service(type)

    protected fun finish() = host.close()

    /** 仅保存非敏感的轻量 UI 状态，支持 String、Boolean、Int、Long、Float、Double，总计不超过 32 KiB。 */
    open fun onSaveInstanceState(outState: Bundle) {}

    override fun onDestroy() {}
}
