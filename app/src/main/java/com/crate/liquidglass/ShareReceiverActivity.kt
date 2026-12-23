package com.crate.liquidglass

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.crate.liquidglass.data.*
import com.crate.liquidglass.download.PhoneDownloader
import com.crate.liquidglass.network.CrateApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ShareReceiverActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT)?.trim() ?: ""
        val extractedUrl = Regex("https?://\S+").find(sharedText)?.value ?: sharedText

        val db = CrateDbHelper(this)
        val prefs = PrefsStore(this)

        setContent {
            var note by remember { mutableStateOf("") }
            var folder by remember { mutableStateOf("") }
            var selectedFmt by remember { mutableStateOf(DownloadFormat.MP3_320) }
            var selectedAction by remember { mutableStateOf(BeamAction.SCAN_FAST) }
            var statusMsg by remember { mutableStateOf("") }

            val mint = Color(0xFF6EE7B7)
            val glassBg = Color(0xEC0E1119)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x88000000)),
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(glassBg)
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(28.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("CRATE · Quick Beam & Grab", color = mint, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(
                        extractedUrl.take(90),
                        color = Color(0xFFD1D5DB),
                        fontSize = 12.sp,
                        maxLines = 2
                    )

                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Note / Title (optional)", color = Color(0xFF9CA3AF)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = mint,
                            unfocusedBorderColor = Color(0x33FFFFFF)
                        )
                    )

                    // Action selector for laptop/Mac beam
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(BeamAction.SCAN_FAST, BeamAction.ARCHIVE_REEL, BeamAction.INBOX_ONLY).forEach { act ->
                            FilterChip(
                                selected = selectedAction == act,
                                onClick = { selectedAction = act },
                                label = { Text(act.label, fontSize = 11.sp) }
                            )
                        }
                    }

                    // Beam to Windows / Mac / Both
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                handleBeam(db, prefs, extractedUrl, note, "WINDOWS", selectedAction.name)
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = Color(0xFF04130C))
                        ) { Text("Windows", fontWeight = FontWeight.Bold, fontSize = 12.sp) }

                        Button(
                            onClick = {
                                handleBeam(db, prefs, extractedUrl, note, "MAC", selectedAction.name)
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFA855F7), contentColor = Color.White)
                        ) { Text("MacBook", fontWeight = FontWeight.Bold, fontSize = 12.sp) }

                        OutlinedButton(
                            onClick = {
                                handleBeam(db, prefs, extractedUrl, note, "BOTH", selectedAction.name)
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Both", color = Color.White, fontSize = 12.sp) }
                    }

                    HorizontalDivider(color = Color(0x22FFFFFF))

                    // Direct Phone Download (Multiple High-Quality Formats!)
                    Text("Or Download Directly on Phone:", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(DownloadFormat.MP3_320, DownloadFormat.M4A_BEST, DownloadFormat.FLAC, DownloadFormat.MP4_VIDEO).forEach { f ->
                            FilterChip(
                                selected = selectedFmt == f,
                                onClick = { selectedFmt = f },
                                label = { Text(f.label, fontSize = 10.5.sp) }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                Toast.makeText(this@ShareReceiverActivity, "Downloading ${selectedFmt.label} to Phone...", Toast.LENGTH_SHORT).show()
                                CoroutineScope(Dispatchers.IO).launch {
                                    PhoneDownloader.downloadToPhone(applicationContext, db, extractedUrl, selectedFmt) {}
                                }
                                finish()
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8), contentColor = Color(0xFF04130C))
                        ) { Text("Download ${selectedFmt.label}", fontWeight = FontWeight.Bold, fontSize = 12.sp) }

                        OutlinedButton(
                            onClick = {
                                db.upsertIdea(
                                    title = note.ifBlank { extractedUrl.take(50) },
                                    sourceUrl = extractedUrl,
                                    folderName = folder.ifBlank { "Phone Captures" }
                                )
                                Toast.makeText(this@ShareReceiverActivity, "Saved to Synced Ideas Vault!", Toast.LENGTH_SHORT).show()
                                CoroutineScope(Dispatchers.IO).launch {
                                    if (CrateApiClient.pingHost(prefs.windowsUrl)) CrateApiClient.syncIdeasTwoWay(prefs.windowsUrl, db)
                                    if (CrateApiClient.pingHost(prefs.macUrl)) CrateApiClient.syncIdeasTwoWay(prefs.macUrl, db)
                                }
                                finish()
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("+ Save Idea", color = mint, fontSize = 12.sp) }
                    }

                    if (statusMsg.isNotBlank()) {
                        Text(statusMsg, color = mint, fontSize = 12.sp)
                    }

                    TextButton(onClick = { finish() }, modifier = Modifier.align(Alignment.End)) {
                        Text("Close", color = Color(0xFF9CA3AF))
                    }
                }
            }
        }
    }

    private fun handleBeam(
        db: CrateDbHelper,
        prefs: PrefsStore,
        url: String,
        note: String,
        target: String,
        action: String
    ) {
        val beamId = db.addQueuedBeam(url, note, target, action)
        if (prefs.manualReviewMode) {
            Toast.makeText(this, "Queued on Phone (Manual Review ON)", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        Toast.makeText(this, "Beaming to $target (auto-queues if offline)...", Toast.LENGTH_SHORT).show()
        CoroutineScope(Dispatchers.IO).launch {
            var sent = false
            if (target == "WINDOWS" || target == "BOTH") {
                if (CrateApiClient.beamLink(prefs.windowsUrl, url, note, action)) sent = true
            }
            if (target == "MAC" || target == "BOTH") {
                if (CrateApiClient.beamLink(prefs.macUrl, url, note, action)) sent = true
            }
            if (sent) db.updateBeamStatus(beamId, "sent")
        }
        finish()
    }
}
