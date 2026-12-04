package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.ProxySource
import com.example.data.model.Proxy
import com.example.data.model.ProxyStatus
import com.example.data.network.ProxyChecker
import com.example.data.network.ProxyFetcher
import com.example.data.repository.ProxySourceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class ProxyDiscoveryUiState(
    val activeSourceUrl: String = ProxySource.DEFAULT_SOURCE_URL,
    val activeSourceName: String = ProxySource.DEFAULT_SOURCE_NAME,
    val isLoading: Boolean = true,
    val isCheckingAll: Boolean = false,
    val proxies: List<Proxy> = emptyList(),
    val errorMessage: String? = null,
    val loadTrigger: Long = 1L
) {
    val totalCount: Int
        get() = proxies.size

    val validCount: Int
        get() = proxies.count { it.status == ProxyStatus.VALID }

    val testedCount: Int
        get() = proxies.count { it.status != ProxyStatus.UNTESTED }

    val averageLatencyMs: Long?
        get() {
            val validLatencies = proxies.mapNotNull { proxy ->
                if (proxy.status == ProxyStatus.VALID) proxy.latencyMs else null
            }
            return if (validLatencies.isEmpty()) null else validLatencies.sum() / validLatencies.size
        }

    val sortedProxies: List<Proxy>
        get() = proxies.sortedWith(
            compareBy<Proxy>(
                { statusSortPriority(it.status) },
                { if (it.status == ProxyStatus.VALID) it.latencyMs ?: Long.MAX_VALUE else Long.MAX_VALUE }
            )
        )

    private fun statusSortPriority(status: ProxyStatus): Int = when (status) {
        ProxyStatus.VALID -> 0
        ProxyStatus.UNTESTED -> 1
        ProxyStatus.TIMEOUT -> 2
        ProxyStatus.INVALID -> 3
    }
}

class ProxyViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val repository = ProxySourceRepository(database.proxySourceDao())
    private val fetcher = ProxyFetcher()
    private val checker = ProxyChecker()

    val sources: StateFlow<List<ProxySource>> = repository.allSources
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val _uiState = MutableStateFlow(ProxyDiscoveryUiState())
    val uiState: StateFlow<ProxyDiscoveryUiState> = _uiState.asStateFlow()

    private var fetchJob: Job? = null
    private var checkAllJob: Job? = null
    private val singleCheckJobs = mutableMapOf<String, Job>()
    private var lastLoadedSignature: Pair<String, Long>? = null

    init {
        viewModelScope.launch {
            repository.ensureDefaultSourceSeeded()
        }
    }

    fun selectSource(source: ProxySource) {
        _uiState.update { state ->
            state.copy(
                activeSourceUrl = source.url,
                activeSourceName = source.name,
                loadTrigger = state.loadTrigger + 1L
            )
        }
    }

    fun selectClipboardSource() {
        _uiState.update { state ->
            state.copy(
                activeSourceUrl = ProxySource.CLIPBOARD_SOURCE_URL,
                activeSourceName = ProxySource.CLIPBOARD_SOURCE_NAME,
                loadTrigger = state.loadTrigger + 1L
            )
        }
    }

    fun retryActiveSource() {
        _uiState.update { state ->
            state.copy(loadTrigger = state.loadTrigger + 1L)
        }
    }

    fun loadActiveSourceIfNeeded(clipboardText: String? = null) {
        val current = _uiState.value
        val signature = current.activeSourceUrl to current.loadTrigger
        if (lastLoadedSignature == signature) return
        lastLoadedSignature = signature
        loadActiveSource(current.activeSourceUrl, clipboardText)
    }

    private fun loadActiveSource(sourceUrl: String, clipboardText: String?) {
        cancelAllChecks()
        fetchJob?.cancel()

        fetchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    isCheckingAll = false,
                    proxies = emptyList(),
                    errorMessage = null
                )
            }

            val result: Result<List<Proxy>> = when {
                sourceUrl == ProxySource.CLIPBOARD_SOURCE_URL -> {
                    withContext(Dispatchers.Default) {
                        runCatching {
                            fetcher.parseLines(
                                rawText = clipboardText.orEmpty(),
                                sourceUrl = sourceUrl
                            )
                        }
                    }
                }

                sourceUrl.startsWith("content://") -> {
                    fetcher.fetchFromContentUri(getApplication(), sourceUrl)
                }

                else -> {
                    fetcher.fetchFromUrl(sourceUrl)
                }
            }

            result.fold(
                onSuccess = { parsedProxies ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            proxies = parsedProxies,
                            errorMessage = if (parsedProxies.isEmpty()) {
                                "No proxies found or failed to fetch."
                            } else {
                                null
                            }
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            proxies = emptyList(),
                            errorMessage = error.message ?: "No proxies found or failed to fetch."
                        )
                    }
                }
            )
        }
    }

    fun checkSingleProxy(proxyKey: String) {
        val target = _uiState.value.proxies.firstOrNull { it.uniqueKey == proxyKey } ?: return
        if (target.isChecking) return

        singleCheckJobs[proxyKey]?.cancel()
        singleCheckJobs[proxyKey] = viewModelScope.launch {
            updateProxyByKey(proxyKey) { it.copy(isChecking = true) }

            val outcome = checker.checkProxy(target)

            updateProxyByKey(proxyKey) {
                it.copy(
                    isChecking = false,
                    status = outcome.status,
                    latencyMs = outcome.latencyMs
                )
            }
        }
    }

    fun checkAllProxies() {
        val currentProxies = _uiState.value.proxies
        if (currentProxies.isEmpty()) return

        if (_uiState.value.isCheckingAll) {
            cancelAllChecks()
            return
        }

        cancelAllChecks()
        checkAllJob = viewModelScope.launch {
            _uiState.update { it.copy(isCheckingAll = true) }
            val semaphore = Semaphore(MAX_CONCURRENT_CHECKS)

            try {
                coroutineScope {
                    currentProxies.map { proxy ->
                        async(Dispatchers.IO) {
                            semaphore.withPermit {
                                updateProxyByKey(proxy.uniqueKey) { it.copy(isChecking = true) }
                                val outcome = checker.checkProxy(proxy)
                                updateProxyByKey(proxy.uniqueKey) {
                                    it.copy(
                                        isChecking = false,
                                        status = outcome.status,
                                        latencyMs = outcome.latencyMs
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }
            } finally {
                _uiState.update { state ->
                    state.copy(
                        isCheckingAll = false,
                        proxies = state.proxies.map { proxy ->
                            if (proxy.isChecking) proxy.copy(isChecking = false) else proxy
                        }
                    )
                }
            }
        }
    }

    fun addRemoteSource(name: String, url: String) {
        viewModelScope.launch {
            repository.addSource(name = name, url = url)
        }
    }

    fun saveLocalTxtSource(uriString: String) {
        viewModelScope.launch {
            repository.addSource(
                name = ProxySource.LOCAL_TXT_SOURCE_NAME,
                url = uriString
            )
        }
    }

    fun deleteSource(source: ProxySource) {
        if (source.isDefault) return
        viewModelScope.launch {
            repository.deleteSource(source.id)
            if (_uiState.value.activeSourceUrl == source.url) {
                _uiState.update { state ->
                    state.copy(
                        activeSourceUrl = ProxySource.DEFAULT_SOURCE_URL,
                        activeSourceName = ProxySource.DEFAULT_SOURCE_NAME,
                        loadTrigger = state.loadTrigger + 1L
                    )
                }
            }
        }
    }

    private fun updateProxyByKey(proxyKey: String, transform: (Proxy) -> Proxy) {
        _uiState.update { state ->
            val updated = state.proxies.map { proxy ->
                if (proxy.uniqueKey == proxyKey) transform(proxy) else proxy
            }
            state.copy(proxies = updated)
        }
    }

    private fun cancelAllChecks() {
        checkAllJob?.cancel()
        checkAllJob = null
        singleCheckJobs.values.forEach { it.cancel() }
        singleCheckJobs.clear()
        _uiState.update { state ->
            state.copy(
                isCheckingAll = false,
                proxies = state.proxies.map { if (it.isChecking) it.copy(isChecking = false) else it }
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        fetchJob?.cancel()
        cancelAllChecks()
    }

    companion object {
        private const val MAX_CONCURRENT_CHECKS = 24
    }
}
