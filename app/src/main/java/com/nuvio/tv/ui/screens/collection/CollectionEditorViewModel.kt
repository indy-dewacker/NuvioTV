package com.nuvio.tv.ui.screens.collection

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import dagger.hilt.android.qualifiers.ApplicationContext
import com.nuvio.tv.data.local.CollectionsDataStore
import com.nuvio.tv.domain.model.AddonCatalogCollectionSource
import com.nuvio.tv.domain.model.catalogTypesMatch
import com.nuvio.tv.domain.model.collectionCatalogKey
import com.nuvio.tv.domain.model.withResolvedCatalogTypes
import com.nuvio.tv.domain.model.Collection
import com.nuvio.tv.domain.model.CollectionFolder
import com.nuvio.tv.domain.model.CollectionSource
import com.nuvio.tv.domain.model.FolderViewMode
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.repository.AddonRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class CollectionEditorDraftSnapshot(
    val title: String = "",
    val backdropImageUrl: String = "",
    val pinToTop: Boolean = false,
    val focusGlowEnabled: Boolean = false,
    val viewMode: FolderViewMode = FolderViewMode.TABBED_GRID,
    val showAllTab: Boolean = true,
    val folders: List<CollectionFolder> = emptyList()
)

data class CollectionEditorUiState(
    val isNew: Boolean = true,
    val collectionId: String = "",
    val title: String = "",
    val backdropImageUrl: String = "",
    val pinToTop: Boolean = false,
    val focusGlowEnabled: Boolean = false,
    val viewMode: FolderViewMode = FolderViewMode.TABBED_GRID,
    val showAllTab: Boolean = true,
    val folders: List<CollectionFolder> = emptyList(),
    val isLoading: Boolean = true,
    val availableCatalogs: List<AvailableCatalog> = emptyList(),
    val installedAddonIds: Set<String> = emptySet(),
    /** Friendly catalog/addon names for every installed addon catalog, keyed by
     *  `"addonId|type|catalogId"`. Unlike [availableCatalogs], this map is not
     *  filtered to picker-compatible catalogs. */
    val addonCatalogInfoByKey: Map<String, AddonCatalogInfo> = emptyMap(),
    val editingFolder: CollectionFolder? = null,
    val showFolderEditor: Boolean = false,
    val showCatalogPicker: Boolean = false,
    val genrePickerSourceIndex: Int? = null,
    val showEmojiPicker: Boolean = false,
    val movingFolderKey: String? = null,
    val movingSourceKey: String? = null,
    val isSaving: Boolean = false,
    val initialCollectionSnapshot: CollectionEditorDraftSnapshot? = null,
    val initialEditingFolder: CollectionFolder? = null
) {
    val hasUnsavedCollectionChanges: Boolean
        get() {
            val baseline = initialCollectionSnapshot ?: return false
            return currentCollectionSnapshot() != baseline
        }

    val hasUnsavedFolderChanges: Boolean
        get() {
            if (!showFolderEditor) return false
            val current = editingFolder ?: return false
            val baseline = initialEditingFolder ?: return false
            return current.normalizedForDirtyCheck() != baseline.normalizedForDirtyCheck()
        }

    val canSaveCollection: Boolean
        get() = title.isNotBlank() && folders.isNotEmpty() && movingFolderKey == null && !isSaving

    val canSaveFolder: Boolean
        get() = (editingFolder?.sources?.isNotEmpty() == true) && movingSourceKey == null

    internal fun currentCollectionSnapshot(): CollectionEditorDraftSnapshot =
        CollectionEditorDraftSnapshot(
            title = title,
            backdropImageUrl = backdropImageUrl.ifBlank { "" },
            pinToTop = pinToTop,
            focusGlowEnabled = focusGlowEnabled,
            viewMode = viewMode,
            showAllTab = showAllTab,
            folders = folders.map { it.normalizedForDirtyCheck() }
        )
}

