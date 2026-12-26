package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ChatMessageEntity
import com.example.data.VoiceNoteEntity
import com.example.ui.theme.AmberListening
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PinkSpeaking
import com.example.ui.theme.StatusError
import com.example.ui.theme.SurfaceStroke
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletThinking
import com.example.ui.theme.VoidBlack
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryNotesScreen(
    messages: List<ChatMessageEntity>,
    notes: List<VoiceNoteEntity>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onDeleteMessage: (Long) -> Unit,
    onDeleteAllHistory: () -> Unit,
    onAddNote: (String) -> Unit,
    onDeleteNote: (Long) -> Unit,
    onReadNoteAloud: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var selectedTab by remember { mutableIntStateOf(0) }
    var showDeleteAllConfirm by remember { mutableStateOf(false) }
    var newNoteText by remember { mutableStateOf("") }
    val dateFmt = remember { SimpleDateFormat("MMM d · h:mm a", Locale.getDefault()) }

    if (showDeleteAllConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteAllConfirm = false },
            containerColor = ElevatedSurface,
            title = { Text("Delete all chat history?", color = TextPrimary) },
            text = { Text("This removes all saved messages on this device.", color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAllConfirm = false
                        onDeleteAllHistory()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError, contentColor = VoidBlack)
                ) { Text("Delete all") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllConfirm = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("history_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
                Text(
                    text = if (selectedTab == 0) "HISTORY" else "VOICE NOTES",
                    fontFamily = MonoFontFamily,
                    fontSize = 14.sp,
                    letterSpacing = 2.2.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (selectedTab == 0 && messages.isNotEmpty()) {
                    IconButton(
                        onClick = { showDeleteAllConfirm = true },
                        modifier = Modifier.testTag("delete_all_history_button")
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = "Delete all history", tint = StatusError)
                    }
                }
            }

            // Tab pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = { selectedTab = 0 },
                    shape = RoundedCornerShape(100.dp),
                    color = if (selectedTab == 0) AmberListening.copy(alpha = 0.2f) else DeepSurface,
                    border = BorderStroke(1.dp, if (selectedTab == 0) AmberListening else SurfaceStroke),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.History, contentDescription = null, tint = if (selectedTab == 0) AmberListening else TextSecondary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("History", color = if (selectedTab == 0) AmberListening else TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                Surface(
                    onClick = { selectedTab = 1 },
                    shape = RoundedCornerShape(100.dp),
                    color = if (selectedTab == 1) VioletThinking.copy(alpha = 0.2f) else DeepSurface,
                    border = BorderStroke(1.dp, if (selectedTab == 1) VioletThinking else SurfaceStroke),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.StickyNote2, contentDescription = null, tint = if (selectedTab == 1) VioletThinking else TextSecondary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Voice notes", color = if (selectedTab == 1) VioletThinking else TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            if (selectedTab == 0) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TextDim) },
                    placeholder = { Text("Search conversations...", color = TextDim) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AmberListening,
                        unfocusedBorderColor = SurfaceStroke,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedContainerColor = DeepSurface,
                        unfocusedContainerColor = DeepSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("history_search_input")
                )

                if (messages.isEmpty()) {
                    EmptyStateBox("No conversations yet", "Speak or type a command to start your local history.")
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            val isUser = msg.role == "user"
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = ElevatedSurface.copy(alpha = 0.7f),
                                border = BorderStroke(1.dp, if (isUser) AmberListening.copy(alpha = 0.35f) else SurfaceStroke),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = if (isUser) "YOU" else "JARVIS",
                                                fontFamily = MonoFontFamily,
                                                fontSize = 10.sp,
                                                letterSpacing = 1.4.sp,
                                                color = if (isUser) AmberListening else PinkSpeaking
                                            )
                                            Text(
                                                text = dateFmt.format(Date(msg.timestamp)),
                                                fontFamily = MonoFontFamily,
                                                fontSize = 10.sp,
                                                color = TextDim
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = msg.text,
                                            style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary)
                                        )
                                    }
                                    IconButton(onClick = { onDeleteMessage(msg.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete message", tint = TextDim, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        item { Spacer(Modifier.height(20.dp)) }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newNoteText,
                        onValueChange = { newNoteText = it },
                        placeholder = { Text("Write a note or say “take a note...”", color = TextDim) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VioletThinking,
                            unfocusedBorderColor = SurfaceStroke,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = DeepSurface,
                            unfocusedContainerColor = DeepSurface
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("new_note_input")
                    )
                    Button(
                        onClick = {
                            if (newNoteText.isNotBlank()) {
                                onAddNote(newNoteText)
                                newNoteText = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = VioletThinking, contentColor = VoidBlack),
                        modifier = Modifier.testTag("add_note_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Save note")
                    }
                }

                if (notes.isEmpty()) {
                    EmptyStateBox("No voice notes yet", "Say “take a note buy milk” or add one above.")
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(notes, key = { it.id }) { note ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = ElevatedSurface.copy(alpha = 0.72f),
                                border = BorderStroke(1.dp, VioletThinking.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = note.title,
                                            style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary)
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = note.content,
                                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = dateFmt.format(Date(note.timestamp)),
                                            fontFamily = MonoFontFamily,
                                            fontSize = 10.sp,
                                            color = TextDim
                                        )
                                    }
                                    IconButton(onClick = { onReadNoteAloud(note.content) }) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play note aloud", tint = VioletThinking)
                                    }
                                    IconButton(onClick = { onDeleteNote(note.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete note", tint = StatusError, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        item { Spacer(Modifier.height(20.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyStateBox(title: String, subtitle: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary))
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(color = TextDim))
        }
    }
}
