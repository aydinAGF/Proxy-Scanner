package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Source
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.ProxySource
import com.example.data.model.Proxy
import com.example.data.model.ProxyStatus
import com.example.data.model.ProxyType
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScoutTheme
import com.example.ui.viewmodel.ProxyDiscoveryUiState
import com.example.ui.viewmodel.ProxyViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProxyListScreen(
    viewModel: ProxyViewModel,
    onNavigateToSources: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    LaunchedEffect(uiState.activeSourceUrl, uiState.loadTrigger) {
        val clipboardText = if (uiState.activeSourceUrl == ProxySource.CLIPBOARD_SOURCE_URL) {
            clipboardManager.getText()?.text
        } else {
            null
        }
        viewModel.loadActiveSourceIfNeeded(clipboardText)
    }

    val primaryGlowColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(primaryGlowColor, Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.06f),
                        radius = size.width * 0.72f
                    ),
                    radius = size.width * 0.72f,
                    center = Offset(size.width * 0.85f, size.height * 0.06f)
                )
            },
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onBackground
                ),
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.brand_title),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        ActiveSourceChip(
                            sourceName = uiState.activeSourceName,
                            onClick = onNavigateToSources
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.checkAllProxies() },
                        enabled = !uiState.isLoading && uiState.proxies.isNotEmpty(),
                        modifier = Modifier.testTag("check_all_button")
                    ) {
                        val isChecking = uiState.isCheckingAll
                        Icon(
                            imageVector = if (isChecking) Icons.Rounded.StopCircle else Icons.Rounded.NetworkCheck,
                            contentDescription = stringResource(
                                if (isChecking) R.string.action_stop_checks else R.string.action_check_all
                            ),
                            tint = if (isChecking) {
                                ScoutTheme.statusColors.valid
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    }
                    IconButton(
                        onClick = { viewModel.selectClipboardSource() },
                        modifier = Modifier.testTag("clipboard_scan_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = stringResource(R.string.action_scan_clipboard)
                        )
                    }
                    IconButton(
                        onClick = onNavigateToSources,
                        modifier = Modifier.testTag("manage_sources_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Source,
                            contentDescription = stringResource(R.string.action_manage_sources)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
            ) {
                SummaryHeaderRow(
                    uiState = uiState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                )

                AnimatedVisibility(
                    visible = uiState.isCheckingAll && uiState.totalCount > 0,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    val progress = (uiState.testedCount.toFloat() / uiState.totalCount.coerceAtLeast(1))
                        .coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 12.dp)
                            .height(4.dp)
                            .clip(CircleShape),
                        color = ScoutTheme.statusColors.valid,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round
                    )
                }

                when {
                    uiState.isLoading -> {
                        LoadingState(
                            modifier = Modifier
                                .fillMaxSize()
                                .weight(1f)
                        )
                    }

                    uiState.proxies.isEmpty() -> {
                        EmptyOrErrorState(
                            onRetry = { viewModel.retryActiveSource() },
                            modifier = Modifier
                                .fillMaxSize()
                                .weight(1f)
                        )
                    }

                    else -> {
                        val sortedProxies = remember(uiState.proxies) { uiState.sortedProxies }
                        ProxyListContainer(
                            proxies = sortedProxies,
                            onProxyClick = { proxy -> viewModel.checkSingleProxy(proxy.uniqueKey) },
                            onCopyProxy = { proxy ->
                                clipboardManager.setText(AnnotatedString(proxy.shareableUri()))
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.copied_to_clipboard_toast),
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onOpenTelegram = { proxy ->
                                try {
                                    val intent = Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse(proxy.shareableUri())
                                    )
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.telegram_not_installed_toast),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveSourceChip(
    sourceName: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.testTag("active_source_chip")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(ScoutTheme.statusColors.valid)
            )
            Text(
                text = sourceName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SummaryHeaderRow(
    uiState: ProxyDiscoveryUiState,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Card 1: Found Proxies
        Surface(
            modifier = Modifier
                .weight(1f)
                .testTag("found_proxies_card"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.summary_found_proxies),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = uiState.totalCount.toString(),
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (uiState.proxies.isEmpty()) {
                        "MTProto · SOCKS5 · HTTP"
                    } else {
                        val mtCount = uiState.proxies.count { it.type == ProxyType.MTPROTO }
                        val s5Count = uiState.proxies.count { it.type == ProxyType.SOCKS5 }
                        val httpCount = uiState.proxies.count { it.type == ProxyType.HTTP }
                        "MT:$mtCount  S5:$s5Count  HP:$httpCount"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Card 2: Tested & Latency (outlined with 2.dp primary-tinted border)
        Surface(
            modifier = Modifier
                .weight(1f)
                .testTag("tested_latency_card"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.summary_tested_latency),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = uiState.validCount.toString(),
                        style = MaterialTheme.typography.displaySmall,
                        color = if (uiState.validCount > 0) {
                            ScoutTheme.statusColors.valid
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                    Text(
                        text = stringResource(R.string.summary_valid_count_format, uiState.validCount)
                            .substringAfter(" "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                val avgLatency = uiState.averageLatencyMs
                Text(
                    text = if (avgLatency != null) {
                        stringResource(R.string.summary_avg_latency_format, avgLatency)
                    } else {
                        stringResource(R.string.summary_avg_latency_placeholder)
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    ),
                    color = if (avgLatency != null) {
                        ScoutTheme.statusColors.valid
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ProxyListContainer(
    proxies: List<Proxy>,
    onProxyClick: (Proxy) -> Unit,
    onCopyProxy: (Proxy) -> Unit,
    onOpenTelegram: (Proxy) -> Unit,
    modifier: Modifier = Modifier
) {
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.proxy_list_header),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.proxy_tap_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("proxy_list"),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = 2.dp,
                    bottom = 20.dp + navBottomPadding
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    items = proxies,
                    key = { it.uniqueKey }
                ) { proxy ->
                    ProxyItemRow(
                        proxy = proxy,
                        onClick = { onProxyClick(proxy) },
                        onCopy = { onCopyProxy(proxy) },
                        onOpenTelegram = { onOpenTelegram(proxy) },
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }
}

@Composable
private fun ProxyItemRow(
    proxy: Proxy,
    onClick: () -> Unit,
    onCopy: () -> Unit,
    onOpenTelegram: () -> Unit,
    modifier: Modifier = Modifier
) {
    val statusColors = ScoutTheme.statusColors
    val borderColor = when (proxy.status) {
        ProxyStatus.VALID -> statusColors.valid.copy(alpha = 0.35f)
        ProxyStatus.INVALID, ProxyStatus.TIMEOUT -> MaterialTheme.colorScheme.error.copy(alpha = 0.28f)
        ProxyStatus.UNTESTED -> MaterialTheme.colorScheme.outline
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("proxy_item_row"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProxyStatusIndicator(proxy = proxy)

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = proxy.displayPrimaryLine(),
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val metaText = when (proxy.type) {
                        ProxyType.MTPROTO -> {
                            val secretPreview = proxy.shortSecretPreview()
                            if (secretPreview != null) {
                                stringResource(R.string.proxy_secret_prefix, secretPreview)
                            } else {
                                stringResource(R.string.proxy_secret_none)
                            }
                        }

                        ProxyType.SOCKS5, ProxyType.HTTP -> {
                            if (proxy.hasAuth) {
                                stringResource(R.string.proxy_auth_yes, proxy.type.name)
                            } else {
                                stringResource(R.string.proxy_auth_no, proxy.type.name)
                            }
                        }
                    }

                    Text(
                        text = metaText,
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    val latency = proxy.latencyMs
                    if (proxy.status == ProxyStatus.VALID && latency != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(statusColors.validContainer)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.proxy_latency_ms, latency),
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                                color = statusColors.valid
                            )
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.testTag("copy_proxy_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.action_copy_url),
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (proxy.supportsTelegramLaunch) {
                    IconButton(
                        onClick = onOpenTelegram,
                        modifier = Modifier.testTag("open_telegram_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(R.string.action_open_telegram),
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProxyStatusIndicator(proxy: Proxy) {
    val statusColors = ScoutTheme.statusColors
    val description = when {
        proxy.isChecking -> stringResource(R.string.status_checking)
        proxy.status == ProxyStatus.VALID -> stringResource(R.string.status_valid)
        proxy.status == ProxyStatus.TIMEOUT -> stringResource(R.string.status_timeout)
        proxy.status == ProxyStatus.INVALID -> stringResource(R.string.status_invalid)
        else -> stringResource(R.string.status_untested)
    }

    val containerColor = when {
        proxy.isChecking -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        proxy.status == ProxyStatus.VALID -> statusColors.validContainer
        proxy.status == ProxyStatus.INVALID || proxy.status == ProxyStatus.TIMEOUT ->
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    }

    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(containerColor)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline,
                shape = CircleShape
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        if (proxy.isChecking) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            val (icon, tint) = when (proxy.status) {
                ProxyStatus.VALID -> Icons.Rounded.CheckCircle to statusColors.valid
                ProxyStatus.TIMEOUT -> Icons.Rounded.TimerOff to MaterialTheme.colorScheme.error
                ProxyStatus.INVALID -> Icons.Rounded.Cancel to MaterialTheme.colorScheme.error
                ProxyStatus.UNTESTED -> Icons.Rounded.Radar to MaterialTheme.colorScheme.primary
            }
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun LoadingState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 3.dp
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.loading_proxies_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EmptyOrErrorState(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.widthIn(max = 380.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Text(
                    text = stringResource(R.string.empty_proxies_message),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = stringResource(R.string.empty_proxies_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = onRetry,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("retry_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.action_retry))
                }
            }
        }
    }
}
