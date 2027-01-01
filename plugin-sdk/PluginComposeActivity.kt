package com.ahu.ahutong.pluginsdk

import android.content.Context
import android.os.Bundle
import android.view.Choreographer
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.AbstractComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.ahu.ahutong.core.plugin.PluginActivity
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * 自带 Compose 的原生插件页面基类。
 *
 * 插件自己携带 Compose / AndroidX，宿主只提供契约。这个基类在自己的根 View 上打一套 ViewTree owner，
 * 并给 ComposeView 一个自己的 Recomposer，插件的 Compose 因此永远不去宿主的 content root 找
 * Lifecycle；`BackHandler`、`viewModel()`、`rememberSaveable`、`collectAsStateWithLifecycle` 都在插件内部闭合。
 *
 * 用法：`override fun Content()` 写页面；多级页面用自己的 NavHost；要拦截返回键就 override [onBackPressed]。
 * 需要 [onSaveInstanceState] 时记得调用 `super`，页面自身的 Compose 保存状态靠它留存。
 */
@OptIn(ExperimentalComposeUiApi::class)
abstract class PluginComposeActivity : PluginActivity() {
    private var root: PluginComposeRoot? = null

    @Composable
    abstract fun Content()

    override fun onCreate(savedInstanceState: Bundle?) {
        val view = PluginComposeRoot(context, this, PluginSavedStates.take(meta.id) ?: savedInstanceState)
        setContentView(view)
        root = view
    }

    override fun onStart() {
        root?.lifecycle?.currentState = Lifecycle.State.STARTED
        super.onStart()
    }

    override fun onResume() {
        root?.lifecycle?.currentState = Lifecycle.State.RESUMED
        super.onResume()
    }

    override fun onPause() {
        root?.lifecycle?.currentState = Lifecycle.State.STARTED
        super.onPause()
    }

    override fun onStop() {
        root?.lifecycle?.currentState = Lifecycle.State.CREATED
        super.onStop()
    }

    override fun onDestroy() {
        root?.release()
        root = null
        super.onDestroy()
    }

    /** 页面内注册的 BackHandler 优先；都没有消费时交给子类，再退回宿主。 */
    override fun onBackPressed(): Boolean {
        val dispatcher = root?.onBackPressedDispatcher ?: return super.onBackPressed()
        if (dispatcher.hasEnabledCallbacks()) {
            dispatcher.onBackPressed()
            return true
        }
        return super.onBackPressed()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        val view = root ?: return
        val internal = Bundle()
        view.savedStateRegistryController.performSave(internal)
        PluginSavedStates.put(meta.id, internal)
        super.onSaveInstanceState(outState)
    }
}

/** 页面自身的 Compose 保存状态只在进程内按插件 ID 留存，不进宿主的 Bundle（宿主只接受基础类型）。 */
private object PluginSavedStates {
    private val bundles = HashMap<String, Bundle>()

    @Synchronized
    fun take(id: String): Bundle? = bundles.remove(id)

    @Synchronized
    fun put(id: String, bundle: Bundle) {
        bundles[id] = bundle
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private class PluginComposeRoot(
    context: Context,
    private val page: PluginComposeActivity,
    savedState: Bundle?
) : AbstractComposeView(context), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner, OnBackPressedDispatcherOwner {
    override val lifecycle = LifecycleRegistry(this)
    override val viewModelStore = ViewModelStore()
    val savedStateRegistryController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry
    override val onBackPressedDispatcher = OnBackPressedDispatcher()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recomposer: Recomposer? = null

    init {
        // Restarter 必须在 INITIALIZED 阶段挂上并恢复完，再把状态推到 CREATED。
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(savedState ?: Bundle())
        setViewTreeLifecycleOwner(this)
        setViewTreeViewModelStoreOwner(this)
        setViewTreeSavedStateRegistryOwner(this)
        setViewTreeOnBackPressedDispatcherOwner(this)
        lifecycle.currentState = Lifecycle.State.CREATED
        setParentCompositionContext(createRecomposer())
    }

    @Composable
    override fun Content() = page.Content()

    private fun createRecomposer(): Recomposer {
        val clock = ChoreographerFrameClock(Choreographer.getInstance())
        val created = Recomposer(Dispatchers.Main.immediate + clock)
        // runRecomposeAndApplyChanges 从调用方协程的上下文里取帧时钟，不是从 Recomposer 自己的上下文。
        scope.launch(clock) { created.runRecomposeAndApplyChanges() }
        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> clock.resume()
                Lifecycle.Event.ON_STOP -> clock.pause()
                else -> Unit
            }
        })
        recomposer = created
        return created
    }

    fun release() {
        lifecycle.currentState = Lifecycle.State.DESTROYED
        disposeComposition()
        recomposer?.close()
        scope.cancel()
        viewModelStore.clear()
    }
}

/** 跟随系统 vsync 的帧时钟；Compose 1.9 没有公开的 BroadcastFrameClock，自己接 Choreographer。 */
private class ChoreographerFrameClock(private val choreographer: Choreographer) : MonotonicFrameClock {
    private val awaiting = CopyOnWriteArrayList<Pair<CancellableContinuation<Long>, (Long) -> Unit>>()
    private var posted = false
    private var running = true

    private val callback = object : Choreographer.FrameCallback {
        override fun doFrame(nanos: Long) {
            posted = false
            if (!running) return
            awaiting.toList().also { awaiting.clear() }.forEach { (_, block) -> block(nanos) }
        }
    }

    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        val nanos = suspendCancellableCoroutine { continuation ->
            val block: (Long) -> Unit = { continuation.resume(it) }
            awaiting += continuation to block
            continuation.invokeOnCancellation { awaiting -= continuation to block }
            if (!posted) {
                posted = true
                choreographer.postFrameCallback(callback)
            }
        }
        return onFrame(nanos)
    }

    fun pause() {
        running = false
        if (posted) choreographer.removeFrameCallback(callback)
        posted = false
    }

    fun resume() {
        running = true
        if (awaiting.isNotEmpty() && !posted) {
            posted = true
            choreographer.postFrameCallback(callback)
        }
    }
}
