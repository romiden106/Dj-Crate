package com.crate.liquidglass

import android.media.MediaPlayer
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.crate.liquidglass.data.*
import com.crate.liquidglass.download.PhoneDownloader
import com.crate.liquidglass.network.CrateApiClient
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val TextPrimary = Color(0xFFF8FAFC)
private val TextSecondary = Color(0xFF94A3B8)
private val MintAccent = Color(0xFF6EE7B7)
private val VioletAccent = Color(0xFFA855F7)
private val CardBg = Color(0xCC111624)
private val CardBorder = Color(0x2AFFFFFF)

class MainActivity : ComponentActivity() {
    private var mediaPlayer: MediaPlayer? = null

    override fun onDestroy() {
        super.onDestroy()
        try { mediaPlayer?.release() } catch (_: Exception) {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val db = CrateDbHelper(this)
        val prefs = PrefsStore(this)

        setContent {
            val scope = rememberCoroutineScope()
            val ctx = LocalContext.current

            var activeTab by remember { mutableIntStateOf(0) }
            var winUrl by remember { mutableStateOf(prefs.windowsUrl) }
            var macUrl by remember { mutableStateOf(prefs.macUrl) }
            var winOnline by remember { mutableStateOf(false) }
            var macOnline by remember { mutableStateOf(false) }
            var manualMode by remember { mutableStateOf(prefs.manualReviewMode) }
            var syncStatusText by remember { mutableStateOf("Searching LAN...") }

            var beams by remember { mutableStateOf(db.getAllBeams()) }
            var ideas by remember { mutableStateOf(db.getAllIdeas()) }
            var downloads by remember { mutableStateOf(db.getAllLocalDownloads()) }
            val ytStatus by CrateApp.ytDlpStatus.collectAsState()

            var nowPlayingTitle by remember { mutableStateOf("") }
            var isPlaying by remember { mutableStateOf(false) }

            fun refreshAll() {
                beams = db.getAllBeams()
                ideas = db.getAllIdeas()
                downloads = db.getAllLocalDownloads()
            }

            fun playLocalFile(title: String, path: String) {
                try {
                    mediaPlayer?.release()
                    mediaPlayer = MediaPlayer().apply {
                        setDataSource(path)
                        prepare()
                        start()
                        setOnCompletionListener { isPlaying = false }
                    }
                    nowPlayingTitle = title
                    isPlaying = true
                } catch (e: Exception) {
                    Toast.makeText(ctx, "Cannot play: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }

            LaunchedEffect(Unit) {
                var discoveredOnce = false
                while (true) {
                    var wUp = CrateApiClient.pingHost(winUrl)
                    var mUp = CrateApiClient.pingHost(macUrl)

                    if ((!wUp || !mUp) && !discoveredOnce) {
                        discoveredOnce = true
                        val found = CrateApiClient.autoDiscoverHosts()
                        if (!wUp && found["windows"] != null) {
                            winUrl = found["windows"]!!
                            prefs.windowsUrl = winUrl
                            wUp = true
                        }
                        if (!mUp && found["mac"] != null) {
                            macUrl = found["mac"]!!
                            prefs.macUrl = macUrl
                            mUp = true
                        }
                    }

                    winOnline = wUp
                    macOnline = mUp

                    var syncedAny = false
                    if (wUp) {
                        val (ok, _) = CrateApiClient.syncIdeasTwoWay(winUrl, db)
                        if (ok) syncedAny = true
                    }
                    if (mUp) {
                        val (ok, _) = CrateApiClient.syncIdeasTwoWay(macUrl, db)
                        if (ok) syncedAny = true
                    }
                    syncStatusText = when {
                        syncedAny -> "Synced Live"
                        wUp || mUp -> "Connected (Apply Desktop v6.3 Patch for Ideas Sync)"
                        else -> "Offline Mode"
                    }

                    if (!manualMode && (wUp || mUp)) {
                        val pending = db.getAllBeams().filter { it.status == "pending" }
                        for (b in pending) {
                            var sent = false
                            if ((b.target == "WINDOWS" || b.target == "BOTH") && wUp) {
                                if (CrateApiClient.beamLink(winUrl, b.url, b.note, b.action)) sent = true
                            }
                            if ((b.target == "MAC" || b.target == "BOTH") && mUp) {
                                if (CrateApiClient.beamLink(macUrl, b.url, b.note, b.action)) sent = true
                            }
                            if (sent) db.updateBeamStatus(b.id, "sent")
                        }
                    }
                    refreshAll()
                    delay(4000)
                }
            }

            val bgBrush = Brush.verticalGradient(listOf(Color(0xFF0C1322), Color(0xFF06080F)))
            val scheme = darkColorScheme(
                primary = MintAccent,
                secondary = VioletAccent,
                background = Color(0xFF06080F),
                surface = Color(0xFF111624),
                onPrimary = Color(0xFF04130C),
                onBackground = TextPrimary,
                onSurface = TextPrimary,
                onSurfaceVariant = TextSecondary
            )

            MaterialTheme(colorScheme = scheme) {
                Scaffold(
                    containerColor = Color.Transparent,
                    topBar = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xEE080C15))
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(MintAccent))
                                    Text("CRATE", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = TextPrimary)
                                    Text("v2", fontSize = 11.5.sp, color = MintAccent, fontWeight = FontWeight.SemiBold)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StatusPill("WIN", winOnline)
                                    StatusPill("MAC", macOnline)
                                }
                            }
                        }
                    },
                    bottomBar = {
                        Column(
                            modifier = Modifier
                                .background(Color(0xF2090D17))
                                .navigationBarsPadding()
                        ) {
                            if (nowPlayingTitle.isNotBlank()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFF151C2E))
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "♪ $nowPlayingTitle",
                                        color = MintAccent,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = {
                                        mediaPlayer?.let {
                                            if (it.isPlaying) { it.pause(); isPlaying = false }
                                            else { it.start(); isPlaying = true }
                                        }
                                    }) {
                                        Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = TextPrimary)
                                    }
                                    IconButton(onClick = {
                                        mediaPlayer?.stop()
                                        nowPlayingTitle = ""
                                        isPlaying = false
                                    }) {
                                        Icon(Icons.Default.Close, null, tint = TextSecondary)
                                    }
                                }
                            }
                            NavigationBar(containerColor = Color.Transparent, tonalElevation = 0.dp) {
                                NavigationBarItem(
                                    selected = activeTab == 0, onClick = { activeTab = 0 },
                                    icon = { Icon(Icons.Default.Send, null) }, label = { Text("Beam") }
                                )
                                NavigationBarItem(
                                    selected = activeTab == 1, onClick = { activeTab = 1 },
                                    icon = { Icon(Icons.Default.Download, null) }, label = { Text("Grab") }
                                )
                                NavigationBarItem(
                                    selected = activeTab == 2, onClick = { activeTab = 2 },
                                    icon = { Icon(Icons.Default.Lightbulb, null) }, label = { Text("Ideas") }
                                )
                                NavigationBarItem(
                                    selected = activeTab == 3, onClick = { activeTab = 3 },
                                    icon = { Icon(Icons.Default.Devices, null) }, label = { Text("Devices") }
                                )
                            }
                        }
                    }
                ) { pad ->
                    Box(Modifier.fillMaxSize().background(bgBrush).padding(pad)) {
                        when (activeTab) {
                            0 -> BeamTab(
                                beams = beams,
                                manualMode = manualMode,
                                onToggleManual = { manualMode = it; prefs.manualReviewMode = it },
                                onAddBeam = { url, note, target, action ->
                                    val id = db.addQueuedBeam(url, note, target, action)
                                    refreshAll()
                                    if (!manualMode) {
                                        scope.launch {
                                            var sent = false
                                            if ((target == "WINDOWS" || target == "BOTH") && winOnline) {
                                                if (CrateApiClient.beamLink(winUrl, url, note, action)) sent = true
                                            }
                                            if ((target == "MAC" || target == "BOTH") && macOnline) {
                                                if (CrateApiClient.beamLink(macUrl, url, note, action)) sent = true
                                            }
                                            if (sent) db.updateBeamStatus(id, "sent")
                                            refreshAll()
                                        }
                                    }
                                },
                                onSendSelected = { selectedIds ->
                                    scope.launch {
                                        for (b in beams.filter { it.id in selectedIds }) {
                                            var sent = false
                                            if ((b.target == "WINDOWS" || b.target == "BOTH") && winOnline) {
                                                if (CrateApiClient.beamLink(winUrl, b.url, b.note, b.action)) sent = true
                                            }
                                            if ((b.target == "MAC" || b.target == "BOTH") && macOnline) {
                                                if (CrateApiClient.beamLink(macUrl, b.url, b.note, b.action)) sent = true
                                            }
                                            if (sent) db.updateBeamStatus(b.id, "sent")
                                        }
                                        refreshAll()
                                        Toast.makeText(ctx, "Pushed selected links!", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onDeleteBeam = { db.deleteBeam(it); refreshAll() }
                            )

                            1 -> DownloadTab(
                                downloads = downloads,
                                ytStatus = ytStatus,
                                onStartDownload = { url, fmt ->
                                    CrateApp.appScope.launch {
                                        PhoneDownloader.downloadToPhone(ctx.applicationContext, db, url, fmt) {
                                            scope.launch { refreshAll() }
                                        }
                                    }
                                },
                                onUpdateYtDlp = {
                                    scope.launch {
                                        val msg = PhoneDownloader.forceUpdateYtDlp(ctx.applicationContext)
                                        Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                                    }
                                },
                                onClearFailed = { db.clearFailedDownloads(); refreshAll() },
                                onPlay = { title, path -> playLocalFile(title, path) },
                                onDelete = { db.deleteLocalDownload(it); refreshAll() }
                            )

                            2 -> IdeasTab(
                                ideas = ideas,
                                syncStatus = syncStatusText,
                                onAddIdea = { title, artist, mashup, url, folder, notes ->
                                    db.upsertIdea(title, artist, mashup, url, folder, notes)
                                    refreshAll()
                                    scope.launch {
                                        if (winOnline) CrateApiClient.syncIdeasTwoWay(winUrl, db)
                                        if (macOnline) CrateApiClient.syncIdeasTwoWay(macUrl, db)
                                        refreshAll()
                                    }
                                },
                                onGroupSelected = { ids, folderName ->
                                    db.setIdeasFolder(ids, folderName)
                                    refreshAll()
                                    scope.launch {
                                        if (winOnline) CrateApiClient.syncIdeasTwoWay(winUrl, db)
                                        if (macOnline) CrateApiClient.syncIdeasTwoWay(macUrl, db)
                                    }
                                },
                                onToggleFav = { id, cur -> db.toggleIdeaFlag(id, "is_fav", !cur); refreshAll() },
                                onDelete = { db.deleteIdea(it); refreshAll() },
                                onForceSync = {
                                    scope.launch {
                                        var count = 0
                                        if (winOnline) count += CrateApiClient.syncIdeasTwoWay(winUrl, db).second
                                        if (macOnline) count += CrateApiClient.syncIdeasTwoWay(macUrl, db).second
                                        refreshAll()
                                        Toast.makeText(ctx, "Synced $count idea(s)!", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )

                            3 -> DevicesTab(
                                winUrl = winUrl,
                                macUrl = macUrl,
                                winOnline = winOnline,
                                macOnline = macOnline,
                                onSaveUrls = { w, m ->
                                    prefs.windowsUrl = w
                                    prefs.macUrl = m
                                    winUrl = prefs.windowsUrl
                                    macUrl = prefs.macUrl
                                    Toast.makeText(ctx, "Saved host addresses!", Toast.LENGTH_SHORT).show()
                                },
                                onAutoDiscover = {
                                    scope.launch {
                                        Toast.makeText(ctx, "Scanning Wi-Fi & Hotspot automatically...", Toast.LENGTH_SHORT).show()
                                        val found = CrateApiClient.autoDiscoverHosts()
                                        found["windows"]?.let { prefs.windowsUrl = it; winUrl = prefs.windowsUrl }
                                        found["mac"]?.let { prefs.macUrl = it; macUrl = prefs.macUrl }
                                        val msg = if (found.isEmpty()) "No CRATE desktop found on port 9740"
                                                  else "Connected: ${found.keys.joinToString(", ").uppercase()}"
                                        Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StatusPill(label: String, online: Boolean) {
    val bg = if (online) Color(0x2B6EE7B7) else Color(0x1EFFFFFF)
    val fg = if (online) MintAccent else TextSecondary
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.5f), RoundedCornerShape(99.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(fg))
        Text(label, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(CardBg)
            .border(1.dp, CardBorder, RoundedCornerShape(22.dp))
            .padding(16.dp),
        content = content
    )
}

@Composable
fun CrateTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, color = TextSecondary, fontSize = 13.5.sp) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            focusedBorderColor = MintAccent,
            unfocusedBorderColor = Color(0x33FFFFFF),
            focusedContainerColor = Color(0x4406080F),
            unfocusedContainerColor = Color(0x3306080F)
        ),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
fun BeamTab(
    beams: List<QueuedBeam>,
    manualMode: Boolean,
    onToggleManual: (Boolean) -> Unit,
    onAddBeam: (String, String, String, String) -> Unit,
    onSendSelected: (Set<Long>) -> Unit,
    onDeleteBeam: (Long) -> Unit
) {
    var url by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("BOTH") }
    var action by remember { mutableStateOf(BeamAction.SCAN_FAST.name) }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard {
                Text("Beam Link to Laptop / Mac", fontWeight = FontWeight.Bold, fontSize = 15.5.sp, color = TextPrimary)
                Spacer(Modifier.height(10.dp))
                CrateTextField(url, { url = it }, "Paste IG Reel, YouTube, Spotify, SoundCloud...")
                Spacer(Modifier.height(8.dp))
                CrateTextField(note, { note = it }, "Optional note (e.g. 6 songs, drop at 0:18)")
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("WINDOWS", "MAC", "BOTH").forEach { t ->
                        FilterChip(
                            selected = target == t,
                            onClick = { target = t },
                            label = { Text(t, fontSize = 11.5.sp, color = TextPrimary) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(BeamAction.SCAN_FAST, BeamAction.ARCHIVE_REEL, BeamAction.INBOX_ONLY).forEach { a ->
                        FilterChip(
                            selected = action == a.name,
                            onClick = { action = a.name },
                            label = { Text(a.label, fontSize = 11.sp, color = TextPrimary) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (url.isNotBlank()) {
                            onAddBeam(url, note, target, action)
                            url = ""; note = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("⚡ Beam / Queue Link", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
            }
        }

        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Manual Queue Review", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextPrimary)
                        Text(
                            if (manualMode) "ON: Pick which queued links to send" else "OFF: Auto-beams when laptop/Mac connects",
                            fontSize = 11.5.sp, color = TextSecondary
                        )
                    }
                    Switch(checked = manualMode, onCheckedChange = onToggleManual)
                }
                if (selectedIds.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onSendSelected(selectedIds); selectedIds = emptySet() }) {
                            Text("Send ${selectedIds.size} Selected")
                        }
                        OutlinedButton(onClick = { selectedIds = emptySet() }) { Text("Unselect", color = TextPrimary) }
                    }
                }
            }
        }

        items(beams, key = { it.id }) { b ->
            val isSel = b.id in selectedIds
            GlassCard(modifier = Modifier.clickable { selectedIds = if (isSel) selectedIds - b.id else selectedIds + b.id }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Checkbox(
                        checked = isSel,
                        onCheckedChange = { checked -> selectedIds = if (checked) selectedIds + b.id else selectedIds - b.id }
                    )
                    Column(Modifier.weight(1f)) {
                        Text(b.url, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = TextPrimary)
                        Text(
                            "${b.target} · ${b.action} · ${b.status.uppercase()}${if (b.note.isNotBlank()) " · ${b.note}" else ""}",
                            fontSize = 11.5.sp,
                            color = if (b.status == "sent") MintAccent else Color(0xFFFCD34D)
                        )
                    }
                    IconButton(onClick = { onDeleteBeam(b.id) }) {
                        Icon(Icons.Default.Delete, null, tint = Color(0xFFFCA5A5))
                    }
                }
            }
        }
    }
}

@Composable
fun DownloadTab(
    downloads: List<LocalDownload>,
    ytStatus: String,
    onStartDownload: (String, DownloadFormat) -> Unit,
    onUpdateYtDlp: () -> Unit,
    onClearFailed: () -> Unit,
    onPlay: (String, String) -> Unit,
    onDelete: (Long) -> Unit
) {
    var input by remember { mutableStateOf("") }
    var selectedFmt by remember { mutableStateOf(DownloadFormat.MP3_320) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Phone Downloader", fontWeight = FontWeight.Bold, fontSize = 15.5.sp, color = TextPrimary)
                    Text(ytStatus, fontSize = 10.5.sp, color = MintAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(10.dp))
                CrateTextField(input, { input = it }, "Paste YT / Spotify / IG / SC link or song name...")
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(DownloadFormat.MP3_320, DownloadFormat.M4A_BEST, DownloadFormat.FLAC).forEach { f ->
                        FilterChip(selected = selectedFmt == f, onClick = { selectedFmt = f }, label = { Text(f.label, fontSize = 11.sp, color = TextPrimary) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(DownloadFormat.WAV, DownloadFormat.OPUS, DownloadFormat.MP4_VIDEO).forEach { f ->
                        FilterChip(selected = selectedFmt == f, onClick = { selectedFmt = f }, label = { Text(f.label, fontSize = 11.sp, color = TextPrimary) })
                    }
                }
                Text(selectedFmt.desc, fontSize = 11.5.sp, color = TextSecondary)
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (input.isNotBlank()) {
                            onStartDownload(input, selectedFmt)
                            input = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Download ${selectedFmt.label} to Phone", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onUpdateYtDlp, modifier = Modifier.weight(1f)) {
                        Text("Update yt-dlp", fontSize = 11.5.sp, color = MintAccent)
                    }
                    OutlinedButton(onClick = onClearFailed, modifier = Modifier.weight(1f)) {
                        Text("Clear Failed", fontSize = 11.5.sp, color = Color(0xFFFCA5A5))
                    }
                }
            }
        }

        items(downloads, key = { it.id }) { d ->
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(d.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = TextPrimary)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${d.format} · ${d.status.uppercase()} (${d.progress}%)",
                            fontSize = 11.5.sp,
                            color = if (d.status == "completed") MintAccent else if (d.status == "failed") Color(0xFFFCA5A5) else TextSecondary
                        )
                        if (d.errorMsg.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(d.errorMsg, fontSize = 11.sp, color = Color(0xFFFCD34D), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (d.status == "downloading") {
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(progress = { d.progress / 100f }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    if (d.status == "completed" && d.filePath.isNotBlank() && !d.filePath.endsWith(".mp4")) {
                        IconButton(onClick = { onPlay(d.title, d.filePath) }) {
                            Icon(Icons.Default.PlayArrow, null, tint = MintAccent)
                        }
                    }
                    IconButton(onClick = { onDelete(d.id) }) {
                        Icon(Icons.Default.Delete, null, tint = Color(0xFFFCA5A5))
                    }
                }
            }
        }
    }
}

@Composable
fun IdeasTab(
    ideas: List<PhoneIdea>,
    syncStatus: String,
    onAddIdea: (String, String, String, String, String, String) -> Unit,
    onGroupSelected: (List<Long>, String) -> Unit,
    onToggleFav: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    onForceSync: () -> Unit
) {
    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var mashup by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    var showFolderDialog by remember { mutableStateOf(false) }
    var targetFolderInput by remember { mutableStateOf("") }
    var collapsedFolders by remember { mutableStateOf(setOf<String>()) }

    if (showFolderDialog) {
        AlertDialog(
            onDismissRequest = { showFolderDialog = false },
            containerColor = Color(0xFF141A2A),
            title = { Text("Group Ideas into Folder", color = TextPrimary) },
            text = {
                CrateTextField(targetFolderInput, { targetFolderInput = it }, "e.g. Baraat Mashups (blank = ungroup)")
            },
            confirmButton = {
                Button(onClick = {
                    onGroupSelected(selectedIds.toList(), targetFolderInput.trim())
                    selectedIds = emptySet()
                    targetFolderInput = ""
                    showFolderDialog = false
                }) { Text("Save Folder") }
            },
            dismissButton = { TextButton(onClick = { showFolderDialog = false }) { Text("Cancel", color = TextSecondary) } }
        )
    }

    val grouped = ideas.groupBy { it.folderName.trim() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            GlassCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Ideas Vault", fontWeight = FontWeight.Bold, fontSize = 15.5.sp, color = TextPrimary)
                        Text(syncStatus, fontSize = 11.sp, color = MintAccent)
                    }
                    OutlinedButton(onClick = onForceSync) { Text("Sync Now", fontSize = 11.5.sp, color = MintAccent) }
                }
                Spacer(Modifier.height(10.dp))
                CrateTextField(title, { title = it }, "Idea / Track Title")
                Spacer(Modifier.height(8.dp))
                CrateTextField(artist, { artist = it }, "Artist (optional)")
                Spacer(Modifier.height(8.dp))
                CrateTextField(folder, { folder = it }, "Folder Name (optional, e.g. Baraat)")
                Spacer(Modifier.height(8.dp))
                CrateTextField(mashup, { mashup = it }, "Mashup Partner / Mix Note")
                Spacer(Modifier.height(8.dp))
                CrateTextField(url, { url = it }, "Source Link (IG / YT / Spotify)")
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (title.isNotBlank()) {
                            onAddIdea(title, artist, mashup, url, folder, "")
                            title = ""; artist = ""; mashup = ""; url = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("+ Save Idea & Sync", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
            }
        }

        if (selectedIds.isNotEmpty()) {
            item {
                GlassCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${selectedIds.size} Selected", color = MintAccent, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        Button(onClick = { showFolderDialog = true }) { Text("📁 Folder", fontSize = 11.5.sp) }
                        OutlinedButton(onClick = { onGroupSelected(selectedIds.toList(), ""); selectedIds = emptySet() }) {
                            Text("Ungroup", fontSize = 11.5.sp, color = TextPrimary)
                        }
                        TextButton(onClick = { selectedIds = emptySet() }) { Text("Clear", fontSize = 11.5.sp, color = TextSecondary) }
                    }
                }
            }
        }

        grouped.forEach { (folderName, list) ->
            if (folderName.isNotBlank()) {
                val isCol = folderName in collapsedFolders
                item(key = "folder_$folderName") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0x266EE7B7))
                            .border(1.dp, Color(0x446EE7B7), RoundedCornerShape(16.dp))
                            .clickable {
                                collapsedFolders = if (isCol) collapsedFolders - folderName else collapsedFolders + folderName
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${if (isCol) "▶" else "▼"} 📁 $folderName (${list.size})", color = MintAccent, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        TextButton(onClick = { onGroupSelected(list.map { it.id }, "") }) { Text("Ungroup", fontSize = 11.5.sp, color = TextPrimary) }
                    }
                }
                if (!isCol) {
                    items(list, key = { it.id }) { idea ->
                        IdeaRowCard(idea, idea.id in selectedIds,
                            onCheck = { c -> selectedIds = if (c) selectedIds + idea.id else selectedIds - idea.id },
                            onFav = { onToggleFav(idea.id, idea.isFav) },
                            onDelete = { onDelete(idea.id) }
                        )
                    }
                }
            } else {
                items(list, key = { it.id }) { idea ->
                    IdeaRowCard(idea, idea.id in selectedIds,
                        onCheck = { c -> selectedIds = if (c) selectedIds + idea.id else selectedIds - idea.id },
                        onFav = { onToggleFav(idea.id, idea.isFav) },
                        onDelete = { onDelete(idea.id) }
                    )
                }
            }
        }
    }
}

