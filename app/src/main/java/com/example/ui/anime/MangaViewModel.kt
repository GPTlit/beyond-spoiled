package com.example.ui.anime

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.manga.MangaChapterPages
import com.example.data.manga.MangaChapterSummary
import com.example.data.manga.MangaDetail
import com.example.data.manga.MangaFilterOption
import com.example.data.manga.MangaMetaData
import com.example.data.manga.MangaReadingMode
import com.example.data.manga.MangaRepository
import com.example.data.manga.MangaSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface MangaUiState<out T> {
    data object Idle : MangaUiState<Nothing>
    data object Loading : MangaUiState<Nothing>
    data class Success<T>(val data: T) : MangaUiState<T>
    data class Error(val message: String) : MangaUiState<Nothing>
}

class MangaViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: MangaRepository = MangaRepository(application)
) : AndroidViewModel(application) {

    private val _mangaList = MutableStateFlow<List<MangaSummary>>(emptyList())
    val mangaList: StateFlow<List<MangaSummary>> = _mangaList.asStateFlow()

    private val _metaData = MutableStateFlow(defaultMetaData())
    val metaData: StateFlow<MangaMetaData> = _metaData.asStateFlow()

    private val _isLoadingList = MutableStateFlow(false)
    val isLoadingList: StateFlow<Boolean> = _isLoadingList.asStateFlow()

    private val _isLoadingMore = MutableStateFlow(false)
    val isLoadingMore: StateFlow<Boolean> = _isLoadingMore.asStateFlow()

    private val _listError = MutableStateFlow<String?>(null)
    val listError: StateFlow<String?> = _listError.asStateFlow()

    private val _sourceLabel = MutableStateFlow("mangahook-api")
    val sourceLabel: StateFlow<String> = _sourceLabel.asStateFlow()

    private val _apiBaseUrl = MutableStateFlow(repository.getBaseUrl())
    val apiBaseUrl: StateFlow<String> = _apiBaseUrl.asStateFlow()

    private val _currentPage = MutableStateFlow(1)
    val currentPage: StateFlow<Int> = _currentPage.asStateFlow()

    private val _totalPages = MutableStateFlow(1)
    val totalPages: StateFlow<Int> = _totalPages.asStateFlow()

    private val _selectedCatalogTab = MutableStateFlow(0)
    val selectedCatalogTab: StateFlow<Int> = _selectedCatalogTab.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedType = MutableStateFlow("newest")
    val selectedType: StateFlow<String> = _selectedType.asStateFlow()

    private val _selectedState = MutableStateFlow("all")
    val selectedState: StateFlow<String> = _selectedState.asStateFlow()

    private val _selectedCategory = MutableStateFlow("all")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    private val _selectedSummary = MutableStateFlow<MangaSummary?>(null)
    val selectedSummary: StateFlow<MangaSummary?> = _selectedSummary.asStateFlow()

    private val _detailState = MutableStateFlow<MangaUiState<MangaDetail>>(MangaUiState.Idle)
    val detailState: StateFlow<MangaUiState<MangaDetail>> = _detailState.asStateFlow()

    private val _readerState = MutableStateFlow<MangaUiState<MangaChapterPages>>(MangaUiState.Idle)
    val readerState: StateFlow<MangaUiState<MangaChapterPages>> = _readerState.asStateFlow()

    private val _activeChapterId = MutableStateFlow<String?>(null)
    val activeChapterId: StateFlow<String?> = _activeChapterId.asStateFlow()

    private val _readingMode = MutableStateFlow(repository.getReadingMode())
    val readingMode: StateFlow<MangaReadingMode> = _readingMode.asStateFlow()

    private val _lastReadChapterId = MutableStateFlow<String?>(null)
    val lastReadChapterId: StateFlow<String?> = _lastReadChapterId.asStateFlow()

    private val safeCoroutineHandler = CoroutineExceptionHandler { _, _ -> }

    private var listJob: Job? = null
    private var detailJob: Job? = null
    private var readerJob: Job? = null

    fun selectCatalogTab(tabIndex: Int) {
        _selectedCatalogTab.value = tabIndex.coerceIn(0, 1)
    }

    fun ensureCatalogLoaded() {
        if (_mangaList.value.isEmpty() && !_isLoadingList.value) {
            refreshCatalog()
        }
    }

    fun refreshCatalog() {
        loadCatalogPage(page = 1, append = false)
    }

    fun loadNextPage() {
        if (_isLoadingList.value || _isLoadingMore.value) return
        if (_currentPage.value >= _totalPages.value) return
        loadCatalogPage(page = _currentPage.value + 1, append = true)
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
        if (query.isBlank()) {
            loadCatalogPage(page = 1, append = false)
        }
    }

    fun submitSearch(query: String = _searchQuery.value) {
        _searchQuery.value = query
        loadCatalogPage(page = 1, append = false)
    }

    fun selectTypeFilter(typeId: String) {
        _selectedType.value = typeId
        _searchQuery.value = ""
        loadCatalogPage(page = 1, append = false)
    }

    fun selectStateFilter(stateId: String) {
        _selectedState.value = stateId
        _searchQuery.value = ""
        loadCatalogPage(page = 1, append = false)
    }

    fun selectCategoryFilter(categoryId: String) {
        _selectedCategory.value = categoryId
        _searchQuery.value = ""
        loadCatalogPage(page = 1, append = false)
    }

    fun updateApiBaseUrl(newUrl: String) {
        val clean = repository.setBaseUrl(newUrl)
        _apiBaseUrl.value = clean
        refreshCatalog()
    }

    fun resetApiBaseUrl() {
        val clean = repository.setBaseUrl(MangaRepository.DEFAULT_MANGAHOOK_URL)
        _apiBaseUrl.value = clean
        refreshCatalog()
    }

    private fun loadCatalogPage(page: Int, append: Boolean) {
        listJob?.cancel()
        listJob = viewModelScope.launch(safeCoroutineHandler) {
            if (append) {
                _isLoadingMore.value = true
            } else {
                _isLoadingList.value = true
                _listError.value = null
            }

            try {
                val query = _searchQuery.value.trim()
                val result = if (query.isNotBlank()) {
                    repository.searchManga(query = query, page = page)
                } else {
                    repository.fetchMangaList(
                        type = _selectedType.value,
                        state = _selectedState.value,
                        category = _selectedCategory.value,
                        page = page
                    )
                }

                result.fold(
                    onSuccess = { payload ->
                        val merged = if (append) {
                            (_mangaList.value + payload.items).distinctBy { it.id }
                        } else {
                            payload.items
                        }
                        _mangaList.value = merged
                        if (payload.metaData.categories.isNotEmpty() || payload.metaData.types.isNotEmpty()) {
                            _metaData.value = payload.metaData
                        }
                        _currentPage.value = payload.page
                        _totalPages.value = payload.metaData.totalPages.coerceAtLeast(1)
                        _sourceLabel.value = payload.sourceLabel
                        _listError.value = null
                    },
                    onFailure = { error ->
                        if (!append) {
                            _listError.value = error.message ?: "Unable to load catalog."
                        }
                    }
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (!append) {
                    _listError.value = t.message ?: "Unable to load catalog."
                }
            } finally {
                _isLoadingList.value = false
                _isLoadingMore.value = false
            }
        }
    }

    fun openManga(summary: MangaSummary) {
        _selectedSummary.value = summary
        _lastReadChapterId.value = repository.getLastReadChapter(summary.id)?.first
        _detailState.value = MangaUiState.Loading
        detailJob?.cancel()
        detailJob = viewModelScope.launch(safeCoroutineHandler) {
            try {
                repository.fetchMangaDetail(summary.id).fold(
                    onSuccess = { detail ->
                        _detailState.value = MangaUiState.Success(detail)
                    },
                    onFailure = { err ->
                        _detailState.value = MangaUiState.Error(err.message ?: "Failed to load chapters.")
                    }
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _detailState.value = MangaUiState.Error(t.message ?: "Failed to load chapters.")
            }
        }
    }

    fun retryMangaDetail() {
        val summary = _selectedSummary.value ?: return
        openManga(summary)
    }

    fun dismissDetail() {
        detailJob?.cancel()
        _selectedSummary.value = null
        _detailState.value = MangaUiState.Idle
    }

    fun openChapter(chapter: MangaChapterSummary) {
        val summary = _selectedSummary.value ?: return
        val detail = (_detailState.value as? MangaUiState.Success)?.data
        val mangaTitle = detail?.title ?: summary.title
        _activeChapterId.value = chapter.id
        _lastReadChapterId.value = chapter.id
        repository.saveLastReadChapter(summary.id, chapter.id, chapter.name)
        _readerState.value = MangaUiState.Loading

        readerJob?.cancel()
        readerJob = viewModelScope.launch(safeCoroutineHandler) {
            try {
                repository.fetchChapterPages(summary.id, chapter.id).fold(
                    onSuccess = { pages ->
                        val hydrated = pages.copy(
                            title = pages.title.ifBlank { mangaTitle },
                            chapterTitle = pages.chapterTitle.ifBlank { chapter.name },
                            chapterListIds = pages.chapterListIds.ifEmpty { detail?.chapters.orEmpty() }
                        )
                        _readerState.value = MangaUiState.Success(hydrated)
                    },
                    onFailure = { err ->
                        _readerState.value = MangaUiState.Error(err.message ?: "Failed to load chapter pages.")
                    }
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _readerState.value = MangaUiState.Error(t.message ?: "Failed to load chapter pages.")
            }
        }
    }

    fun retryActiveChapter() {
        val chId = _activeChapterId.value ?: return
        val chapters = availableChaptersForReader()
        val target = chapters.firstOrNull { it.id == chId } ?: MangaChapterSummary(id = chId, name = chId)
        openChapter(target)
    }

    fun availableChaptersForReader(): List<MangaChapterSummary> {
        val readerChapters = (_readerState.value as? MangaUiState.Success)?.data?.chapterListIds.orEmpty()
        val detailChapters = (_detailState.value as? MangaUiState.Success)?.data?.chapters.orEmpty()
        return readerChapters.ifEmpty { detailChapters }
    }

    /**
     * Chapter lists from mangahook-api are normally ordered newest-first (`[Ch 139, Ch 138, ..., Ch 1]`).
     * Passing `+1` moves to the chronologically next chapter (smaller index), `-1` moves to previous (larger index).
     */
    fun openAdjacentChapter(chronologicalDelta: Int) {
        val chapters = availableChaptersForReader()
        val currentId = _activeChapterId.value ?: return
        val idx = chapters.indexOfFirst { it.id == currentId }
        if (idx < 0) return
        val nextIndex = idx - chronologicalDelta
        if (nextIndex in chapters.indices) {
            openChapter(chapters[nextIndex])
        }
    }

    fun dismissReader() {
        readerJob?.cancel()
        _activeChapterId.value = null
        _readerState.value = MangaUiState.Idle
    }

    fun setReadingMode(mode: MangaReadingMode) {
        _readingMode.value = mode
        repository.setReadingMode(mode)
    }

    fun cycleReadingMode() {
        val modes = MangaReadingMode.entries
        val next = modes[(modes.indexOf(_readingMode.value) + 1) % modes.size]
        setReadingMode(next)
    }

    companion object {
        private fun defaultMetaData() = MangaMetaData(
            totalStories = 0,
            totalPages = 1,
            types = listOf(
                MangaFilterOption("newest", "Newest"),
                MangaFilterOption("topview", "Popular"),
                MangaFilterOption("latest", "Latest")
            ),
            states = listOf(
                MangaFilterOption("all", "All"),
                MangaFilterOption("Ongoing", "Ongoing"),
                MangaFilterOption("Completed", "Completed")
            ),
            categories = listOf(
                MangaFilterOption("all", "All"),
                MangaFilterOption("Manhwa", "Manhwa"),
                MangaFilterOption("Action", "Action"),
                MangaFilterOption("Fantasy", "Fantasy"),
                MangaFilterOption("Comedy", "Comedy"),
                MangaFilterOption("Drama", "Drama"),
                MangaFilterOption("Sci-fi", "Sci-Fi"),
                MangaFilterOption("Adventure", "Adventure"),
                MangaFilterOption("Romance", "Romance")
            )
        )
    }
}
