package com.example

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.example.data.remote.ThrownTvItem
import com.example.data.remote.TvQueueBridgeClient
import com.example.data.util.StreamingAppLauncher
import com.example.ui.StreamViewModel
import com.example.ui.StreamViewModelFactory
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.tv.TvBackdropCatalog
import com.example.ui.tv.TvCouchCompanionScreen
import com.example.ui.tv.TvCouchCuration
import com.example.ui.tv.TvCouchState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Dedicated Android TV / Fire TV ("Thin Couch Companion") Activity.
 * Registered under android.intent.category.LEANBACK_LAUNCHER so Google TV & Fire TV
 * launch straight into this cinema-grade 10-foot D-pad experience while phones keep MainActivity.
 */
class TvCompanionActivity : ComponentActivity() {

    private val viewModel: StreamViewModel by viewModels {
        val container = (application as StreamApp).container
        StreamViewModelFactory(application, container.mediaRepository, container.userPreferences)
    }

    private val thrownQueueState = mutableStateOf<List<ThrownTvItem>>(emptyList())
    private val localToastState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        TvBackdropCatalog.initialize(this)

        val isRealTv = StreamingAppLauncher.isTelevisionDevice(this)

        setContent {
            val allItems by viewModel.allMediaItems.collectAsState()
            val allProviders by viewModel.allProviders.collectAsState()
            val isSyncing by viewModel.isSyncingLetterboxd.collectAsState()
            val vmStatus by viewModel.statusMessage.collectAsState()
            val thrownItems by thrownQueueState
            val localToast by localToastState
            var selectedFilterId by remember { mutableStateOf(TvCouchCuration.FILTER_ALL) }

            val couchState by produceState(
                initialValue = TvCouchState(0, 0, emptyList(), emptyList()),
                allItems, allProviders, thrownItems, selectedFilterId
            ) {
                value = withContext(Dispatchers.Default) {
                    TvCouchCuration.buildCouchState(
                        allMediaItems = allItems,
                        allProviders = allProviders,
                        thrownItems = thrownItems,
                        selectedFilterId = selectedFilterId
                    )
                }
            }

            val activeBanner = localToast ?: vmStatus
            LaunchedEffect(activeBanner) {
                if (!activeBanner.isNullOrBlank()) {
                    delay(4000)
                    localToastState.value = null
                    viewModel.clearStatusMessage()
                }
            }

            // Silent background auto-sync so movies sent from Chrome or Phone appear automatically
            LaunchedEffect(Unit) {
                while (true) {
                    delay(25_000L)
                    refreshTvBridgeQueue()
                }
            }

            MyApplicationTheme(darkTheme = true) {
                TvCouchCompanionScreen(
                    couchState = couchState,
                    selectedFilterId = selectedFilterId,
                    isSyncing = isSyncing,
                    statusBanner = activeBanner,
                    onSelectFilter = { selectedFilterId = it },
                    onWatchProvider = { card, providerId ->
                        val result = StreamingAppLauncher.launchStreamingApp(
                            context = this@TvCompanionActivity,
                            providerId = providerId ?: card.primaryProviderId,
                            movieTitle = card.item.title,
                            forceTvIntent = isRealTv
                        )
                        localToastState.value = result.message
                    },
                    onWatchTrailer = { card ->
                        val result = StreamingAppLauncher.launchTrailer(
                            context = this@TvCompanionActivity,
                            movieTitle = card.item.title,
                            releaseYear = card.item.releaseYear
                        )
                        localToastState.value = result.message
                    },
                    onSyncNow = {
                        viewModel.syncLetterboxdLive(silent = false)
                        refreshTvBridgeQueue()
                    },
                    onExitTvMode = if (!isRealTv) {
                        { finish() }
                    } else null,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.triggerImmediateSync(force = false)
        refreshTvBridgeQueue()
    }

    private fun refreshTvBridgeQueue() {
        lifecycleScope.launch {
            val prefs = (application as StreamApp).container.userPreferences
            val hosts = listOfNotNull(
                prefs.meshPrimaryHost.takeIf { it.isNotBlank() },
                prefs.meshSecondaryHost.takeIf { it.isNotBlank() },
                prefs.ollamaHost.takeIf { it.isNotBlank() }
            )
            val merged = TvQueueBridgeClient.fetchMergedTvQueue(
                cloudWebhookUrl = prefs.googleSheetWebhookUrl,
                lanHosts = hosts
            )
            if (merged.isNotEmpty() || thrownQueueState.value.isNotEmpty()) {
                thrownQueueState.value = merged
            }
        }
    }
}