data class AvailableCatalog(
    val addonId: String,
    val addonName: String,
    val type: String,
    val catalogId: String,
    val catalogName: String,
    val genreOptions: List<String> = emptyList(),
    val genreRequired: Boolean = false
)

data class AddonCatalogInfo(
    val catalogName: String,
    val addonName: String
)

@HiltViewModel
class CollectionEditorViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    savedStateHandle: SavedStateHandle,
    private val collectionsDataStore: CollectionsDataStore,
    private val addonRepository: AddonRepository
) : ViewModel() {

    private val collectionIdArg: String = savedStateHandle["collectionId"] ?: ""

    private val _uiState = MutableStateFlow(CollectionEditorUiState())
    val uiState: StateFlow<CollectionEditorUiState> = _uiState.asStateFlow()

    init {
        loadData()
    }

    private fun string(resId: Int): String = appContext.getString(resId)

    private fun loadData() {
        viewModelScope.launch {
            val addons = addonRepository.getInstalledAddons().first().enabledAddons()
            val availableCatalogs = addons.flatMap { addon ->
                addon.catalogs
                    .filter { catalog ->
                        catalog.extra.none { extra -> extra.isRequired && !extra.name.equals("genre", ignoreCase = true) }
                    }
                    .map { catalog ->
                        val genreExtra = catalog.extra.firstOrNull { it.name.equals("genre", ignoreCase = true) }
                        AvailableCatalog(
                            addonId = addon.id,
                            addonName = addon.displayName,
                            type = catalog.apiType,
                            catalogId = catalog.id,
                            catalogName = catalog.name,
                            genreOptions = genreExtra?.options.orEmpty(),
                            genreRequired = genreExtra?.isRequired == true
                        )
                    }
            }
            val addonCatalogInfoByKey = addons.flatMap { addon ->
                addon.catalogs.map { catalog ->
                    collectionCatalogKey(addon.id, catalog.apiType, catalog.id) to
                        AddonCatalogInfo(catalogName = catalog.name, addonName = addon.displayName)
                }
            }.toMap()

            if (collectionIdArg.isNotBlank()) {
                val collections = collectionsDataStore.collections.first()
                val existing = collections.find { it.id == collectionIdArg }
                if (existing != null) {
                    val initialSnapshot = CollectionEditorDraftSnapshot(
                        title = existing.title,
                        backdropImageUrl = existing.backdropImageUrl.orEmpty().ifBlank { "" },
                        pinToTop = existing.pinToTop,
                        focusGlowEnabled = existing.focusGlowEnabled,
                        viewMode = existing.viewMode,
                        showAllTab = existing.showAllTab,
                        folders = existing.folders.map { it.normalizedForDirtyCheck() }
                    )
                    _uiState.update {
                        it.copy(
                            isNew = false,
                            collectionId = existing.id,
                            title = existing.title,
                            backdropImageUrl = existing.backdropImageUrl ?: "",
                            pinToTop = existing.pinToTop,
                            focusGlowEnabled = existing.focusGlowEnabled,
                            viewMode = existing.viewMode,
                            showAllTab = existing.showAllTab,
                            folders = existing.folders,
                            availableCatalogs = availableCatalogs,
                            installedAddonIds = addons.map { addon -> addon.id }.toSet(),
                            addonCatalogInfoByKey = addonCatalogInfoByKey,
                            isLoading = false,
                            initialCollectionSnapshot = initialSnapshot
                        )
                    }
                    return@launch
                }
            }

            _uiState.update {
                it.copy(
                    isNew = true,
                    collectionId = collectionsDataStore.generateId(),
                    availableCatalogs = availableCatalogs,
                    installedAddonIds = addons.map { addon -> addon.id }.toSet(),
                    addonCatalogInfoByKey = addonCatalogInfoByKey,
                    isLoading = false,
                    initialCollectionSnapshot = CollectionEditorDraftSnapshot()
                )
            }
        }
    }

    fun setTitle(title: String) {
        _uiState.update { it.copy(title = title) }
    }

    fun setBackdropImageUrl(url: String) {
        _uiState.update { it.copy(backdropImageUrl = url) }
    }

    fun setPinToTop(pinToTop: Boolean) {
        _uiState.update { it.copy(pinToTop = pinToTop) }
    }

    fun setFocusGlowEnabled(enabled: Boolean) {
        _uiState.update { it.copy(focusGlowEnabled = enabled) }
    }

    fun addFolder() {
        clearFolderMoveState()
        val newFolder = CollectionFolder(
            id = collectionsDataStore.generateId(),
            title = "",
            tileShape = PosterShape.POSTER,
            sources = emptyList()
        )
        _uiState.update {
            it.copy(
                editingFolder = newFolder,
                initialEditingFolder = newFolder,
                showFolderEditor = true,
                movingFolderKey = null
            )
        }
    }

    fun editFolder(folderId: String) {
        val folder = _uiState.value.folders.find { it.id == folderId } ?: return
        clearFolderMoveState()
        _uiState.update {
            it.copy(
                editingFolder = folder,
                initialEditingFolder = folder,
                showFolderEditor = true,
                movingFolderKey = null
            )
        }
    }

    fun removeFolder(folderId: String) {
        clearFolderMoveState()
        _uiState.update { state ->
            state.copy(
                folders = state.folders.filter { it.id != folderId },
                movingFolderKey = null
            )
        }
    }

    private var folderMoveBaseline: List<CollectionFolder>? = null
    private var folderDraftOrder: List<String>? = null
    private var sourceMoveBaseline: List<CollectionSource>? = null
    private var sourceDraftPairs: List<Pair<String, CollectionSource>>? = null

    private fun clearFolderMoveState() {
        folderDraftOrder = null
        folderMoveBaseline = null
    }

    private fun clearSourceMoveState() {
        sourceDraftPairs = null
        sourceMoveBaseline = null
    }

    fun enterSourceMoveMode(sourceKey: String) {
        val folder = _uiState.value.editingFolder ?: return
        if (folder.sources.size <= 1) return
        val keys = collectionSourceKeys(folder.sources)
        if (keys.none { it == sourceKey }) return
        sourceMoveBaseline = folder.sources
        sourceDraftPairs = keys.zip(folder.sources)
        _uiState.update { it.copy(movingSourceKey = sourceKey) }
    }

    fun moveSourceDuringDrag(sourceKey: String, direction: Int): Int? {
        val draft = sourceDraftPairs ?: return null
        val fromIndex = draft.indexOfFirst { it.first == sourceKey }
        val toIndex = fromIndex + direction
        if (fromIndex < 0 || toIndex !in draft.indices) return null
        val reordered = draft.toMutableList().apply {
            add(toIndex, removeAt(fromIndex))
        }
        sourceDraftPairs = reordered
        applySourceDraftOrder()
        return toIndex
    }

    fun confirmSourceMove() {
        sourceDraftPairs = null
        sourceMoveBaseline = null
        _uiState.update { it.copy(movingSourceKey = null) }
    }

    fun cancelSourceMove() {
        val baseline = sourceMoveBaseline
        sourceDraftPairs = null
        sourceMoveBaseline = null
        _uiState.update {
            it.copy(
                movingSourceKey = null,
                editingFolder = it.editingFolder?.copy(sources = baseline ?: it.editingFolder.sources)
            )
        }
    }

    private fun applySourceDraftOrder() {
        val draft = sourceDraftPairs ?: return
        _uiState.update { state ->
            val folder = state.editingFolder ?: return@update state
            state.copy(editingFolder = folder.copy(sources = draft.map { it.second }))
        }
    }

    fun enterFolderMoveMode(folderId: String) {
        val current = _uiState.value.folders
        if (current.size <= 1 || current.none { it.id == folderId }) return
        folderMoveBaseline = current
        folderDraftOrder = current.map { it.id }
        _uiState.update { it.copy(movingFolderKey = folderId) }
    }

    fun moveFolderDuringDrag(folderId: String, direction: Int): Int? {
        val draft = folderDraftOrder ?: return null
        val fromIndex = draft.indexOf(folderId)
        val toIndex = fromIndex + direction
        if (fromIndex < 0 || toIndex !in draft.indices) return null
        val reordered = draft.toMutableList().apply {
            add(toIndex, removeAt(fromIndex))
        }
        folderDraftOrder = reordered
        applyFolderDraftOrder()
        return toIndex
    }

    fun confirmFolderMove() {
        folderDraftOrder = null
        folderMoveBaseline = null
        _uiState.update { it.copy(movingFolderKey = null) }
    }

    fun cancelFolderMove() {
        val baseline = folderMoveBaseline
        folderDraftOrder = null
        folderMoveBaseline = null
        _uiState.update {
            it.copy(
                movingFolderKey = null,
                folders = baseline ?: it.folders
            )
        }
    }

    private fun applyFolderDraftOrder() {
        val draft = folderDraftOrder ?: return
        _uiState.update { state ->
            val byId = state.folders.associateBy { it.id }
            val seen = LinkedHashSet<String>()
            val ordered = ArrayList<CollectionFolder>(state.folders.size)
            for (id in draft) {
                val folder = byId[id] ?: continue
                if (seen.add(id)) ordered.add(folder)
            }
            for (folder in state.folders) {
                if (seen.add(folder.id)) ordered.add(folder)
            }
            state.copy(folders = ordered)
        }
    }

    fun updateFolderTitle(title: String) {
        _uiState.update { state ->
            state.copy(editingFolder = state.editingFolder?.copy(title = title))
        }
    }

    fun updateFolderCoverImage(url: String) {
        _uiState.update { state ->
            state.copy(editingFolder = state.editingFolder?.copy(
                coverImageUrl = url,
                coverEmoji = null
            ))
        }
    }

    fun updateFolderFocusGifUrl(url: String) {
        _uiState.update { state ->
            state.copy(editingFolder = state.editingFolder?.copy(focusGifUrl = url.ifBlank { null }))
        }
    }

    fun updateFolderFocusGifEnabled(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(editingFolder = state.editingFolder?.copy(focusGifEnabled = enabled))
        }
    }

    fun updateFolderCoverEmoji(emoji: String) {
        _uiState.update { state ->
            state.copy(editingFolder = state.editingFolder?.copy(
                coverEmoji = emoji,
                coverImageUrl = null
            ))
        }
    }

    fun switchToImageMode() {
        _uiState.update { state ->
            state.copy(editingFolder = state.editingFolder?.copy(
                coverImageUrl = state.editingFolder.coverImageUrl ?: "",
                coverEmoji = null
            ))
        }
    }

    fun clearFolderCover() {
        _uiState.update { state ->
            state.copy(editingFolder = state.editingFolder?.copy(
                coverImageUrl = null,
                coverEmoji = null
            ))
        }
    }

    fun showEmojiPicker() {
        _uiState.update { it.copy(showEmojiPicker = true) }
    }

    fun hideEmojiPicker() {
        _uiState.update { it.copy(showEmojiPicker = false) }
    }

    fun updateFolderTileShape(shape: PosterShape) {
        _uiState.update { state ->
            state.copy(editingFolder = state.editingFolder?.copy(tileShape = shape))
        }
    }

    fun updateFolderHideTitle(hide: Boolean) {
        _uiState.update { state ->
            state.copy(editingFolder = state.editingFolder?.copy(hideTitle = hide))
        }
    }

    fun updateFolderHeroBackdropUrl(url: String) {
        _uiState.update { state ->
            state.copy(editingFolder = state.editingFolder?.copy(heroBackdropUrl = url.ifBlank { null }))
        }
    }

    fun updateFolderHeroVideoUrl(url: String) {
        _uiState.update { state ->
            state.copy(editingFolder = state.editingFolder?.copy(heroVideoUrl = url.ifBlank { null }))
        }
    }

    fun updateFolderTitleLogoUrl(url: String) {
        _uiState.update { state ->
            state.copy(editingFolder = state.editingFolder?.copy(titleLogoUrl = url.ifBlank { null }))
        }
    }

    fun setViewMode(viewMode: FolderViewMode) {
        _uiState.update { it.copy(viewMode = viewMode) }
    }

    fun setShowAllTab(show: Boolean) {
        _uiState.update { it.copy(showAllTab = show) }
    }

    fun addCatalogSource(catalog: AvailableCatalog) {
        _uiState.update { state ->
            val folder = state.editingFolder ?: return@update state
            val defaultGenre = resolveGenreSelection(catalog, requestedGenre = null)
            val source = AddonCatalogCollectionSource(
                addonId = catalog.addonId,
                type = catalog.type,
                catalogId = catalog.catalogId,
                genre = defaultGenre
            )
            if (folder.sources.any { it is AddonCatalogCollectionSource && it.addonId == source.addonId && catalogTypesMatch(it.type, source.type) && it.catalogId == source.catalogId }) {
                return@update state
            }
            state.copy(
                editingFolder = folder.copy(sources = folder.sources + source),
                genrePickerSourceIndex = null
            )
        }
    }

    fun removeCatalogSource(index: Int) {
        _uiState.update { state ->
            val folder = state.editingFolder ?: return@update state
            val sources = folder.sources.toMutableList()
            if (index in sources.indices) sources.removeAt(index)
            state.copy(
                editingFolder = folder.copy(sources = sources),
                genrePickerSourceIndex = state.genrePickerSourceIndex?.takeIf { it != index }
                    ?.let { if (it > index) it - 1 else it }
            )
        }
    }

    fun toggleCatalogSource(catalog: AvailableCatalog) {
        _uiState.update { state ->
            val folder = state.editingFolder ?: return@update state
            val existing = folder.sources.indexOfFirst {
                it is AddonCatalogCollectionSource && it.addonId == catalog.addonId && catalogTypesMatch(it.type, catalog.type) && it.catalogId == catalog.catalogId
            }
            val newSources = if (existing >= 0) {
                folder.sources.toMutableList().also { it.removeAt(existing) }
            } else {
                val defaultGenre = resolveGenreSelection(catalog, requestedGenre = null)
                folder.sources + AddonCatalogCollectionSource(
                    addonId = catalog.addonId,
                    type = catalog.type,
                    catalogId = catalog.catalogId,
                    genre = defaultGenre
                )
            }
            state.copy(
                editingFolder = folder.copy(sources = newSources),
                genrePickerSourceIndex = state.genrePickerSourceIndex?.takeIf { it != existing }
            )
        }
    }

    fun showCatalogPicker() {
        _uiState.update { it.copy(showCatalogPicker = true, genrePickerSourceIndex = null) }
    }

    fun hideCatalogPicker() {
        _uiState.update { it.copy(showCatalogPicker = false) }
    }

    fun showGenrePicker(index: Int) {
        _uiState.update { state ->
            val folder = state.editingFolder ?: return@update state
            if (index !in folder.sources.indices || folder.sources[index] !is AddonCatalogCollectionSource) return@update state
            state.copy(showCatalogPicker = false, genrePickerSourceIndex = index)
        }
    }

    fun hideGenrePicker() {
        _uiState.update { it.copy(genrePickerSourceIndex = null) }
    }

    fun updateCatalogSourceGenre(index: Int, genre: String?) {
        _uiState.update { state ->
            val folder = state.editingFolder ?: return@update state
            val source = folder.sources.getOrNull(index) as? AddonCatalogCollectionSource ?: return@update state
            val catalog = state.availableCatalogs.find {
                it.addonId == source.addonId && catalogTypesMatch(it.type, source.type) && it.catalogId == source.catalogId
            } ?: return@update state
            val normalizedGenre = resolveGenreSelection(catalog, genre)
            val updatedSources = folder.sources.toMutableList()
            updatedSources[index] = source.copy(genre = normalizedGenre)
            state.copy(editingFolder = folder.copy(sources = updatedSources))
        }
    }

    fun saveFolderEdit() {
        val rawFolder = _uiState.value.editingFolder ?: return
        if (rawFolder.sources.isEmpty()) return
        clearSourceMoveState()
        val cleanedFolder = rawFolder.copy(
            title = rawFolder.title.ifBlank { string(R.string.collection_editor_untitled_folder) },
            coverImageUrl = rawFolder.coverImageUrl?.ifBlank { null },
            heroBackdropUrl = rawFolder.heroBackdropUrl?.ifBlank { null },
            heroVideoUrl = rawFolder.heroVideoUrl?.ifBlank { null },
            titleLogoUrl = rawFolder.titleLogoUrl?.ifBlank { null }
        )
        val editingFolder = cleanedFolder
        _uiState.update { state ->
            val existingIndex = state.folders.indexOfFirst { it.id == editingFolder.id }
            val newFolders = if (existingIndex >= 0) {
                state.folders.toMutableList().also { it[existingIndex] = editingFolder }
            } else {
                state.folders + editingFolder
            }
            state.copy(
                folders = newFolders,
                showFolderEditor = false,
                editingFolder = null,
                initialEditingFolder = null,
                showCatalogPicker = false,
                genrePickerSourceIndex = null,
                showEmojiPicker = false,
                movingSourceKey = null
            )
        }
    }

    fun cancelFolderEdit() {
        clearSourceMoveState()
        _uiState.update {
            it.copy(
                showFolderEditor = false,
                editingFolder = null,
                initialEditingFolder = null,
                showCatalogPicker = false,
                genrePickerSourceIndex = null,
                showEmojiPicker = false,
                movingSourceKey = null
            )
        }
    }

    fun save(onComplete: () -> Unit) {
        val state = _uiState.value
        if (state.isSaving || state.title.isBlank() || state.folders.isEmpty()) return
        clearFolderMoveState()
        _uiState.update { it.copy(movingFolderKey = null, isSaving = true) }
        viewModelScope.launch {
            var saved = false
            try {
                withContext(NonCancellable) {
                    val collection = Collection(
                        id = state.collectionId,
                        title = state.title.ifBlank { string(R.string.collection_editor_untitled_collection) },
                        backdropImageUrl = state.backdropImageUrl.ifBlank { null },
                        pinToTop = state.pinToTop,
                        focusGlowEnabled = state.focusGlowEnabled,
                        viewMode = state.viewMode,
                        showAllTab = state.showAllTab,
                        folders = state.folders
                    ).withResolvedCatalogTypes(addonRepository.getInstalledAddons().first())

                    if (state.isNew) {
                        collectionsDataStore.addCollection(collection)
                    } else {
                        collectionsDataStore.updateCollection(collection)
                    }
                    saved = true
                }
            } finally {
                _uiState.update { current ->
                    if (saved) {
                        current.copy(
                            isNew = false,
                            isSaving = false,
                            initialCollectionSnapshot = current.currentCollectionSnapshot()
                        )
                    } else {
                        current.copy(isSaving = false)
                    }
                }
            }
            if (saved) {
                onComplete()
            }
        }
    }

    private fun resolveGenreSelection(catalog: AvailableCatalog, requestedGenre: String?): String? {
        return when {
            catalog.genreOptions.isEmpty() -> null
            requestedGenre != null && catalog.genreOptions.contains(requestedGenre) -> requestedGenre
            catalog.genreRequired -> catalog.genreOptions.firstOrNull()
            else -> null
        }
    }

}

private fun CollectionFolder.normalizedForDirtyCheck(): CollectionFolder = copy(
    coverImageUrl = coverImageUrl?.ifBlank { null },
    focusGifUrl = focusGifUrl?.ifBlank { null },
    coverEmoji = coverEmoji?.ifBlank { null },
    heroBackdropUrl = heroBackdropUrl?.ifBlank { null },
    heroVideoUrl = heroVideoUrl?.ifBlank { null },
    titleLogoUrl = titleLogoUrl?.ifBlank { null }
)
