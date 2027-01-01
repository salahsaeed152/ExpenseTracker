package com.ward.expensetracker.navigation

import android.app.Application
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcelable
import android.util.Size
import android.util.SizeF
import android.util.SparseArray
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.snapshots.SnapshotMutableState
import androidx.compose.ui.platform.LocalContext
import java.io.Serializable
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.SavedStateViewModelFactory
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.enableSavedStateHandles
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import com.ward.expensetracker.core.dataspace.ActiveDataSpace
import com.ward.expensetracker.core.dataspace.LocalDataSpaceFileNaming
import com.ward.expensetracker.core.dataspace.LocalDataSpaceId

/**
 * Identity + generation token defining the boundary for all account-scoped UI,
 * Navigation back stacks, ViewModels, and SavedState.
 */
data class DataSpaceScopeKey(
    val spaceId: LocalDataSpaceId,
    val generation: Long
) {
    val persistenceKey: String = when (spaceId) {
        LocalDataSpaceId.Guest -> "guest"
        is LocalDataSpaceId.Account ->
            "account_${LocalDataSpaceFileNaming.sha256Hex(spaceId.uid)}"
    }

    companion object {
        fun fromSpace(space: ActiveDataSpace): DataSpaceScopeKey = DataSpaceScopeKey(
            spaceId = space.id,
            generation = space.generation
        )
    }
}

/**
 * Retains the active [ViewModelStore] across Activity configuration changes ONLY while the
 * `(spaceId, generation)` matches, and clears it immediately on any space transition, gate
 * withdrawal, or Activity termination. Also gates restored [Bundle] state by [persistenceKey] so
 * process-death state from one account/Guest can never be restored into another.
 */
class DataSpaceScopeRetainer {
    private var activeKey: DataSpaceScopeKey? = null
    private var activeViewModelStore: ViewModelStore? = null
    private var activeScopeSavedStateProvider: (() -> Bundle?)? = null
    private var pendingRestoredPersistenceKey: String? = null
    private var pendingRestoredBundle: Bundle? = null

    fun seedRestoredState(restoredBundle: Bundle?) {
        if (restoredBundle == null) return
        val restoredKey = restoredBundle.getString(KEY_PERSISTENCE_KEY)
        val scopeBundle = restoredBundle.getBundle(KEY_SCOPE_BUNDLE)
        if (!restoredKey.isNullOrBlank() && scopeBundle != null) {
            pendingRestoredPersistenceKey = restoredKey
            pendingRestoredBundle = scopeBundle
        }
    }

    fun getOrCreateViewModelStore(scopeKey: DataSpaceScopeKey): ViewModelStore {
        val currentKey = activeKey
        val currentStore = activeViewModelStore
        if (currentKey == scopeKey && currentStore != null) {
            return currentStore
        }

        // Switching spaces or generations: purge previous ViewModels and any stale saved state.
        currentStore?.clear()
        if (currentKey != null && currentKey.persistenceKey != scopeKey.persistenceKey) {
            clearPendingRestoredState()
        }

        val freshStore = ViewModelStore()
        activeKey = scopeKey
        activeViewModelStore = freshStore
        return freshStore
    }

    fun consumeMatchingSavedState(scopeKey: DataSpaceScopeKey): Bundle? {
        val restoredKey = pendingRestoredPersistenceKey
        val restored = pendingRestoredBundle
        clearPendingRestoredState()
        return if (restoredKey == scopeKey.persistenceKey) restored else null
    }

    fun registerActiveStateSaver(saver: (() -> Bundle?)?) {
        activeScopeSavedStateProvider = saver
    }

    fun saveToBundle(): Bundle? {
        val key = activeKey ?: return null
        val saved = activeScopeSavedStateProvider?.invoke() ?: return null
        return Bundle().apply {
            putString(KEY_PERSISTENCE_KEY, key.persistenceKey)
            putBundle(KEY_SCOPE_BUNDLE, saved)
        }
    }

    /**
     * Immediately clears the active account/Guest [ViewModelStore] and discards any saved-state
     * snapshot so no ViewModel or SavedState survives into another data space.
     */
    fun clearActiveScope() {
        activeScopeSavedStateProvider = null
        activeViewModelStore?.clear()
        activeViewModelStore = null
        activeKey = null
        clearPendingRestoredState()
    }

