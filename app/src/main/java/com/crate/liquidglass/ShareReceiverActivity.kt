package com.crate.liquidglass

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.crate.liquidglass.data.*
import com.crate.liquidglass.download.PhoneDownloader
import com.crate.liquidglass.network.CrateApiClient
import kotlinx.coroutines.launch

class ShareReceiverActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val rawText = intent?.getStringExtra(Intent.EXTRA_TEXT)?.trim() ?: ""
        val rawSubj = intent?.getStringExtra(Intent.EXTRA_SUBJECT)?.trim() ?: ""
        val combined = "$rawSubj $rawText".trim()
        val extractedUrl = Regex("""https?://\S+""").find(combined)?.value ?: rawText.ifBlank { rawSubj }

        val db = CrateDbHelper(this)
        val prefs = PrefsStore(this)

        setContent {
            var note by remember { mutableStateOf(if (rawSubj.isNotBlank() && !rawSubj.startsWith("http")) rawSubj else "") }
            var selectedFmt by remember { mutableStateOf(DownloadFormat.MP3_320) }
            var selectedAction by remember { mutableStateOf(BeamAction.SCAN_FAST) }

            val mint = Color(0xFF6EE7B7)
            val violet = Color(0xFFA855F7)
            val scheme = darkColorScheme(
                primary = mint,
                secondary = violet,
                background = Color(0xFF06080F),
                surface = Color(0xFF101522),
                onBackground = Color(0xFFF8FAFC),
                onSurface = Color(0xFFF8FAFC),
                onSurfaceVariant = Color(0xFFCBD5E1)
            )

            MaterialTheme(colorScheme = scheme) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x99000000))
                        .clickable { finish() }
                        .navigationBarsPadding()
                        .imePadding(),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(Color(0xF50E1320))
                            .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(28.dp))
                            .clickable(enabled = false) {}
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("CRATE · Quick Beam & Grab", color = mint, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                            TextButton(onClick = { finish() }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                Text("Close", color = Color(0xFF94A3B8), fontSize = 12.sp)
                            }
                        }

                        Text(
                            extractedUrl.ifBlank { "No link detected" },
                            color = Color(0xFFE2E8F0),
                            fontSize = 12.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            placeholder = { Text("Note or Idea title (optional)", color = Color(0xFF94A3B8)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = mint,
                                unfocusedBorderColor = Color(0x38FFFFFF)
                            )
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(BeamAction.SCAN_FAST, BeamAction.ARCHIVE_REEL, BeamAction.INBOX_ONLY).forEach { act ->
                                FilterChip(
                                    selected = selectedAction == act,
                                    onClick = { selectedAction = act },
                                    label = { Text(act.label, fontSize = 11.sp, color = Color.White) }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { handleBeam(db, prefs, extractedUrl, note, "WINDOWS", selectedAction.name) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = Color(0xFF04130C))
                            ) { Text("Windows", fontWeight = FontWeight.Bold, fontSize = 12.sp) }

                            Button(
                                onClick = { handleBeam(db, prefs, extractedUrl, note, "MAC", selectedAction.name) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = violet, contentColor = Color.White)
                            ) { Text("MacBook", fontWeight = FontWeight.Bold, fontSize = 12.sp) }

                            OutlinedButton(
                                onClick = { handleBeam(db, prefs, extractedUrl, note, "BOTH", selectedAction.name) },
                                modifier = Modifier.weight(1f)
                            ) { Text("Both", color = Color.White, fontSize = 12.sp) }
                        }

                        HorizontalDivider(color = Color(0x22FFFFFF))

                        Text("Save Directly on Phone:", color = Color(0xFFCBD5E1), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(DownloadFormat.MP3_320, DownloadFormat.M4A_BEST, DownloadFormat.FLAC, DownloadFormat.MP4_VIDEO).forEach { f ->
                                FilterChip(
                                    selected = selectedFmt == f,
                                    onClick = { selectedFmt = f },
                                    label = { Text(f.label, fontSize = 10.5.sp, color = Color.White) }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    Toast.makeText(this@ShareReceiverActivity, "Downloading ${selectedFmt.label} in background...", Toast.LENGTH_SHORT).show()
                                    CrateApp.appScope.launch {
                                        PhoneDownloader.downloadToPhone(applicationContext, db, extractedUrl, selectedFmt) {}
                                    }
                                    finish()
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8), contentColor = Color(0xFF04130C))
                            ) { Text("Grab ${selectedFmt.label}", fontWeight = FontWeight.Bold, fontSize = 12.sp) }

                            OutlinedButton(
                                onClick = {
                                    db.upsertIdea(
                                        title = note.ifBlank { extractedUrl.take(55) },
                                        sourceUrl = extractedUrl,
                                        folderName = "Phone Captures"
                                    )
                                    Toast.makeText(this@ShareReceiverActivity, "Saved & Syncing Idea!", Toast.LENGTH_SHORT).show()
                                    CrateApp.appScope.launch {
                                        if (CrateApiClient.pingHost(prefs.windowsUrl)) CrateApiClient.syncIdeasTwoWay(prefs.windowsUrl, db)
                                        if (CrateApiClient.pingHost(prefs.macUrl)) CrateApiClient.syncIdeasTwoWay(prefs.macUrl, db)
                                    }
                                    finish()
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("+ Save Idea", color = mint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                        }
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
        Toast.makeText(this, "Beaming to $target...", Toast.LENGTH_SHORT).show()
        CrateApp.appScope.launch {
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
