package com.example.ui.hub

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.ShareLocation
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.DistanceUnit
import com.example.data.model.GeoPlace
import com.example.data.model.MapProvider
import com.example.data.model.ReportStatus
import com.example.data.model.ThemePreference
import com.example.ui.NexusViewModel
import com.example.ui.UiState
import com.example.ui.auth.signOutUser
import com.example.ui.components.GlassPanel
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.TelemetryAmber
import com.example.util.TileMath

@Composable
fun HubScreen(
    viewModel: NexusViewModel,
    onOpenPlaceOnMap: (GeoPlace) -> Unit,
    onJumpToCachedRoute: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Saved & Offline", "Social & Reports", "Settings & Admin")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = 8.dp),
    ) {
        Text(
            text = "Command Hub",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )

        TabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(title, maxLines = 1) },
                )
            }
        }

        when (selectedTab) {
            0 -> SavedAndOfflineTab(viewModel, onOpenPlaceOnMap, onJumpToCachedRoute)
            1 -> SocialAndReportsTab(viewModel, onOpenPlaceOnMap)
            else -> SettingsAndAdminTab(viewModel)
        }
    }
}

@Composable
private fun SavedAndOfflineTab(
    viewModel: NexusViewModel,
    onOpenPlaceOnMap: (GeoPlace) -> Unit,
    onJumpToCachedRoute: () -> Unit,
) {
    val savedState by viewModel.savedPlacesState.collectAsStateWithLifecycle()
    val regions by viewModel.offlineRegions.collectAsStateWithLifecycle()
    val cachedTileCount by viewModel.cachedTileCount.collectAsStateWithLifecycle()
    val cachedRoutes by viewModel.cachedRoutes.collectAsStateWithLifecycle()
    val settings by viewModel.localSettings.collectAsStateWithLifecycle()
    val isDownloading by viewModel.isDownloadingRegion.collectAsStateWithLifecycle()
    var regionName by remember { mutableStateOf("Current Sector") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Offline Engine Control Panel
        item {
            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("Offline Engine", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "$cachedTileCount cached tiles • ${regions.size} regions",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Offline Mode", style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = settings.offlineModeOnly,
                                onCheckedChange = { viewModel.updatePreferences(offlineOnly = it) },
                                modifier = Modifier.testTag("offline_mode_switch"),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = regionName,
                        onValueChange = { regionName = it },
                        label = { Text("Region label for current map viewport") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { viewModel.downloadCurrentRegion(regionName) },
                        enabled = !isDownloading && !settings.offlineModeOnly,
                        modifier = Modifier.fillMaxWidth().testTag("download_region_button"),
                    ) {
                        if (isDownloading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text("Downloading XYZ Tiles...")
                        } else {
                            Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Download Current Map Region (${settings.mapProvider.displayName})")
                        }
                    }

                    Text(
                        text = "Offline-ready: Downloaded map tiles, cached POIs, saved routes, GPS & AR compass.\nRequires internet: NEXUS AI, live weather/AQI, NASA EONET, fresh OSRM routing.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (regions.isNotEmpty()) {
            item { Text("Downloaded Regions", style = MaterialTheme.typography.titleMedium) }
            items(regions, key = { it.id }) { reg ->
                GlassPanel(cornerRadius = 14.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(reg.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${reg.tileCount} tiles • ${reg.sizeBytes / 1024} KB • z${reg.zoomLevel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(onClick = { viewModel.deleteOfflineRegion(reg.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete offline region")
                        }
                    }
                }
            }
        }

        if (cachedRoutes.isNotEmpty()) {
            item { Text("Cached Offline Routes", style = MaterialTheme.typography.titleMedium) }
            items(cachedRoutes.take(5), key = { it.id }) { route ->
                GlassPanel(
                    cornerRadius = 14.dp,
                    modifier = Modifier.fillMaxWidth().clickable {
                        viewModel.loadOfflineRoute(route)
                        onJumpToCachedRoute()
                    },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(route.summary, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${route.travelMode.label} • ${TileMath.formatDistance(route.distanceMeters, settings.distanceUnit)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text("Load", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        item { Text("Cloud Saved Places", style = MaterialTheme.typography.titleLarge) }
        when (val state = savedState) {
            is UiState.Loading -> item { CircularProgressIndicator() }
            is UiState.Error -> item { Text(state.message, color = MaterialTheme.colorScheme.error) }
            is UiState.Success -> {
                if (state.data.isEmpty()) {
                    item {
                        Text(
                            "No saved places yet. Tap any place on the Map and select Save.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(state.data, key = { it.id }) { sp ->
                        GlassPanel(cornerRadius = 14.dp, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            onOpenPlaceOnMap(
                                                GeoPlace(sp.id, sp.name, sp.category, sp.address, sp.latitude, sp.longitude)
                                            )
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(Icons.Default.Bookmark, contentDescription = null, tint = SignalEmerald)
                                    Column {
                                        Text(sp.name, style = MaterialTheme.typography.titleMedium)
                                        Text("${sp.collectionName} • ${sp.address}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                }
                                IconButton(onClick = { viewModel.deleteSavedPlace(sp.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete saved place")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SocialAndReportsTab(
    viewModel: NexusViewModel,
    onOpenPlaceOnMap: (GeoPlace) -> Unit,
) {
    val sharesState by viewModel.shareSessionsState.collectAsStateWithLifecycle()
    val reportsState by viewModel.communityReportsState.collectAsStateWithLifecycle()
    val friendSession by viewModel.friendShareSession.collectAsStateWithLifecycle()
    var shareLabel by remember { mutableStateOf("Live Expedition") }
    var lookupCode by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.ShareLocation, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("User-Controlled Location Sharing", style = MaterialTheme.typography.titleLarge)
                    }
                    Text(
                        "Share your current coordinate temporarily. No background tracking; stop any session instantly.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = shareLabel,
                        onValueChange = { shareLabel = it },
                        label = { Text("Session label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { viewModel.startLocationShare(shareLabel, 60) },
                        modifier = Modifier.fillMaxWidth().testTag("start_share_button"),
                    ) {
                        Text("Start 60-Min Share Session")
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = lookupCode,
                            onValueChange = { lookupCode = it },
                            label = { Text("Enter Friend Share ID") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = { viewModel.lookupFriendShare(lookupCode) },
                            enabled = lookupCode.isNotBlank(),
                        ) {
                            Text("Locate")
                        }
                    }

                    friendSession?.let { fs ->
                        GlassPanel(cornerRadius = 12.dp, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${fs.ownerName}: ${fs.label}", style = MaterialTheme.typography.titleMedium)
                                    Text(TileMath.formatCoords(fs.latitude, fs.longitude), style = MaterialTheme.typography.labelSmall, color = SignalEmerald)
                                }
                                Button(onClick = {
                                    onOpenPlaceOnMap(GeoPlace(fs.id, "${fs.ownerName} (${fs.label})", "Shared Location", TileMath.formatCoords(fs.latitude, fs.longitude), fs.latitude, fs.longitude))
                                }) {
                                    Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("View")
                                }
                            }
                        }
                    }
                }
            }
        }

        when (val s = sharesState) {
            is UiState.Success -> {
                if (s.data.isNotEmpty()) {
                    item { Text("Your Share Sessions", style = MaterialTheme.typography.titleMedium) }
                    items(s.data, key = { it.id }) { sess ->
                        GlassPanel(cornerRadius = 14.dp, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sess.label, style = MaterialTheme.typography.titleMedium)
                                    Text("ID: ${sess.id}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    TelemetryPill(
                                        label = if (sess.active) "ACTIVE" else "STOPPED",
                                        isOnline = sess.active,
                                        accentColor = if (sess.active) SignalEmerald else TelemetryAmber,
                                    )
                                }
                                if (sess.active) {
                                    OutlinedButton(onClick = { viewModel.stopLocationShare(sess.id) }) {
                                        Text("Stop")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            is UiState.Error -> item { Text(s.message, color = MaterialTheme.colorScheme.error) }
            is UiState.Loading -> {}
        }

        item { Text("Community Reports & Place Reviews", style = MaterialTheme.typography.titleLarge) }
        when (val r = reportsState) {
            is UiState.Loading -> item { CircularProgressIndicator() }
            is UiState.Error -> item { Text(r.message, color = MaterialTheme.colorScheme.error) }
            is UiState.Success -> {
                if (r.data.isEmpty()) {
                    item {
                        Text(
                            "No community reports yet. Select any place on the Map and tap Report.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(r.data, key = { it.id }) { rep ->
                        GlassPanel(cornerRadius = 14.dp, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(rep.placeName, style = MaterialTheme.typography.titleMedium)
                                    TelemetryPill(label = rep.status, isOnline = rep.status == "VERIFIED")
                                }
                                Text(
                                    "${rep.reportType} • ${if (rep.rating > 0) "${rep.rating}★ • " else ""}by ${rep.authorName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(rep.comment, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsAndAdminTab(viewModel: NexusViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val settings by viewModel.localSettings.collectAsStateWithLifecycle()
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val apiMetrics by viewModel.apiMetrics.collectAsStateWithLifecycle()
    val reportsState by viewModel.communityReportsState.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(profile?.displayName ?: "Explorer Account", style = MaterialTheme.typography.titleLarge)
                    if (!profile?.email.isNullOrBlank()) {
                        Text(profile!!.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    Text("Theme Mode", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemePreference.entries.forEach { t ->
                            FilterChip(
                                selected = settings.themePreference == t,
                                onClick = { viewModel.updatePreferences(theme = t) },
                                label = { Text(t.name) },
                            )
                        }
                    }

                    Text("Distance Units", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DistanceUnit.entries.forEach { u ->
                            FilterChip(
                                selected = settings.distanceUnit == u,
                                onClick = { viewModel.updatePreferences(unit = u) },
                                label = { Text(u.label.uppercase()) },
                            )
                        }
                    }

                    Text("Default Map Provider", style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MapProvider.entries.forEach { p ->
                            FilterChip(
                                selected = settings.mapProvider == p,
                                onClick = { viewModel.updatePreferences(provider = p) },
                                label = { Text(p.displayName) },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("AI Memory (Saved Places Context)", style = MaterialTheme.typography.bodyLarge)
                            Text("Allow NEXUS AI to recall your saved places", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = profile?.aiMemoryEnabled ?: true,
                            onCheckedChange = { viewModel.updatePreferences(aiMemory = it) },
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { signOutUser(credentialManager, scope) },
                            modifier = Modifier.weight(1f).testTag("sign_out_button"),
                        ) {
                            Text("Sign Out")
                        }
                        OutlinedButton(
                            onClick = { confirmDelete = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Delete Account")
                        }
                    }
                }
            }
        }

        // Live API Telemetry Monitor (Real Runtime Metrics)
        item {
            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Live API Health & Telemetry", style = MaterialTheme.typography.titleLarge)
                    }
                    if (apiMetrics.isEmpty()) {
                        Text(
                            "No external API requests executed yet in this session.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        apiMetrics.values.forEach { metric ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(metric.serviceName, style = MaterialTheme.typography.titleMedium)
                                    Text("OK: ${metric.successCount} • Err: ${metric.errorCount}", style = MaterialTheme.typography.labelSmall)
                                }
                                TelemetryPill(
                                    label = metric.lastStatus,
                                    isOnline = metric.lastStatus.startsWith("OK"),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Admin Moderation & Provider Controls
        if (isAdmin) {
            item {
                GlassPanel(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Admin Console (Role Verified)", style = MaterialTheme.typography.titleLarge, color = SignalEmerald)
                        Button(
                            onClick = {
                                viewModel.updateSystemConfig(
                                    defaultProvider = settings.mapProvider,
                                    satelliteEnabled = true,
                                    arEnabled = true,
                                    aiEnabled = true,
                                    notice = "All geographic pipelines operational",
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Publish Global Provider Config")
                        }
                        val reports = (reportsState as? UiState.Success)?.data.orEmpty().filter { it.status == ReportStatus.OPEN.name }
                        if (reports.isNotEmpty()) {
                            Text("Pending Report Moderation", style = MaterialTheme.typography.titleMedium)
                            reports.take(5).forEach { rep ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("${rep.placeName}: ${rep.comment}", modifier = Modifier.weight(1f), maxLines = 1)
                                    IconButton(onClick = { viewModel.moderateReport(rep.id, ReportStatus.VERIFIED) }) {
                                        Icon(Icons.Default.Verified, contentDescription = "Verify report", tint = SignalEmerald)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete Account & Cloud Data?") },
            text = { Text("This permanently deletes your Firestore profile and saved places. Offline tile caches stay on device until uninstalled.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        viewModel.deleteAccount {
                            signOutUser(credentialManager, scope)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }
}
