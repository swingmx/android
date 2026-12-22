package com.android.swingmusic.folder.presentation.viewmodel

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import androidx.paging.map
import com.android.swingmusic.auth.domain.repository.AuthRepository
import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.core.domain.model.Folder
import com.android.swingmusic.core.domain.model.FoldersAndTracks
import com.android.swingmusic.core.domain.model.FoldersAndTracksRequest
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.folder.domain.FolderRepository
import com.android.swingmusic.folder.presentation.event.FolderUiEffect
import com.android.swingmusic.folder.presentation.event.FolderUiEvent
import com.android.swingmusic.folder.presentation.model.FolderContentItem
import com.android.swingmusic.folder.presentation.state.FoldersAndTracksState
import com.android.swingmusic.folder.presentation.state.FoldersContentPagingState
import com.android.swingmusic.player.domain.repository.PlayerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FoldersViewModel @Inject constructor(
    private val folderRepository: FolderRepository,
    private val playerRepository: PlayerRepository,
    private val authRepository: AuthRepository
) : ViewModel() {
    val homeDir: Folder = Folder(
        path = "\$home",
        name = "",
        trackCount = 0,
        folderCount = 0,
        isSym = false
    )

    private var _currentFolder: MutableState<Folder> = mutableStateOf(homeDir)
    val currentFolder: State<Folder> = _currentFolder

    private var _navPaths: MutableState<List<Folder>> =
        mutableStateOf(listOf(homeDir))
    val navPaths: State<List<Folder>> = _navPaths



    private var _foldersAndTracks: MutableState<FoldersAndTracksState> = mutableStateOf(
        FoldersAndTracksState(
            foldersAndTracks = FoldersAndTracks(
                folders = emptyList(),
                tracks = emptyList()
            ),
            isLoading = true,
            isError = false
        )
    )

    val foldersAndTracks: State<FoldersAndTracksState> = _foldersAndTracks

    private val updatedTrackFavorites = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    private var _rootDirectories: MutableState<List<String>> = mutableStateOf(emptyList())
    val rootDirectories: State<List<String>> = _rootDirectories

    private var _foldersContentPaging: MutableState<FoldersContentPagingState> =
        mutableStateOf(FoldersContentPagingState())
    val foldersContentPaging: State<FoldersContentPagingState> = _foldersContentPaging

    private val pathFlowCache =
        mutableMapOf<String, kotlinx.coroutines.flow.Flow<androidx.paging.PagingData<FolderContentItem>>>()

    private val folderScrollPositions = mutableMapOf<String, Pair<Int, Int>>()

    private val _uiEffect = Channel<FolderUiEffect>(capacity = Channel.UNLIMITED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var _preparingDownloadPath: MutableState<String?> = mutableStateOf(null)

    /** The folder whose complete track list is being fetched for a download, if any. */
    val preparingDownloadPath: State<String?> = _preparingDownloadPath

    private fun normalizeFolderPath(path: String): String = path.trimEnd('/')

    fun saveScrollPosition(path: String, index: Int, offset: Int) {
        folderScrollPositions[normalizeFolderPath(path)] = index to offset
    }

    fun getScrollPosition(path: String): Pair<Int, Int>? =
        folderScrollPositions[normalizeFolderPath(path)]

    init {
        viewModelScope.launch {
            // This VM is activity-scoped and may be created before login. Fetching without
            // credentials would cache a Pager built with a null base URL/token that keeps
            // failing after login. Skip instead: FoldersAndTracksScreen triggers the first
            // fetch once the base URL becomes available.
            if (authRepository.getAccessToken() != null && authRepository.getBaseUrl() != null) {
                getFoldersContentPaging(homeDir.path)
            }
        }
    }

    fun resetNavPathsForGotoFolder(targetPath: String) {
        _navPaths.value = buildNavigationPaths(targetPath)
    }

    fun fetchRootDirectoriesWhenReady() {
        fetchRootDirectories()
    }

    private fun fetchRootDirectories() {
        viewModelScope.launch {
            folderRepository.getRootDirectories().collectLatest { result ->
                when (result) {
                    is Resource.Success -> {
                        _rootDirectories.value = result.data?.rootDirs ?: emptyList()
                    }

                    is Resource.Error -> {
                        _rootDirectories.value = emptyList()
                    }

                    is Resource.Loading -> {}
                }
            }
        }
    }

    private fun buildNavigationPaths(targetPath: String): List<Folder> {
        val rootDirs = _rootDirectories.value

        if (targetPath == "\$home") {
            return listOf(homeDir)
        }

        if (rootDirs.isEmpty()) {
            fetchRootDirectories()

            return buildBasicNavigationFromPath(targetPath)
        }

        // Find matching root directory and remove it from target path
        // Also handle /home as equivalent to $home
        val normalizedPath = when {
            targetPath.startsWith("/home") -> targetPath.removePrefix("/home")
            else -> rootDirs.find { rootDir ->
                targetPath.startsWith(rootDir)
            }?.let { matchingRootDir ->
                targetPath.removePrefix(matchingRootDir)
            } ?: targetPath
        }

        if (normalizedPath.isEmpty() || normalizedPath == "\$home") {
            return listOf(homeDir)
        }

        val pathSegments = normalizedPath.split("/").filter { it.isNotEmpty() }
        val paths = mutableListOf<Folder>()

        paths.add(homeDir)

        // Find the original root directory that matches this target path
        val matchingRootDir = when {
            targetPath.startsWith("/home") -> "/home"
            else -> rootDirs.find { rootDir ->
                targetPath.startsWith(rootDir)
            }
        }

        var pathRootDir = matchingRootDir ?: ""
        for (segment in pathSegments) {
            pathRootDir = if (pathRootDir.isEmpty()) segment else "$pathRootDir/$segment"
            paths.add(
                Folder(
                    name = segment,
                    path = pathRootDir,
                    trackCount = 0,
                    folderCount = 0,
                    isSym = false
                )
            )
        }

        return paths
    }

    // For empty rootDir result. Also important for root dir fetch error cases.
    private fun buildBasicNavigationFromPath(targetPath: String): List<Folder> {
        val paths = mutableListOf<Folder>()
        paths.add(homeDir)

        // Extract folder name from path - take the last segment as the current folder name
        val pathSegments = targetPath.split("/").filter { it.isNotEmpty() }
        if (pathSegments.isNotEmpty()) {
            val folderName = pathSegments.last()
            paths.add(
                Folder(
                    name = folderName,
                    path = targetPath,
                    trackCount = 0,
                    folderCount = 0,
                    isSym = false
                )
            )
        }

        return paths
    }

    private fun getFoldersContentPaging(path: String, forceRefresh: Boolean = false) {
        val key = normalizeFolderPath(path)
        if (forceRefresh) {
            pathFlowCache.remove(key)
            updatedTrackFavorites.update { emptyMap() }
        }

        pathFlowCache[key]?.let { cachedFlow ->
            _foldersContentPaging.value = FoldersContentPagingState(pagingContent = cachedFlow)
            return
        }

        viewModelScope.launch {
            val newFlow = folderRepository.getPagingContent(path)
                .cachedIn(viewModelScope)
                .combine(updatedTrackFavorites) { pagingData, updatedFavorites ->
                    pagingData.map { contentItem ->
                        when (contentItem) {
                            is FolderContentItem.TrackItem -> {
                                val track = contentItem.track
                                val updatedFavorite = updatedFavorites[track.trackHash]
                                if (updatedFavorite != null) {
                                    FolderContentItem.TrackItem(track.copy(isFavorite = updatedFavorite))
                                } else {
                                    contentItem
                                }
                            }

                            is FolderContentItem.FolderItem -> contentItem
                        }
                    }
                }

            pathFlowCache[key] = newFlow
            _foldersContentPaging.value = FoldersContentPagingState(pagingContent = newFlow)
        }
    }

    fun onFolderUiEvent(event: FolderUiEvent) {
        when (event) {
            is FolderUiEvent.OnClickNavPath -> {
                if (event.folder.path != _currentFolder.value.path) {
                    _currentFolder.value = event.folder
                    getFoldersContentPaging(event.folder.path)
                }
            }

            is FolderUiEvent.OnClickFolder -> {
                _currentFolder.value = event.folder
                getFoldersContentPaging(event.folder.path)

                val normalizedEventPath = event.folder.path.trimEnd('/')
                val existingFolder = _navPaths.value.find { navFolder ->
                    navFolder.path.trimEnd('/') == normalizedEventPath
                }

                if (existingFolder != null) {
                    _currentFolder.value = existingFolder
                } else {
                    _navPaths.value = buildNavigationPaths(event.folder.path)
                    _currentFolder.value = _navPaths.value.lastOrNull() ?: event.folder
                }
            }

            is FolderUiEvent.OnBackNav -> {
                if (_navPaths.value.size > 1) {
                    val currentPathIndex = _navPaths.value.indexOf(event.folder)
                    val backPathIndex = currentPathIndex - 1
                    if (backPathIndex > -1) {
                        val backFolder = _navPaths.value[backPathIndex]
                        _currentFolder.value = backFolder
                        getFoldersContentPaging(backFolder.path)
                    }
                }
            }

            is FolderUiEvent.OnRetry -> {
                getFoldersContentPaging(_currentFolder.value.path, forceRefresh = true)
            }

            is FolderUiEvent.OnPullToRefresh -> {
                getFoldersContentPaging(event.folder.path, forceRefresh = true)
            }

            is FolderUiEvent.ToggleTrackFavorite -> {
                toggleTrackFavorite(event.trackHash, event.isFavorite)
            }

            is FolderUiEvent.OnDownloadClicked -> download(event.folder)
        }
    }

    private fun download(folder: Folder) {
        if (_preparingDownloadPath.value != null) return
        _preparingDownloadPath.value = folder.path
        viewModelScope.launch {
            val tracks = fetchAllFolderTracks { start, limit ->
                val request = FoldersAndTracksRequest(
                    folder = folder.path,
                    tracksOnly = true,
                    limit = limit,
                    start = start
                )
                val result = folderRepository.getFoldersAndTracks(request).first { it !is Resource.Loading }
                (result as? Resource.Success)?.data?.tracks
            }
            _preparingDownloadPath.value = null
            _uiEffect.trySend(
                when {
                    tracks == null -> FolderUiEffect.ShowMessage("Couldn't load this folder's tracks")
                    tracks.isEmpty() -> FolderUiEffect.ShowMessage("This folder has no tracks to download")
                    else -> FolderUiEffect.DownloadTracks(tracks, folderDownloadGroup(folder, tracks))
                }
            )
        }
    }

    private fun toggleTrackFavorite(trackHash: String, isFavorite: Boolean) {
        viewModelScope.launch {
            val originalFavoriteStatus = updatedTrackFavorites.value[trackHash]

            val newFavoriteStatus = !isFavorite
            updatedTrackFavorites.update { it + (trackHash to newFavoriteStatus) }

            val request = if (isFavorite) {
                playerRepository.removeTrackFromFavorite(trackHash)
            } else {
                playerRepository.addTrackToFavorite(trackHash)
            }

            request.collectLatest { result ->
                when (result) {
                    is Resource.Loading -> {}

                    is Resource.Success -> {
                        val serverFavoriteStatus = result.data ?: false
                        updatedTrackFavorites.update { it + (trackHash to serverFavoriteStatus) }
                    }

                    is Resource.Error -> {
                        if (originalFavoriteStatus != null) {
                            updatedTrackFavorites.update { it + (trackHash to originalFavoriteStatus) }
                        } else {
                            updatedTrackFavorites.update { it - trackHash }
                        }
                    }
                }
            }
        }
    }
}

/** The id a folder is downloaded under, the same with or without a trailing slash on its path. */
internal fun folderDownloadGroupId(path: String): String = DownloadGroup.folderId(path.trimEnd('/'))

internal fun folderDownloadGroup(folder: Folder, tracks: List<Track>) = DownloadGroup(
    id = folderDownloadGroupId(folder.path),
    kind = DownloadGroupKind.FOLDER,
    name = folder.name.ifBlank { folder.path.trimEnd('/').substringAfterLast('/') },
    image = tracks.firstOrNull()?.image.orEmpty()
)

/**
 * Every track directly in a folder, fetched a page at a time with [fetchPage], which returns null
 * when a page can't be loaded. The result is null when any page failed.
 */
internal suspend fun fetchAllFolderTracks(
    pageSize: Int = 100,
    fetchPage: suspend (start: Int, limit: Int) -> List<Track>?
): List<Track>? {
    val tracks = LinkedHashMap<String, Track>()
    var start = 0
    while (true) {
        val page = fetchPage(start, pageSize) ?: return null
        val known = tracks.size
        page.forEach { tracks.putIfAbsent(it.trackHash, it) }
        // An empty page ends the folder; a page of nothing new means the server ignored the offset
        if (page.isEmpty() || tracks.size == known) return tracks.values.toList()
        start += page.size
    }
}