    fun currentScopeKeyOrNull(): DataSpaceScopeKey? = activeKey

    fun activeViewModelStoreOrNull(): ViewModelStore? = activeViewModelStore

    private fun clearPendingRestoredState() {
        pendingRestoredPersistenceKey = null
        pendingRestoredBundle = null
    }

    private companion object {
        const val KEY_PERSISTENCE_KEY = "dataspace_persistence_key"
        const val KEY_SCOPE_BUNDLE = "dataspace_scope_bundle"
    }
}

class DataSpaceScopeRetainerViewModel : ViewModel() {
    val retainer = DataSpaceScopeRetainer()

    override fun onCleared() {
        retainer.clearActiveScope()
        super.onCleared()
    }
}

/**
 * Isolated [ViewModelStoreOwner], [LifecycleOwner], [SavedStateRegistryOwner], and
 * [HasDefaultViewModelProviderFactory] bound strictly to a single [DataSpaceScopeKey].
 */
class DataSpaceScopeOwner internal constructor(
    val scopeKey: DataSpaceScopeKey,
    override val viewModelStore: ViewModelStore,
    private val application: Application?,
    initialSavedState: Bundle?
) : ViewModelStoreOwner,
    LifecycleOwner,
    SavedStateRegistryOwner,
    HasDefaultViewModelProviderFactory {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private var isDestroyed = false

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory by lazy {
        SavedStateViewModelFactory(application, this)
    }

    override val defaultViewModelCreationExtras: CreationExtras
        get() = MutableCreationExtras().apply {
            if (application != null) {
                set(APPLICATION_KEY, application)
            }
            set(SAVED_STATE_REGISTRY_OWNER_KEY, this@DataSpaceScopeOwner)
            set(VIEW_MODEL_STORE_OWNER_KEY, this@DataSpaceScopeOwner)
        }

    init {
        savedStateController.performAttach()
        enableSavedStateHandles()
        savedStateController.performRestore(initialSavedState)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
    }

    fun syncWithParentState(parentState: Lifecycle.State) {
        if (isDestroyed) return
        val capped = when (parentState) {
            Lifecycle.State.INITIALIZED,
            Lifecycle.State.CREATED -> Lifecycle.State.CREATED
            Lifecycle.State.STARTED -> Lifecycle.State.STARTED
            Lifecycle.State.RESUMED -> Lifecycle.State.RESUMED
            Lifecycle.State.DESTROYED -> Lifecycle.State.CREATED
        }
        lifecycleRegistry.currentState = capped
    }

    fun performSave(): Bundle {
        val outBundle = Bundle()
        savedStateController.performSave(outBundle)
        return outBundle
    }

    fun destroyLifecycle() {
        if (isDestroyed) return
        isDestroyed = true
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
    }
}

/**
 * Provides an isolated ViewModelStore, Lifecycle, SavedStateRegistry, and Compose
 * SaveableStateRegistry keyed to `(space.id, space.generation)`.
 */