@Composable
fun IdeaRowCard(
    idea: PhoneIdea,
    checked: Boolean,
    onCheck: (Boolean) -> Unit,
    onFav: () -> Unit,
    onDelete: () -> Unit
) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Checkbox(checked = checked, onCheckedChange = onCheck)
            Column(Modifier.weight(1f)) {
                Text(
                    "${idea.title}${if (idea.artist.isNotBlank()) " — ${idea.artist}" else ""}",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = TextPrimary
                )
                if (idea.mashupWith.isNotBlank() || idea.notes.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text("${idea.mashupWith} ${idea.notes}".trim(), fontSize = 12.sp, color = TextSecondary)
                }
            }
            IconButton(onClick = onFav) {
                Icon(Icons.Default.Star, null, tint = if (idea.isFav) Color(0xFFFBBF24) else TextSecondary)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, null, tint = Color(0xFFFCA5A5))
            }
        }
    }
}

@Composable
fun DevicesTab(
    winUrl: String,
    macUrl: String,
    winOnline: Boolean,
    macOnline: Boolean,
    onSaveUrls: (String, String) -> Unit,
    onAutoDiscover: () -> Unit
) {
    var wText by remember(winUrl) { mutableStateOf(winUrl) }
    var mText by remember(macUrl) { mutableStateOf(macUrl) }
    var scanTarget by remember { mutableStateOf("windows") }

    val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val raw = result.contents ?: return@rememberLauncherForActivityResult
        if (scanTarget == "windows") {
            wText = raw
            onSaveUrls(raw, mText)
        } else {
            mText = raw
            onSaveUrls(wText, raw)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard {
                Text("Auto-Connect (Port 9740 · Zero GlassBridge Clash)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                Spacer(Modifier.height(6.dp))
                Text(
                    "CRATE scans your Wi-Fi / Hotspot automatically on launch. Tap below anytime to re-scan.",
                    fontSize = 12.sp, color = TextSecondary
                )
                Spacer(Modifier.height(10.dp))
                Button(onClick = onAutoDiscover, modifier = Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(14.dp)) {
                    Text("📡 Scan & Auto-Connect Now", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }

        item {
            GlassCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Windows 11 Laptop", fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = TextPrimary)
                    StatusPill(if (winOnline) "ONLINE" else "OFFLINE", winOnline)
                }
                Spacer(Modifier.height(8.dp))
                CrateTextField(wText, { wText = it }, "http://192.168.1.15:9740")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        scanTarget = "windows"
                        qrLauncher.launch(ScanOptions().setPrompt("Scan Windows CRATE QR").setBeepEnabled(false))
                    }, modifier = Modifier.weight(1f)) { Text("Scan QR", color = TextPrimary) }
                    Button(onClick = { onSaveUrls(wText, mText) }, modifier = Modifier.weight(1f)) { Text("Save") }
                }
            }
        }

        item {
            GlassCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("MacBook Air M4", fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = TextPrimary)
                    StatusPill(if (macOnline) "ONLINE" else "OFFLINE", macOnline)
                }
                Spacer(Modifier.height(8.dp))
                CrateTextField(mText, { mText = it }, "http://192.168.1.22:9740")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        scanTarget = "mac"
                        qrLauncher.launch(ScanOptions().setPrompt("Scan Mac CRATE QR").setBeepEnabled(false))
                    }, modifier = Modifier.weight(1f)) { Text("Scan QR", color = TextPrimary) }
                    Button(onClick = { onSaveUrls(wText, mText) }, modifier = Modifier.weight(1f)) { Text("Save") }
                }
            }
        }
    }
}
