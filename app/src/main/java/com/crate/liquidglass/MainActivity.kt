package com.crate.liquidglass

import android.media.MediaPlayer
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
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

class MainActivity : ComponentActivity() {
    private var mediaPlayer: MediaPlayer? = null

    override fun onDestroy() {
        super.onDestroy()
        try { mediaPlayer?.release() } catch (_: Exception) {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = CrateDbHelper(this)
        val prefs = PrefsStore(this)

        setContent {
            val scope = rememberCoroutineScope()
            val ctx = LocalContext.current

            var activeTab by remember { mutableIntStateOf(0) } // 0=Beam, 1=Download, 2=Ideas, 3=Devices
            var winUrl by remember { mutableStateOf(prefs.windowsUrl) }
            var macUrl by remember { mutableStateOf(prefs.macUrl) }
            var winOnline by remember { mutableStateOf(false) }
            var macOnline by remember { mutableStateOf(false) }
            var manualMode by remember { mutableStateOf(prefs.manualReviewMode) }

            var beams by remember { mutableStateOf(db.getAllBeams()) }
            var ideas by remember { mutableStateOf(db.getAllIdeas()) }
            var downloads by remember { mutableStateOf(db.getAllLocalDownloads()) }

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
                    Toast.makeText(ctx, "Cannot play file: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }

            // Live heartbeat + automatic hands-free queue push + two-way Ideas sync
            LaunchedEffect(winUrl, macUrl, manualMode) {
                while (true) {
                    val wUp = CrateApiClient.pingHost(winUrl)
                    val mUp = CrateApiClient.pingHost(macUrl)
                    winOnline = wUp
                    macOnline = mUp

                    if (wUp) CrateApiClient.syncIdeasTwoWay(winUrl, db)
                    if (mUp) CrateApiClient.syncIdeasTwoWay(macUrl, db)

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
                    delay(4500)
                }
            }

            val bgBrush = Brush.verticalGradient(listOf(Color(0xFF0A101B), Color(0xFF05060A)))
            val mint = Color(0xFF6EE7B7)
            val violet = Color(0xFFA855F7)

            MaterialTheme(colorScheme = darkColorScheme(primary = mint, secondary = violet, background = Color(0xFF05060A))) {
                Scaffold(
                    containerColor = Color.Transparent,
                    topBar = {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xDD080B12))
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(mint))
                                Text("CRATE", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = Color.White)
                                Text("Mobile", fontSize = 12.sp, color = Color(0xFF9CA3AF))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPill("WIN", winOnline)
                                StatusPill("MAC", macOnline)
                            }
                        }
                    },
                    bottomBar = {
                        Column(Modifier.background(Color(0xEC0A0D16))) {
                            if (nowPlayingTitle.isNotBlank()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFF131826))
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "♪ $nowPlayingTitle",
                                        color = mint,
                                        fontSize = 12.sp,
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
                                        Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Color.White)
                                    }
                                    IconButton(onClick = {
                                        mediaPlayer?.stop()
                                        nowPlayingTitle = ""
                                        isPlaying = false
                                    }) {
                                        Icon(Icons.Default.Close, null, tint = Color(0xFF9CA3AF))
                                    }
                                }
                            }
                            NavigationBar(containerColor = Color(0xEE0B0E17)) {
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
                                onToggleManual = {
                                    manualMode = it
                                    prefs.manualReviewMode = it
                                },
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
                                onStartDownload = { url, fmt ->
                                    scope.launch {
                                        PhoneDownloader.downloadToPhone(ctx, db, url, fmt) {
                                            scope.launch { refreshAll() }
                                        }
                                    }
                                },
                                onPlay = { title, path -> playLocalFile(title, path) },
                                onDelete = { db.deleteLocalDownload(it); refreshAll() }
                            )

                            2 -> IdeasTab(
                                ideas = ideas,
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
                                        if (winOnline) count += CrateApiClient.syncIdeasTwoWay(winUrl, db)
                                        if (macOnline) count += CrateApiClient.syncIdeasTwoWay(macUrl, db)
                                        refreshAll()
                                        Toast.makeText(ctx, "Synced Ideas ($count items)", Toast.LENGTH_SHORT).show()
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
                                        Toast.makeText(ctx, "Scanning Wi-Fi / Hotspot on port 9749...", Toast.LENGTH_SHORT).show()
                                        val found = CrateApiClient.discoverHostsUdp()
                                        found["windows"]?.let { prefs.windowsUrl = it; winUrl = prefs.windowsUrl }
                                        found["mac"]?.let { prefs.macUrl = it; macUrl = prefs.macUrl }
                                        val msg = if (found.isEmpty()) "No CRATE desktop found (ensure port 9740 patch is running)"
                                                  else "Found: ${found.keys.joinToString(", ")}"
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
    val bg = if (online) Color(0x286EE7B7) else Color(0x22FFFFFF)
    val fg = if (online) Color(0xFF6EE7B7) else Color(0xFF9CA3AF)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.45f), RoundedCornerShape(99.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(fg))
        Text(label, color = fg, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0x99121724))
            .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(22.dp))
            .padding(14.dp),
        content = content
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
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard {
                Text("Beam Link to Laptop / Mac", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = url, onValueChange = { url = it },
                    placeholder = { Text("Paste IG Reel, YouTube, Spotify, or SoundCloud URL...") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = note, onValueChange = { note = it },
                    placeholder = { Text("Optional note (e.g. 6 songs, drop at 0:18)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("WINDOWS", "MAC", "BOTH").forEach { t ->
                        FilterChip(selected = target == t, onClick = { target = t }, label = { Text(t, fontSize = 11.sp) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(BeamAction.SCAN_FAST, BeamAction.ARCHIVE_REEL, BeamAction.INBOX_ONLY).forEach { a ->
                        FilterChip(selected = action == a.name, onClick = { action = a.name }, label = { Text(a.label, fontSize = 11.sp) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        if (url.isNotBlank()) {
                            onAddBeam(url, note, target, action)
                            url = ""; note = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("⚡ Beam / Queue Link", fontWeight = FontWeight.Bold) }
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
                        Text("Manual Queue Review Mode", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                        Text(
                            if (manualMode) "ON: Pick which queued links to send" else "OFF: Auto-beams & processes when laptop/Mac connects",
                            fontSize = 11.sp, color = Color(0xFF9CA3AF)
                        )
                    }
                    Switch(checked = manualMode, onCheckedChange = onToggleManual)
                }
                if (selectedIds.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onSendSelected(selectedIds); selectedIds = emptySet() }) {
                            Text("Send ${selectedIds.size} Selected")
                        }
                        OutlinedButton(onClick = { selectedIds = emptySet() }) { Text("Unselect") }
                    }
                }
            }
        }

        items(beams, key = { it.id }) { b ->
            val isSel = b.id in selectedIds
            GlassCard(
                modifier = Modifier.clickable {
                    selectedIds = if (isSel) selectedIds - b.id else selectedIds + b.id
                }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Checkbox(
                        checked = isSel,
                        onCheckedChange = { checked -> selectedIds = if (checked) selectedIds + b.id else selectedIds - b.id }
                    )
                    Column(Modifier.weight(1f)) {
                        Text(b.url, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(
                            "${b.target} · ${b.action} · ${b.status.uppercase()}${if (b.note.isNotBlank()) " · ${b.note}" else ""}",
                            fontSize = 11.sp,
                            color = if (b.status == "sent") Color(0xFF6EE7B7) else Color(0xFFFCD34D)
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
    onStartDownload: (String, DownloadFormat) -> Unit,
    onPlay: (String, String) -> Unit,
    onDelete: (Long) -> Unit
) {
    var input by remember { mutableStateOf("") }
    var selectedFmt by remember { mutableStateOf(DownloadFormat.MP3_320) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard {
                Text("Phone Direct Downloader (YouTube · Spotify · IG · SoundCloud)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = input, onValueChange = { input = it },
                    placeholder = { Text("Paste link or type Song + Artist name...") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                // Format Picker (All high quality formats!)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(DownloadFormat.MP3_320, DownloadFormat.M4A_BEST, DownloadFormat.FLAC).forEach { f ->
                        FilterChip(selected = selectedFmt == f, onClick = { selectedFmt = f }, label = { Text(f.label, fontSize = 11.sp) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(DownloadFormat.WAV, DownloadFormat.OPUS, DownloadFormat.MP4_VIDEO).forEach { f ->
                        FilterChip(selected = selectedFmt == f, onClick = { selectedFmt = f }, label = { Text(f.label, fontSize = 11.sp) })
                    }
                }
                Text(selectedFmt.desc, fontSize = 11.sp, color = Color(0xFF9CA3AF))
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        if (input.isNotBlank()) {
                            onStartDownload(input, selectedFmt)
                            input = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Download ${selectedFmt.label} to Phone", fontWeight = FontWeight.Bold) }
            }
        }

        items(downloads, key = { it.id }) { d ->
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(d.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(
                            "${d.format} · ${d.status} (${d.progress}%)${if (d.errorMsg.isNotBlank()) " · ${d.errorMsg}" else ""}",
                            fontSize = 11.sp, color = Color(0xFF9CA3AF)
                        )
                        if (d.status == "downloading") {
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(progress = { d.progress / 100f }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    if (d.status == "completed" && d.filePath.isNotBlank() && !d.filePath.endsWith(".mp4")) {
                        IconButton(onClick = { onPlay(d.title, d.filePath) }) {
                            Icon(Icons.Default.PlayArrow, null, tint = Color(0xFF6EE7B7))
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
    var notes by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    var showFolderDialog by remember { mutableStateOf(false) }
    var targetFolderInput by remember { mutableStateOf("") }
    var collapsedFolders by remember { mutableStateOf(setOf<String>()) }

    if (showFolderDialog) {
        AlertDialog(
            onDismissRequest = { showFolderDialog = false },
            title = { Text("Group Ideas into Folder") },
            text = {
                OutlinedTextField(
                    value = targetFolderInput,
                    onValueChange = { targetFolderInput = it },
                    placeholder = { Text("e.g. Baraat Mashups (leave blank to Ungroup)") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    onGroupSelected(selectedIds.toList(), targetFolderInput.trim())
                    selectedIds = emptySet()
                    targetFolderInput = ""
                    showFolderDialog = false
                }) { Text("Save Folder") }
            },
            dismissButton = { TextButton(onClick = { showFolderDialog = false }) { Text("Cancel") } }
        )
    }

    val grouped = ideas.groupBy { it.folderName.trim() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            GlassCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Synced Ideas Vault (Phone ↔ Win ↔ Mac)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    OutlinedButton(onClick = onForceSync) { Text("Sync Now", fontSize = 11.sp) }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = title, onValueChange = { title = it }, placeholder = { Text("Idea / Track Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(5.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = artist, onValueChange = { artist = it }, placeholder = { Text("Artist") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = folder, onValueChange = { folder = it }, placeholder = { Text("Folder (optional)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(5.dp))
                OutlinedTextField(value = mashup, onValueChange = { mashup = it }, placeholder = { Text("Mashup Partner / Transition Note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(5.dp))
                OutlinedTextField(value = url, onValueChange = { url = it }, placeholder = { Text("Source Link (IG / YT / Spotify)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        if (title.isNotBlank()) {
                            onAddIdea(title, artist, mashup, url, folder, notes)
                            title = ""; artist = ""; mashup = ""; url = ""; notes = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("+ Save Idea & Sync", fontWeight = FontWeight.Bold) }
            }
        }

        if (selectedIds.isNotEmpty()) {
            item {
                GlassCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${selectedIds.size} Selected", color = Color(0xFF6EE7B7), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Button(onClick = { showFolderDialog = true }) { Text("📁 Group / Folder", fontSize = 11.sp) }
                        OutlinedButton(onClick = { onGroupSelected(selectedIds.toList(), ""); selectedIds = emptySet() }) { Text("Ungroup", fontSize = 11.sp) }
                        TextButton(onClick = { selectedIds = emptySet() }) { Text("Clear", fontSize = 11.sp) }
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
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x226EE7B7))
                            .clickable {
                                collapsedFolders = if (isCol) collapsedFolders - folderName else collapsedFolders + folderName
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${if (isCol) "▶" else "▼"} 📁 $folderName (${list.size})", color = Color(0xFF6EE7B7), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        TextButton(onClick = { onGroupSelected(list.map { it.id }, "") }) { Text("Ungroup All", fontSize = 11.sp) }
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Checkbox(checked = checked, onCheckedChange = onCheck)
            Column(Modifier.weight(1f)) {
                Text("${idea.title}${if (idea.artist.isNotBlank()) " — ${idea.artist}" else ""}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                if (idea.mashupWith.isNotBlank() || idea.notes.isNotBlank()) {
                    Text("${idea.mashupWith} ${idea.notes}".trim(), fontSize = 11.sp, color = Color(0xFF9CA3AF))
                }
            }
            IconButton(onClick = onFav) {
                Icon(Icons.Default.Star, null, tint = if (idea.isFav) Color(0xFFFBBF24) else Color(0xFF6B7280))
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
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard {
                Text("Dual-Host Pairing (Zero GlassBridge Clash · Port 9740)", fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Connect both your Windows Laptop and MacBook Air simultaneously over Wi-Fi, Hotspot, or Tailscale.",
                    fontSize = 11.5.sp, color = Color(0xFF9CA3AF)
                )
                Spacer(Modifier.height(10.dp))
                Button(onClick = onAutoDiscover, modifier = Modifier.fillMaxWidth()) {
                    Text("📡 Auto-Find Windows & Mac on Wi-Fi", fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            GlassCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Windows 11 Laptop", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    StatusPill(if (winOnline) "ONLINE" else "OFFLINE", winOnline)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = wText, onValueChange = { wText = it },
                    placeholder = { Text("http://192.168.1.15:9740") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        scanTarget = "windows"
                        qrLauncher.launch(ScanOptions().setPrompt("Scan Windows CRATE QR Code").setBeepEnabled(false))
                    }, modifier = Modifier.weight(1f)) { Text("Scan Windows QR") }
                    Button(onClick = { onSaveUrls(wText, mText) }, modifier = Modifier.weight(1f)) { Text("Save") }
                }
            }
        }

        item {
            GlassCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("MacBook Air M4", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    StatusPill(if (macOnline) "ONLINE" else "OFFLINE", macOnline)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = mText, onValueChange = { mText = it },
                    placeholder = { Text("http://192.168.1.22:9740") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        scanTarget = "mac"
                        qrLauncher.launch(ScanOptions().setPrompt("Scan Mac CRATE QR Code").setBeepEnabled(false))
                    }, modifier = Modifier.weight(1f)) { Text("Scan Mac QR") }
                    Button(onClick = { onSaveUrls(wText, mText) }, modifier = Modifier.weight(1f)) { Text("Save") }
                }
            }
        }
    }
}