@Composable
fun DataSpaceScopedHost(
    space: ActiveDataSpace,
    retainer: DataSpaceScopeRetainer,
    content: @Composable () -> Unit
) {
    val scopeKey = remember(space.id, space.generation) { DataSpaceScopeKey.fromSpace(space) }
    val parentLifecycleOwner = LocalLifecycleOwner.current
    val application = LocalContext.current.applicationContext as? Application

    androidx.compose.runtime.key(scopeKey) {
        val owner = remember(scopeKey) {
            val viewModelStore = retainer.getOrCreateViewModelStore(scopeKey)
            val restoredState = retainer.consumeMatchingSavedState(scopeKey)
            DataSpaceScopeOwner(
                scopeKey = scopeKey,
                viewModelStore = viewModelStore,
                application = application,
                initialSavedState = restoredState
            )
        }

        val parentSaveableRegistry = LocalSaveableStateRegistry.current
        val saveableRegistryKey = "dataspace_saveable_${scopeKey.persistenceKey}"
        val saveableRegistry = remember(owner) {
            val restored = owner.savedStateRegistry.consumeRestoredStateForKey(saveableRegistryKey)
            val restoredMap = restored?.toSaveableMap()
            SaveableStateRegistry(restoredMap) { value ->
                parentSaveableRegistry?.canBeSaved(value) ?: canBeSavedToScopeBundle(value)
            }
        }

        DisposableEffect(owner, parentLifecycleOwner, saveableRegistry) {
            owner.savedStateRegistry.unregisterSavedStateProvider(saveableRegistryKey)
            owner.savedStateRegistry.registerSavedStateProvider(saveableRegistryKey) {
                saveableRegistry.performSave().toSaveableBundle()
            }
            retainer.registerActiveStateSaver { owner.performSave() }
            owner.syncWithParentState(parentLifecycleOwner.lifecycle.currentState)
            val observer = LifecycleEventObserver { source, _ ->
                owner.syncWithParentState(source.lifecycle.currentState)
            }
            parentLifecycleOwner.lifecycle.addObserver(observer)

            onDispose {
                parentLifecycleOwner.lifecycle.removeObserver(observer)
                owner.savedStateRegistry.unregisterSavedStateProvider(saveableRegistryKey)
                retainer.registerActiveStateSaver(null)
                owner.destroyLifecycle()
            }
        }

        LaunchedEffect(scopeKey) {
            owner.syncWithParentState(parentLifecycleOwner.lifecycle.currentState)
        }

        CompositionLocalProvider(
            LocalViewModelStoreOwner provides owner,
            LocalLifecycleOwner provides owner,
            LocalSavedStateRegistryOwner provides owner,
            LocalSaveableStateRegistry provides saveableRegistry,
            content = content
        )
    }
}

private fun Bundle.toSaveableMap(): Map<String, List<Any?>> {
    val map = LinkedHashMap<String, List<Any?>>(keySet().size)
    for (key in keySet()) {
        @Suppress("DEPRECATION", "UNCHECKED_CAST")
        val list = getParcelableArrayList<Parcelable>(key) as? ArrayList<Any?>
            ?: (getSerializable(key) as? ArrayList<Any?>)
        if (list != null) {
            map[key] = list
        } else {
            val entryBundle = getBundle(key)
            if (entryBundle != null) {
                val count = entryBundle.getInt(KEY_ENTRY_SIZE, 0)
                val decoded = ArrayList<Any?>(count)
                for (i in 0 until count) {
                    @Suppress("DEPRECATION")
                    decoded.add(entryBundle.get(i.toString()))
                }
                map[key] = decoded
            }
        }
    }
    return map
}

private fun Map<String, List<Any?>>.toSaveableBundle(): Bundle {
    val out = Bundle()
    forEach { (key, list) ->
        val entryBundle = Bundle()
        entryBundle.putInt(KEY_ENTRY_SIZE, list.size)
        list.forEachIndexed { index, item ->
            entryBundle.putSaveableValue(index.toString(), item)
        }
        out.putBundle(key, entryBundle)
    }
    return out
}

private fun Bundle.putSaveableValue(key: String, value: Any?) {
    when (value) {
        null -> Unit
        is Boolean -> putBoolean(key, value)
        is Byte -> putByte(key, value)
        is Short -> putShort(key, value)
        is Int -> putInt(key, value)
        is Long -> putLong(key, value)
        is Float -> putFloat(key, value)
        is Double -> putDouble(key, value)
        is Char -> putChar(key, value)
        is String -> putString(key, value)
        is CharSequence -> putCharSequence(key, value)
        is Bundle -> putBundle(key, value)
        is Parcelable -> putParcelable(key, value)
        is Serializable -> putSerializable(key, value)
        is IBinder -> putBinder(key, value)
        is Size -> putSize(key, value)
        is SizeF -> putSizeF(key, value)
        is SparseArray<*> -> {
            @Suppress("UNCHECKED_CAST")
            putSparseParcelableArray(key, value as SparseArray<out Parcelable>)
        }
    }
}

private fun canBeSavedToScopeBundle(value: Any): Boolean {
    if (value is SnapshotMutableState<*>) {
        val current = value.value
        return current == null || canBeSavedToScopeBundle(current)
    }
    return value is Serializable ||
        value is Parcelable ||
        value is CharSequence ||
        value is Binder ||
        value is SparseArray<*> ||
        value is Size ||
        value is SizeF
}

private const val KEY_ENTRY_SIZE = "__size__"
